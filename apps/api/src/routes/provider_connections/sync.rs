use axum::{
    extract::{Path, State},
    Json,
};
use uuid::Uuid;

use crate::{
    db::vehicles::require_vehicle_manager_access,
    errors::AppError,
    ingestion::{
        pipeline::IngestionPipeline,
        providers::{
            decrypt_provider_credentials, encrypt_provider_credentials, ProviderError,
            ProviderRegistry, ProviderVehicleContext,
        },
        supervisor::SupervisorCommand,
    },
    middleware::auth::{AppState, AuthUser},
    models::canonical::{
        ConnectionMode, Powertrain, ProviderKind, VehicleCapabilities, VehicleType,
    },
    services::provider_onboarding::map_provider_err,
};

use super::{parse_provider, validate_and_build_credentials, ProviderCredentialsInput};

pub(super) async fn update_connection(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
    Json(input): Json<ProviderCredentialsInput>,
) -> Result<Json<serde_json::Value>, AppError> {
    if auth.api_access_level.is_some() {
        return Err(AppError::Forbidden);
    }
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;
    let raw_provider: String =
        sqlx::query_scalar("SELECT provider FROM odometrix.vehicles WHERE id = $1")
            .bind(vehicle_id)
            .fetch_optional(&state.pool)
            .await?
            .ok_or(AppError::NotFound)?;
    let provider_kind = parse_provider(&raw_provider)?;
    let creds = validate_and_build_credentials(provider_kind, input, &state.config)?;
    let identity = state
        .age_key
        .parse::<age::x25519::Identity>()
        .map_err(|e| AppError::Internal(anyhow::anyhow!(e)))?;
    let blob = encrypt_provider_credentials(&creds, &identity).map_err(map_provider_err)?;

    sqlx::query(
        "UPDATE odometrix.vehicle_connections
         SET encrypted_credentials = $2, status = 'connected', last_error = NULL,
             last_refreshed_at = now(), updated_at = now()
         WHERE vehicle_id = $1",
    )
    .bind(vehicle_id)
    .bind(&blob)
    .execute(&state.pool)
    .await?;

    let _ = state
        .supervisor
        .send(SupervisorCommand::RestartWorker { vehicle_id })
        .await;
    Ok(Json(
        serde_json::json!({ "ok": true, "telemetry_status": "connected" }),
    ))
}

pub(super) async fn sync_now(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
) -> Result<Json<serde_json::Value>, AppError> {
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;
    let (provider_raw, provider_vehicle_id, vin, cap_json): (
        String,
        Option<String>,
        Option<String>,
        serde_json::Value,
    ) = sqlx::query_as(
        "SELECT provider, provider_vehicle_id, vin, capabilities FROM odometrix.vehicles WHERE id = $1",
    )
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?
    .ok_or(AppError::NotFound)?;

    let provider_kind = ProviderKind::parse(&provider_raw)
        .ok_or_else(|| AppError::Validation("unsupported provider".into()))?;
    let blob: Vec<u8> = sqlx::query_scalar(
        "SELECT encrypted_credentials FROM odometrix.vehicle_connections WHERE vehicle_id = $1",
    )
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?
    .ok_or_else(|| AppError::Validation("vehicle connection has no credentials".into()))?;
    let identity = state
        .age_key
        .parse::<age::x25519::Identity>()
        .map_err(|e| AppError::Internal(anyhow::anyhow!(e)))?;
    let creds = decrypt_provider_credentials(&blob, &identity).map_err(map_provider_err)?;
    let capabilities: VehicleCapabilities = serde_json::from_value(cap_json).unwrap_or_else(|_| {
        VehicleCapabilities::default_for(VehicleType::Car, Powertrain::Ev, ConnectionMode::Cloud)
    });
    let registry = ProviderRegistry::with_defaults(&state.config);
    let provider = registry
        .get(provider_kind)
        .ok_or_else(|| AppError::Validation("provider unavailable".into()))?;
    let ctx = ProviderVehicleContext {
        vehicle_id,
        provider_vehicle_id,
        vin,
        capabilities: capabilities.clone(),
    };

    let frame = match provider.fetch_snapshot(&ctx, &creds).await {
        Ok(f) => f,
        Err(ProviderError::AuthFailed(_)) => {
            let refreshed = provider
                .refresh_credentials(vehicle_id, &blob, &identity)
                .await
                .map_err(map_provider_err)?;
            sqlx::query(
                "UPDATE odometrix.vehicle_connections
                 SET encrypted_credentials = $2, token_expires_at = $3,
                     last_refreshed_at = now(), status = 'connected', last_error = NULL, updated_at = now()
                 WHERE vehicle_id = $1",
            )
            .bind(vehicle_id)
            .bind(&refreshed.encrypted_blob)
            .bind(refreshed.expires_at)
            .execute(&state.pool)
            .await?;
            provider
                .fetch_snapshot(&ctx, &refreshed.credentials)
                .await
                .map_err(map_provider_err)?
        }
        Err(err) => return Err(map_provider_err(err)),
    };

    let Some(frame) = frame else {
        return Ok(Json(serde_json::json!({ "ok": true, "ingested": false })));
    };
    let mut pipeline = IngestionPipeline::new(
        state.pool.clone(),
        state.redis.clone(),
        vehicle_id,
        capabilities,
    );
    pipeline
        .ingest_frame(&frame)
        .await
        .map_err(AppError::Internal)?;

    Ok(Json(serde_json::json!({
        "ok": true,
        "ingested": true,
        "ts": frame.ts,
        "primary_energy_pct": frame.primary_energy_pct,
        "odometer_km": frame.odometer_km,
    })))
}
