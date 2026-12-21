//! Road Trips CRUD and multi-leg summary / daily itinerary API.
//!
//! Routes:
//!   GET    /v1/vehicles/{id}/road-trips
//!   POST   /v1/vehicles/{id}/road-trips
//!   GET    /v1/vehicles/{id}/road-trips/{road_trip_id}
//!   PATCH  /v1/vehicles/{id}/road-trips/{road_trip_id}
//!   DELETE /v1/vehicles/{id}/road-trips/{road_trip_id}

use std::collections::{BTreeMap, HashMap};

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
    services::address_label::clean_location_label,
};

pub fn router() -> Router<AppState> {
    Router::new()
        .route(
            "/vehicles/{id}/road-trips",
            get(list_road_trips).post(create_road_trip),
        )
        .route(
            "/vehicles/{id}/road-trips/{road_trip_id}",
            get(get_road_trip)
                .patch(update_road_trip)
                .delete(delete_road_trip),
        )
}

#[derive(Debug, Clone, Serialize, sqlx::FromRow)]
pub struct RoadTripRow {
    pub id: Uuid,
    pub vehicle_id: Uuid,
    pub user_id: Uuid,
    pub title: String,
    pub notes: Option<String>,
    pub status: String,
    pub keep_open: bool,
    pub started_at: DateTime<Utc>,
    pub ended_at: Option<DateTime<Utc>>,
    pub created_at: DateTime<Utc>,
    pub updated_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize)]
pub struct RoadTripSummary {
    #[serde(flatten)]
    pub trip: RoadTripRow,
    pub day_count: i64,
    pub current_day: Option<i64>,
    pub leg_count: i64,
    pub charge_count: i64,
    pub total_distance_miles: f64,
    pub total_drive_seconds: i64,
    pub total_dwell_seconds: i64,
    pub total_kwh_charged: f64,
    pub charge_spend_by_currency: HashMap<String, f64>,
    pub estimated_gas_savings_usd: f64,
}

#[derive(Debug, Clone, Serialize)]
pub struct RoadTripLegSummary {
    pub id: Uuid,
    pub started_at: DateTime<Utc>,
    pub ended_at: DateTime<Utc>,
    pub distance_miles: Option<f64>,
    pub duration_seconds: Option<i32>,
    pub efficiency_wh_per_mile: Option<f64>,
    pub start_label: String,
    pub end_label: String,
    pub start_lat: Option<f64>,
    pub start_lng: Option<f64>,
    pub end_lat: Option<f64>,
    pub end_lng: Option<f64>,
    pub elevation_gain_m: Option<f64>,
}

#[derive(Debug, Clone, Serialize)]
pub struct RoadTripChargeSummary {
    pub id: Uuid,
    pub started_at: DateTime<Utc>,
    pub ended_at: Option<DateTime<Utc>>,
    pub kwh_added: Option<f64>,
    pub cost_usd: Option<f64>,
    pub currency_code: String,
    pub location_name: String,
    pub location_lat: Option<f64>,
    pub location_lng: Option<f64>,
}

#[derive(Debug, Clone, Serialize)]
pub struct RoadTripDaySummary {
    pub date: NaiveDate,
    pub distance_miles: f64,
    pub drive_seconds: i64,
    pub leg_count: usize,
    pub charge_count: usize,
    pub kwh_charged: f64,
    pub legs: Vec<RoadTripLegSummary>,
    pub charges: Vec<RoadTripChargeSummary>,
}

#[derive(Debug, Clone, Serialize)]
pub struct RoadTripDetail {
    pub summary: RoadTripSummary,
    pub elevation_gain_m: f64,
    pub min_altitude_m: Option<f64>,
    pub max_altitude_m: Option<f64>,
    pub days: Vec<RoadTripDaySummary>,
}

#[derive(Debug, Deserialize)]
pub struct CreateRoadTripRequest {
    pub title: String,
    pub notes: Option<String>,
    #[serde(default = "default_status")]
    pub status: String,
    #[serde(default)]
    pub keep_open: bool,
    pub started_at: DateTime<Utc>,
    pub ended_at: Option<DateTime<Utc>>,
}

fn default_status() -> String {
    "completed".to_owned()
}

#[derive(Debug, Deserialize)]
pub struct UpdateRoadTripRequest {
    pub title: Option<String>,
    pub notes: Option<String>,
    pub status: Option<String>,
    pub keep_open: Option<bool>,
    pub started_at: Option<DateTime<Utc>>,
    pub ended_at: Option<DateTime<Utc>>,
}

#[derive(Debug, sqlx::FromRow)]
struct RawLeg {
    id: Uuid,
    started_at: DateTime<Utc>,
    ended_at: DateTime<Utc>,
    distance_miles: Option<f64>,
    duration_seconds: Option<i32>,
    efficiency_wh_per_mile: Option<f64>,
    start_label: Option<String>,
    end_label: Option<String>,
    start_lat: Option<f64>,
    start_lng: Option<f64>,
    end_lat: Option<f64>,
    end_lng: Option<f64>,
    elevation_gain_m: Option<f64>,
    start_odometer_miles: Option<f64>,
    end_odometer_miles: Option<f64>,
}

#[derive(Debug, sqlx::FromRow)]
struct RawCharge {
    id: Uuid,
    started_at: DateTime<Utc>,
    ended_at: Option<DateTime<Utc>>,
    kwh_added: Option<f64>,
    cost_usd: Option<f64>,
    currency_code: Option<String>,
    location_name: Option<String>,
    location_lat: Option<f64>,
    location_lng: Option<f64>,
}

async fn compute_road_trip_detail(
    pool: &sqlx::PgPool,
    row: RoadTripRow,
) -> Result<RoadTripDetail, AppError> {
    let window_end = if row.keep_open || row.status == "live" {
        Utc::now()
    } else {
        row.ended_at.unwrap_or_else(Utc::now)
    };

    let raw_legs = sqlx::query_as::<_, RawLeg>(
        r#"SELECT t.id, t.started_at, t.ended_at, t.distance_miles, t.duration_seconds,
                  t.efficiency_wh_per_mile,
                  COALESCE(sg.name, sa.display_name) AS start_label,
                  COALESCE(eg.name, ea.display_name) AS end_label,
                  t.start_lat, t.start_lng, t.end_lat, t.end_lng,
                  t.elevation_gain_m,
                  t.start_odometer_miles, t.end_odometer_miles
           FROM odometrix.trips t
           LEFT JOIN odometrix.geofences sg ON sg.id = t.start_geofence_id
           LEFT JOIN odometrix.geofences eg ON eg.id = t.end_geofence_id
           LEFT JOIN odometrix.addresses sa ON sa.id = t.start_address_id
           LEFT JOIN odometrix.addresses ea ON ea.id = t.end_address_id
           WHERE t.vehicle_id = $1 AND t.deleted_at IS NULL
             AND t.started_at >= $2 AND t.started_at <= $3
           ORDER BY t.started_at ASC"#,
    )
    .bind(row.vehicle_id)
    .bind(row.started_at)
    .bind(window_end)
    .fetch_all(pool)
    .await?;

    let raw_charges = sqlx::query_as::<_, RawCharge>(
        r#"SELECT cs.id, cs.started_at, cs.ended_at,
                  COALESCE(cs.kwh_added, cs.energy_added_wh / 1000.0) AS kwh_added,
                  COALESCE(cs.cost_override_usd, cs.cost_usd) AS cost_usd,
                  COALESCE(cs.currency_code, 'USD') AS currency_code,
                  COALESCE(g.name, a.display_name, CASE WHEN cs.is_home THEN 'Home' END) AS location_name,
                  cs.location_lat, cs.location_lng
           FROM odometrix.charge_sessions cs
           LEFT JOIN odometrix.geofences g ON g.id = cs.geofence_id
           LEFT JOIN odometrix.addresses a ON a.id = cs.address_id
           WHERE cs.vehicle_id = $1
             AND cs.started_at >= $2 AND cs.started_at <= $3
           ORDER BY cs.started_at ASC"#,
    )
    .bind(row.vehicle_id)
    .bind(row.started_at)
    .bind(window_end)
    .fetch_all(pool)
    .await?;

    let mut total_distance = 0.0;
    let mut total_drive_secs = 0_i64;
    let mut total_dwell_secs = 0_i64;
    let mut total_elev_gain = 0.0;
    let mut prev_end: Option<DateTime<Utc>> = None;
    let mut prev_odo: Option<f64> = None;

    let mut day_legs: BTreeMap<NaiveDate, Vec<RoadTripLegSummary>> = BTreeMap::new();
    let mut day_charges: BTreeMap<NaiveDate, Vec<RoadTripChargeSummary>> = BTreeMap::new();

    for l in &raw_legs {
        if let Some(prev) = prev_end {
            let dwell = (l.started_at - prev).num_seconds();
            if dwell > 0 {
                total_dwell_secs += dwell;
            }
        }
        // Include unrecorded odometer hop when available and positive.
        if let (Some(p_odo), Some(s_odo)) = (prev_odo, l.start_odometer_miles) {
            let hop = s_odo - p_odo;
            if hop > 0.2 && hop < 500.0 {
                total_distance += hop;
            }
        }
        total_distance += l.distance_miles.unwrap_or(0.0).max(0.0);
        total_drive_secs += l.duration_seconds.unwrap_or(0).max(0) as i64;
        total_elev_gain += l.elevation_gain_m.unwrap_or(0.0).max(0.0);
        prev_end = Some(l.ended_at);
        if l.end_odometer_miles.is_some() {
            prev_odo = l.end_odometer_miles;
        }

        let summary = RoadTripLegSummary {
            id: l.id,
            started_at: l.started_at,
            ended_at: l.ended_at,
            distance_miles: l.distance_miles,
            duration_seconds: l.duration_seconds,
            efficiency_wh_per_mile: l.efficiency_wh_per_mile,
            start_label: l
                .start_label
                .as_deref()
                .map(clean_location_label)
                .unwrap_or_else(|| "Start".to_owned()),
            end_label: l
                .end_label
                .as_deref()
                .map(clean_location_label)
                .unwrap_or_else(|| "Stop".to_owned()),
            start_lat: l.start_lat,
            start_lng: l.start_lng,
            end_lat: l.end_lat,
            end_lng: l.end_lng,
            elevation_gain_m: l.elevation_gain_m,
        };
        day_legs
            .entry(l.started_at.date_naive())
            .or_default()
            .push(summary);
    }

    let mut total_kwh = 0.0;
    let mut spend_by_currency: HashMap<String, f64> = HashMap::new();
    for c in &raw_charges {
        let kwh = c.kwh_added.unwrap_or(0.0).max(0.0);
        total_kwh += kwh;
        let curr = c
            .currency_code
            .clone()
            .unwrap_or_else(|| "USD".to_owned())
            .to_ascii_uppercase();
        if let Some(cost) = c.cost_usd.filter(|v| v.is_finite() && *v > 0.0) {
            *spend_by_currency.entry(curr.clone()).or_insert(0.0) += cost;
        }
        let cs = RoadTripChargeSummary {
            id: c.id,
            started_at: c.started_at,
            ended_at: c.ended_at,
            kwh_added: c.kwh_added,
            cost_usd: c.cost_usd,
            currency_code: curr,
            location_name: c
                .location_name
                .as_deref()
                .map(clean_location_label)
                .unwrap_or_else(|| "Charger".to_owned()),
            location_lat: c.location_lat,
            location_lng: c.location_lng,
        };
        day_charges
            .entry(c.started_at.date_naive())
            .or_default()
            .push(cs);
    }

    // Merge all dates into sorted daily itinerary.
    let mut all_dates: Vec<NaiveDate> =
        day_legs.keys().chain(day_charges.keys()).copied().collect();
    all_dates.sort();
    all_dates.dedup();

    let days: Vec<RoadTripDaySummary> = all_dates
        .into_iter()
        .map(|date| {
            let legs = day_legs.remove(&date).unwrap_or_default();
            let charges = day_charges.remove(&date).unwrap_or_default();
            let distance_miles = legs.iter().filter_map(|l| l.distance_miles).sum::<f64>();
            let drive_seconds = legs
                .iter()
                .filter_map(|l| l.duration_seconds)
                .map(|s| s.max(0) as i64)
                .sum::<i64>();
            let kwh_charged = charges.iter().filter_map(|c| c.kwh_added).sum::<f64>();
            RoadTripDaySummary {
                date,
                distance_miles,
                drive_seconds,
                leg_count: legs.len(),
                charge_count: charges.len(),
                kwh_charged,
                legs,
                charges,
            }
        })
        .collect();

    let span_days = (window_end.date_naive() - row.started_at.date_naive()).num_days() + 1;
    let day_count = span_days.max(1);
    let current_day = if row.status == "live" || row.keep_open {
        let now_day = (Utc::now().date_naive() - row.started_at.date_naive()).num_days() + 1;
        Some(now_day.max(1))
    } else {
        None
    };

    let usd_spend = spend_by_currency.get("USD").copied().unwrap_or(0.0);
    // Reference 25 mpg @ $3.80/gal gas baseline minus USD charging spend.
    let gas_cost_equiv = (total_distance / 25.0) * 3.80;
    let estimated_gas_savings_usd = (gas_cost_equiv - usd_spend).max(0.0);

    let summary = RoadTripSummary {
        trip: row,
        day_count,
        current_day,
        leg_count: raw_legs.len() as i64,
        charge_count: raw_charges.len() as i64,
        total_distance_miles: total_distance,
        total_drive_seconds: total_drive_secs,
        total_dwell_seconds: total_dwell_secs,
        total_kwh_charged: total_kwh,
        charge_spend_by_currency: spend_by_currency,
        estimated_gas_savings_usd,
    };

    Ok(RoadTripDetail {
        summary,
        elevation_gain_m: total_elev_gain,
        min_altitude_m: None,
        max_altitude_m: None,
        days,
    })
}

async fn list_road_trips(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
) -> Result<Json<Vec<RoadTripSummary>>, AppError> {
    require_vehicle_access(&auth, vehicle_id)?;
    require_vehicle_read_access(&state.pool, &auth, vehicle_id).await?;

    let rows = sqlx::query_as::<_, RoadTripRow>(
        r#"SELECT id, vehicle_id, user_id, title, notes, status, keep_open,
                  started_at, ended_at, created_at, updated_at
           FROM odometrix.road_trips
           WHERE vehicle_id = $1
           ORDER BY started_at DESC"#,
    )
    .bind(vehicle_id)
    .fetch_all(&state.pool)
    .await?;

    let mut out = Vec::with_capacity(rows.len());
    for r in rows {
        let detail = compute_road_trip_detail(&state.pool, r).await?;
        out.push(detail.summary);
    }
    Ok(Json(out))
}

async fn create_road_trip(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
    Json(body): Json<CreateRoadTripRequest>,
) -> Result<(StatusCode, Json<RoadTripDetail>), AppError> {
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;
    let title = body.title.trim();
    if title.is_empty() {
        return Err(AppError::Validation("title is required".into()));
    }
    let status = match body.status.as_str() {
        "live" | "scheduled" | "completed" => body.status.as_str(),
        _ => {
            return Err(AppError::Validation(
                "status must be live, scheduled, or completed".into(),
            ))
        }
    };

    let row = sqlx::query_as::<_, RoadTripRow>(
        r#"INSERT INTO odometrix.road_trips
              (vehicle_id, user_id, title, notes, status, keep_open, started_at, ended_at)
           VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
           RETURNING id, vehicle_id, user_id, title, notes, status, keep_open,
                     started_at, ended_at, created_at, updated_at"#,
    )
    .bind(vehicle_id)
    .bind(auth.user_id)
    .bind(title)
    .bind(body.notes.as_deref().map(str::trim))
    .bind(status)
    .bind(body.keep_open || status == "live")
    .bind(body.started_at)
    .bind(body.ended_at)
    .fetch_one(&state.pool)
    .await?;

    let detail = compute_road_trip_detail(&state.pool, row).await?;
    Ok((StatusCode::CREATED, Json(detail)))
}

async fn get_road_trip(
    State(state): State<AppState>,
    auth: AuthUser,
    Path((vehicle_id, road_trip_id)): Path<(Uuid, Uuid)>,
) -> Result<Json<RoadTripDetail>, AppError> {
    require_vehicle_access(&auth, vehicle_id)?;
    require_vehicle_read_access(&state.pool, &auth, vehicle_id).await?;

    let row = sqlx::query_as::<_, RoadTripRow>(
        r#"SELECT id, vehicle_id, user_id, title, notes, status, keep_open,
                  started_at, ended_at, created_at, updated_at
           FROM odometrix.road_trips
           WHERE id = $1 AND vehicle_id = $2"#,
    )
    .bind(road_trip_id)
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?
    .ok_or(AppError::NotFound)?;

    let detail = compute_road_trip_detail(&state.pool, row).await?;
    Ok(Json(detail))
}

async fn update_road_trip(
    State(state): State<AppState>,
    auth: AuthUser,
    Path((vehicle_id, road_trip_id)): Path<(Uuid, Uuid)>,
    Json(body): Json<UpdateRoadTripRequest>,
) -> Result<Json<RoadTripDetail>, AppError> {
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;
    if let Some(ref s) = body.status {
        if !matches!(s.as_str(), "live" | "scheduled" | "completed") {
            return Err(AppError::Validation(
                "status must be live, scheduled, or completed".into(),
            ));
        }
    }

    let row = sqlx::query_as::<_, RoadTripRow>(
        r#"UPDATE odometrix.road_trips
           SET title = COALESCE($3, title),
               notes = COALESCE($4, notes),
               status = COALESCE($5, status),
               keep_open = COALESCE($6, keep_open),
               started_at = COALESCE($7, started_at),
               ended_at = COALESCE($8, ended_at),
               updated_at = now()
           WHERE id = $1 AND vehicle_id = $2
           RETURNING id, vehicle_id, user_id, title, notes, status, keep_open,
                     started_at, ended_at, created_at, updated_at"#,
    )
    .bind(road_trip_id)
    .bind(vehicle_id)
    .bind(body.title.as_deref().map(str::trim))
    .bind(body.notes.as_deref().map(str::trim))
    .bind(body.status.as_deref())
    .bind(body.keep_open)
    .bind(body.started_at)
    .bind(body.ended_at)
    .fetch_optional(&state.pool)
    .await?
    .ok_or(AppError::NotFound)?;

    let detail = compute_road_trip_detail(&state.pool, row).await?;
    Ok(Json(detail))
}

async fn delete_road_trip(
    State(state): State<AppState>,
    auth: AuthUser,
    Path((vehicle_id, road_trip_id)): Path<(Uuid, Uuid)>,
) -> Result<StatusCode, AppError> {
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;
    let affected =
        sqlx::query("DELETE FROM odometrix.road_trips WHERE id = $1 AND vehicle_id = $2")
            .bind(road_trip_id)
            .bind(vehicle_id)
            .execute(&state.pool)
            .await?
            .rows_affected();
    if affected == 0 {
        return Err(AppError::NotFound);
    }
    Ok(StatusCode::NO_CONTENT)
}
