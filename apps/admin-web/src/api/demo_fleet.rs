use serde::{Deserialize, Serialize};

use super::{get_json, post_json, ApiError};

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
) -> Result<DemoFleetStatusResponse, ApiError> {
    get_json(
        base,
        token,
        "/v1/admin/demo-fleet/status",
        "Demo fleet status failed",
    )
    .await
}

pub async fn provision_demo_fleet(
    base: &str,
    token: &str,
    email: &str,
    password: &str,
) -> Result<serde_json::Value, ApiError> {
    let req = ProvisionDemoFleetRequest {
        email: email.to_owned(),
        password: password.to_owned(),
    };
    post_json(
        base,
        token,
        "/v1/admin/demo-fleet/provision",
        &req,
        "Provision failed",
    )
    .await
}

pub async fn demo_fleet_post(
    base: &str,
    token: &str,
    path: &str,
    body: serde_json::Value,
) -> Result<serde_json::Value, ApiError> {
    post_json(base, token, path, &body, "Demo fleet action failed").await
}
