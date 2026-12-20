use gloo_net::http::Request;
use serde::{Deserialize, Serialize};

use super::{fleet::MaintenanceJobItem, get_json, post_empty, post_json, put_json, ApiError};

#[derive(Debug, Clone, Deserialize)]
pub struct TimezoneResponse {
    pub timezone: String,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct UpdateCheckSettings {
    pub enabled: bool,
    pub frequency: String,
}

#[derive(Debug, Clone, Deserialize)]
pub struct EffectiveBool {
    pub value: bool,
}

#[derive(Debug, Clone, Deserialize)]
pub struct EffectiveOptString {
    pub value: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct EffectiveString {
    pub value: String,
}

#[derive(Debug, Clone, Deserialize)]
pub struct SecretStatus {
    pub configured: bool,
}

#[derive(Debug, Clone, Deserialize)]
pub struct OidcSettingsResponse {
    pub oidc_enabled: EffectiveBool,
    pub password_login_enabled: EffectiveBool,
    pub issuer_url: EffectiveOptString,
    pub public_base_url: EffectiveOptString,
    pub client_id: EffectiveOptString,
    pub client_secret: SecretStatus,
    pub button_label: EffectiveString,
    pub auto_signup: EffectiveBool,
    pub auto_link_verified_email: EffectiveBool,
    pub callback_url: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
pub struct UpdateOidcSettingsRequest {
    pub oidc_enabled: bool,
    pub password_login_enabled: bool,
    pub issuer_url: Option<String>,
    pub public_base_url: Option<String>,
    pub client_id: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub client_secret: Option<String>,
    pub button_label: String,
    pub auto_signup: bool,
    pub auto_link_verified_email: bool,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct SaasAuthSettings {
    pub saas_open_signup: bool,
    pub email_verification_required: bool,
    pub smtp_configured: bool,
}

#[derive(Debug, Clone, Serialize)]
pub struct UpdateSaasAuthRequest {
    pub saas_open_signup: bool,
    pub email_verification_required: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct ExternalConnectionItem {
    pub id: String,
    pub name: String,
    pub purpose: String,
    pub editable: bool,
    pub enabled: bool,
    pub mode: String,
    pub endpoint: Option<String>,
    #[serde(default)]
    pub weather_precision: Option<String>,
    #[serde(default)]
    pub forecast_url: Option<String>,
    #[serde(default)]
    pub archive_url: Option<String>,
    #[serde(default)]
    pub base_url: Option<String>,
    #[serde(default)]
    pub private_network_allowlist: Vec<String>,
    #[serde(default)]
    pub last_error: Option<String>,
    #[serde(default)]
    pub request_count_today: i64,
}

#[derive(Debug, Clone, Deserialize)]
pub struct ExternalConnectionsResponse {
    pub connections: Vec<ExternalConnectionItem>,
}

#[derive(Debug, Clone, Serialize, Default)]
pub struct UpdateExternalConnectionRequest {
    pub enabled: bool,
    pub mode: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub weather_precision: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub forecast_url: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub archive_url: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub base_url: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub private_network_allowlist: Option<Vec<String>>,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct AppVersionResponse {
    #[serde(default)]
    pub version: Option<String>,
    #[serde(default)]
    pub build_version: Option<String>,
    #[serde(default)]
    pub commit: Option<String>,
}

pub async fn fetch_health(base: &str) -> Result<String, ApiError> {
    let url = format!("{base}/health");
    let resp = Request::get(&url).send().await.map_err(|e| ApiError {
        status: 0,
        message: e.to_string(),
    })?;
    let status = resp.status();
    let text = resp.text().await.unwrap_or_default();
    if !resp.ok() {
        return Err(ApiError {
            status,
            message: format!("Health check failed: {text} (HTTP {status})"),
        });
    }
    Ok(text)
}

pub async fn fetch_app_version(base: &str, token: &str) -> Result<AppVersionResponse, ApiError> {
    get_json(base, token, "/v1/app/version", "App version failed").await
}

pub async fn fetch_saas_auth(base: &str, token: &str) -> Result<SaasAuthSettings, ApiError> {
    get_json(base, token, "/v1/admin/auth/saas", "Auth settings failed").await
}

pub async fn save_saas_auth(
    base: &str,
    token: &str,
    req: &UpdateSaasAuthRequest,
) -> Result<SaasAuthSettings, ApiError> {
    put_json(
        base,
        token,
        "/v1/admin/auth/saas",
        req,
        "Save auth settings failed",
    )
    .await
}

pub async fn fetch_oidc_settings(
    base: &str,
    token: &str,
) -> Result<OidcSettingsResponse, ApiError> {
    get_json(
        base,
        token,
        "/v1/settings/authentication",
        "OIDC settings failed",
    )
    .await
}

pub async fn save_oidc_settings(
    base: &str,
    token: &str,
    req: &UpdateOidcSettingsRequest,
) -> Result<OidcSettingsResponse, ApiError> {
    put_json(
        base,
        token,
        "/v1/settings/authentication",
        req,
        "Save OIDC failed",
    )
    .await
}

pub async fn test_oidc_settings(base: &str, token: &str) -> Result<serde_json::Value, ApiError> {
    post_json(
        base,
        token,
        "/v1/settings/authentication/test",
        &serde_json::json!({}),
        "OIDC test failed",
    )
    .await
}

pub async fn fetch_timezone(base: &str, token: &str) -> Result<String, ApiError> {
    let data: TimezoneResponse =
        get_json(base, token, "/v1/settings/timezone", "Timezone failed").await?;
    Ok(data.timezone)
}

pub async fn save_timezone(base: &str, token: &str, timezone: &str) -> Result<String, ApiError> {
    let data: TimezoneResponse = put_json(
        base,
        token,
        "/v1/settings/timezone",
        &serde_json::json!({ "timezone": timezone }),
        "Save timezone failed",
    )
    .await?;
    Ok(data.timezone)
}

pub async fn fetch_update_check(base: &str, token: &str) -> Result<UpdateCheckSettings, ApiError> {
    get_json(
        base,
        token,
        "/v1/settings/update-check",
        "Update check failed",
    )
    .await
}

pub async fn save_update_check(
    base: &str,
    token: &str,
    req: &UpdateCheckSettings,
) -> Result<UpdateCheckSettings, ApiError> {
    put_json(
        base,
        token,
        "/v1/settings/update-check",
        req,
        "Save update check failed",
    )
    .await
}

pub async fn fetch_external_connections(
    base: &str,
    token: &str,
) -> Result<Vec<ExternalConnectionItem>, ApiError> {
    let data: ExternalConnectionsResponse = get_json(
        base,
        token,
        "/v1/settings/external-connections",
        "External connections failed",
    )
    .await?;
    Ok(data.connections)
}

pub async fn update_external_connection(
    base: &str,
    token: &str,
    id: &str,
    req: &UpdateExternalConnectionRequest,
) -> Result<Vec<ExternalConnectionItem>, ApiError> {
    let path = format!("/v1/settings/external-connections/{id}");
    let data: ExternalConnectionsResponse =
        put_json(base, token, &path, req, "Update connection failed").await?;
    Ok(data.connections)
}

pub async fn external_connection_action(
    base: &str,
    token: &str,
    path_suffix: &str,
) -> Result<String, ApiError> {
    let path = format!("/v1/settings/external-connections{path_suffix}");
    post_empty(base, token, &path, "Connection action failed").await
}

pub async fn fetch_maintenance_jobs(
    base: &str,
    token: &str,
) -> Result<Vec<MaintenanceJobItem>, ApiError> {
    get_json(
        base,
        token,
        "/v1/maintenance-jobs",
        "Maintenance jobs failed",
    )
    .await
}

pub async fn run_maintenance_job(base: &str, token: &str, kind: &str) -> Result<(), ApiError> {
    let path = format!("/v1/maintenance-jobs/{kind}");
    post_empty(base, token, &path, "Run job failed")
        .await
        .map(|_| ())
}
