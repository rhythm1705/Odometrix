use serde::{Deserialize, Serialize};

use super::{get_json, post_json, put_json, ApiError};

#[derive(Debug, Clone, Deserialize)]
#[allow(dead_code)]
pub struct AdminVehicleItem {
    pub id: String,
    pub display_name: String,
    pub model: String,
    #[serde(default)]
    pub provider: Option<String>,
    #[serde(default)]
    pub collection_paused: Option<bool>,
    #[serde(default)]
    pub owner_email: Option<String>,
    #[serde(default)]
    pub worker_health: Option<String>,
    #[serde(default)]
    pub last_seen_at: Option<String>,
    #[serde(default)]
    pub last_persisted_at: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct AdminVehiclesResponse {
    pub vehicles: Vec<AdminVehicleItem>,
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

#[derive(Debug, Clone, Serialize)]
pub struct CollectionPauseRequest {
    pub paused: bool,
}

pub async fn fetch_admin_vehicles(
    base: &str,
    token: &str,
) -> Result<Vec<AdminVehicleItem>, ApiError> {
    let data: AdminVehiclesResponse =
        get_json(base, token, "/v1/admin/fleet", "Admin fleet failed").await?;
    Ok(data.vehicles)
}

pub async fn fetch_stewardship(base: &str, token: &str) -> Result<serde_json::Value, ApiError> {
    get_json(
        base,
        token,
        "/v1/admin/rivian/stewardship",
        "Stewardship failed",
    )
    .await
}

pub async fn set_vehicle_collection_paused(
    base: &str,
    token: &str,
    vehicle_id: &str,
    paused: bool,
) -> Result<serde_json::Value, ApiError> {
    let path = format!("/v1/vehicles/{vehicle_id}/collection");
    put_json(
        base,
        token,
        &path,
        &CollectionPauseRequest { paused },
        "Update collection failed",
    )
    .await
}

pub async fn trigger_vehicle_backfill(
    base: &str,
    token: &str,
    vehicle_id: &str,
) -> Result<serde_json::Value, ApiError> {
    let path = format!("/v1/vehicles/{vehicle_id}/backfill");
    post_json(
        base,
        token,
        &path,
        &serde_json::json!({}),
        "Backfill failed",
    )
    .await
}

pub async fn fetch_vehicle_jobs(
    base: &str,
    token: &str,
    vehicle_id: &str,
) -> Result<Vec<MaintenanceJobItem>, ApiError> {
    let path = format!("/v1/vehicles/{vehicle_id}/maintenance-jobs");
    get_json(base, token, &path, "Vehicle jobs failed").await
}

pub async fn run_vehicle_job(
    base: &str,
    token: &str,
    vehicle_id: &str,
    kind: &str,
) -> Result<MaintenanceJobItem, ApiError> {
    let path = format!("/v1/vehicles/{vehicle_id}/maintenance-jobs/{kind}");
    post_json(
        base,
        token,
        &path,
        &serde_json::json!({}),
        "Run vehicle job failed",
    )
    .await
}
