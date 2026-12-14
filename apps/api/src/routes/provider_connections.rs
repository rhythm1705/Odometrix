mod oauth;
mod sync;

use axum::{
    extract::{Path, State},
    response::IntoResponse,
    routing::{get, post, put},
    Json, Router,
};
use redis::AsyncCommands;
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::{
    errors::AppError,
    ingestion::providers::{
        decrypt_provider_credentials, encrypt_provider_credentials, endpoint_policy,
        DecryptedCredentials, DiscoveredProviderVehicle, ProviderRegistry, TeslaCredentials,
        VolvoCredentials,
    },
    middleware::auth::{AppState, AuthUser},
    models::canonical::{
        ConnectionMode, Powertrain, ProviderKind, VehicleCapabilities, VehicleType,
    },
    oem_dev_api::sim::{
        DEV_TESLA_ACCESS_TOKEN, DEV_TESLA_REFRESH_TOKEN, DEV_VOLVO_ACCESS_TOKEN,
        DEV_VOLVO_REFRESH_TOKEN, DEV_VOLVO_VCC_KEY,
    },
    services::provider_onboarding::{
        map_provider_err, upsert_provider_vehicle, UpsertProviderVehicleParams,
    },
};

pub(super) const CONNECT_SESSION_TTL_SECS: u64 = 600;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/providers/capabilities", get(get_capabilities))
        .route("/providers/{provider}/discover", post(discover_vehicles))
        .route(
            "/providers/{provider}/sessions/{session_id}",
            get(get_discover_session),
        )
        .route("/providers/{provider}/connect", post(connect_vehicle))
        .route("/providers/{provider}/oauth/start", get(oauth::oauth_start))
        .route(
            "/providers/{provider}/oauth/callback",
            get(oauth::oauth_callback),
        )
        .route("/vehicles/{id}/connection", put(sync::update_connection))
        .route("/vehicles/{id}/sync-now", post(sync::sync_now))
}

#[derive(Debug, Deserialize)]
#[serde(tag = "provider", rename_all = "snake_case")]
pub enum ProviderCredentialsInput {
    Tesla {
        access_token: String,
        #[serde(default)]
        refresh_token: String,
        client_id: Option<String>,
        client_secret: Option<String>,
        region_base_url: Option<String>,
        token_url: Option<String>,
        fleet_telemetry_ws_url: Option<String>,
        poll_interval_secs: Option<u64>,
    },
    Volvo {
        access_token: String,
        refresh_token: Option<String>,
        vcc_api_key: String,
        client_id: Option<String>,
        client_secret: Option<String>,
        api_base_url: Option<String>,
        token_url: Option<String>,
        #[serde(default)]
        sandbox_demo: bool,
        poll_interval_secs: Option<u64>,
    },
}

#[derive(Debug, Deserialize)]
struct ConnectVehicleBody {
    connect_session_id: Option<String>,
    provider_vehicle_id: String,
    display_name: Option<String>,
    vin: Option<String>,
    model: Option<String>,
    trim: Option<String>,
    color: Option<String>,
    vehicle_type: Option<String>,
    powertrain: Option<String>,
    battery_capacity_kwh: Option<f64>,
    credentials: Option<ProviderCredentialsInput>,
}

#[derive(Debug, Serialize, Deserialize)]
pub(super) struct CachedDiscoverSession {
    pub(super) encrypted_credentials: Vec<u8>,
    pub(super) vehicles: Vec<DiscoveredProviderVehicle>,
}

pub(super) fn parse_provider(raw: &str) -> Result<ProviderKind, AppError> {
    match raw.trim().to_ascii_lowercase().as_str() {
        "tesla" => Ok(ProviderKind::Tesla),
        "volvo" => Ok(ProviderKind::Volvo),
        _ => Err(AppError::Validation(format!(
            "unsupported cloud onboarding provider '{raw}'"
        ))),
    }
}

fn trim_opt(val: Option<String>) -> Option<String> {
    val.map(|s| s.trim().to_owned()).filter(|s| !s.is_empty())
}

fn validate_and_build_credentials(
    provider: ProviderKind,
    input: ProviderCredentialsInput,
    config: &crate::config::Config,
) -> Result<DecryptedCredentials, AppError> {
    match (provider, input) {
        (
            ProviderKind::Tesla,
            ProviderCredentialsInput::Tesla {
                access_token,
                refresh_token,
                client_id,
                client_secret,
                region_base_url,
                token_url,
                fleet_telemetry_ws_url,
                poll_interval_secs,
            },
        ) => {
            let access_token = access_token.trim().to_owned();
            if access_token.is_empty() {
                return Err(AppError::Validation(
                    "Tesla access_token is required".into(),
                ));
            }
            if let Some(ref url) = region_base_url {
                endpoint_policy::validate_tesla_rest_url(url, config)?;
            }
            if let Some(ref url) = token_url {
                endpoint_policy::validate_tesla_token_url(url, config)?;
            }
            if let Some(ref ws) = fleet_telemetry_ws_url {
                endpoint_policy::validate_tesla_ws_url(ws, config)?;
            }
            Ok(DecryptedCredentials::Tesla(TeslaCredentials {
                access_token,
                refresh_token: refresh_token.trim().to_owned(),
                client_id: trim_opt(client_id),
                client_secret: trim_opt(client_secret),
                region_base_url: trim_opt(region_base_url),
                token_url: trim_opt(token_url),
                fleet_telemetry_ws_url: trim_opt(fleet_telemetry_ws_url),
                poll_interval_secs,
                expires_at: None,
            }))
        }
        (
            ProviderKind::Volvo,
            ProviderCredentialsInput::Volvo {
                access_token,
                refresh_token,
                vcc_api_key,
                client_id,
                client_secret,
                api_base_url,
                token_url,
                sandbox_demo,
                poll_interval_secs,
            },
        ) => {
            let access_token = access_token.trim().to_owned();
            let vcc_api_key = vcc_api_key.trim().to_owned();
            if access_token.is_empty() || vcc_api_key.is_empty() {
                return Err(AppError::Validation(
                    "Volvo access_token and vcc_api_key are required".into(),
                ));
            }
            if let Some(ref url) = api_base_url {
                endpoint_policy::validate_volvo_rest_url(url, config)?;
            }
            if let Some(ref url) = token_url {
                endpoint_policy::validate_volvo_token_url(url, config)?;
            }
            Ok(DecryptedCredentials::Volvo(VolvoCredentials {
                access_token,
                refresh_token: trim_opt(refresh_token),
                vcc_api_key,
                client_id: trim_opt(client_id),
                client_secret: trim_opt(client_secret),
                api_base_url: trim_opt(api_base_url),
                token_url: trim_opt(token_url),
                sandbox_demo,
                poll_interval_secs,
                expires_at: None,
            }))
        }
        _ => Err(AppError::Validation(
            "credentials payload does not match provider".into(),
        )),
    }
}

async fn get_capabilities(State(state): State<AppState>, _auth: AuthUser) -> impl IntoResponse {
    let dev_base = state.config.effective_oem_dev_api_base_url();
    let tesla_oauth_enabled =
        state.config.oem_providers.tesla_oauth_client_id.is_some() || dev_base.is_some();
    let volvo_oauth_enabled =
        state.config.oem_providers.volvo_oauth_client_id.is_some() || dev_base.is_some();

    let dev_presets = dev_base.map(|base| {
        let ws_base = base
            .replacen("https://", "wss://", 1)
            .replacen("http://", "ws://", 1);
        serde_json::json!({
            "tesla": {
                "access_token": DEV_TESLA_ACCESS_TOKEN,
                "refresh_token": DEV_TESLA_REFRESH_TOKEN,
                "region_base_url": format!("{base}/tesla"),
                "token_url": format!("{base}/tesla/oauth2/v3/token"),
                "fleet_telemetry_ws_base": format!("{ws_base}/tesla/ws/fleet-telemetry"),
                "poll_interval_secs": 5,
            },
            "volvo": {
                "access_token": DEV_VOLVO_ACCESS_TOKEN,
                "refresh_token": DEV_VOLVO_REFRESH_TOKEN,
                "vcc_api_key": DEV_VOLVO_VCC_KEY,
                "api_base_url": format!("{base}/volvo/connected-vehicle/v2"),
                "token_url": format!("{base}/volvo/as/token.oauth2"),
                "poll_interval_secs": 5,
            }
        })
    });

    Json(serde_json::json!({
        "providers": ["rivian", "tesla", "volvo"],
        "oem_dev_api_enabled": dev_base.is_some(),
        "oem_dev_api_base_url": dev_base,
        "tesla_oauth_enabled": tesla_oauth_enabled,
        "volvo_oauth_enabled": volvo_oauth_enabled,
        "dev_presets": dev_presets,
    }))
}

async fn discover_vehicles(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(raw_provider): Path<String>,
    Json(input): Json<ProviderCredentialsInput>,
) -> Result<Json<serde_json::Value>, AppError> {
    let provider_kind = parse_provider(&raw_provider)?;
    let creds = validate_and_build_credentials(provider_kind, input, &state.config)?;
    let registry = ProviderRegistry::with_defaults(&state.config);
    let provider = registry
        .get(provider_kind)
        .ok_or_else(|| AppError::Validation("provider not registered".into()))?;
    let vehicles = provider
        .discover_vehicles(&creds)
        .await
        .map_err(map_provider_err)?;

    let identity = state
        .age_key
        .parse::<age::x25519::Identity>()
        .map_err(|e| AppError::Internal(anyhow::anyhow!(e)))?;
    let encrypted = encrypt_provider_credentials(&creds, &identity).map_err(map_provider_err)?;
    let session_id = Uuid::new_v4().to_string();
    let cached = CachedDiscoverSession {
        encrypted_credentials: encrypted,
        vehicles: vehicles.clone(),
    };
    let key = format!(
        "provider_connect:{}:{}:{}",
        auth.user_id,
        provider_kind.as_str(),
        session_id
    );
    let mut conn = state.redis.get_multiplexed_async_connection().await?;
    let payload = serde_json::to_string(&cached).map_err(|e| AppError::Internal(e.into()))?;
    conn.set_ex::<_, _, ()>(&key, payload, CONNECT_SESSION_TTL_SECS)
        .await?;

    Ok(Json(serde_json::json!({
        "connect_session_id": session_id,
        "provider": provider_kind.as_str(),
        "vehicles": vehicles,
    })))
}

async fn get_discover_session(
    State(state): State<AppState>,
    auth: AuthUser,
    Path((raw_provider, session_id)): Path<(String, String)>,
) -> Result<Json<serde_json::Value>, AppError> {
    let provider_kind = parse_provider(&raw_provider)?;
    let key = format!(
        "provider_connect:{}:{}:{}",
        auth.user_id,
        provider_kind.as_str(),
        session_id
    );
    let mut conn = state.redis.get_multiplexed_async_connection().await?;
    let raw: Option<String> = conn.get(&key).await?;
    let Some(raw) = raw else {
        return Err(AppError::NotFound);
    };
    let cached: CachedDiscoverSession =
        serde_json::from_str(&raw).map_err(|e| AppError::Internal(e.into()))?;
    Ok(Json(serde_json::json!({
        "connect_session_id": session_id,
        "provider": provider_kind.as_str(),
        "vehicles": cached.vehicles,
    })))
}

async fn connect_vehicle(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(raw_provider): Path<String>,
    Json(body): Json<ConnectVehicleBody>,
) -> Result<Json<serde_json::Value>, AppError> {
    if auth.api_access_level.as_deref() == Some("view") {
        return Err(AppError::Forbidden);
    }
    let provider_kind = parse_provider(&raw_provider)?;
    let identity = state
        .age_key
        .parse::<age::x25519::Identity>()
        .map_err(|e| AppError::Internal(anyhow::anyhow!(e)))?;

    let (mut creds, discovered) = if let Some(session_id) = body.connect_session_id.as_deref() {
        let key = format!(
            "provider_connect:{}:{}:{}",
            auth.user_id,
            provider_kind.as_str(),
            session_id
        );
        let mut conn = state.redis.get_multiplexed_async_connection().await?;
        let raw: Option<String> = conn.get(&key).await?;
        let Some(raw) = raw else {
            return Err(AppError::Validation(
                "connect session expired; please discover vehicles again".into(),
            ));
        };
        let cached: CachedDiscoverSession =
            serde_json::from_str(&raw).map_err(|e| AppError::Internal(e.into()))?;
        let creds = decrypt_provider_credentials(&cached.encrypted_credentials, &identity)
            .map_err(map_provider_err)?;
        let found = cached
            .vehicles
            .into_iter()
            .find(|v| v.provider_vehicle_id == body.provider_vehicle_id);
        (creds, found)
    } else if let Some(input) = body.credentials {
        (
            validate_and_build_credentials(provider_kind, input, &state.config)?,
            None,
        )
    } else {
        return Err(AppError::Validation(
            "connect_session_id or credentials required".into(),
        ));
    };

    if let (DecryptedCredentials::Tesla(ref mut tc), Some(dev_base)) =
        (&mut creds, state.config.effective_oem_dev_api_base_url())
    {
        if tc.fleet_telemetry_ws_url.is_none()
            && tc
                .region_base_url
                .as_deref()
                .is_some_and(|u| u.starts_with(dev_base))
        {
            let vin = discovered
                .as_ref()
                .and_then(|d| d.vin.as_deref())
                .or(body.vin.as_deref())
                .unwrap_or(&body.provider_vehicle_id);
            let ws_base = dev_base
                .replacen("https://", "wss://", 1)
                .replacen("http://", "ws://", 1);
            tc.fleet_telemetry_ws_url = Some(format!("{ws_base}/tesla/ws/fleet-telemetry/{vin}"));
        }
    }

    let display_name = body
        .display_name
        .as_deref()
        .or_else(|| discovered.as_ref().map(|d| d.display_name.as_str()))
        .unwrap_or("Vehicle")
        .trim()
        .to_owned();
    let powertrain = discovered
        .as_ref()
        .map(|d| d.powertrain)
        .or(match body.powertrain.as_deref() {
            Some("ice") => Some(Powertrain::Ice),
            Some("phev") => Some(Powertrain::Phev),
            Some("hybrid") => Some(Powertrain::Hybrid),
            _ => None,
        })
        .unwrap_or(Powertrain::Ev);
    let vehicle_type = discovered
        .as_ref()
        .map(|d| d.vehicle_type)
        .or(match body.vehicle_type.as_deref() {
            Some("motorcycle") => Some(VehicleType::Motorcycle),
            Some("ebike") => Some(VehicleType::Ebike),
            _ => None,
        })
        .unwrap_or(VehicleType::Car);
    let capabilities = discovered
        .as_ref()
        .map(|d| d.capabilities.clone())
        .unwrap_or_else(|| {
            VehicleCapabilities::default_for(vehicle_type, powertrain, ConnectionMode::Cloud)
        });

    let vehicle_id = upsert_provider_vehicle(
        &state,
        UpsertProviderVehicleParams {
            user_id: auth.user_id,
            provider: provider_kind,
            provider_vehicle_id: body.provider_vehicle_id,
            rivian_vehicle_id: None,
            display_name: display_name.clone(),
            model: body
                .model
                .or_else(|| discovered.as_ref().map(|d| d.model.clone()))
                .unwrap_or_else(|| "Vehicle".to_owned()),
            vin: body
                .vin
                .or_else(|| discovered.as_ref().and_then(|d| d.vin.clone())),
            trim: body
                .trim
                .or_else(|| discovered.as_ref().and_then(|d| d.trim.clone())),
            color: body
                .color
                .or_else(|| discovered.as_ref().and_then(|d| d.color.clone())),
            vehicle_type,
            powertrain,
            capabilities,
            battery_capacity_kwh: body
                .battery_capacity_kwh
                .or_else(|| discovered.as_ref().and_then(|d| d.battery_capacity_kwh)),
            credentials: creds,
            enforce_quota: true,
        },
    )
    .await?;

    Ok(Json(serde_json::json!({
        "vehicle_id": vehicle_id,
        "provider": provider_kind.as_str(),
        "display_name": display_name,
        "telemetry_status": "connected",
    })))
}
