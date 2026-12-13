use std::io::Read;

use axum::{
    body::Bytes,
    extract::{Path, State},
    http::{header::CONTENT_ENCODING, HeaderMap},
    routing::post,
    Json, Router,
};
use flate2::read::GzDecoder;
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::{
    db::vehicles::require_vehicle_read_access,
    errors::AppError,
    ingestion::pipeline::{BatchIngestSummary, IngestionPipeline},
    middleware::auth::AppState,
    middleware::auth::AuthUser,
    models::canonical::{
        ConnectionMode, Powertrain, ProviderKind, TelemetryFrame, VehicleCapabilities, VehicleType,
    },
};

const MAX_DECOMPRESSED_BATCH_BYTES: usize = 4 * 1024 * 1024;
const MAX_FRAMES_PER_BATCH: usize = 2_000;

#[derive(Debug, Deserialize)]
pub struct TelemetryBatchRequest {
    pub frames: Vec<TelemetryFrame>,
}

#[derive(Debug, Serialize)]
pub struct TelemetryBatchResponse {
    pub vehicle_id: Uuid,
    #[serde(flatten)]
    pub summary: BatchIngestSummary,
}

#[derive(Debug, sqlx::FromRow)]
struct VehiclePipelineRow {
    vehicle_type: String,
    powertrain: String,
    connection_mode: String,
    capabilities: serde_json::Value,
}

pub fn router() -> Router<AppState> {
    Router::new().route("/vehicles/{vehicle_id}/telemetry/batch", post(ingest_batch))
}

fn decode_batch_payload(
    headers: &HeaderMap,
    body: &[u8],
) -> Result<TelemetryBatchRequest, AppError> {
    let is_gzip = headers
        .get(CONTENT_ENCODING)
        .and_then(|v| v.to_str().ok())
        .is_some_and(|enc| enc.eq_ignore_ascii_case("gzip"));

    let json_bytes: Vec<u8> = if is_gzip {
        let mut decoder = GzDecoder::new(body).take((MAX_DECOMPRESSED_BATCH_BYTES + 1) as u64);
        let mut out = Vec::new();
        decoder
            .read_to_end(&mut out)
            .map_err(|e| AppError::BadRequest(format!("invalid gzip telemetry batch: {e}")))?;
        if out.len() > MAX_DECOMPRESSED_BATCH_BYTES {
            return Err(AppError::BadRequest(
                "decompressed telemetry batch exceeds 4 MiB limit".to_owned(),
            ));
        }
        out
    } else {
        body.to_vec()
    };

    serde_json::from_slice(&json_bytes)
        .map_err(|e| AppError::BadRequest(format!("invalid telemetry batch JSON: {e}")))
}

fn validate_frames(frames: &[TelemetryFrame]) -> Result<(), AppError> {
    if frames.is_empty() {
        return Err(AppError::BadRequest(
            "telemetry batch must contain at least one frame".to_owned(),
        ));
    }
    if frames.len() > MAX_FRAMES_PER_BATCH {
        return Err(AppError::BadRequest(format!(
            "telemetry batch exceeds maximum of {MAX_FRAMES_PER_BATCH} frames"
        )));
    }
    for frame in frames {
        for val in [
            frame.primary_energy_pct,
            frame.secondary_energy_pct,
            frame.primary_range_km,
            frame.energy_rate_kw,
            frame.fuel_flow_lph,
            frame.odometer_km,
            frame.lat,
            frame.lon,
            frame.speed_mps,
            frame.heading_deg,
            frame.ambient_temp_c,
            frame.battery_12v_v,
        ]
        .into_iter()
        .flatten()
        {
            if !val.is_finite() {
                return Err(AppError::BadRequest(
                    "telemetry frame contains non-finite numeric value".to_owned(),
                ));
            }
        }
        if let Some(pct) = frame.primary_energy_pct {
            if !(0.0..=100.0).contains(&pct) {
                return Err(AppError::BadRequest(
                    "primary_energy_pct must be between 0 and 100".to_owned(),
                ));
            }
        }
    }
    Ok(())
}

/// Accepts compressed or plain JSON batches of canonical `TelemetryFrame`s pushed
/// by mobile clients (BLE OBD-II dongles, Euro-5 motorcycle adapters, BLE e-bikes).
async fn ingest_batch(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
    headers: HeaderMap,
    body: Bytes,
) -> Result<Json<TelemetryBatchResponse>, AppError> {
    if auth.api_access_level.as_deref() == Some("view") {
        return Err(AppError::Forbidden);
    }
    require_vehicle_read_access(&state.pool, &auth, vehicle_id).await?;

    let req = decode_batch_payload(&headers, &body)?;
    validate_frames(&req.frames)?;

    let row = sqlx::query_as::<_, VehiclePipelineRow>(
        "SELECT vehicle_type, powertrain, connection_mode, capabilities
         FROM riviamigo.vehicles
         WHERE id = $1",
    )
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?
    .ok_or_else(|| AppError::NotFound("vehicle not found".to_owned()))?;

    let capabilities = serde_json::from_value::<VehicleCapabilities>(row.capabilities)
        .unwrap_or_else(|_| {
            let vt = match row.vehicle_type.as_str() {
                "motorcycle" => VehicleType::Motorcycle,
                "ebike" => VehicleType::Ebike,
                _ => VehicleType::Car,
            };
            let pt = match row.powertrain.as_str() {
                "ice" => Powertrain::Ice,
                "phev" => Powertrain::Phev,
                "hybrid" => Powertrain::Hybrid,
                _ => Powertrain::Ev,
            };
            let cm =
                ConnectionMode::parse(&row.connection_mode).unwrap_or(ConnectionMode::ClientPush);
            VehicleCapabilities::default_for(vt, pt, cm)
        });

    let frames: Vec<TelemetryFrame> = req
        .frames
        .into_iter()
        .map(|mut f| {
            f.vehicle_id = vehicle_id;
            if f.source_provider == ProviderKind::Rivian
                && row.connection_mode == ConnectionMode::ClientPush.as_str()
            {
                f.source_provider = ProviderKind::BleObd2;
            }
            f
        })
        .collect();

    let mut pipeline = IngestionPipeline::new(
        state.pool.clone(),
        state.redis.clone(),
        vehicle_id,
        capabilities,
    );
    let summary = pipeline
        .ingest_batch(frames)
        .await
        .map_err(|e| AppError::Internal(e.into()))?;

    Ok(Json(TelemetryBatchResponse {
        vehicle_id,
        summary,
    }))
}

#[cfg(test)]
mod tests {
    use super::*;
    use chrono::Utc;
    use flate2::{write::GzEncoder, Compression};
    use std::io::Write;

    #[test]
    fn decodes_gzipped_and_plain_telemetry_batches() {
        let vid = Uuid::new_v4();
        let mut frame = TelemetryFrame::empty(vid, Utc::now(), ProviderKind::BleObd2);
        frame.primary_energy_pct = Some(72.0);
        frame.speed_mps = Some(14.5);

        let payload = serde_json::json!({ "frames": [frame] }).to_string();
        let mut encoder = GzEncoder::new(Vec::new(), Compression::default());
        encoder.write_all(payload.as_bytes()).unwrap();
        let compressed = encoder.finish().unwrap();

        let mut headers = HeaderMap::new();
        headers.insert(CONTENT_ENCODING, "gzip".parse().unwrap());
        let decoded = decode_batch_payload(&headers, &compressed).unwrap();
        assert_eq!(decoded.frames.len(), 1);
        assert!(validate_frames(&decoded.frames).is_ok());

        let plain = decode_batch_payload(&HeaderMap::new(), payload.as_bytes()).unwrap();
        assert_eq!(plain.frames.len(), 1);
    }

    #[test]
    fn rejects_non_finite_or_out_of_range_frames() {
        let mut frame = TelemetryFrame::empty(Uuid::new_v4(), Utc::now(), ProviderKind::BleEbike);
        frame.primary_energy_pct = Some(105.0);
        assert!(validate_frames(&[frame]).is_err());
    }
}
