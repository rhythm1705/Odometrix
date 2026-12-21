use axum::{
    extract::{Path, State},
    routing::{get, post},
    Json, Router,
};
use serde::Deserialize;
use serde_json::{json, Value};
use uuid::Uuid;

use crate::{
    db::users::require_admin_or_super_user,
    errors::AppError,
    ingestion::providers::{
        DecryptedCredentials, RivianDevCredentials, TeslaCredentials, VolvoCredentials,
    },
    middleware::auth::{AppState, AuthUser},
    models::canonical::{Powertrain, ProviderKind, VehicleType},
    oem_dev_api::sim::{
        SimProvider, SimVehicle, DEV_RIVIAN_ACCESS_TOKEN, DEV_TESLA_ACCESS_TOKEN,
        DEV_TESLA_REFRESH_TOKEN, DEV_VOLVO_ACCESS_TOKEN, DEV_VOLVO_REFRESH_TOKEN,
        DEV_VOLVO_VCC_KEY,
    },
    routes::users_support::hash_password,
    services::provider_onboarding::{
        default_cloud_capabilities, upsert_provider_vehicle, UpsertProviderVehicleParams,
    },
};

const DEFAULT_DEMO_CLIENT_EMAIL: &str = "demo-fleet@odometrix.local";
const DEFAULT_DEMO_CLIENT_PASSWORD: &str = "DemoFleet123!";

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/admin/demo-fleet/status", get(demo_fleet_status))
        .route("/admin/demo-fleet/provision", post(provision_demo_fleet))
        .route("/admin/demo-fleet/tick", post(tick_demo_fleet))
        .route(
            "/admin/demo-fleet/vehicles/{vin}/scenario",
            post(set_vehicle_scenario),
        )
        .route(
            "/admin/demo-fleet/vehicles/{vin}/controls",
            post(set_vehicle_controls),
        )
        .route(
            "/admin/demo-fleet/vehicles/{vin}/fault",
            post(set_vehicle_fault),
        )
}

fn require_dev_emulator_base(state: &AppState) -> Result<&str, AppError> {
    state.config.effective_oem_dev_api_base_url().ok_or_else(|| {
        AppError::Validation(
            "OEM Dev API emulator is only available in non-production with OEM_DEV_API_BASE_URL configured".into(),
        )
    })
}

fn emulator_http_client() -> reqwest::Client {
    reqwest::Client::builder()
        .no_proxy()
        .build()
        .unwrap_or_else(|_| reqwest::Client::new())
}

async fn fetch_emulator_vehicles(base: &str) -> Result<(u64, Vec<SimVehicle>), AppError> {
    let url = format!("{base}/_dev/status");
    let res =
        emulator_http_client().get(&url).send().await.map_err(|e| {
            AppError::DependencyUnavailable(format!("OEM Dev API unreachable: {e}"))
        })?;
    if !res.status().is_success() {
        return Err(AppError::DependencyUnavailable(format!(
            "OEM Dev API /_dev/status returned {}",
            res.status()
        )));
    }
    let body: Value = res
        .json()
        .await
        .map_err(|e| AppError::DependencyUnavailable(e.to_string()))?;
    let tick_seq = body.get("tick_seq").and_then(Value::as_u64).unwrap_or(0);
    let vehicles: Vec<SimVehicle> = serde_json::from_value(
        body.get("vehicles")
            .cloned()
            .unwrap_or_else(|| Value::Array(vec![])),
    )
    .map_err(|e| AppError::DependencyUnavailable(e.to_string()))?;
    Ok((tick_seq, vehicles))
}

async fn demo_fleet_status(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<Json<Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let Some(base) = state.config.effective_oem_dev_api_base_url() else {
        return Ok(Json(json!({
            "enabled": false,
            "emulator_reachable": false,
            "emulator_base_url": null,
            "demo_user": null,
            "vehicles": [],
        })));
    };

    let demo_user_row: Option<(Uuid, String, i32, bool)> = sqlx::query_as(
        "SELECT id, email, max_vehicles, is_disabled FROM odometrix.users WHERE lower(email) = lower($1)",
    )
    .bind(DEFAULT_DEMO_CLIENT_EMAIL)
    .fetch_optional(&state.pool)
    .await?;

    let enrolled: Vec<(Uuid, Option<String>, Option<String>)> =
        if let Some((uid, _, _, _)) = demo_user_row {
            sqlx::query_as(
                "SELECT id, vin, provider_vehicle_id FROM odometrix.vehicles WHERE user_id = $1",
            )
            .bind(uid)
            .fetch_all(&state.pool)
            .await?
        } else {
            Vec::new()
        };

    let (emulator_reachable, tick_seq, sim_vehicles) = match fetch_emulator_vehicles(base).await {
        Ok((seq, list)) => (true, seq, list),
        Err(_) => (false, 0, Vec::new()),
    };

    let vehicles_json: Vec<Value> = sim_vehicles
        .into_iter()
        .map(|sv| {
            let linked_id = enrolled
                .iter()
                .find(|(_, vin, pvid)| {
                    vin.as_deref() == Some(sv.vin.as_str())
                        || pvid.as_deref() == Some(sv.provider_vehicle_id.as_str())
                })
                .map(|(id, _, _)| *id);
            let mut val = serde_json::to_value(&sv).unwrap_or_else(|_| json!({}));
            if let Some(obj) = val.as_object_mut() {
                obj.insert("odometrix_vehicle_id".into(), json!(linked_id));
                obj.insert("range_mi".into(), json!(sv.range_mi()));
            }
            val
        })
        .collect();

    Ok(Json(json!({
        "enabled": true,
        "emulator_reachable": emulator_reachable,
        "emulator_base_url": base,
        "tick_seq": tick_seq,
        "demo_user": demo_user_row.map(|(id, email, max_vehicles, disabled)| json!({
            "id": id,
            "email": email,
            "max_vehicles": max_vehicles,
            "disabled": disabled,
            "enrolled_count": enrolled.len(),
        })),
        "default_email": DEFAULT_DEMO_CLIENT_EMAIL,
        "vehicles": vehicles_json,
    })))
}

#[derive(Deserialize)]
struct ProvisionBody {
    email: Option<String>,
    password: Option<String>,
}

async fn provision_demo_fleet(
    State(state): State<AppState>,
    auth: AuthUser,
    Json(body): Json<ProvisionBody>,
) -> Result<Json<Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let base = require_dev_emulator_base(&state)?.to_owned();
    let (_, sim_vehicles) = fetch_emulator_vehicles(&base).await?;

    let email = body
        .email
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(DEFAULT_DEMO_CLIENT_EMAIL)
        .to_ascii_lowercase();
    let password = body
        .password
        .as_deref()
        .filter(|s| !s.is_empty())
        .unwrap_or(DEFAULT_DEMO_CLIENT_PASSWORD)
        .to_owned();
    let pw_hash = hash_password(&password)?;

    let existing_user: Option<(Uuid, String, String)> = sqlx::query_as(
        "SELECT id, role, signup_source FROM odometrix.users WHERE lower(email) = lower($1)",
    )
    .bind(&email)
    .fetch_optional(&state.pool)
    .await?;

    let user_id = if let Some((uid, role, signup_source)) = existing_user {
        if role != "user" || signup_source != "dev_demo_fleet" {
            return Err(AppError::Forbidden);
        }
        sqlx::query(
            "UPDATE odometrix.users
             SET password_hash = $2, is_disabled = FALSE, email_verified_at = COALESCE(email_verified_at, now()),
                 max_vehicles = GREATEST(max_vehicles, 20), updated_at = now()
             WHERE id = $1",
        )
        .bind(uid)
        .bind(&pw_hash)
        .execute(&state.pool)
        .await?;
        uid
    } else {
        sqlx::query_scalar(
            "INSERT INTO odometrix.users (email, password_hash, role, email_verified_at, max_vehicles, signup_source)
             VALUES ($1, $2, 'user', now(), 20, 'dev_demo_fleet')
             RETURNING id",
        )
        .bind(&email)
        .bind(&pw_hash)
        .fetch_one(&state.pool)
        .await?
    };

    let ws_base = base
        .replacen("https://", "wss://", 1)
        .replacen("http://", "ws://", 1);

    let mut provisioned = Vec::with_capacity(sim_vehicles.len());
    for sv in sim_vehicles {
        let (provider, rivian_vehicle_id, creds) = match sv.provider {
            SimProvider::Rivian => (
                ProviderKind::Rivian,
                Some(sv.provider_vehicle_id.clone()),
                DecryptedCredentials::RivianDev(RivianDevCredentials {
                    api_base_url: format!("{base}/rivian"),
                    ws_url: format!("{ws_base}/rivian/ws/telemetry/{}", sv.vin),
                    access_token: DEV_RIVIAN_ACCESS_TOKEN.to_owned(),
                    poll_interval_secs: Some(5),
                }),
            ),
            SimProvider::Tesla => (
                ProviderKind::Tesla,
                None,
                DecryptedCredentials::Tesla(TeslaCredentials {
                    access_token: DEV_TESLA_ACCESS_TOKEN.to_owned(),
                    refresh_token: DEV_TESLA_REFRESH_TOKEN.to_owned(),
                    client_id: Some("odometrix-dev-client".to_owned()),
                    client_secret: None,
                    region_base_url: Some(format!("{base}/tesla")),
                    token_url: Some(format!("{base}/tesla/oauth2/v3/token")),
                    fleet_telemetry_ws_url: Some(format!(
                        "{ws_base}/tesla/ws/fleet-telemetry/{}",
                        sv.vin
                    )),
                    poll_interval_secs: Some(5),
                    expires_at: None,
                }),
            ),
            SimProvider::Volvo => (
                ProviderKind::Volvo,
                None,
                DecryptedCredentials::Volvo(VolvoCredentials {
                    access_token: DEV_VOLVO_ACCESS_TOKEN.to_owned(),
                    refresh_token: Some(DEV_VOLVO_REFRESH_TOKEN.to_owned()),
                    vcc_api_key: DEV_VOLVO_VCC_KEY.to_owned(),
                    client_id: Some("odometrix-dev-client".to_owned()),
                    client_secret: None,
                    api_base_url: Some(format!("{base}/volvo/connected-vehicle/v2")),
                    token_url: Some(format!("{base}/volvo/as/token.oauth2")),
                    sandbox_demo: false,
                    poll_interval_secs: Some(5),
                    expires_at: None,
                }),
            ),
        };
        let powertrain = match sv.powertrain.as_str() {
            "phev" => Powertrain::Phev,
            "hybrid" => Powertrain::Hybrid,
            "ice" => Powertrain::Ice,
            _ => Powertrain::Ev,
        };
        let vid = upsert_provider_vehicle(
            &state,
            UpsertProviderVehicleParams {
                user_id,
                provider,
                provider_vehicle_id: sv.provider_vehicle_id.clone(),
                rivian_vehicle_id,
                display_name: sv.display_name.clone(),
                model: sv.model.clone(),
                vin: Some(sv.vin.clone()),
                trim: Some(sv.trim.clone()),
                color: Some(sv.color.clone()),
                vehicle_type: VehicleType::Car,
                powertrain,
                capabilities: default_cloud_capabilities(powertrain),
                battery_capacity_kwh: Some(sv.battery_capacity_kwh),
                credentials: creds,
                enforce_quota: false,
            },
        )
        .await?;
        provisioned.push(json!({
            "vehicle_id": vid,
            "vin": sv.vin,
            "provider": sv.provider.as_str(),
            "display_name": sv.display_name,
        }));
    }

    Ok(Json(json!({
        "ok": true,
        "user_id": user_id,
        "email": email,
        "vehicles": provisioned,
    })))
}

async fn proxy_dev_post(url: String, body: Value) -> Result<Json<Value>, AppError> {
    let res = emulator_http_client()
        .post(&url)
        .json(&body)
        .send()
        .await
        .map_err(|e| AppError::DependencyUnavailable(e.to_string()))?;
    let status = res.status();
    let payload: Value = res
        .json()
        .await
        .map_err(|e| AppError::DependencyUnavailable(e.to_string()))?;
    if !status.is_success() {
        return Err(AppError::Validation(
            payload
                .get("error")
                .and_then(Value::as_str)
                .unwrap_or("emulator request failed")
                .to_owned(),
        ));
    }
    Ok(Json(payload))
}

fn validate_demo_vin(vin: &str) -> Result<&str, AppError> {
    let trimmed = vin.trim();
    if trimmed.is_empty()
        || trimmed.len() > 32
        || !trimmed.chars().all(|c| c.is_ascii_alphanumeric())
    {
        return Err(AppError::Validation("invalid VIN format".into()));
    }
    Ok(trimmed)
}

async fn set_vehicle_scenario(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vin): Path<String>,
    Json(body): Json<Value>,
) -> Result<Json<Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let vin = validate_demo_vin(&vin)?;
    let base = require_dev_emulator_base(&state)?;
    proxy_dev_post(format!("{base}/_dev/vehicles/{vin}/scenario"), body).await
}

async fn set_vehicle_controls(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vin): Path<String>,
    Json(body): Json<Value>,
) -> Result<Json<Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let vin = validate_demo_vin(&vin)?;
    let base = require_dev_emulator_base(&state)?;
    proxy_dev_post(format!("{base}/_dev/vehicles/{vin}/controls"), body).await
}

async fn set_vehicle_fault(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vin): Path<String>,
    Json(body): Json<Value>,
) -> Result<Json<Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let vin = validate_demo_vin(&vin)?;
    let base = require_dev_emulator_base(&state)?;
    proxy_dev_post(format!("{base}/_dev/vehicles/{vin}/fault"), body).await
}

async fn tick_demo_fleet(
    State(state): State<AppState>,
    auth: AuthUser,
    Json(body): Json<Value>,
) -> Result<Json<Value>, AppError> {
    require_admin_or_super_user(&state.pool, auth.user_id).await?;
    let base = require_dev_emulator_base(&state)?;
    proxy_dev_post(format!("{base}/_dev/tick"), body).await
}
