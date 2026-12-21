//! Wheels & Tires tracking, rotation forecasting, zero-log swap detection, and
//! 4-corner daily pressure history API.
//!
//! Routes:
//!   GET    /v1/vehicles/{id}/tires
//!   POST   /v1/vehicles/{id}/tires
//!   PATCH  /v1/vehicles/{id}/tires/{set_id}
//!   DELETE /v1/vehicles/{id}/tires/{set_id}
//!   POST   /v1/vehicles/{id}/tires/{set_id}/rotate
//!   GET    /v1/vehicles/{id}/tires/pressure-history

use axum::{
    extract::{Path, Query, State},
    http::StatusCode,
    routing::{get, post},
    Json, Router,
};
use chrono::{DateTime, Duration, NaiveDate, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::{
    db::vehicles::{require_vehicle_manager_access, require_vehicle_read_access},
    errors::AppError,
    middleware::auth::{require_vehicle_access, AppState, AuthUser},
};

pub fn router() -> Router<AppState> {
    Router::new()
        .route(
            "/vehicles/{id}/tires",
            get(list_tire_sets).post(create_tire_set),
        )
        .route(
            "/vehicles/{id}/tires/pressure-history",
            get(get_pressure_history),
        )
        .route(
            "/vehicles/{id}/tires/{set_id}",
            axum::routing::patch(update_tire_set).delete(delete_tire_set),
        )
        .route("/vehicles/{id}/tires/{set_id}/rotate", post(log_rotation))
}

#[derive(Debug, Clone, Serialize, sqlx::FromRow)]
pub struct TireSetRow {
    pub id: Uuid,
    pub vehicle_id: Uuid,
    pub name: String,
    pub brand: Option<String>,
    pub model: Option<String>,
    pub size_spec: Option<String>,
    pub rivian_config_key: Option<String>,
    pub is_active: bool,
    pub installed_at: DateTime<Utc>,
    pub installed_odometer_miles: f64,
    pub removed_at: Option<DateTime<Utc>>,
    pub removed_odometer_miles: Option<f64>,
    pub rotation_interval_miles: f64,
    pub last_rotated_at: Option<DateTime<Utc>>,
    pub last_rotated_odometer_miles: Option<f64>,
    pub notes: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
pub struct TireSetSummary {
    #[serde(flatten)]
    pub set: TireSetRow,
    pub miles_on_set: f64,
    pub miles_since_rotation: f64,
    pub rotation_progress_pct: f64,
    pub rotation_status: String, // "ok" | "due_soon" | "overdue"
    pub projected_rotation_date: Option<NaiveDate>,
    pub avg_efficiency_wh_per_mile: Option<f64>,
}

#[derive(Debug, Clone, Serialize)]
pub struct TiresOverviewResponse {
    pub vehicle_id: Uuid,
    pub current_odometer_miles: Option<f64>,
    pub wheel_tire_config: Option<String>,
    pub swap_detected: bool,
    pub sets: Vec<TireSetSummary>,
}

#[derive(Debug, Deserialize)]
pub struct CreateTireSetRequest {
    pub name: String,
    pub brand: Option<String>,
    pub model: Option<String>,
    pub size_spec: Option<String>,
    pub rivian_config_key: Option<String>,
    #[serde(default = "default_true")]
    pub is_active: bool,
    pub installed_odometer_miles: Option<f64>,
    #[serde(default = "default_rotation_interval")]
    pub rotation_interval_miles: f64,
    pub notes: Option<String>,
}

fn default_true() -> bool {
    true
}

fn default_rotation_interval() -> f64 {
    7500.0
}

#[derive(Debug, Deserialize)]
pub struct UpdateTireSetRequest {
    pub name: Option<String>,
    pub brand: Option<String>,
    pub model: Option<String>,
    pub size_spec: Option<String>,
    pub is_active: Option<bool>,
    pub rotation_interval_miles: Option<f64>,
    pub notes: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct LogRotationRequest {
    pub odometer_miles: Option<f64>,
    pub notes: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct PressureHistoryQuery {
    #[serde(default = "default_days")]
    pub days: i64,
}

fn default_days() -> i64 {
    30
}

#[derive(Debug, Serialize, sqlx::FromRow)]
pub struct TirePressureDayPoint {
    pub day: NaiveDate,
    pub fl_psi: Option<f64>,
    pub fr_psi: Option<f64>,
    pub rl_psi: Option<f64>,
    pub rr_psi: Option<f64>,
}

async fn current_odometer_miles(
    pool: &sqlx::PgPool,
    vehicle_id: Uuid,
) -> Result<Option<f64>, AppError> {
    let odo: Option<f64> = sqlx::query_scalar(
        r#"SELECT odometer_miles::double precision
           FROM timeseries.telemetry
           WHERE vehicle_id = $1 AND odometer_miles IS NOT NULL AND odometer_miles > 0
           ORDER BY ts DESC LIMIT 1"#,
    )
    .bind(vehicle_id)
    .fetch_optional(pool)
    .await?
    .flatten();
    Ok(odo)
}

async fn list_tire_sets(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
) -> Result<Json<TiresOverviewResponse>, AppError> {
    require_vehicle_access(&auth, vehicle_id)?;
    require_vehicle_read_access(&state.pool, &auth, vehicle_id).await?;

    let odo = current_odometer_miles(&state.pool, vehicle_id).await?;
    let wheel_config: Option<String> =
        sqlx::query_scalar("SELECT wheel_tire_config FROM odometrix.vehicles WHERE id = $1")
            .bind(vehicle_id)
            .fetch_optional(&state.pool)
            .await?
            .flatten();

    // Average daily mileage over the past 30 days for rotation date forecasting.
    let recent_miles_30d: f64 = sqlx::query_scalar(
        r#"SELECT COALESCE(SUM(distance_miles), 0.0)::double precision
           FROM odometrix.trips
           WHERE vehicle_id = $1 AND deleted_at IS NULL
             AND started_at >= now() - INTERVAL '30 days'"#,
    )
    .bind(vehicle_id)
    .fetch_one(&state.pool)
    .await?;
    let avg_daily_miles = (recent_miles_30d / 30.0).max(0.0);

    let rows = sqlx::query_as::<_, TireSetRow>(
        r#"SELECT id, vehicle_id, name, brand, model, size_spec, rivian_config_key,
                  is_active, installed_at, installed_odometer_miles, removed_at,
                  removed_odometer_miles, rotation_interval_miles, last_rotated_at,
                  last_rotated_odometer_miles, notes
           FROM odometrix.tire_sets
           WHERE vehicle_id = $1
           ORDER BY is_active DESC, installed_at DESC"#,
    )
    .bind(vehicle_id)
    .fetch_all(&state.pool)
    .await?;

    let active_config_key = rows
        .iter()
        .find(|r| r.is_active)
        .and_then(|r| r.rivian_config_key.as_deref());
    let swap_detected = match (wheel_config.as_deref(), active_config_key) {
        (Some(live), Some(active)) => !live.trim().is_empty() && !live.eq_ignore_ascii_case(active),
        _ => false,
    };

    let mut sets = Vec::with_capacity(rows.len());
    for row in rows {
        let end_odo = if row.is_active {
            odo.unwrap_or(row.installed_odometer_miles)
        } else {
            row.removed_odometer_miles
                .unwrap_or(row.installed_odometer_miles)
        };
        let miles_on_set = (end_odo - row.installed_odometer_miles).max(0.0);
        let rot_base = row
            .last_rotated_odometer_miles
            .unwrap_or(row.installed_odometer_miles);
        let miles_since_rotation = (end_odo - rot_base).max(0.0);
        let interval = row.rotation_interval_miles.max(1000.0);
        let progress_pct = ((miles_since_rotation / interval) * 100.0).max(0.0);
        let rotation_status = if progress_pct >= 100.0 {
            "overdue"
        } else if progress_pct >= 90.0 {
            "due_soon"
        } else {
            "ok"
        }
        .to_owned();

        let projected_rotation_date = if row.is_active && avg_daily_miles > 1.0 {
            let remaining = (interval - miles_since_rotation).max(0.0);
            let days_until = (remaining / avg_daily_miles).round() as i64;
            Some((Utc::now() + Duration::days(days_until.min(1825))).date_naive())
        } else {
            None
        };

        let window_end = row.removed_at.unwrap_or_else(Utc::now);
        let avg_eff: Option<f64> = sqlx::query_scalar(
            r#"SELECT AVG(efficiency_wh_per_mile)::double precision
               FROM odometrix.trips
               WHERE vehicle_id = $1 AND deleted_at IS NULL
                 AND started_at >= $2 AND started_at <= $3
                 AND efficiency_wh_per_mile IS NOT NULL AND efficiency_wh_per_mile > 50"#,
        )
        .bind(vehicle_id)
        .bind(row.installed_at)
        .bind(window_end)
        .fetch_optional(&state.pool)
        .await?
        .flatten();

        sets.push(TireSetSummary {
            set: row,
            miles_on_set,
            miles_since_rotation,
            rotation_progress_pct: progress_pct,
            rotation_status,
            projected_rotation_date,
            avg_efficiency_wh_per_mile: avg_eff,
        });
    }

    Ok(Json(TiresOverviewResponse {
        vehicle_id,
        current_odometer_miles: odo,
        wheel_tire_config: wheel_config,
        swap_detected,
        sets,
    }))
}

async fn create_tire_set(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
    Json(body): Json<CreateTireSetRequest>,
) -> Result<(StatusCode, Json<TireSetRow>), AppError> {
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;
    let name = body.name.trim();
    if name.is_empty() {
        return Err(AppError::Validation("name is required".into()));
    }
    let odo = match body.installed_odometer_miles {
        Some(v) => v,
        None => current_odometer_miles(&state.pool, vehicle_id)
            .await?
            .unwrap_or(0.0),
    };

    if body.is_active {
        sqlx::query(
            r#"UPDATE odometrix.tire_sets
               SET is_active = FALSE, removed_at = now(), removed_odometer_miles = $2, updated_at = now()
               WHERE vehicle_id = $1 AND is_active = TRUE"#,
        )
        .bind(vehicle_id)
        .bind(odo)
        .execute(&state.pool)
        .await?;
    }

    let row = sqlx::query_as::<_, TireSetRow>(
        r#"INSERT INTO odometrix.tire_sets
              (vehicle_id, name, brand, model, size_spec, rivian_config_key, is_active,
               installed_odometer_miles, rotation_interval_miles, last_rotated_odometer_miles, notes)
           VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $8, $10)
           RETURNING id, vehicle_id, name, brand, model, size_spec, rivian_config_key,
                     is_active, installed_at, installed_odometer_miles, removed_at,
                     removed_odometer_miles, rotation_interval_miles, last_rotated_at,
                     last_rotated_odometer_miles, notes"#,
    )
    .bind(vehicle_id)
    .bind(name)
    .bind(body.brand.as_deref())
    .bind(body.model.as_deref())
    .bind(body.size_spec.as_deref())
    .bind(body.rivian_config_key.as_deref())
    .bind(body.is_active)
    .bind(odo)
    .bind(body.rotation_interval_miles.max(1000.0))
    .bind(body.notes.as_deref())
    .fetch_one(&state.pool)
    .await?;

    sqlx::query(
        r#"INSERT INTO odometrix.tire_events (tire_set_id, vehicle_id, event_type, odometer_miles)
           VALUES ($1, $2, 'installed', $3)"#,
    )
    .bind(row.id)
    .bind(vehicle_id)
    .bind(odo)
    .execute(&state.pool)
    .await?;

    Ok((StatusCode::CREATED, Json(row)))
}

async fn update_tire_set(
    State(state): State<AppState>,
    auth: AuthUser,
    Path((vehicle_id, set_id)): Path<(Uuid, Uuid)>,
    Json(body): Json<UpdateTireSetRequest>,
) -> Result<Json<TireSetRow>, AppError> {
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;
    let row = sqlx::query_as::<_, TireSetRow>(
        r#"UPDATE odometrix.tire_sets
           SET name = COALESCE($3, name),
               brand = COALESCE($4, brand),
               model = COALESCE($5, model),
               size_spec = COALESCE($6, size_spec),
               is_active = COALESCE($7, is_active),
               rotation_interval_miles = COALESCE($8, rotation_interval_miles),
               notes = COALESCE($9, notes),
               updated_at = now()
           WHERE id = $1 AND vehicle_id = $2
           RETURNING id, vehicle_id, name, brand, model, size_spec, rivian_config_key,
                     is_active, installed_at, installed_odometer_miles, removed_at,
                     removed_odometer_miles, rotation_interval_miles, last_rotated_at,
                     last_rotated_odometer_miles, notes"#,
    )
    .bind(set_id)
    .bind(vehicle_id)
    .bind(body.name.as_deref())
    .bind(body.brand.as_deref())
    .bind(body.model.as_deref())
    .bind(body.size_spec.as_deref())
    .bind(body.is_active)
    .bind(body.rotation_interval_miles)
    .bind(body.notes.as_deref())
    .fetch_optional(&state.pool)
    .await?
    .ok_or(AppError::NotFound)?;

    Ok(Json(row))
}

async fn delete_tire_set(
    State(state): State<AppState>,
    auth: AuthUser,
    Path((vehicle_id, set_id)): Path<(Uuid, Uuid)>,
) -> Result<StatusCode, AppError> {
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;
    let affected = sqlx::query("DELETE FROM odometrix.tire_sets WHERE id = $1 AND vehicle_id = $2")
        .bind(set_id)
        .bind(vehicle_id)
        .execute(&state.pool)
        .await?
        .rows_affected();
    if affected == 0 {
        return Err(AppError::NotFound);
    }
    Ok(StatusCode::NO_CONTENT)
}

async fn log_rotation(
    State(state): State<AppState>,
    auth: AuthUser,
    Path((vehicle_id, set_id)): Path<(Uuid, Uuid)>,
    body: Option<Json<LogRotationRequest>>,
) -> Result<Json<TireSetRow>, AppError> {
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;
    let payload = body.map(|Json(b)| b);
    let odo = match payload.as_ref().and_then(|p| p.odometer_miles) {
        Some(v) => v,
        None => current_odometer_miles(&state.pool, vehicle_id)
            .await?
            .unwrap_or(0.0),
    };

    let row = sqlx::query_as::<_, TireSetRow>(
        r#"UPDATE odometrix.tire_sets
           SET last_rotated_at = now(),
               last_rotated_odometer_miles = $3,
               updated_at = now()
           WHERE id = $1 AND vehicle_id = $2
           RETURNING id, vehicle_id, name, brand, model, size_spec, rivian_config_key,
                     is_active, installed_at, installed_odometer_miles, removed_at,
                     removed_odometer_miles, rotation_interval_miles, last_rotated_at,
                     last_rotated_odometer_miles, notes"#,
    )
    .bind(set_id)
    .bind(vehicle_id)
    .bind(odo)
    .fetch_optional(&state.pool)
    .await?
    .ok_or(AppError::NotFound)?;

    sqlx::query(
        r#"INSERT INTO odometrix.tire_events (tire_set_id, vehicle_id, event_type, odometer_miles, notes)
           VALUES ($1, $2, 'rotated', $3, $4)"#,
    )
    .bind(set_id)
    .bind(vehicle_id)
    .bind(odo)
    .bind(payload.as_ref().and_then(|p| p.notes.as_deref()))
    .execute(&state.pool)
    .await?;

    Ok(Json(row))
}

async fn get_pressure_history(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
    Query(q): Query<PressureHistoryQuery>,
) -> Result<Json<Vec<TirePressureDayPoint>>, AppError> {
    require_vehicle_access(&auth, vehicle_id)?;
    require_vehicle_read_access(&state.pool, &auth, vehicle_id).await?;
    let days = q.days.clamp(7, 180);

    let rows = sqlx::query_as::<_, TirePressureDayPoint>(
        r#"SELECT ts::date AS day,
                  AVG(tire_pressure_front_left_psi)::double precision AS fl_psi,
                  AVG(tire_pressure_front_right_psi)::double precision AS fr_psi,
                  AVG(tire_pressure_rear_left_psi)::double precision AS rl_psi,
                  AVG(tire_pressure_rear_right_psi)::double precision AS rr_psi
           FROM timeseries.telemetry
           WHERE vehicle_id = $1
             AND ts >= now() - make_interval(days => $2)
           GROUP BY ts::date
           ORDER BY day ASC"#,
    )
    .bind(vehicle_id)
    .bind(days as i32)
    .fetch_all(&state.pool)
    .await
    .unwrap_or_default();

    Ok(Json(rows))
}
