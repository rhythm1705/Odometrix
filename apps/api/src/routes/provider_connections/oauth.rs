use axum::{
    extract::{Path, Query, State},
    response::{IntoResponse, Redirect, Response},
    Json,
};
use chrono::{Duration, Utc};
use redis::AsyncCommands;
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::{
    errors::AppError,
    ingestion::providers::{
        encrypt_provider_credentials, endpoint_policy, DecryptedCredentials, ProviderRegistry,
        TeslaCredentials, VolvoCredentials,
    },
    middleware::auth::{AppState, AuthUser},
    models::canonical::ProviderKind,
    oem_dev_api::sim::DEV_VOLVO_VCC_KEY,
    services::provider_onboarding::map_provider_err,
};

use super::{parse_provider, CachedDiscoverSession, CONNECT_SESSION_TTL_SECS};

#[derive(Debug, Deserialize)]
pub(super) struct OAuthStartQuery {
    region_base_url: Option<String>,
    use_dev_emulator: Option<bool>,
}

#[derive(Debug, Deserialize)]
pub(super) struct OAuthCallbackQuery {
    code: String,
    state: String,
}

#[derive(Debug, Serialize, Deserialize)]
struct PendingOAuthState {
    user_id: Uuid,
    provider: String,
    region_base_url: Option<String>,
    token_url: Option<String>,
    vcc_api_key: Option<String>,
    redirect_uri: String,
}

pub(super) async fn oauth_start(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(raw_provider): Path<String>,
    Query(query): Query<OAuthStartQuery>,
) -> Result<Json<serde_json::Value>, AppError> {
    let provider_kind = parse_provider(&raw_provider)?;
    let dev_base = state.config.effective_oem_dev_api_base_url();
    let use_dev = query.use_dev_emulator.unwrap_or(false) && dev_base.is_some();

    let (auth_url, token_url, client_id, redirect_uri, region_base_url, vcc_api_key) =
        match provider_kind {
            ProviderKind::Tesla => {
                if use_dev {
                    let base = dev_base.unwrap();
                    (
                        format!("{base}/tesla/oauth2/v3/authorize"),
                        Some(format!("{base}/tesla/oauth2/v3/token")),
                        "odometrix-dev-client".to_owned(),
                        format!(
                            "http://127.0.0.1:{}/v1/providers/tesla/oauth/callback",
                            state.config.port
                        ),
                        Some(format!("{base}/tesla")),
                        None,
                    )
                } else {
                    let cid = state
                        .config
                        .oem_providers
                        .tesla_oauth_client_id
                        .clone()
                        .ok_or_else(|| {
                            AppError::Validation("TESLA_OAUTH_CLIENT_ID is not configured".into())
                        })?;
                    let redir = state
                        .config
                        .oem_providers
                        .tesla_oauth_redirect_uri
                        .clone()
                        .ok_or_else(|| {
                            AppError::Validation(
                                "TESLA_OAUTH_REDIRECT_URI is not configured".into(),
                            )
                        })?;
                    if let Some(ref reg) = query.region_base_url {
                        endpoint_policy::validate_tesla_rest_url(reg, &state.config)?;
                    }
                    (
                        "https://auth.tesla.com/oauth2/v3/authorize".to_owned(),
                        None,
                        cid,
                        redir,
                        query.region_base_url,
                        None,
                    )
                }
            }
            ProviderKind::Volvo => {
                if use_dev {
                    let base = dev_base.unwrap();
                    (
                        format!("{base}/volvo/as/authorization.oauth2"),
                        Some(format!("{base}/volvo/as/token.oauth2")),
                        "odometrix-dev-client".to_owned(),
                        format!(
                            "http://127.0.0.1:{}/v1/providers/volvo/oauth/callback",
                            state.config.port
                        ),
                        Some(format!("{base}/volvo/connected-vehicle/v2")),
                        Some(DEV_VOLVO_VCC_KEY.to_owned()),
                    )
                } else {
                    let cid = state
                        .config
                        .oem_providers
                        .volvo_oauth_client_id
                        .clone()
                        .ok_or_else(|| {
                            AppError::Validation("VOLVO_OAUTH_CLIENT_ID is not configured".into())
                        })?;
                    let redir = state
                        .config
                        .oem_providers
                        .volvo_oauth_redirect_uri
                        .clone()
                        .ok_or_else(|| {
                            AppError::Validation(
                                "VOLVO_OAUTH_REDIRECT_URI is not configured".into(),
                            )
                        })?;
                    (
                        "https://volvoid.eu.volvocars.com/as/authorization.oauth2".to_owned(),
                        None,
                        cid,
                        redir,
                        None,
                        state.config.oem_providers.volvo_vcc_api_key.clone(),
                    )
                }
            }
            _ => unreachable!(),
        };

    let state_token = Uuid::new_v4().to_string();
    let pending = PendingOAuthState {
        user_id: auth.user_id,
        provider: provider_kind.as_str().to_owned(),
        region_base_url,
        token_url,
        vcc_api_key,
        redirect_uri: redirect_uri.clone(),
    };
    let mut conn = state.redis.get_multiplexed_async_connection().await?;
    conn.set_ex::<_, _, ()>(
        format!("provider_oauth:{state_token}"),
        serde_json::to_string(&pending).map_err(|e| AppError::Internal(e.into()))?,
        CONNECT_SESSION_TTL_SECS,
    )
    .await?;

    let encoded_redir = url::form_urlencoded::Serializer::new(String::new())
        .append_pair("client_id", &client_id)
        .append_pair("redirect_uri", &redirect_uri)
        .append_pair("response_type", "code")
        .append_pair("state", &state_token)
        .finish();
    Ok(Json(serde_json::json!({
        "authorize_url": format!("{auth_url}?{encoded_redir}"),
    })))
}

pub(super) async fn oauth_callback(
    State(state): State<AppState>,
    Path(raw_provider): Path<String>,
    Query(query): Query<OAuthCallbackQuery>,
) -> Result<Response, AppError> {
    let provider_kind = parse_provider(&raw_provider)?;
    let mut conn = state.redis.get_multiplexed_async_connection().await?;
    let redis_key = format!("provider_oauth:{}", query.state);
    let raw: Option<String> = conn.get_del(&redis_key).await?;
    let Some(raw) = raw else {
        return Err(AppError::Validation(
            "OAuth state expired or invalid".into(),
        ));
    };
    let pending: PendingOAuthState =
        serde_json::from_str(&raw).map_err(|e| AppError::Internal(e.into()))?;
    if pending.provider != provider_kind.as_str() {
        return Err(AppError::Validation("OAuth provider mismatch".into()));
    }

    let token_url = pending
        .token_url
        .clone()
        .unwrap_or_else(|| match provider_kind {
            ProviderKind::Tesla => {
                "https://fleet-auth.prd.vn.cloud.tesla.com/oauth2/v3/token".to_owned()
            }
            _ => "https://volvoid.eu.volvocars.com/as/token.oauth2".to_owned(),
        });
    let (client_id, client_secret) = match provider_kind {
        ProviderKind::Tesla => (
            state
                .config
                .oem_providers
                .tesla_oauth_client_id
                .as_deref()
                .unwrap_or("odometrix-dev-client"),
            state
                .config
                .oem_providers
                .tesla_oauth_client_secret
                .as_deref(),
        ),
        _ => (
            state
                .config
                .oem_providers
                .volvo_oauth_client_id
                .as_deref()
                .unwrap_or("odometrix-dev-client"),
            state
                .config
                .oem_providers
                .volvo_oauth_client_secret
                .as_deref(),
        ),
    };
    if state.config.is_production() && client_secret.is_none() {
        return Err(AppError::DependencyUnavailable(
            "OAuth client secret is not configured".into(),
        ));
    }
    let form = {
        let mut form_ser = url::form_urlencoded::Serializer::new(String::new());
        form_ser
            .append_pair("grant_type", "authorization_code")
            .append_pair("client_id", client_id)
            .append_pair("code", &query.code)
            .append_pair("redirect_uri", &pending.redirect_uri);
        if let Some(secret) = client_secret.filter(|s| !s.is_empty()) {
            form_ser.append_pair("client_secret", secret);
        }
        form_ser.finish()
    };
    let http_client = reqwest::Client::builder()
        .connect_timeout(std::time::Duration::from_secs(10))
        .timeout(std::time::Duration::from_secs(20))
        .redirect(reqwest::redirect::Policy::none())
        .build()
        .map_err(|e| AppError::Internal(e.into()))?;
    let tok_res = http_client
        .post(&token_url)
        .header(
            reqwest::header::CONTENT_TYPE,
            "application/x-www-form-urlencoded",
        )
        .body(form)
        .send()
        .await
        .map_err(|e| AppError::DependencyUnavailable(e.to_string()))?;
    if !tok_res.status().is_success() {
        return Err(AppError::DependencyUnavailable(
            "OAuth token exchange failed".into(),
        ));
    }
    let tok_json: serde_json::Value = tok_res
        .json()
        .await
        .map_err(|e| AppError::DependencyUnavailable(e.to_string()))?;
    let access_token = tok_json
        .get("access_token")
        .and_then(serde_json::Value::as_str)
        .unwrap_or_default()
        .to_owned();
    let refresh_token = tok_json
        .get("refresh_token")
        .and_then(serde_json::Value::as_str)
        .map(str::to_owned);
    let expires_in = tok_json
        .get("expires_in")
        .and_then(serde_json::Value::as_i64);

    let creds = match provider_kind {
        ProviderKind::Tesla => DecryptedCredentials::Tesla(TeslaCredentials {
            access_token,
            refresh_token: refresh_token.unwrap_or_default(),
            client_id: Some(client_id.to_owned()),
            client_secret: state.config.oem_providers.tesla_oauth_client_secret.clone(),
            region_base_url: pending.region_base_url,
            token_url: pending.token_url,
            fleet_telemetry_ws_url: None,
            poll_interval_secs: state.config.effective_oem_dev_api_base_url().map(|_| 5),
            expires_at: expires_in.map(|s| Utc::now() + Duration::seconds(s)),
        }),
        _ => DecryptedCredentials::Volvo(VolvoCredentials {
            access_token,
            refresh_token,
            vcc_api_key: pending.vcc_api_key.unwrap_or_default(),
            client_id: Some(client_id.to_owned()),
            client_secret: state.config.oem_providers.volvo_oauth_client_secret.clone(),
            api_base_url: pending.region_base_url,
            token_url: pending.token_url,
            sandbox_demo: false,
            poll_interval_secs: state.config.effective_oem_dev_api_base_url().map(|_| 5),
            expires_at: expires_in.map(|s| Utc::now() + Duration::seconds(s)),
        }),
    };

    let registry = ProviderRegistry::with_defaults(&state.config);
    let provider = registry
        .get(provider_kind)
        .ok_or_else(|| AppError::Validation("provider unavailable".into()))?;
    let vehicles = provider
        .discover_vehicles(&creds)
        .await
        .map_err(map_provider_err)?;
    let identity = state
        .age_key
        .parse::<age::x25519::Identity>()
        .map_err(|e| AppError::Internal(anyhow::anyhow!(e)))?;
    let encrypted_credentials =
        encrypt_provider_credentials(&creds, &identity).map_err(map_provider_err)?;
    let session_id = Uuid::new_v4().to_string();
    let cached = CachedDiscoverSession {
        encrypted_credentials,
        vehicles,
    };
    conn.set_ex::<_, _, ()>(
        format!(
            "provider_connect:{}:{}:{}",
            pending.user_id,
            provider_kind.as_str(),
            session_id
        ),
        serde_json::to_string(&cached).map_err(|e| AppError::Internal(e.into()))?,
        CONNECT_SESSION_TTL_SECS,
    )
    .await?;

    let origin = state
        .config
        .allowed_origins
        .first()
        .map(String::as_str)
        .unwrap_or("http://localhost:5173");
    let target = format!(
        "{}/connect?provider={}&connect_session_id={}",
        origin.trim_end_matches('/'),
        provider_kind.as_str(),
        session_id
    );
    Ok(Redirect::temporary(&target).into_response())
}
