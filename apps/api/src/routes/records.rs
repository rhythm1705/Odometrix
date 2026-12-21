//! Vehicle Personal Bests (`GET /v1/vehicles/{id}/records`) and EV Insights
//! (`GET /v1/vehicles/{id}/ev-insights`) exposing stored Parallax cold-weather
//! reserve, drive-mode range estimates, pack temperature bounds, and 4-stage OTA
//! update tracker state.

use axum::{
    extract::{Path, State},
    routing::get,
    Json, Router,
};
use chrono::{DateTime, Utc};
use serde::Serialize;
use uuid::Uuid;

use crate::{
    db::vehicles::require_vehicle_read_access,
    errors::AppError,
    middleware::auth::{require_vehicle_access, AppState, AuthUser},
    services::charge_slowdown::{classify_ota_stage, OtaTrackerSummary},
};

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/vehicles/{id}/records", get(get_vehicle_records))
        .route("/vehicles/{id}/ev-insights", get(get_ev_insights))
}

#[derive(Debug, Serialize, sqlx::FromRow)]
pub struct TripRecord {
    pub trip_id: Uuid,
    pub started_at: DateTime<Utc>,
    pub distance_miles: Option<f64>,
    pub efficiency_wh_per_mile: Option<f64>,
    pub duration_seconds: Option<i32>,
}

#[derive(Debug, Serialize, sqlx::FromRow)]
pub struct ChargeRecord {
    pub session_id: Uuid,
    pub started_at: DateTime<Utc>,
    pub max_charge_rate_kw: Option<f64>,
    pub kwh_added: Option<f64>,
    pub duration_minutes: Option<i32>,
}

#[derive(Debug, Serialize)]
pub struct VehicleRecordsResponse {
    pub vehicle_id: Uuid,
    pub longest_trip: Option<TripRecord>,
    pub best_efficiency_trip: Option<TripRecord>,
    pub highest_peak_charge_rate: Option<ChargeRecord>,
    pub largest_energy_charge: Option<ChargeRecord>,
    pub longest_charge_duration: Option<ChargeRecord>,
    pub total_distance_miles: f64,
    pub total_energy_charged_kwh: f64,
}

async fn get_vehicle_records(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
) -> Result<Json<VehicleRecordsResponse>, AppError> {
    require_vehicle_access(&auth, vehicle_id)?;
    require_vehicle_read_access(&state.pool, &auth, vehicle_id).await?;

    let longest_trip = sqlx::query_as::<_, TripRecord>(
        r#"SELECT id AS trip_id, started_at, distance_miles, efficiency_wh_per_mile, duration_seconds
           FROM odometrix.trips
           WHERE vehicle_id = $1 AND deleted_at IS NULL AND distance_miles IS NOT NULL AND distance_miles > 0
           ORDER BY distance_miles DESC, started_at DESC
           LIMIT 1"#,
    )
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?;

    let best_efficiency_trip = sqlx::query_as::<_, TripRecord>(
        r#"SELECT id AS trip_id, started_at, distance_miles, efficiency_wh_per_mile, duration_seconds
           FROM odometrix.trips
           WHERE vehicle_id = $1 AND deleted_at IS NULL
             AND distance_miles >= 2.0
             AND efficiency_wh_per_mile IS NOT NULL
             AND efficiency_wh_per_mile > 50.0
           ORDER BY efficiency_wh_per_mile ASC, distance_miles DESC
           LIMIT 1"#,
    )
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?;

    let highest_peak_charge_rate = sqlx::query_as::<_, ChargeRecord>(
        r#"SELECT id AS session_id, started_at, max_charge_rate_kw, kwh_added, duration_minutes
           FROM odometrix.charge_sessions
           WHERE vehicle_id = $1 AND max_charge_rate_kw IS NOT NULL AND max_charge_rate_kw > 0
           ORDER BY max_charge_rate_kw DESC, started_at DESC
           LIMIT 1"#,
    )
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?;

    let largest_energy_charge = sqlx::query_as::<_, ChargeRecord>(
        r#"SELECT id AS session_id, started_at, max_charge_rate_kw, kwh_added, duration_minutes
           FROM odometrix.charge_sessions
           WHERE vehicle_id = $1 AND kwh_added IS NOT NULL AND kwh_added > 0
           ORDER BY kwh_added DESC, started_at DESC
           LIMIT 1"#,
    )
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?;

    let longest_charge_duration = sqlx::query_as::<_, ChargeRecord>(
        r#"SELECT id AS session_id, started_at, max_charge_rate_kw, kwh_added, duration_minutes
           FROM odometrix.charge_sessions
           WHERE vehicle_id = $1 AND duration_minutes IS NOT NULL AND duration_minutes > 0
           ORDER BY duration_minutes DESC, started_at DESC
           LIMIT 1"#,
    )
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?;

    let total_distance_miles: f64 = sqlx::query_scalar(
        r#"SELECT COALESCE(SUM(distance_miles), 0.0)::double precision
           FROM odometrix.trips
           WHERE vehicle_id = $1 AND deleted_at IS NULL"#,
    )
    .bind(vehicle_id)
    .fetch_one(&state.pool)
    .await?;

    let total_energy_charged_kwh: f64 = sqlx::query_scalar(
        r#"SELECT COALESCE(SUM(kwh_added), 0.0)::double precision
           FROM odometrix.charge_sessions
           WHERE vehicle_id = $1"#,
    )
    .bind(vehicle_id)
    .fetch_one(&state.pool)
    .await?;

    Ok(Json(VehicleRecordsResponse {
        vehicle_id,
        longest_trip,
        best_efficiency_trip,
        highest_peak_charge_rate,
        largest_energy_charge,
        longest_charge_duration,
        total_distance_miles,
        total_energy_charged_kwh,
    }))
}

#[derive(Debug, Serialize, sqlx::FromRow)]
pub struct ColdWeatherSnapshot {
    pub observed_at: DateTime<Utc>,
    pub available_soc_pct: Option<f64>,
    pub cold_limited_soc_pct: Option<f64>,
    pub cold_range_impact_km: Option<f64>,
}

#[derive(Debug, Serialize)]
pub struct EvInsightsResponse {
    pub vehicle_id: Uuid,
    pub cold_weather: Option<ColdWeatherSnapshot>,
    pub mode_ranges_km: Option<serde_json::Value>,
    pub pack_temp_min_c: Option<f64>,
    pub pack_temp_max_c: Option<f64>,
    pub wheel_tire_config: Option<String>,
    pub free_ran_expires_at: Option<DateTime<Utc>>,
    pub free_ran_active: bool,
    pub ota_tracker: OtaTrackerSummary,
}

#[derive(Debug, sqlx::FromRow)]
struct LatestOtaAndPackRow {
    ota_current_version: Option<String>,
    ota_available_version: Option<String>,
    ota_status: Option<String>,
    ota_current_status: Option<String>,
    ota_download_progress: Option<f64>,
    ota_install_progress: Option<f64>,
    ota_install_ready: Option<String>,
    ota_install_time: Option<String>,
    ota_install_duration: Option<i32>,
    ota_install_type: Option<String>,
    pack_temp_min_c: Option<f64>,
    pack_temp_max_c: Option<f64>,
}

#[derive(Debug, sqlx::FromRow)]
struct VehicleExtrasRow {
    free_ran_expires_at: Option<DateTime<Utc>>,
    wheel_tire_config: Option<String>,
}

async fn get_ev_insights(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
) -> Result<Json<EvInsightsResponse>, AppError> {
    require_vehicle_access(&auth, vehicle_id)?;
    require_vehicle_read_access(&state.pool, &auth, vehicle_id).await?;

    let cold_weather = sqlx::query_as::<_, ColdWeatherSnapshot>(
        r#"SELECT source_at AS observed_at,
                  available_soc_pct::double precision AS available_soc_pct,
                  cold_limited_soc_pct::double precision AS cold_limited_soc_pct,
                  cold_range_impact_km::double precision AS cold_range_impact_km
           FROM timeseries.parallax_cold_weather_samples
           WHERE vehicle_id = $1
           ORDER BY source_at DESC
           LIMIT 1"#,
    )
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await
    .ok()
    .flatten();

    let mode_ranges_km: Option<serde_json::Value> = sqlx::query_scalar(
        r#"SELECT mode_ranges_km
           FROM timeseries.parallax_efficiency_samples
           WHERE vehicle_id = $1 AND mode_ranges_km IS NOT NULL
           ORDER BY source_at DESC
           LIMIT 1"#,
    )
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await
    .ok()
    .flatten()
    .flatten()
    .map(normalize_mode_ranges_keys);

    let latest_row = sqlx::query_as::<_, LatestOtaAndPackRow>(
        r#"SELECT ota_current_version, ota_available_version, ota_status, ota_current_status,
                  ota_download_progress, ota_install_progress, ota_install_ready,
                  ota_install_time, ota_install_duration, ota_install_type,
                  pack_temp_min_c, pack_temp_max_c
           FROM timeseries.telemetry
           WHERE vehicle_id = $1
           ORDER BY ts DESC
           LIMIT 1"#,
    )
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?;

    let extras = sqlx::query_as::<_, VehicleExtrasRow>(
        r#"SELECT free_ran_expires_at, wheel_tire_config
           FROM odometrix.vehicles
           WHERE id = $1"#,
    )
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?;

    let free_ran_expires_at = extras.as_ref().and_then(|e| e.free_ran_expires_at);
    let free_ran_active = free_ran_expires_at.is_some_and(|exp| exp > Utc::now());

    let ota_tracker = if let Some(ref row) = latest_row {
        OtaTrackerSummary {
            stage: classify_ota_stage(
                row.ota_available_version.as_deref(),
                row.ota_status.as_deref(),
                row.ota_current_status.as_deref(),
                row.ota_download_progress,
                row.ota_install_progress,
                row.ota_install_ready.as_deref(),
            ),
            current_version: row.ota_current_version.clone(),
            available_version: row.ota_available_version.clone(),
            status: row
                .ota_status
                .clone()
                .or_else(|| row.ota_current_status.clone()),
            download_progress: row.ota_download_progress,
            install_progress: row.ota_install_progress,
            install_ready: row.ota_install_ready.clone(),
            install_time: row.ota_install_time.clone(),
            install_duration_min: row.ota_install_duration,
            install_type: row.ota_install_type.clone(),
        }
    } else {
        OtaTrackerSummary {
            stage: classify_ota_stage(None, None, None, None, None, None),
            current_version: None,
            available_version: None,
            status: None,
            download_progress: None,
            install_progress: None,
            install_ready: None,
            install_time: None,
            install_duration_min: None,
            install_type: None,
        }
    };

    Ok(Json(EvInsightsResponse {
        vehicle_id,
        cold_weather,
        mode_ranges_km,
        pack_temp_min_c: latest_row.as_ref().and_then(|r| r.pack_temp_min_c),
        pack_temp_max_c: latest_row.as_ref().and_then(|r| r.pack_temp_max_c),
        wheel_tire_config: extras.and_then(|e| e.wheel_tire_config),
        free_ran_expires_at,
        free_ran_active,
        ota_tracker,
    }))
}

fn parallax_drive_mode_label(key: &str) -> &str {
    match key {
        "1" => "All-Purpose",
        "2" => "Conserve",
        "3" => "Sport",
        "4" => "Snow",
        "5" => "All-Terrain",
        "6" => "Soft Sand",
        "7" => "Rock Crawl",
        "8" => "Rally",
        "9" => "Drift",
        "10" => "Towing",
        other => other,
    }
}

fn normalize_mode_ranges_keys(value: serde_json::Value) -> serde_json::Value {
    match value {
        serde_json::Value::Object(map) => {
            let mut out = serde_json::Map::with_capacity(map.len());
            for (k, v) in map {
                out.insert(parallax_drive_mode_label(&k).to_owned(), v);
            }
            serde_json::Value::Object(out)
        }
        other => other,
    }
}
