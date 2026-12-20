use serde::{Deserialize, Serialize};

use super::{
    delete_req, get_json, post_json, users::urlencoding_simple, users::AuditEventItem, ApiError,
};

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct SecurityStatusResponse {
    pub cryptographic_key_source: String,
    pub database_key_shared_fate: bool,
    pub setup_proof_available: bool,
    pub security_event_retention_days: i32,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct AuditEventsResponse {
    pub events: Vec<AuditEventItem>,
    pub total: i64,
    pub limit: i64,
    pub offset: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct ApiKeyRecord {
    pub id: String,
    pub vehicle_id: String,
    pub name: String,
    pub access_level: String,
    pub created_at: String,
    pub last_used_at: Option<String>,
    pub expires_at: Option<String>,
    pub revoked_at: Option<String>,
    pub expiry_state: String,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct CreateApiKeyResponse {
    pub key: String,
    pub record: ApiKeyRecord,
}

#[derive(Debug, Clone, Serialize)]
pub struct CreateApiKeyRequest {
    pub vehicle_id: String,
    pub name: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub expires_in_days: Option<i32>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct ApiKeysListResponse {
    #[serde(alias = "api_keys")]
    pub keys: Vec<ApiKeyRecord>,
}

pub async fn fetch_security_status(
    base: &str,
    token: &str,
) -> Result<SecurityStatusResponse, ApiError> {
    get_json(
        base,
        token,
        "/v1/admin/security/status",
        "Security status failed",
    )
    .await
}

pub async fn fetch_audit_events(
    base: &str,
    token: &str,
    event: &str,
    target: &str,
    limit: i64,
    offset: i64,
) -> Result<AuditEventsResponse, ApiError> {
    let ev = urlencoding_simple(event);
    let tg = urlencoding_simple(target);
    let path =
        format!("/v1/admin/audit-events?event={ev}&target={tg}&limit={limit}&offset={offset}");
    get_json(base, token, &path, "Audit events failed").await
}

pub async fn fetch_api_keys(base: &str, token: &str) -> Result<Vec<ApiKeyRecord>, ApiError> {
    let val: serde_json::Value = get_json(base, token, "/v1/api-keys", "API keys failed").await?;
    if let Ok(list) = serde_json::from_value::<ApiKeysListResponse>(val.clone()) {
        return Ok(list.keys);
    }
    if let Ok(vec) = serde_json::from_value::<Vec<ApiKeyRecord>>(val) {
        return Ok(vec);
    }
    Ok(Vec::new())
}

pub async fn create_api_key(
    base: &str,
    token: &str,
    req: &CreateApiKeyRequest,
) -> Result<CreateApiKeyResponse, ApiError> {
    post_json(base, token, "/v1/api-keys", req, "Create API key failed").await
}

pub async fn rotate_api_key(
    base: &str,
    token: &str,
    key_id: &str,
) -> Result<CreateApiKeyResponse, ApiError> {
    let path = format!("/v1/api-keys/{key_id}/rotate");
    post_json(
        base,
        token,
        &path,
        &serde_json::json!({}),
        "Rotate API key failed",
    )
    .await
}

pub async fn revoke_api_key(base: &str, token: &str, key_id: &str) -> Result<(), ApiError> {
    let path = format!("/v1/api-keys/{key_id}");
    delete_req(base, token, &path, "Revoke API key failed").await
}

pub async fn fetch_admin_api_catalog(
    base: &str,
    token: &str,
) -> Result<serde_json::Value, ApiError> {
    get_json(base, token, "/v1/admin/api/catalog", "API catalog failed").await
}
