//! Background proactive notification evaluator.
//! Periodically evaluates enabled per-vehicle notification rules (OTA updates,
//! stale telemetry, tire rotation due) and inserts inbox notifications plus
//! best-effort UnifiedPush HTTP deliveries.

use chrono::{Duration, Utc};
use serde_json::json;
use sqlx::PgPool;
use uuid::Uuid;

#[derive(Debug, sqlx::FromRow)]
struct EnabledRuleRow {
    id: Uuid,
    vehicle_id: Uuid,
    user_id: Uuid,
    rule_key: String,
    push_enabled: bool,
    last_fired_at: Option<chrono::DateTime<Utc>>,
}

/// Evaluate all enabled notification rules once. Safe to call on a timer loop.
pub async fn evaluate_once(pool: &PgPool) {
    let rules = match sqlx::query_as::<_, EnabledRuleRow>(
        r#"SELECT id, vehicle_id, user_id, rule_key, push_enabled, last_fired_at
           FROM odometrix.notification_rules
           WHERE enabled = TRUE"#,
    )
    .fetch_all(pool)
    .await
    {
        Ok(r) => r,
        Err(e) => {
            tracing::debug!(error = %e, "notification evaluator skipped query");
            return;
        }
    };

    let client = reqwest::Client::builder()
        .timeout(std::time::Duration::from_secs(6))
        .build()
        .ok();
    let now = Utc::now();

    for rule in rules {
        // Default 12-hour cooldown per rule to prevent alert spam.
        if let Some(last) = rule.last_fired_at {
            if now - last < Duration::hours(12) {
                continue;
            }
        }

        let maybe_alert: Option<(&str, String, String, &str)> = match rule.rule_key.as_str() {
            "stale_telemetry" => {
                let last_ts: Option<chrono::DateTime<Utc>> = sqlx::query_scalar(
                    "SELECT ts FROM timeseries.telemetry WHERE vehicle_id = $1 ORDER BY ts DESC LIMIT 1",
                )
                .bind(rule.vehicle_id)
                .fetch_optional(pool)
                .await
                .ok()
                .flatten();
                match last_ts {
                    Some(ts) if now - ts > Duration::hours(6) => Some((
                        "warning",
                        "Vehicle connection quiet".to_owned(),
                        format!(
                            "No new updates received for {} hours.",
                            (now - ts).num_hours()
                        ),
                        "riviamigo://nav/overview",
                    )),
                    _ => None,
                }
            }
            "ota_update" => {
                let avail: Option<String> = sqlx::query_scalar(
                    r#"SELECT ota_available_version
                       FROM timeseries.telemetry
                       WHERE vehicle_id = $1 AND ota_available_version IS NOT NULL AND ota_available_version <> ''
                       ORDER BY ts DESC LIMIT 1"#,
                )
                .bind(rule.vehicle_id)
                .fetch_optional(pool)
                .await
                .ok()
                .flatten()
                .flatten();
                avail.map(|ver| {
                    (
                        "info",
                        "Software update available".to_owned(),
                        format!("Version {ver} is ready for your vehicle."),
                        "riviamigo://nav/overview",
                    )
                })
            }
            "tire_rotation_due" => {
                let due: Option<(String, f64, f64)> = sqlx::query_as(
                    r#"SELECT name, rotation_interval_miles,
                              COALESCE(last_rotated_odometer_miles, installed_odometer_miles)
                       FROM odometrix.tire_sets
                       WHERE vehicle_id = $1 AND is_active = TRUE
                       LIMIT 1"#,
                )
                .bind(rule.vehicle_id)
                .fetch_optional(pool)
                .await
                .ok()
                .flatten();
                let odo: Option<f64> = sqlx::query_scalar(
                    "SELECT odometer_miles::double precision FROM timeseries.telemetry WHERE vehicle_id = $1 AND odometer_miles IS NOT NULL ORDER BY ts DESC LIMIT 1",
                )
                .bind(rule.vehicle_id)
                .fetch_optional(pool)
                .await
                .ok()
                .flatten()
                .flatten();
                match (due, odo) {
                    (Some((name, interval, base)), Some(current))
                        if interval > 0.0 && (current - base) / interval >= 0.90 =>
                    {
                        let pct = (((current - base) / interval) * 100.0).round() as i64;
                        let sev = if pct >= 100 { "warning" } else { "info" };
                        Some((
                            sev,
                            if pct >= 100 {
                                "Tire rotation due".to_owned()
                            } else {
                                "Tire rotation coming up".to_owned()
                            },
                            format!("{name} has reached {pct}% of its rotation interval."),
                            "riviamigo://nav/overview",
                        ))
                    }
                    _ => None,
                }
            }
            _ => None,
        };

        if let Some((severity, title, body, deep_link)) = maybe_alert {
            let _ = sqlx::query(
                r#"INSERT INTO odometrix.notifications
                      (user_id, vehicle_id, rule_key, severity, title, body, deep_link)
                   VALUES ($1, $2, $3, $4, $5, $6, $7)"#,
            )
            .bind(rule.user_id)
            .bind(rule.vehicle_id)
            .bind(&rule.rule_key)
            .bind(severity)
            .bind(&title)
            .bind(&body)
            .bind(deep_link)
            .execute(pool)
            .await;

            let _ = sqlx::query(
                "UPDATE odometrix.notification_rules SET last_fired_at = now(), updated_at = now() WHERE id = $1",
            )
            .bind(rule.id)
            .execute(pool)
            .await;

            if rule.push_enabled {
                if let Some(ref http) = client {
                    let endpoints: Vec<String> = sqlx::query_scalar(
                        r#"SELECT token_or_url
                           FROM odometrix.device_push_tokens
                           WHERE user_id = $1 AND platform = 'android_unifiedpush'"#,
                    )
                    .bind(rule.user_id)
                    .fetch_all(pool)
                    .await
                    .unwrap_or_default();
                    let payload = json!({
                        "title": title,
                        "message": body,
                        "deep_link": deep_link,
                        "vehicle_id": rule.vehicle_id,
                    });
                    for url in endpoints {
                        let _ = http.post(&url).json(&payload).send().await;
                    }
                }
            }
        }
    }
}

/// Spawn the background notification evaluation loop (5-minute interval).
pub fn spawn_evaluator(pool: PgPool) {
    tokio::spawn(async move {
        let mut interval = tokio::time::interval(std::time::Duration::from_secs(300));
        loop {
            interval.tick().await;
            evaluate_once(&pool).await;
        }
    });
}
