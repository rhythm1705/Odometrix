//! Vehicle actions and Rivian phone-key management routes.
//!
//! Routes:
//!   GET    /v1/vehicles/{id}/actions
//!   POST   /v1/vehicles/{id}/actions
//!   GET    /v1/vehicles/{id}/actions/history
//!   GET    /v1/vehicles/{id}/actions/{execution_id}
//!   GET    /v1/vehicles/{id}/rivian/phone-key
//!   POST   /v1/vehicles/{id}/rivian/phone-key/enroll
//!   POST   /v1/vehicles/{id}/rivian/phone-key/confirm-pairing
//!   DELETE /v1/vehicles/{id}/rivian/phone-key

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
    db::vehicles::{
        is_demo_vehicle_key, require_vehicle_manager_access, require_vehicle_read_access,
    },
    errors::AppError,
    ingestion::rivian_commands::{
        self, PreconditionNowParams, SendLocationParams, VehicleActionCapabilities,
        VehicleActionKind,
    },
    middleware::auth::{AppState, AuthUser},
};

pub fn router() -> Router<AppState> {
    Router::new()
        .route(
            "/vehicles/{id}/actions",
            get(get_vehicle_actions).post(execute_vehicle_action),
        )
        .route("/vehicles/{id}/actions/history", get(list_action_history))
        .route(
            "/vehicles/{id}/actions/{execution_id}",
            get(get_action_execution),
        )
        .route(
            "/vehicles/{id}/rivian/phone-key",
            get(get_phone_key_status).delete(delete_phone_key),
        )
        .route(
            "/vehicles/{id}/rivian/phone-key/enroll",
            post(enroll_phone_key),
        )
        .route(
            "/vehicles/{id}/rivian/phone-key/confirm-pairing",
            post(confirm_phone_key_pairing),
        )
}

fn http_client() -> Result<reqwest::Client, AppError> {
    reqwest::Client::builder()
        .timeout(std::time::Duration::from_secs(15))
        .build()
        .map_err(|error| AppError::Internal(error.into()))
}

#[derive(Debug, sqlx::FromRow)]
struct VehicleMetaRow {
    provider: Option<String>,
    model: Option<String>,
    rivian_vehicle_id: Option<String>,
}

async fn load_vehicle_meta(
    pool: &sqlx::PgPool,
    vehicle_id: Uuid,
) -> Result<(String, Option<String>, bool), AppError> {
    let row = sqlx::query_as::<_, VehicleMetaRow>(
        "SELECT COALESCE(provider, 'rivian') AS provider, model, rivian_vehicle_id
         FROM odometrix.vehicles
         WHERE id = $1",
    )
    .bind(vehicle_id)
    .fetch_optional(pool)
    .await?
    .ok_or(AppError::NotFound)?;

    let is_demo = row
        .rivian_vehicle_id
        .as_deref()
        .is_some_and(is_demo_vehicle_key);
    Ok((
        row.provider.unwrap_or_else(|| "rivian".to_owned()),
        row.model,
        is_demo,
    ))
}

async fn load_phone_key_state(
    pool: &sqlx::PgPool,
    vehicle_id: Uuid,
) -> Result<Option<String>, AppError> {
    let state = sqlx::query_scalar::<_, String>(
        "SELECT enrollment_state FROM odometrix.vehicle_phone_keys WHERE vehicle_id = $1",
    )
    .bind(vehicle_id)
    .fetch_optional(pool)
    .await?;
    Ok(state)
}

#[derive(Debug, Serialize, sqlx::FromRow)]
pub struct VehicleCommandExecution {
    pub id: Uuid,
    pub vehicle_id: Uuid,
    pub user_id: Uuid,
    pub action: String,
    pub params_json: Value,
    pub transport: String,
    pub rivian_command_id: Option<String>,
    pub status: String,
    pub error_message: Option<String>,
    pub created_at: DateTime<Utc>,
    pub completed_at: Option<DateTime<Utc>>,
}

#[derive(Debug, Serialize)]
pub struct RivianPhoneKeyStatus {
    pub vehicle_id: Uuid,
    pub enrolled: bool,
    pub paired: bool,
    pub enrollment_state: Option<String>,
    pub phone_id: Option<String>,
    pub vas_vehicle_id: Option<String>,
    pub public_key_pem: Option<String>,
    pub enrolled_at: Option<DateTime<Utc>>,
    pub paired_at: Option<DateTime<Utc>>,
}

#[derive(Debug, sqlx::FromRow)]
struct PhoneKeyRow {
    phone_id: String,
    vas_vehicle_id: Option<String>,
    public_key_pem: String,
    enrollment_state: String,
    enrolled_at: DateTime<Utc>,
    paired_at: Option<DateTime<Utc>>,
}

// ── GET /v1/vehicles/{id}/actions ─────────────────────────────────────────────

async fn get_vehicle_actions(
    auth: AuthUser,
    State(state): State<AppState>,
    Path(vehicle_id): Path<Uuid>,
) -> Result<Json<VehicleActionCapabilities>, AppError> {
    require_vehicle_read_access(&state.pool, &auth, vehicle_id).await?;
    let (provider, model, is_demo) = load_vehicle_meta(&state.pool, vehicle_id).await?;
    let phone_key_state = load_phone_key_state(&state.pool, vehicle_id).await?;

    Ok(Json(rivian_commands::capabilities_for_vehicle(
        vehicle_id,
        &provider,
        model.as_deref(),
        phone_key_state.as_deref(),
        is_demo,
    )))
}

// ── POST /v1/vehicles/{id}/actions ────────────────────────────────────────────

#[derive(Debug, Deserialize)]
struct ExecuteVehicleActionRequest {
    action: VehicleActionKind,
    #[serde(default)]
    params: Value,
}

async fn execute_vehicle_action(
    auth: AuthUser,
    State(state): State<AppState>,
    Path(vehicle_id): Path<Uuid>,
    Json(body): Json<ExecuteVehicleActionRequest>,
) -> Result<(StatusCode, Json<VehicleCommandExecution>), AppError> {
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;
    let (provider, model, is_demo) = load_vehicle_meta(&state.pool, vehicle_id).await?;
    if is_demo {
        return Err(AppError::Validation(
            "demo vehicles are historical examples and cannot execute Rivian actions".into(),
        ));
    }

    let phone_key_state = load_phone_key_state(&state.pool, vehicle_id).await?;
    let caps = rivian_commands::capabilities_for_vehicle(
        vehicle_id,
        &provider,
        model.as_deref(),
        phone_key_state.as_deref(),
        is_demo,
    );
    let descriptor = caps
        .actions
        .iter()
        .find(|d| d.action == body.action)
        .ok_or_else(|| AppError::Validation("unsupported action".into()))?;

    if !descriptor.supported {
        return Err(AppError::Validation(
            descriptor
                .unavailable_reason
                .clone()
                .unwrap_or_else(|| "action not supported on this vehicle".into()),
        ));
    }
    if !descriptor.available {
        return Err(AppError::Validation(
            descriptor
                .unavailable_reason
                .clone()
                .unwrap_or_else(|| "action is currently unavailable".into()),
        ));
    }

    let params = if body.params.is_null() {
        json!({})
    } else {
        body.params
    };

    let transport = if body.action.tier() == "cloud" {
        "cloud".to_owned()
    } else {
        caps.transport.clone()
    };

    // Validate typed params up front before recording/executing.
    let parsed_send_location = if body.action == VehicleActionKind::SendLocation {
        let p: SendLocationParams = serde_json::from_value(params.clone())
            .map_err(|e| AppError::Validation(format!("invalid send_location params: {e}")))?;
        p.validate()
            .map_err(|e| AppError::Validation(e.to_string()))?;
        Some(p)
    } else {
        None
    };

    let parsed_precondition = if body.action == VehicleActionKind::PreconditionNow {
        let p: PreconditionNowParams = serde_json::from_value(params.clone())
            .map_err(|e| AppError::Validation(format!("invalid precondition_now params: {e}")))?;
        p.validate()
            .map_err(|e| AppError::Validation(e.to_string()))?;
        Some(p)
    } else {
        None
    };

    let execution_id = Uuid::new_v4();
    sqlx::query(
        "INSERT INTO odometrix.vehicle_command_executions
            (id, vehicle_id, user_id, action, params_json, transport, status)
         VALUES ($1, $2, $3, $4, $5, $6, 'queued')",
    )
    .bind(execution_id)
    .bind(vehicle_id)
    .bind(auth.user_id)
    .bind(body.action.as_str())
    .bind(&params)
    .bind(&transport)
    .execute(&state.pool)
    .await?;

    let client = http_client()?;
    let result: Result<(String, Option<String>), anyhow::Error> = match body.action {
        VehicleActionKind::RefreshState => rivian_commands::refresh_vehicle_state_for_vehicle(
            vehicle_id,
            &state.pool,
            &client,
            &state.age_key,
        )
        .await
        .map(|_| ("succeeded".to_owned(), None)),
        VehicleActionKind::SendLocation => {
            let p = parsed_send_location.expect("validated above");
            rivian_commands::send_location_for_vehicle(
                vehicle_id,
                &p,
                &state.pool,
                &client,
                &state.age_key,
            )
            .await
            .map(|cmd_id| ("sent".to_owned(), cmd_id))
        }
        VehicleActionKind::PreconditionNow => {
            let p = parsed_precondition.expect("validated above");
            rivian_commands::precondition_now_for_vehicle(
                vehicle_id,
                &p,
                &state.pool,
                &client,
                &state.age_key,
            )
            .await
            .map(|schedule_id| ("succeeded".to_owned(), Some(schedule_id)))
        }
        action => {
            if transport == "parallax" {
                rivian_commands::send_parallax_command_for_vehicle(
                    vehicle_id,
                    &execution_id.to_string(),
                    action,
                    &params,
                    &state.pool,
                    &client,
                    &state.age_key,
                )
                .await
                .map(|cmd_id| ("sent".to_owned(), cmd_id))
            } else {
                Err(anyhow::anyhow!(
                    "legacy_gql signed command transport is not yet enabled for this model"
                ))
            }
        }
    };

    match result {
        Ok((status, rivian_command_id)) => {
            let completed_at = if status == "succeeded" {
                Some(Utc::now())
            } else {
                None
            };
            sqlx::query(
                "UPDATE odometrix.vehicle_command_executions
                 SET status = $2, rivian_command_id = $3, completed_at = $4
                 WHERE id = $1",
            )
            .bind(execution_id)
            .bind(&status)
            .bind(&rivian_command_id)
            .bind(completed_at)
            .execute(&state.pool)
            .await?;
        }
        Err(error) => {
            let message = error.to_string();
            tracing::warn!(
                vehicle_id = %vehicle_id,
                action = body.action.as_str(),
                error = %message,
                "vehicle action execution failed"
            );
            sqlx::query(
                "UPDATE odometrix.vehicle_command_executions
                 SET status = 'failed', error_message = $2, completed_at = now()
                 WHERE id = $1",
            )
            .bind(execution_id)
            .bind(&message)
            .execute(&state.pool)
            .await?;
        }
    }

    let row = sqlx::query_as::<_, VehicleCommandExecution>(
        "SELECT id, vehicle_id, user_id, action, params_json, transport,
                rivian_command_id, status, error_message, created_at, completed_at
         FROM odometrix.vehicle_command_executions
         WHERE id = $1",
    )
    .bind(execution_id)
    .fetch_one(&state.pool)
    .await?;

    Ok((StatusCode::ACCEPTED, Json(row)))
}

// ── GET /v1/vehicles/{id}/actions/history ─────────────────────────────────────

async fn list_action_history(
    auth: AuthUser,
    State(state): State<AppState>,
    Path(vehicle_id): Path<Uuid>,
) -> Result<Json<Vec<VehicleCommandExecution>>, AppError> {
    require_vehicle_read_access(&state.pool, &auth, vehicle_id).await?;
    let rows = sqlx::query_as::<_, VehicleCommandExecution>(
        "SELECT id, vehicle_id, user_id, action, params_json, transport,
                rivian_command_id, status, error_message, created_at, completed_at
         FROM odometrix.vehicle_command_executions
         WHERE vehicle_id = $1
         ORDER BY created_at DESC
         LIMIT 25",
    )
    .bind(vehicle_id)
    .fetch_all(&state.pool)
    .await?;
    Ok(Json(rows))
}

// ── GET /v1/vehicles/{id}/actions/{execution_id} ──────────────────────────────

async fn get_action_execution(
    auth: AuthUser,
    State(state): State<AppState>,
    Path((vehicle_id, execution_id)): Path<(Uuid, Uuid)>,
) -> Result<Json<VehicleCommandExecution>, AppError> {
    require_vehicle_read_access(&state.pool, &auth, vehicle_id).await?;
    let row = sqlx::query_as::<_, VehicleCommandExecution>(
        "SELECT id, vehicle_id, user_id, action, params_json, transport,
                rivian_command_id, status, error_message, created_at, completed_at
         FROM odometrix.vehicle_command_executions
         WHERE id = $1 AND vehicle_id = $2",
    )
    .bind(execution_id)
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?
    .ok_or(AppError::NotFound)?;
    Ok(Json(row))
}

// ── GET /v1/vehicles/{id}/rivian/phone-key ────────────────────────────────────

async fn get_phone_key_status(
    auth: AuthUser,
    State(state): State<AppState>,
    Path(vehicle_id): Path<Uuid>,
) -> Result<Json<RivianPhoneKeyStatus>, AppError> {
    require_vehicle_read_access(&state.pool, &auth, vehicle_id).await?;
    let row = sqlx::query_as::<_, PhoneKeyRow>(
        "SELECT phone_id, vas_vehicle_id, public_key_pem, enrollment_state, enrolled_at, paired_at
         FROM odometrix.vehicle_phone_keys
         WHERE vehicle_id = $1",
    )
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?;

    Ok(Json(match row {
        Some(r) => RivianPhoneKeyStatus {
            vehicle_id,
            enrolled: r.enrollment_state != "revoked",
            paired: r.enrollment_state == "paired",
            enrollment_state: Some(r.enrollment_state),
            phone_id: Some(r.phone_id),
            vas_vehicle_id: r.vas_vehicle_id,
            public_key_pem: Some(r.public_key_pem),
            enrolled_at: Some(r.enrolled_at),
            paired_at: r.paired_at,
        },
        None => RivianPhoneKeyStatus {
            vehicle_id,
            enrolled: false,
            paired: false,
            enrollment_state: None,
            phone_id: None,
            vas_vehicle_id: None,
            public_key_pem: None,
            enrolled_at: None,
            paired_at: None,
        },
    }))
}

// ── POST /v1/vehicles/{id}/rivian/phone-key/enroll ────────────────────────────

#[derive(Debug, Deserialize, Default)]
struct EnrollPhoneKeyRequest {
    #[serde(default)]
    device_name: Option<String>,
}

async fn enroll_phone_key(
    auth: AuthUser,
    State(state): State<AppState>,
    Path(vehicle_id): Path<Uuid>,
    body: Option<Json<EnrollPhoneKeyRequest>>,
) -> Result<Json<RivianPhoneKeyStatus>, AppError> {
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;
    let (_provider, _model, is_demo) = load_vehicle_meta(&state.pool, vehicle_id).await?;
    if is_demo {
        return Err(AppError::Validation(
            "demo vehicles cannot enroll a Rivian phone key".into(),
        ));
    }

    let device_name = body
        .and_then(|Json(b)| b.device_name)
        .filter(|s| !s.trim().is_empty())
        .unwrap_or_else(|| "Odometrix".to_owned());

    let generated = rivian_commands::generate_encrypted_phone_key(&state.age_key)
        .map_err(AppError::Internal)?;

    let client = http_client()?;
    let (phone_id, vas_vehicle_id) = rivian_commands::enroll_phone_key(
        vehicle_id,
        &generated.public_key_pem,
        &device_name,
        &state.pool,
        &client,
        &state.age_key,
    )
    .await
    .map_err(|e| AppError::RivianApi(e.to_string()))?;

    let row = sqlx::query_as::<_, PhoneKeyRow>(
        "INSERT INTO odometrix.vehicle_phone_keys
            (vehicle_id, phone_id, vas_vehicle_id, public_key_pem, encrypted_key_material, enrollment_state)
         VALUES ($1, $2, $3, $4, $5, 'pending_ble')
         ON CONFLICT (vehicle_id) DO UPDATE SET
            phone_id = EXCLUDED.phone_id,
            vas_vehicle_id = EXCLUDED.vas_vehicle_id,
            public_key_pem = EXCLUDED.public_key_pem,
            vehicle_public_key_pem = NULL,
            encrypted_key_material = EXCLUDED.encrypted_key_material,
            enrollment_state = 'pending_ble',
            enrolled_at = now(),
            paired_at = NULL,
            updated_at = now()
         RETURNING phone_id, vas_vehicle_id, public_key_pem, enrollment_state, enrolled_at, paired_at",
    )
    .bind(vehicle_id)
    .bind(&phone_id)
    .bind(&vas_vehicle_id)
    .bind(&generated.public_key_pem)
    .bind(&generated.encrypted_key_material)
    .fetch_one(&state.pool)
    .await?;

    Ok(Json(RivianPhoneKeyStatus {
        vehicle_id,
        enrolled: true,
        paired: false,
        enrollment_state: Some(row.enrollment_state),
        phone_id: Some(row.phone_id),
        vas_vehicle_id: row.vas_vehicle_id,
        public_key_pem: Some(row.public_key_pem),
        enrolled_at: Some(row.enrolled_at),
        paired_at: row.paired_at,
    }))
}

// ── POST /v1/vehicles/{id}/rivian/phone-key/confirm-pairing ───────────────────

#[derive(Debug, Deserialize)]
struct ConfirmPairingRequest {
    vehicle_public_key_pem: String,
    shared_secret_b64: String,
}

async fn confirm_phone_key_pairing(
    auth: AuthUser,
    State(state): State<AppState>,
    Path(vehicle_id): Path<Uuid>,
    Json(body): Json<ConfirmPairingRequest>,
) -> Result<Json<RivianPhoneKeyStatus>, AppError> {
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;
    if body.vehicle_public_key_pem.trim().is_empty() || body.shared_secret_b64.trim().is_empty() {
        return Err(AppError::Validation(
            "vehicle_public_key_pem and shared_secret_b64 are required".into(),
        ));
    }

    let existing_blob = sqlx::query_scalar::<_, Vec<u8>>(
        "SELECT encrypted_key_material FROM odometrix.vehicle_phone_keys WHERE vehicle_id = $1",
    )
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?
    .ok_or(AppError::NotFound)?;

    let updated_blob = rivian_commands::update_phone_key_shared_secret(
        &existing_blob,
        body.shared_secret_b64.trim().to_owned(),
        &state.age_key,
    )
    .map_err(AppError::Internal)?;

    let row = sqlx::query_as::<_, PhoneKeyRow>(
        "UPDATE odometrix.vehicle_phone_keys
         SET vehicle_public_key_pem = $2,
             encrypted_key_material = $3,
             enrollment_state = 'paired',
             paired_at = now(),
             updated_at = now()
         WHERE vehicle_id = $1
         RETURNING phone_id, vas_vehicle_id, public_key_pem, enrollment_state, enrolled_at, paired_at",
    )
    .bind(vehicle_id)
    .bind(body.vehicle_public_key_pem.trim())
    .bind(&updated_blob)
    .fetch_one(&state.pool)
    .await?;

    Ok(Json(RivianPhoneKeyStatus {
        vehicle_id,
        enrolled: true,
        paired: true,
        enrollment_state: Some(row.enrollment_state),
        phone_id: Some(row.phone_id),
        vas_vehicle_id: row.vas_vehicle_id,
        public_key_pem: Some(row.public_key_pem),
        enrolled_at: Some(row.enrolled_at),
        paired_at: row.paired_at,
    }))
}

// ── DELETE /v1/vehicles/{id}/rivian/phone-key ─────────────────────────────────

async fn delete_phone_key(
    auth: AuthUser,
    State(state): State<AppState>,
    Path(vehicle_id): Path<Uuid>,
) -> Result<Json<Value>, AppError> {
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;
    let phone_id = sqlx::query_scalar::<_, String>(
        "SELECT phone_id FROM odometrix.vehicle_phone_keys WHERE vehicle_id = $1",
    )
    .bind(vehicle_id)
    .fetch_optional(&state.pool)
    .await?;

    if let Some(phone_id) = phone_id {
        if let Ok(client) = http_client() {
            if let Err(error) = rivian_commands::disenroll_phone_key(
                vehicle_id,
                &phone_id,
                &state.pool,
                &client,
                &state.age_key,
            )
            .await
            {
                tracing::warn!(
                    vehicle_id = %vehicle_id,
                    error = %error,
                    "best-effort Rivian disenrollPhone failed; deleting local key record"
                );
            }
        }
        sqlx::query("DELETE FROM odometrix.vehicle_phone_keys WHERE vehicle_id = $1")
            .bind(vehicle_id)
            .execute(&state.pool)
            .await?;
    }

    Ok(Json(json!({ "ok": true })))
}
