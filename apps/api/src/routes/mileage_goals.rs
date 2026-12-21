//! Mileage & Lease Goals API with pace projections (excluding road trips
//! from usual daily baseline when requested).
//!
//! Routes:
//!   GET    /v1/vehicles/{id}/mileage-goal
//!   PUT    /v1/vehicles/{id}/mileage-goal
//!   DELETE /v1/vehicles/{id}/mileage-goal

use axum::{
    extract::{Path, State},
    http::StatusCode,
    routing::get,
    Json, Router,
};
use chrono::{DateTime, NaiveDate, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::{
    db::vehicles::{require_vehicle_manager_access, require_vehicle_read_access},
    errors::AppError,
    middleware::auth::{require_vehicle_access, AppState, AuthUser},
};

pub fn router() -> Router<AppState> {
    Router::new().route(
        "/vehicles/{id}/mileage-goal",
        get(get_mileage_goal)
            .put(upsert_mileage_goal)
            .delete(delete_mileage_goal),
    )
}

#[derive(Debug, Clone, Serialize, sqlx::FromRow)]
pub struct MileageGoalRow {
    pub id: Uuid,
    pub vehicle_id: Uuid,
    pub goal_type: String,
    pub allowance_miles: f64,
    pub start_odometer_miles: f64,
    pub started_at: DateTime<Utc>,
    pub ends_at: DateTime<Utc>,
    pub exclude_road_trips: bool,
}

#[derive(Debug, Clone, Serialize)]
pub struct PacePoint {
    pub date: NaiveDate,
    pub cumulative_miles: f64,
    pub allowance_line_miles: f64,
}

#[derive(Debug, Clone, Serialize)]
pub struct MileageGoalResponse {
    pub goal: MileageGoalRow,
    pub current_odometer_miles: f64,
    pub miles_driven: f64,
    pub expected_miles_to_date: f64,
    pub pace_delta_miles: f64,
    pub remaining_miles: f64,
    pub days_remaining: i64,
    pub usual_daily_miles: f64,
    pub projected_end_miles: f64,
    pub status: String, // "under_pace" | "on_pace" | "over_pace"
    pub series: Vec<PacePoint>,
}

#[derive(Debug, Deserialize)]
pub struct UpsertMileageGoalRequest {
    #[serde(default = "default_goal_type")]
    pub goal_type: String,
    pub allowance_miles: f64,
    pub start_odometer_miles: f64,
    pub started_at: DateTime<Utc>,
    pub ends_at: DateTime<Utc>,
    #[serde(default = "default_true")]
    pub exclude_road_trips: bool,
}

fn default_goal_type() -> String {
    "lease".to_owned()
}

fn default_true() -> bool {
    true
}

#[derive(Debug, sqlx::FromRow)]
struct DayMilesRow {
    day: NaiveDate,
    miles: f64,
}

async fn build_goal_response(
    pool: &sqlx::PgPool,
    goal: MileageGoalRow,
) -> Result<MileageGoalResponse, AppError> {
    let current_odo: f64 = sqlx::query_scalar(
        r#"SELECT COALESCE(
              (SELECT odometer_miles::double precision FROM timeseries.telemetry
               WHERE vehicle_id = $1 AND odometer_miles IS NOT NULL AND odometer_miles > 0
               ORDER BY ts DESC LIMIT 1),
              $2
           )"#,
    )
    .bind(goal.vehicle_id)
    .bind(goal.start_odometer_miles)
    .fetch_one(pool)
    .await?;

    let miles_driven = (current_odo - goal.start_odometer_miles).max(0.0);
    let now = Utc::now();
    let total_days = (goal.ends_at.date_naive() - goal.started_at.date_naive())
        .num_days()
        .max(1) as f64;
    let elapsed_days = (now.date_naive() - goal.started_at.date_naive())
        .num_days()
        .clamp(1, total_days as i64) as f64;
    let days_remaining = (goal.ends_at.date_naive() - now.date_naive())
        .num_days()
        .max(0);

    let expected_to_date = goal.allowance_miles * (elapsed_days / total_days);
    let pace_delta = miles_driven - expected_to_date;
    let remaining_miles = (goal.allowance_miles - miles_driven).max(0.0);

    let daily_rows = sqlx::query_as::<_, DayMilesRow>(
        r#"SELECT t.started_at::date AS day,
                  COALESCE(SUM(t.distance_miles), 0.0)::double precision AS miles
           FROM odometrix.trips t
           WHERE t.vehicle_id = $1 AND t.deleted_at IS NULL
             AND t.started_at >= $2 AND t.started_at <= now()
             AND (
               NOT $3 OR NOT EXISTS (
                 SELECT 1 FROM odometrix.road_trips rt
                 WHERE rt.vehicle_id = t.vehicle_id
                   AND t.started_at >= rt.started_at
                   AND t.started_at <= COALESCE(rt.ended_at, now())
               )
             )
           GROUP BY t.started_at::date
           ORDER BY day ASC"#,
    )
    .bind(goal.vehicle_id)
    .bind(goal.started_at)
    .bind(goal.exclude_road_trips)
    .fetch_all(pool)
    .await?;

    let non_road_trip_miles: f64 = daily_rows.iter().map(|r| r.miles).sum();
    let usual_daily_miles = if non_road_trip_miles > 0.0 {
        non_road_trip_miles / elapsed_days
    } else {
        miles_driven / elapsed_days
    };
    let projected_end_miles = miles_driven + usual_daily_miles * days_remaining as f64;

    let status = if projected_end_miles > goal.allowance_miles * 1.05 {
        "over_pace"
    } else if projected_end_miles < goal.allowance_miles * 0.90 {
        "under_pace"
    } else {
        "on_pace"
    }
    .to_owned();

    let mut cumulative = 0.0;
    let mut series = Vec::with_capacity(daily_rows.len());
    for row in daily_rows {
        cumulative += row.miles;
        let d_elapsed = (row.day - goal.started_at.date_naive())
            .num_days()
            .clamp(0, total_days as i64) as f64;
        series.push(PacePoint {
            date: row.day,
            cumulative_miles: cumulative,
            allowance_line_miles: goal.allowance_miles * (d_elapsed / total_days),
        });
    }

    Ok(MileageGoalResponse {
        goal,
        current_odometer_miles: current_odo,
        miles_driven,
        expected_miles_to_date: expected_to_date,
        pace_delta_miles: pace_delta,
        remaining_miles,
        days_remaining,
        usual_daily_miles,
        projected_end_miles,
        status,
        series,
    })
}

async fn get_mileage_goal(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
) -> Result<Json<Option<MileageGoalResponse>>, AppError> {
    require_vehicle_access(&auth, vehicle_id)?;
    require_vehicle_read_access(&state.pool, &auth, vehicle_id).await?;

    let goal = sqlx::query_as::<_, MileageGoalRow>(
        r#"SELECT id, vehicle_id, goal_type, allowance_miles, start_odometer_miles,
                  started_at, ends_at, exclude_road_trips
           FROM odometrix.vehicle_mileage_goals
           WHERE vehicle_id = $1"#,
    )
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?;

    match goal {
        Some(g) => Ok(Json(Some(build_goal_response(&state.pool, g).await?))),
        None => Ok(Json(None)),
    }
}

async fn upsert_mileage_goal(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
    Json(body): Json<UpsertMileageGoalRequest>,
) -> Result<Json<MileageGoalResponse>, AppError> {
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;
    if !matches!(body.goal_type.as_str(), "monthly" | "yearly" | "lease") {
        return Err(AppError::Validation(
            "goal_type must be monthly, yearly, or lease".into(),
        ));
    }
    if body.allowance_miles <= 0.0 || body.ends_at <= body.started_at {
        return Err(AppError::Validation(
            "allowance_miles must be positive and ends_at after started_at".into(),
        ));
    }

    let row = sqlx::query_as::<_, MileageGoalRow>(
        r#"INSERT INTO odometrix.vehicle_mileage_goals
              (vehicle_id, goal_type, allowance_miles, start_odometer_miles,
               started_at, ends_at, exclude_road_trips)
           VALUES ($1, $2, $3, $4, $5, $6, $7)
           ON CONFLICT (vehicle_id) DO UPDATE SET
              goal_type = EXCLUDED.goal_type,
              allowance_miles = EXCLUDED.allowance_miles,
              start_odometer_miles = EXCLUDED.start_odometer_miles,
              started_at = EXCLUDED.started_at,
              ends_at = EXCLUDED.ends_at,
              exclude_road_trips = EXCLUDED.exclude_road_trips,
              updated_at = now()
           RETURNING id, vehicle_id, goal_type, allowance_miles, start_odometer_miles,
                     started_at, ends_at, exclude_road_trips"#,
    )
    .bind(vehicle_id)
    .bind(&body.goal_type)
    .bind(body.allowance_miles)
    .bind(body.start_odometer_miles.max(0.0))
    .bind(body.started_at)
    .bind(body.ends_at)
    .bind(body.exclude_road_trips)
    .fetch_one(&state.pool)
    .await?;

    Ok(Json(build_goal_response(&state.pool, row).await?))
}

async fn delete_mileage_goal(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
) -> Result<StatusCode, AppError> {
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;
    sqlx::query("DELETE FROM odometrix.vehicle_mileage_goals WHERE vehicle_id = $1")
        .bind(vehicle_id)
        .execute(&state.pool)
        .await?;
    Ok(StatusCode::NO_CONTENT)
}
