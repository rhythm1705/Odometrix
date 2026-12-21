//! Notification Center inbox, per-vehicle alert rules, and push token registration.
//!
//! Routes:
//!   GET    /v1/notifications
//!   POST   /v1/notifications/read-all
//!   POST   /v1/notifications/{id}/read
//!   GET    /v1/vehicles/{id}/notification-rules
//!   PUT    /v1/vehicles/{id}/notification-rules
//!   POST   /v1/push-tokens
//!   DELETE /v1/push-tokens

use axum::{
    extract::{Path, State},
    http::StatusCode,
    routing::{get, post},
    Json, Router,
};
use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use uuid::Uuid;

use crate::{
    db::vehicles::{require_vehicle_manager_access, require_vehicle_read_access},
    errors::AppError,
    middleware::auth::{require_vehicle_access, AppState, AuthUser},
};

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/notifications", get(list_notifications))
        .route("/notifications/read-all", post(mark_all_read))
        .route("/notifications/{id}/read", post(mark_read))
        .route(
            "/vehicles/{id}/notification-rules",
            get(list_rules).put(upsert_rules),
        )
        .route(
            "/push-tokens",
            post(register_push_token).delete(delete_push_token),
        )
}

pub const DEFAULT_RULE_KEYS: &[(&str, &str)] = &[
    ("ota_update", "Software update offered or paused"),
    (
        "nightly_check",
        "Nightly unlocked, unplugged, or window-open check",
    ),
    ("stale_telemetry", "Vehicle hasn't reported in a while"),
    ("tire_rotation_due", "Tire rotation due (90% / 100%)"),
    ("auth_expiring", "Rivian sign-in expiring soon"),
    ("recap_weekly", "Weekly driving & charging recap"),
];

#[derive(Debug, Serialize, sqlx::FromRow)]
pub struct NotificationRow {
    pub id: Uuid,
    pub vehicle_id: Option<Uuid>,
    pub rule_key: String,
    pub severity: String,
    pub title: String,
    pub body: String,
    pub deep_link: Option<String>,
    pub read_at: Option<DateTime<Utc>>,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Serialize)]
pub struct NotificationsResponse {
    pub unread_count: i64,
    pub items: Vec<NotificationRow>,
}

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
pub struct NotificationRuleRow {
    pub rule_key: String,
    pub enabled: bool,
    pub push_enabled: bool,
    pub email_enabled: bool,
    pub config_json: Value,
    pub last_fired_at: Option<DateTime<Utc>>,
}

#[derive(Debug, Deserialize)]
pub struct RuleUpdateItem {
    pub rule_key: String,
    pub enabled: bool,
    #[serde(default = "default_true")]
    pub push_enabled: bool,
    #[serde(default)]
    pub email_enabled: bool,
    #[serde(default)]
    pub config_json: Value,
}

fn default_true() -> bool {
    true
}

#[derive(Debug, Deserialize)]
pub struct UpsertRulesRequest {
    pub rules: Vec<RuleUpdateItem>,
}

#[derive(Debug, Deserialize)]
pub struct PushTokenRequest {
    #[serde(default = "default_platform")]
    pub platform: String,
    pub token_or_url: String,
    pub device_name: Option<String>,
}

fn default_platform() -> String {
    "android_unifiedpush".to_owned()
}

async fn list_notifications(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<Json<NotificationsResponse>, AppError> {
    let items = sqlx::query_as::<_, NotificationRow>(
        r#"SELECT id, vehicle_id, rule_key, severity, title, body, deep_link, read_at, created_at
           FROM odometrix.notifications
           WHERE user_id = $1
           ORDER BY created_at DESC
           LIMIT 100"#,
    )
    .bind(auth.user_id)
    .fetch_all(&state.pool)
    .await?;

    let unread_count = items.iter().filter(|n| n.read_at.is_none()).count() as i64;
    Ok(Json(NotificationsResponse {
        unread_count,
        items,
    }))
}

async fn mark_read(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, AppError> {
    sqlx::query(
        "UPDATE odometrix.notifications SET read_at = now() WHERE id = $1 AND user_id = $2",
    )
    .bind(id)
    .bind(auth.user_id)
    .execute(&state.pool)
    .await?;
    Ok(StatusCode::NO_CONTENT)
}

async fn mark_all_read(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<StatusCode, AppError> {
    sqlx::query(
        "UPDATE odometrix.notifications SET read_at = now() WHERE user_id = $1 AND read_at IS NULL",
    )
    .bind(auth.user_id)
    .execute(&state.pool)
    .await?;
    Ok(StatusCode::NO_CONTENT)
}

async fn list_rules(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
) -> Result<Json<Vec<NotificationRuleRow>>, AppError> {
    require_vehicle_access(&auth, vehicle_id)?;
    require_vehicle_read_access(&state.pool, &auth, vehicle_id).await?;

    let existing = sqlx::query_as::<_, NotificationRuleRow>(
        r#"SELECT rule_key, enabled, push_enabled, email_enabled, config_json, last_fired_at
           FROM odometrix.notification_rules
           WHERE vehicle_id = $1 AND user_id = $2"#,
    )
    .bind(vehicle_id)
    .bind(auth.user_id)
    .fetch_all(&state.pool)
    .await?;

    let mut out = Vec::with_capacity(DEFAULT_RULE_KEYS.len());
    for (key, _label) in DEFAULT_RULE_KEYS {
        if let Some(found) = existing.iter().find(|r| r.rule_key == *key) {
            out.push(found.clone());
        } else {
            out.push(NotificationRuleRow {
                rule_key: (*key).to_owned(),
                enabled: false,
                push_enabled: true,
                email_enabled: false,
                config_json: json!({}),
                last_fired_at: None,
            });
        }
    }
    Ok(Json(out))
}

async fn upsert_rules(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
    Json(body): Json<UpsertRulesRequest>,
) -> Result<Json<Vec<NotificationRuleRow>>, AppError> {
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;

    for item in body.rules {
        let cfg = if item.config_json.is_null() {
            json!({})
        } else {
            item.config_json
        };
        sqlx::query(
            r#"INSERT INTO odometrix.notification_rules
                  (vehicle_id, user_id, rule_key, enabled, push_enabled, email_enabled, config_json)
               VALUES ($1, $2, $3, $4, $5, $6, $7)
               ON CONFLICT (vehicle_id, user_id, rule_key) DO UPDATE SET
                  enabled = EXCLUDED.enabled,
                  push_enabled = EXCLUDED.push_enabled,
                  email_enabled = EXCLUDED.email_enabled,
                  config_json = EXCLUDED.config_json,
                  updated_at = now()"#,
        )
        .bind(vehicle_id)
        .bind(auth.user_id)
        .bind(&item.rule_key)
        .bind(item.enabled)
        .bind(item.push_enabled)
        .bind(item.email_enabled)
        .bind(cfg)
        .execute(&state.pool)
        .await?;
    }

    list_rules(State(state), auth, Path(vehicle_id)).await
}

async fn register_push_token(
    State(state): State<AppState>,
    auth: AuthUser,
    Json(body): Json<PushTokenRequest>,
) -> Result<StatusCode, AppError> {
    let token = body.token_or_url.trim();
    if token.is_empty() {
        return Err(AppError::Validation("token_or_url is required".into()));
    }
    if !matches!(
        body.platform.as_str(),
        "android_unifiedpush" | "android_fcm"
    ) {
        return Err(AppError::Validation(
            "platform must be android_unifiedpush or android_fcm".into(),
        ));
    }

    sqlx::query(
        r#"INSERT INTO odometrix.device_push_tokens (user_id, platform, token_or_url, device_name)
           VALUES ($1, $2, $3, $4)
           ON CONFLICT (user_id, token_or_url) DO UPDATE SET
              platform = EXCLUDED.platform,
              device_name = COALESCE(EXCLUDED.device_name, device_push_tokens.device_name),
              updated_at = now()"#,
    )
    .bind(auth.user_id)
    .bind(&body.platform)
    .bind(token)
    .bind(body.device_name.as_deref())
    .execute(&state.pool)
    .await?;

    Ok(StatusCode::NO_CONTENT)
}

async fn delete_push_token(
    State(state): State<AppState>,
    auth: AuthUser,
    Json(body): Json<PushTokenRequest>,
) -> Result<StatusCode, AppError> {
    sqlx::query(
        "DELETE FROM odometrix.device_push_tokens WHERE user_id = $1 AND token_or_url = $2",
    )
    .bind(auth.user_id)
    .bind(body.token_or_url.trim())
    .execute(&state.pool)
    .await?;
    Ok(StatusCode::NO_CONTENT)
}
