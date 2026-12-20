use gloo_net::http::Request;
use serde::{Deserialize, Serialize};

use super::{delete_req, get_json, parse_error, post_empty, post_json, put_json, ApiError};

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct BackupSettings {
    pub enabled: bool,
    pub frequency: String,
    pub run_at: String,
    pub timezone: String,
    pub day_of_week: Option<i16>,
    pub day_of_month: Option<i16>,
    pub retention_count: i32,
    pub local_enabled: bool,
    pub s3_enabled: bool,
    pub target_type: String,
    pub endpoint: String,
    pub region: Option<String>,
    pub bucket: String,
    pub prefix: String,
    pub access_key: Option<String>,
    pub has_secret_key: bool,
    pub updated_at: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
pub struct UpdateBackupSettingsRequest {
    pub enabled: bool,
    pub frequency: String,
    pub run_at: String,
    pub timezone: String,
    pub day_of_week: Option<i16>,
    pub day_of_month: Option<i16>,
    pub retention_count: i32,
    pub local_enabled: bool,
    pub s3_enabled: bool,
    pub target_type: String,
    pub endpoint: String,
    pub region: Option<String>,
    pub bucket: String,
    pub prefix: String,
    pub access_key: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub secret_key: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub clear_secret_key: Option<bool>,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct BackupRunItem {
    pub id: String,
    pub trigger: String,
    pub status: String,
    pub phase: String,
    pub progress_percent: i16,
    pub started_at: Option<String>,
    pub completed_at: Option<String>,
    pub error_message: Option<String>,
    pub created_at: String,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct BackupArtifactItem {
    pub id: String,
    pub run_id: Option<String>,
    pub storage_type: String,
    pub file_name: String,
    pub storage_path: String,
    pub size_bytes: i64,
    pub checksum_sha256: String,
    pub manifest: serde_json::Value,
    pub created_at: String,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct BackupRuntimeReadiness {
    pub pg_dump_available: bool,
    pub run_now_allowed: bool,
    pub restore_automation_available: bool,
    pub restore_automation_reason: Option<String>,
    pub reason: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct BackupOverviewResponse {
    pub settings: BackupSettings,
    pub recent_runs: Vec<BackupRunItem>,
    pub artifacts: Vec<BackupArtifactItem>,
    pub next_run_at: Option<String>,
    pub runtime_readiness: BackupRuntimeReadiness,
    pub s3_catalog_error: Option<String>,
}

pub async fn fetch_backups_overview(
    base: &str,
    token: &str,
) -> Result<BackupOverviewResponse, ApiError> {
    get_json(base, token, "/v1/admin/backups", "Backups overview failed").await
}

pub async fn save_backup_settings(
    base: &str,
    token: &str,
    req: &UpdateBackupSettingsRequest,
) -> Result<BackupSettings, ApiError> {
    put_json(
        base,
        token,
        "/v1/admin/backups/settings",
        req,
        "Save backup settings failed",
    )
    .await
}

pub async fn run_backup_now(base: &str, token: &str) -> Result<(), ApiError> {
    post_empty(base, token, "/v1/admin/backups/run", "Run backup failed")
        .await
        .map(|_| ())
}

pub async fn test_s3_connection(base: &str, token: &str) -> Result<serde_json::Value, ApiError> {
    post_json(
        base,
        token,
        "/v1/admin/backups/s3/test",
        &serde_json::json!({}),
        "S3 connection test failed",
    )
    .await
}

pub async fn delete_uploaded_artifact(
    base: &str,
    token: &str,
    artifact_id: &str,
) -> Result<(), ApiError> {
    let path = format!("/v1/admin/backups/imports/{artifact_id}");
    delete_req(base, token, &path, "Delete artifact failed").await
}

pub async fn preflight_restore(
    base: &str,
    token: &str,
    artifact_id: &str,
) -> Result<serde_json::Value, ApiError> {
    post_json(
        base,
        token,
        "/v1/admin/backups/restores/preflight",
        &serde_json::json!({ "artifact_id": artifact_id }),
        "Restore preflight failed",
    )
    .await
}

pub async fn start_restore(
    base: &str,
    token: &str,
    artifact_id: &str,
    confirmation_phrase: &str,
    plan_id: &str,
    package_checksum_sha256: &str,
) -> Result<serde_json::Value, ApiError> {
    post_json(
        base,
        token,
        "/v1/admin/backups/restores",
        &serde_json::json!({
            "artifact_id": artifact_id,
            "confirmation_phrase": confirmation_phrase,
            "plan_id": plan_id,
            "package_checksum_sha256": package_checksum_sha256,
        }),
        "Start restore failed",
    )
    .await
}

pub async fn download_artifact_bytes(
    base: &str,
    token: &str,
    artifact_id: &str,
) -> Result<Vec<u8>, ApiError> {
    let url = format!("{base}/v1/admin/backups/artifacts/{artifact_id}/download");
    let resp = Request::get(&url)
        .header("Authorization", &format!("Bearer {token}"))
        .send()
        .await
        .map_err(|e| ApiError {
            status: 0,
            message: e.to_string(),
        })?;
    if !resp.ok() {
        return Err(parse_error(resp, "Download artifact failed").await);
    }
    resp.binary().await.map_err(|e| ApiError {
        status: 0,
        message: e.to_string(),
    })
}
