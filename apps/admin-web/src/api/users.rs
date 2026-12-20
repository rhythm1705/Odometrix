use serde::{Deserialize, Serialize};

use super::{delete_req, get_json, patch_json, post_json, ApiError};

#[derive(Debug, Clone, Deserialize)]
pub struct ProviderCount {
    pub provider: String,
    pub count: i64,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct AuditEventItem {
    pub event: String,
    pub actor_user_id: Option<String>,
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
pub struct UserMembershipItem {
    pub vehicle_id: String,
    pub role: String,
    pub is_default: bool,
    pub created_at: String,
    pub model: String,
    pub display_name: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct UserVehicleInviteItem {
    pub id: String,
    pub vehicle_id: String,
    pub vehicle_name: String,
    pub invitee_email: String,
    pub role: String,
    pub expires_at: String,
    pub accepted_at: Option<String>,
    pub revoked_at: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct UserDetailUser {
    pub id: String,
    pub email: String,
    pub role: String,
    pub is_disabled: bool,
    pub created_at: String,
    pub updated_at: String,
}

#[derive(Debug, Clone, Deserialize)]
pub struct UserDetailResponse {
    pub user: UserDetailUser,
    pub memberships: Vec<UserMembershipItem>,
    pub invites: Vec<UserVehicleInviteItem>,
}

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct AccountInvitationItem {
    pub id: String,
    pub invitee_email: String,
    pub auth_methods: Option<String>,
    #[serde(default)]
    pub vehicle_names: Vec<String>,
    pub expires_at: String,
    pub accepted_at: Option<String>,
    pub revoked_at: Option<String>,
    pub created_at: String,
}

#[derive(Debug, Clone, Deserialize)]
pub struct AccountInvitationsResponse {
    pub invitations: Vec<AccountInvitationItem>,
}

#[derive(Debug, Clone, Serialize)]
pub struct CreateInvitationRequest {
    pub email: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub vehicle_ids: Option<Vec<String>>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub expires_in_days: Option<i32>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub auth_methods: Option<String>,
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

pub async fn fetch_overview(base: &str, token: &str) -> Result<AdminOverviewResponse, ApiError> {
    get_json(base, token, "/v1/admin/overview", "Overview failed").await
}

pub async fn fetch_users(
    base: &str,
    token: &str,
    search: &str,
) -> Result<Vec<AdminUserItem>, ApiError> {
    let encoded = urlencoding_simple(search);
    let path = format!("/v1/admin/users?search={encoded}");
    let data: AdminUsersResponse = get_json(base, token, &path, "Users failed").await?;
    Ok(data.users)
}

pub async fn fetch_user_detail(
    base: &str,
    token: &str,
    user_id: &str,
) -> Result<UserDetailResponse, ApiError> {
    let path = format!("/v1/admin/users/{user_id}/detail");
    get_json(base, token, &path, "User detail failed").await
}

pub async fn update_user(
    base: &str,
    token: &str,
    user_id: &str,
    req: &UpdateUserRequest,
) -> Result<(), ApiError> {
    let path = format!("/v1/admin/users/{user_id}");
    patch_json(base, token, &path, req, "Update user failed").await
}

pub async fn delete_user(base: &str, token: &str, user_id: &str) -> Result<(), ApiError> {
    let path = format!("/v1/admin/users/{user_id}");
    delete_req(base, token, &path, "Delete user failed").await
}

pub async fn grant_user_membership(
    base: &str,
    token: &str,
    user_id: &str,
    vehicle_id: &str,
    role: &str,
) -> Result<serde_json::Value, ApiError> {
    let path = format!("/v1/admin/users/{user_id}/vehicles/{vehicle_id}");
    post_json(
        base,
        token,
        &path,
        &serde_json::json!({ "role": role }),
        "Grant membership failed",
    )
    .await
}

pub async fn update_user_membership(
    base: &str,
    token: &str,
    user_id: &str,
    vehicle_id: &str,
    role: &str,
) -> Result<(), ApiError> {
    let path = format!("/v1/admin/users/{user_id}/vehicles/{vehicle_id}");
    patch_json(
        base,
        token,
        &path,
        &serde_json::json!({ "role": role }),
        "Update membership failed",
    )
    .await
}

pub async fn remove_user_membership(
    base: &str,
    token: &str,
    user_id: &str,
    vehicle_id: &str,
) -> Result<(), ApiError> {
    let path = format!("/v1/admin/users/{user_id}/vehicles/{vehicle_id}");
    delete_req(base, token, &path, "Remove membership failed").await
}

pub async fn revoke_user_vehicle_invite(
    base: &str,
    token: &str,
    user_id: &str,
    invite_id: &str,
) -> Result<serde_json::Value, ApiError> {
    let path = format!("/v1/admin/users/{user_id}/invites/{invite_id}/revoke");
    post_json(
        base,
        token,
        &path,
        &serde_json::json!({}),
        "Revoke vehicle invite failed",
    )
    .await
}

pub async fn fetch_invitations(
    base: &str,
    token: &str,
) -> Result<Vec<AccountInvitationItem>, ApiError> {
    let data: AccountInvitationsResponse = get_json(
        base,
        token,
        "/v1/admin/account-invitations",
        "Invitations failed",
    )
    .await?;
    Ok(data.invitations)
}

pub async fn create_invitation(
    base: &str,
    token: &str,
    req: &CreateInvitationRequest,
) -> Result<serde_json::Value, ApiError> {
    post_json(
        base,
        token,
        "/v1/admin/account-invitations",
        req,
        "Create invitation failed",
    )
    .await
}

pub async fn revoke_invitation(base: &str, token: &str, invite_id: &str) -> Result<(), ApiError> {
    let path = format!("/v1/admin/account-invitations/{invite_id}");
    delete_req(base, token, &path, "Revoke invitation failed").await
}

pub async fn run_riviamigo_import(
    base: &str,
    token: &str,
    user_id: &str,
    bundle_json: &str,
) -> Result<serde_json::Value, ApiError> {
    let parsed: serde_json::Value = serde_json::from_str(bundle_json).map_err(|e| ApiError {
        status: 0,
        message: format!("Invalid JSON bundle: {e}"),
    })?;
    let path = format!("/v1/admin/users/{user_id}/import-riviamigo");
    post_json(base, token, &path, &parsed, "Import failed").await
}

pub async fn fetch_import_jobs(base: &str, token: &str) -> Result<Vec<ImportJobItem>, ApiError> {
    let data: ImportJobsResponse =
        get_json(base, token, "/v1/admin/imports", "Fetch imports failed").await?;
    Ok(data.jobs)
}

pub fn urlencoding_simple(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    for b in input.bytes() {
        match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                out.push(b as char);
            }
            b' ' => out.push_str("%20"),
            _ => out.push_str(&format!("%{b:02X}")),
        }
    }
    out
}
