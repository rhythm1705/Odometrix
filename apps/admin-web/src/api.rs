use gloo_net::http::Request;
use serde::{Deserialize, Serialize};

const DEFAULT_STAGING_URL: &str = "https://odometrix-staging.up.railway.app";
const STORAGE_API_BASE: &str = "odometrix_admin_api_base";

pub fn is_local_origin() -> bool {
    web_sys::window()
        .and_then(|w| w.location().hostname().ok())
        .map(|h| h == "127.0.0.1" || h == "localhost")
        .unwrap_or(false)
}

pub fn default_api_base() -> String {
    if let Some(window) = web_sys::window() {
        let is_local = window
            .location()
            .hostname()
            .map(|h| h == "127.0.0.1" || h == "localhost")
            .unwrap_or(false);
        if !is_local {
            if let Ok(origin) = window.location().origin() {
                return origin.trim_end_matches('/').to_owned();
            }
        }
        if let Ok(Some(storage)) = window.local_storage() {
            if let Ok(Some(saved)) = storage.get_item(STORAGE_API_BASE) {
                let trimmed = saved.trim().trim_end_matches('/').to_owned();
                if !trimmed.is_empty() {
                    return trimmed;
                }
            }
        }
    }
    DEFAULT_STAGING_URL.to_owned()
}

pub fn environment_badge(base: &str) -> (&'static str, &'static str) {
    let lower = base.to_ascii_lowercase();
    if lower.contains("odometrix-staging") || lower.contains("staging") {
        ("STAGING", "badge warn")
    } else if lower.contains("odometrix-production") || lower.contains("odometrix.app") {
        ("PRODUCTION", "badge ok")
    } else {
        ("CUSTOM / LOCAL", "badge")
    }
}

pub fn save_api_base(base: &str) {
    if !is_local_origin() {
        return;
    }
    if let Some(window) = web_sys::window() {
        if let Ok(Some(storage)) = window.local_storage() {
            let _ = storage.set_item(STORAGE_API_BASE, base.trim().trim_end_matches('/'));
        }
    }
}

fn encode_query_component(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    for b in input.bytes() {
        match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                out.push(b as char);
            }
            _ => out.push_str(&format!("%{b:02X}")),
        }
    }
    out
}

async fn read_error_message(resp: &gloo_net::http::Response, fallback_prefix: &str) -> String {
    let status = resp.status();
    if let Ok(body) = resp.json::<serde_json::Value>().await {
        if let Some(msg) = body
            .get("error")
            .and_then(|e| e.get("message"))
            .and_then(serde_json::Value::as_str)
            .or_else(|| body.get("message").and_then(serde_json::Value::as_str))
        {
            if !msg.trim().is_empty() {
                return format!("{fallback_prefix} (HTTP {status}): {msg}");
            }
        }
    }
    format!("{fallback_prefix} (HTTP {status})")
}

#[derive(Debug, Clone, Deserialize)]
pub struct LoginResponse {
    pub access_token: String,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct MeResponse {
    #[serde(alias = "user_id")]
    pub id: String,
    pub email: String,
    pub role: String,
}

#[derive(Debug, Clone, Deserialize)]
pub struct ProviderCount {
    pub provider: String,
    pub count: i64,
}

#[derive(Debug, Clone, Deserialize)]
pub struct AuditEventItem {
    pub event: String,
    pub target: Option<String>,
    pub outcome: String,
    pub created_at: String,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct AdminOverviewResponse {
    pub total_users: i64,
    pub active_users: i64,
    pub disabled_users: i64,
    pub total_vehicles: i64,
    pub vehicles_by_provider: Vec<ProviderCount>,
    pub saas_open_signup: bool,
    pub recent_audit_events: Vec<AuditEventItem>,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct AdminUserItem {
    pub id: String,
    pub email: String,
    pub role: String,
    pub is_disabled: bool,
    #[serde(default)]
    pub plan_tier: Option<String>,
    #[serde(default)]
    pub max_vehicles: Option<i32>,
    #[serde(default)]
    pub signup_source: Option<String>,
    pub vehicle_count: i32,
}

#[derive(Debug, Clone, Deserialize)]
pub struct AdminUsersResponse {
    pub users: Vec<AdminUserItem>,
}

#[derive(Debug, Clone, Serialize)]
pub struct UpdateUserRequest {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub role: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub is_disabled: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub plan_tier: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub max_vehicles: Option<i32>,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct AccountInvitationItem {
    pub id: String,
    pub invitee_email: String,
    pub auth_methods: Option<String>,
    pub expires_at: String,
    pub accepted_at: Option<String>,
    pub revoked_at: Option<String>,
    pub created_at: String,
}

#[derive(Debug, Clone, Deserialize)]
pub struct AccountInvitationsResponse {
    pub invitations: Vec<AccountInvitationItem>,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct SecurityStatusResponse {
    pub cryptographic_key_source: String,
    pub database_key_shared_fate: bool,
    pub setup_proof_available: bool,
    pub security_event_retention_days: i32,
}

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
}

#[derive(Debug, Clone, Deserialize)]
pub struct ExternalConnectionsResponse {
    pub connections: Vec<ExternalConnectionItem>,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct MaintenanceJobItem {
    pub kind: String,
    pub title: String,
    pub status: String,
    pub detail: Option<String>,
    pub updated_at: Option<String>,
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
pub struct ImportJobItem {
    pub id: String,
    pub target_email: String,
    pub status: String,
    pub summary: serde_json::Value,
    pub error_message: Option<String>,
    pub created_at: String,
}

#[derive(Debug, Clone, Deserialize)]
pub struct ImportJobsResponse {
    pub jobs: Vec<ImportJobItem>,
}

pub async fn login(base: &str, email: &str, password: &str) -> Result<String, String> {
    let url = format!("{base}/v1/auth/login");
    let body = serde_json::json!({ "email": email, "password": password });
    let resp = Request::post(&url)
        .credentials(web_sys::RequestCredentials::Include)
        .json(&body)
        .map_err(|e| e.to_string())?
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(read_error_message(&resp, "Login failed").await);
    }
    let data: LoginResponse = resp.json().await.map_err(|e| e.to_string())?;
    Ok(data.access_token)
}

pub async fn bootstrap_session(base: &str) -> Result<Option<String>, String> {
    let url = format!("{base}/v1/auth/bootstrap");
    let resp = Request::post(&url)
        .credentials(web_sys::RequestCredentials::Include)
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if resp.status() == 204 {
        return Ok(None);
    }
    if !resp.ok() {
        return Ok(None);
    }
    let data: LoginResponse = resp.json().await.map_err(|e| e.to_string())?;
    Ok(Some(data.access_token))
}

#[allow(dead_code)]
pub async fn refresh_session(base: &str) -> Result<String, String> {
    let url = format!("{base}/v1/auth/refresh");
    let resp = Request::post(&url)
        .credentials(web_sys::RequestCredentials::Include)
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(read_error_message(&resp, "Session refresh failed").await);
    }
    let data: LoginResponse = resp.json().await.map_err(|e| e.to_string())?;
    Ok(data.access_token)
}

pub async fn logout(base: &str, token: Option<&str>) {
    let mut docs_req = Request::delete(&format!("{base}/v1/admin/docs-session"))
        .credentials(web_sys::RequestCredentials::Include);
    if let Some(tok) = token.filter(|t| !t.is_empty()) {
        docs_req = docs_req.header("Authorization", &format!("Bearer {tok}"));
    }
    let _ = docs_req.send().await;
    let _ = Request::post(&format!("{base}/v1/auth/logout"))
        .credentials(web_sys::RequestCredentials::Include)
        .send()
        .await;
}

pub async fn fetch_me(base: &str, token: &str) -> Result<MeResponse, String> {
    let url = format!("{base}/v1/auth/me");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(read_error_message(&resp, "Session check failed").await);
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn fetch_overview(base: &str, token: &str) -> Result<AdminOverviewResponse, String> {
    let url = format!("{base}/v1/admin/overview");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(read_error_message(&resp, "Overview failed").await);
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn fetch_users(
    base: &str,
    token: &str,
    search: &str,
) -> Result<Vec<AdminUserItem>, String> {
    let encoded = encode_query_component(search.trim());
    let url = format!("{base}/v1/admin/users?search={encoded}");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(read_error_message(&resp, "Users failed").await);
    }
    let data: AdminUsersResponse = resp.json().await.map_err(|e| e.to_string())?;
    Ok(data.users)
}

pub async fn update_user(
    base: &str,
    token: &str,
    user_id: &str,
    req: &UpdateUserRequest,
) -> Result<(), String> {
    let url = format!("{base}/v1/admin/users/{user_id}");
    let resp = Request::patch(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .json(req)
        .map_err(|e| e.to_string())?
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Update failed (HTTP {})", resp.status()));
    }
    Ok(())
}

pub async fn fetch_saas_auth(base: &str, token: &str) -> Result<SaasAuthSettings, String> {
    let url = format!("{base}/v1/admin/auth/saas");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Auth settings failed (HTTP {})", resp.status()));
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn save_saas_auth(
    base: &str,
    token: &str,
    req: &UpdateSaasAuthRequest,
) -> Result<SaasAuthSettings, String> {
    let url = format!("{base}/v1/admin/auth/saas");
    let resp = Request::put(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .json(req)
        .map_err(|e| e.to_string())?
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!(
            "Save auth settings failed (HTTP {})",
            resp.status()
        ));
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn run_riviamigo_import(
    base: &str,
    token: &str,
    user_id: &str,
    bundle_json: &str,
) -> Result<serde_json::Value, String> {
    let parsed: serde_json::Value =
        serde_json::from_str(bundle_json).map_err(|e| format!("Invalid JSON bundle: {e}"))?;
    let url = format!("{base}/v1/admin/users/{user_id}/import-riviamigo");
    let resp = Request::post(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .json(&parsed)
        .map_err(|e| e.to_string())?
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Import failed (HTTP {})", resp.status()));
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn fetch_import_jobs(base: &str, token: &str) -> Result<Vec<ImportJobItem>, String> {
    let url = format!("{base}/v1/admin/imports");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Fetch imports failed (HTTP {})", resp.status()));
    }
    let data: ImportJobsResponse = resp.json().await.map_err(|e| e.to_string())?;
    Ok(data.jobs)
}

pub async fn init_docs_session(base: &str, token: &str) -> Result<(), String> {
    let url = format!("{base}/v1/admin/docs-session");
    let resp = Request::post(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .credentials(web_sys::RequestCredentials::Include)
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Docs auth failed (HTTP {})", resp.status()));
    }
    Ok(())
}

pub async fn delete_user(base: &str, token: &str, user_id: &str) -> Result<(), String> {
    let url = format!("{base}/v1/admin/users/{user_id}");
    let resp = Request::delete(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Delete user failed (HTTP {})", resp.status()));
    }
    Ok(())
}

pub async fn fetch_invitations(
    base: &str,
    token: &str,
) -> Result<Vec<AccountInvitationItem>, String> {
    let url = format!("{base}/v1/admin/account-invitations");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Invitations failed (HTTP {})", resp.status()));
    }
    let data: AccountInvitationsResponse = resp.json().await.map_err(|e| e.to_string())?;
    Ok(data.invitations)
}

pub async fn create_invitation(
    base: &str,
    token: &str,
    email: &str,
) -> Result<serde_json::Value, String> {
    let url = format!("{base}/v1/admin/account-invitations");
    let body = serde_json::json!({ "email": email });
    let resp = Request::post(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .json(&body)
        .map_err(|e| e.to_string())?
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Create invitation failed (HTTP {})", resp.status()));
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn revoke_invitation(base: &str, token: &str, invite_id: &str) -> Result<(), String> {
    let url = format!("{base}/v1/admin/account-invitations/{invite_id}");
    let resp = Request::delete(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Revoke invitation failed (HTTP {})", resp.status()));
    }
    Ok(())
}

pub async fn fetch_security_status(
    base: &str,
    token: &str,
) -> Result<SecurityStatusResponse, String> {
    let url = format!("{base}/v1/admin/security/status");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Security status failed (HTTP {})", resp.status()));
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn fetch_stewardship(base: &str, token: &str) -> Result<serde_json::Value, String> {
    let url = format!("{base}/v1/admin/rivian/stewardship");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Stewardship failed (HTTP {})", resp.status()));
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn fetch_oidc_settings(base: &str, token: &str) -> Result<OidcSettingsResponse, String> {
    let url = format!("{base}/v1/settings/authentication");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("OIDC settings failed (HTTP {})", resp.status()));
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn save_oidc_settings(
    base: &str,
    token: &str,
    req: &UpdateOidcSettingsRequest,
) -> Result<OidcSettingsResponse, String> {
    let url = format!("{base}/v1/settings/authentication");
    let resp = Request::put(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .json(req)
        .map_err(|e| e.to_string())?
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Save OIDC failed (HTTP {})", resp.status()));
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn test_oidc_settings(base: &str, token: &str) -> Result<serde_json::Value, String> {
    let url = format!("{base}/v1/settings/authentication/test");
    let resp = Request::post(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("OIDC test failed (HTTP {})", resp.status()));
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn fetch_timezone(base: &str, token: &str) -> Result<String, String> {
    let url = format!("{base}/v1/settings/timezone");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Timezone failed (HTTP {})", resp.status()));
    }
    let data: TimezoneResponse = resp.json().await.map_err(|e| e.to_string())?;
    Ok(data.timezone)
}

pub async fn save_timezone(base: &str, token: &str, timezone: &str) -> Result<String, String> {
    let url = format!("{base}/v1/settings/timezone");
    let body = serde_json::json!({ "timezone": timezone });
    let resp = Request::put(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .json(&body)
        .map_err(|e| e.to_string())?
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Save timezone failed (HTTP {})", resp.status()));
    }
    let data: TimezoneResponse = resp.json().await.map_err(|e| e.to_string())?;
    Ok(data.timezone)
}

pub async fn fetch_update_check(base: &str, token: &str) -> Result<UpdateCheckSettings, String> {
    let url = format!("{base}/v1/settings/update-check");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Update check failed (HTTP {})", resp.status()));
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn save_update_check(
    base: &str,
    token: &str,
    req: &UpdateCheckSettings,
) -> Result<UpdateCheckSettings, String> {
    let url = format!("{base}/v1/settings/update-check");
    let resp = Request::put(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .json(req)
        .map_err(|e| e.to_string())?
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Save update check failed (HTTP {})", resp.status()));
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn fetch_external_connections(
    base: &str,
    token: &str,
) -> Result<Vec<ExternalConnectionItem>, String> {
    let url = format!("{base}/v1/settings/external-connections");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!(
            "External connections failed (HTTP {})",
            resp.status()
        ));
    }
    let data: ExternalConnectionsResponse = resp.json().await.map_err(|e| e.to_string())?;
    Ok(data.connections)
}

pub async fn external_connection_action(
    base: &str,
    token: &str,
    path_suffix: &str,
) -> Result<String, String> {
    let url = format!("{base}/v1/settings/external-connections{path_suffix}");
    let resp = Request::post(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Connection action failed (HTTP {})", resp.status()));
    }
    Ok(resp.text().await.unwrap_or_else(|_| "OK".into()))
}

pub async fn fetch_maintenance_jobs(
    base: &str,
    token: &str,
) -> Result<Vec<MaintenanceJobItem>, String> {
    let url = format!("{base}/v1/maintenance-jobs");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Maintenance jobs failed (HTTP {})", resp.status()));
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn run_maintenance_job(base: &str, token: &str, kind: &str) -> Result<(), String> {
    let url = format!("{base}/v1/maintenance-jobs/{kind}");
    let resp = Request::post(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Run job failed (HTTP {})", resp.status()));
    }
    Ok(())
}

pub async fn fetch_backups_overview(base: &str, token: &str) -> Result<serde_json::Value, String> {
    let url = format!("{base}/v1/admin/backups");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Backups overview failed (HTTP {})", resp.status()));
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn run_backup_now(base: &str, token: &str) -> Result<(), String> {
    let url = format!("{base}/v1/admin/backups/run");
    let resp = Request::post(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Run backup failed (HTTP {})", resp.status()));
    }
    Ok(())
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct DemoUserInfo {
    pub id: String,
    pub email: String,
    pub enrolled_count: usize,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct DemoFleetVehicle {
    pub vin: String,
    pub provider: String,
    pub display_name: String,
    pub model: String,
    pub year: i32,
    pub powertrain: String,
    pub scenario: String,
    pub fault: serde_json::Value,
    pub is_online: bool,
    pub soc_pct: f64,
    pub fuel_pct: Option<f64>,
    pub range_mi: f64,
    pub odometer_mi: f64,
    pub speed_mph: f64,
    pub power_kw: f64,
    pub doors_locked: bool,
    pub frunk_open: bool,
    pub liftgate_open: bool,
    pub tailgate_open: bool,
    pub has_liftgate: bool,
    pub has_tailgate: bool,
    pub has_fuel_tank: bool,
    pub low_tire_pressure: bool,
    pub odometrix_vehicle_id: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct DemoFleetStatusResponse {
    pub enabled: bool,
    pub emulator_reachable: bool,
    pub emulator_base_url: Option<String>,
    pub tick_seq: Option<u64>,
    pub demo_user: Option<DemoUserInfo>,
    pub default_email: Option<String>,
    pub vehicles: Vec<DemoFleetVehicle>,
}

#[derive(Debug, Clone, Serialize)]
pub struct ProvisionDemoFleetRequest {
    pub email: String,
    pub password: String,
}

pub async fn fetch_demo_fleet_status(
    base: &str,
    token: &str,
) -> Result<DemoFleetStatusResponse, String> {
    let url = format!("{base}/v1/admin/demo-fleet/status");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Demo fleet status failed (HTTP {})", resp.status()));
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn provision_demo_fleet(
    base: &str,
    token: &str,
    email: &str,
    password: &str,
) -> Result<serde_json::Value, String> {
    let url = format!("{base}/v1/admin/demo-fleet/provision");
    let req = ProvisionDemoFleetRequest {
        email: email.to_owned(),
        password: password.to_owned(),
    };
    let resp = Request::post(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .json(&req)
        .map_err(|e| e.to_string())?
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Provision failed (HTTP {})", resp.status()));
    }
    resp.json().await.map_err(|e| e.to_string())
}

pub async fn demo_fleet_post(
    base: &str,
    token: &str,
    path: &str,
    body: serde_json::Value,
) -> Result<serde_json::Value, String> {
    let url = format!("{base}{path}");
    let resp = Request::post(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .json(&body)
        .map_err(|e| e.to_string())?
        .send()
        .await
        .map_err(|e| e.to_string())?;
    if !resp.ok() {
        return Err(format!("Demo fleet action failed (HTTP {})", resp.status()));
    }
    resp.json().await.map_err(|e| e.to_string())
}
