//! Vehicle state timeline endpoints:
//! - `GET /v1/vehicles/{vehicle_id}/state-timeline` — raw `vehicle_state_periods` rows
//! - `GET /v1/vehicles/{vehicle_id}/daily-timeline` — unified 10-state timeline with
//!   duration totals, aligned SoC curve points, and auto-bucketed daily/weekly/monthly
//!   aggregate bars for ranges > 10 days.

use std::collections::BTreeMap;

use axum::{
    extract::{Path, Query, State},
    routing::get,
    Json, Router,
};
use chrono::{DateTime, Datelike, Duration, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::{
    db::vehicles::require_vehicle_read_access,
    errors::AppError,
    middleware::auth::{require_vehicle_access, AppState, AuthUser},
};

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/vehicles/{vehicle_id}/state-timeline", get(state_timeline))
        .route("/vehicles/{vehicle_id}/daily-timeline", get(daily_timeline))
}

#[derive(Deserialize)]
struct TimelineParams {
    from: Option<DateTime<Utc>>,
    to: Option<DateTime<Utc>>,
    #[serde(default = "default_limit")]
    limit: i64,
}

#[derive(Deserialize)]
struct DailyTimelineParams {
    from: Option<DateTime<Utc>>,
    to: Option<DateTime<Utc>>,
    bucket: Option<String>,
}

fn default_limit() -> i64 {
    500
}

#[derive(Serialize, sqlx::FromRow)]
struct StatePeriod {
    id: i64,
    state: String,
    started_at: DateTime<Utc>,
    ended_at: Option<DateTime<Utc>>,
    duration_seconds: Option<i32>,
}

#[derive(Serialize)]
struct TimelineResponse {
    vehicle_id: Uuid,
    periods: Vec<StatePeriod>,
}

async fn state_timeline(
    auth: AuthUser,
    State(state): State<AppState>,
    Path(vehicle_id): Path<Uuid>,
    Query(params): Query<TimelineParams>,
) -> Result<Json<TimelineResponse>, AppError> {
    require_vehicle_access(&auth, vehicle_id)?;
    require_vehicle_read_access(&state.pool, &auth, vehicle_id).await?;

    let from = params
        .from
        .unwrap_or_else(|| Utc::now() - Duration::days(7));
    let to = params.to.unwrap_or_else(Utc::now);
    let limit = params.limit.min(2000);

    let rows = sqlx::query_as::<_, StatePeriod>(
        r#"SELECT id, state, started_at, ended_at, duration_seconds
           FROM odometrix.vehicle_state_periods
           WHERE vehicle_id = $1
             AND started_at >= $2
             AND started_at <= $3
           ORDER BY started_at DESC
           LIMIT $4"#,
    )
    .bind(vehicle_id)
    .bind(from)
    .bind(to)
    .bind(limit)
    .fetch_all(&state.pool)
    .await?;

    Ok(Json(TimelineResponse {
        vehicle_id,
        periods: rows,
    }))
}

#[derive(Debug, Clone, Serialize)]
pub struct DailyTimelineSpan {
    pub state: String,
    pub started_at: DateTime<Utc>,
    pub ended_at: Option<DateTime<Utc>>,
    pub duration_seconds: i64,
}

#[derive(Debug, Clone, Serialize)]
pub struct DailyTimelineSocPoint {
    pub ts: DateTime<Utc>,
    pub soc_pct: f64,
    pub state: String,
}

#[derive(Debug, Clone, Serialize)]
pub struct DailyTimelineAggregateBar {
    pub bucket: String,
    pub durations_by_state: BTreeMap<String, i64>,
}

#[derive(Debug, Serialize)]
pub struct DailyTimelineResponse {
    pub vehicle_id: Uuid,
    pub from: DateTime<Utc>,
    pub to: DateTime<Utc>,
    pub granularity: String,
    pub spans: Vec<DailyTimelineSpan>,
    pub totals_by_state: BTreeMap<String, i64>,
    pub soc_points: Vec<DailyTimelineSocPoint>,
    pub aggregate_bars: Vec<DailyTimelineAggregateBar>,
}

#[derive(Debug, sqlx::FromRow)]
struct SocSampleRow {
    ts: DateTime<Utc>,
    battery_level: f64,
}

fn normalize_state_label(raw: &str) -> String {
    match raw {
        "drive" => "drive",
        "charging" => "charging",
        "camping" => "camping",
        "pet_mode" => "pet_mode",
        "preconditioning" => "preconditioning",
        "gear_guard" => "gear_guard",
        "service_mode" => "service_mode",
        "updating" => "updating",
        "idle" | "ready" => "idle",
        "sleep" | "offline" => "sleep",
        _ => "sleep",
    }
    .to_string()
}

fn pick_granularity(from: DateTime<Utc>, to: DateTime<Utc>, requested: Option<&str>) -> String {
    if let Some(req) = requested {
        let low = req.trim().to_ascii_lowercase();
        if matches!(low.as_str(), "raw" | "daily" | "weekly" | "monthly") {
            return low;
        }
    }
    let days = (to - from).num_days();
    if days <= 10 {
        "raw".to_string()
    } else if days <= 45 {
        "daily".to_string()
    } else if days <= 180 {
        "weekly".to_string()
    } else {
        "monthly".to_string()
    }
}

fn bucket_key(ts: DateTime<Utc>, granularity: &str) -> String {
    match granularity {
        "monthly" => format!("{:04}-{:02}", ts.year(), ts.month()),
        "weekly" => {
            let iso = ts.iso_week();
            format!("{:04}-W{:02}", iso.year(), iso.week())
        }
        _ => ts.format("%Y-%m-%d").to_string(),
    }
}

async fn daily_timeline(
    auth: AuthUser,
    State(state): State<AppState>,
    Path(vehicle_id): Path<Uuid>,
    Query(params): Query<DailyTimelineParams>,
) -> Result<Json<DailyTimelineResponse>, AppError> {
    require_vehicle_access(&auth, vehicle_id)?;
    require_vehicle_read_access(&state.pool, &auth, vehicle_id).await?;

    let to = params.to.unwrap_or_else(Utc::now);
    let from = params.from.unwrap_or_else(|| to - Duration::days(1));
    let granularity = pick_granularity(from, to, params.bucket.as_deref());

    let raw_periods = sqlx::query_as::<_, StatePeriod>(
        r#"SELECT id, state, started_at, ended_at, duration_seconds
           FROM odometrix.vehicle_state_periods
           WHERE vehicle_id = $1
             AND started_at <= $3
             AND COALESCE(ended_at, $3) >= $2
           ORDER BY started_at ASC
           LIMIT 5000"#,
    )
    .bind(vehicle_id)
    .bind(from)
    .bind(to)
    .fetch_all(&state.pool)
    .await?;

    let mut totals_by_state: BTreeMap<String, i64> = BTreeMap::new();
    let mut bucket_map: BTreeMap<String, BTreeMap<String, i64>> = BTreeMap::new();
    let mut spans: Vec<DailyTimelineSpan> = Vec::with_capacity(raw_periods.len());

    for row in &raw_periods {
        let clamped_start = row.started_at.max(from);
        let clamped_end = row.ended_at.unwrap_or(to).min(to);
        let duration = (clamped_end - clamped_start).num_seconds().max(0);
        let norm = normalize_state_label(&row.state);

        *totals_by_state.entry(norm.clone()).or_insert(0) += duration;
        let bkey = bucket_key(clamped_start, &granularity);
        *bucket_map
            .entry(bkey)
            .or_default()
            .entry(norm.clone())
            .or_insert(0) += duration;

        spans.push(DailyTimelineSpan {
            state: norm,
            started_at: clamped_start,
            ended_at: Some(clamped_end),
            duration_seconds: duration,
        });
    }

    let soc_points = if granularity == "raw" {
        let samples = sqlx::query_as::<_, SocSampleRow>(
            r#"SELECT ts, battery_level::double precision AS battery_level
               FROM timeseries.telemetry
               WHERE vehicle_id = $1 AND ts >= $2 AND ts <= $3 AND battery_level IS NOT NULL
               ORDER BY ts ASC
               LIMIT 1500"#,
        )
        .bind(vehicle_id)
        .bind(from)
        .bind(to)
        .fetch_all(&state.pool)
        .await?;

        let mut span_idx = 0usize;
        samples
            .into_iter()
            .map(|s| {
                while span_idx + 1 < spans.len()
                    && spans[span_idx].ended_at.is_some_and(|end| end < s.ts)
                {
                    span_idx += 1;
                }
                let st = spans
                    .get(span_idx)
                    .filter(|sp| sp.started_at <= s.ts && sp.ended_at.is_none_or(|end| s.ts <= end))
                    .map(|sp| sp.state.clone())
                    .unwrap_or_else(|| "sleep".to_string());
                DailyTimelineSocPoint {
                    ts: s.ts,
                    soc_pct: s.battery_level,
                    state: st,
                }
            })
            .collect()
    } else {
        Vec::new()
    };

    let aggregate_bars = bucket_map
        .into_iter()
        .map(|(bucket, durations_by_state)| DailyTimelineAggregateBar {
            bucket,
            durations_by_state,
        })
        .collect();

    Ok(Json(DailyTimelineResponse {
        vehicle_id,
        from,
        to,
        granularity,
        spans,
        totals_by_state,
        soc_points,
        aggregate_bars,
    }))
}

#[cfg(test)]
mod tests {
    use super::*;
    use chrono::TimeZone;

    #[test]
    fn granularity_auto_switches_past_ten_days() {
        let to = Utc.with_ymd_and_hms(2026, 7, 15, 0, 0, 0).unwrap();
        assert_eq!(pick_granularity(to - Duration::days(3), to, None), "raw");
        assert_eq!(pick_granularity(to - Duration::days(10), to, None), "raw");
        assert_eq!(pick_granularity(to - Duration::days(20), to, None), "daily");
        assert_eq!(
            pick_granularity(to - Duration::days(90), to, None),
            "weekly"
        );
        assert_eq!(
            pick_granularity(to - Duration::days(365), to, None),
            "monthly"
        );
    }

    #[test]
    fn normalizes_legacy_states_into_ten_state_labels() {
        assert_eq!(normalize_state_label("ready"), "idle");
        assert_eq!(normalize_state_label("offline"), "sleep");
        assert_eq!(normalize_state_label("pet_mode"), "pet_mode");
        assert_eq!(normalize_state_label("camping"), "camping");
    }
}
