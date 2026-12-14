pub mod rivian;
pub mod sim;
pub mod tesla;
pub mod volvo;

use std::sync::Arc;

use axum::{
    extract::{Path, State},
    http::StatusCode,
    response::{IntoResponse, Response},
    routing::{get, post},
    Json, Router,
};
use serde::Deserialize;
use serde_json::json;
use tokio::sync::{broadcast, RwLock};

use sim::{
    SimControlsPatch, SimFault, SimScenario, SimTick, SimWorld, DEV_RIVIAN_ACCESS_TOKEN,
    DEV_TESLA_ACCESS_TOKEN, DEV_TESLA_REFRESH_TOKEN, DEV_VOLVO_ACCESS_TOKEN,
    DEV_VOLVO_REFRESH_TOKEN, DEV_VOLVO_VCC_KEY,
};

#[derive(Clone)]
pub struct OemDevState {
    pub world: Arc<RwLock<SimWorld>>,
    pub tick_tx: broadcast::Sender<SimTick>,
}

impl Default for OemDevState {
    fn default() -> Self {
        Self::new()
    }
}

impl OemDevState {
    pub fn new() -> Self {
        let (tick_tx, _) = broadcast::channel(64);
        Self {
            world: Arc::new(RwLock::new(SimWorld::new())),
            tick_tx,
        }
    }

    pub async fn step_seconds(&self, seconds: f64) -> SimTick {
        let tick = {
            let mut world = self.world.write().await;
            world.advance_tick(seconds)
        };
        let _ = self.tick_tx.send(tick.clone());
        tick
    }
}

pub fn build_router(state: OemDevState) -> Router {
    Router::new()
        .route("/health", get(|| async { "ok" }))
        .nest("/tesla", tesla::router())
        .nest("/volvo", volvo::router())
        .nest("/rivian", rivian::router())
        .route("/_dev/status", get(dev_status))
        .route("/_dev/tick", post(dev_tick))
        .route("/_dev/vehicles/{vin}/scenario", post(dev_set_scenario))
        .route("/_dev/vehicles/{vin}/controls", post(dev_set_controls))
        .route("/_dev/vehicles/{vin}/fault", post(dev_set_fault))
        .with_state(state)
}

async fn dev_status(State(state): State<OemDevState>) -> impl IntoResponse {
    let world = state.world.read().await;
    Json(json!({
        "ok": true,
        "tick_seq": world.tick_seq,
        "dev_credentials": {
            "tesla_access_token": DEV_TESLA_ACCESS_TOKEN,
            "tesla_refresh_token": DEV_TESLA_REFRESH_TOKEN,
            "volvo_access_token": DEV_VOLVO_ACCESS_TOKEN,
            "volvo_refresh_token": DEV_VOLVO_REFRESH_TOKEN,
            "volvo_vcc_api_key": DEV_VOLVO_VCC_KEY,
            "rivian_access_token": DEV_RIVIAN_ACCESS_TOKEN,
        },
        "vehicles": world.vehicles,
    }))
}

#[derive(Deserialize)]
struct TickBody {
    #[serde(default = "default_tick_seconds")]
    seconds: f64,
}

fn default_tick_seconds() -> f64 {
    60.0
}

async fn dev_tick(
    State(state): State<OemDevState>,
    Json(body): Json<TickBody>,
) -> impl IntoResponse {
    let tick = state.step_seconds(body.seconds.clamp(1.0, 3600.0)).await;
    Json(json!({ "ok": true, "tick": tick }))
}

#[derive(Deserialize)]
struct ScenarioBody {
    scenario: SimScenario,
}

async fn dev_set_scenario(
    State(state): State<OemDevState>,
    Path(vin): Path<String>,
    Json(body): Json<ScenarioBody>,
) -> Response {
    let vehicle = {
        let mut world = state.world.write().await;
        world.set_scenario(&vin, body.scenario).cloned()
    };
    let Some(vehicle) = vehicle else {
        return (
            StatusCode::NOT_FOUND,
            Json(json!({ "error": "vehicle not found" })),
        )
            .into_response();
    };
    let tick = state.step_seconds(2.0).await;
    Json(json!({ "ok": true, "vehicle": vehicle, "tick": tick })).into_response()
}

async fn dev_set_controls(
    State(state): State<OemDevState>,
    Path(vin): Path<String>,
    Json(patch): Json<SimControlsPatch>,
) -> Response {
    let vehicle = {
        let mut world = state.world.write().await;
        world.apply_controls(&vin, &patch).cloned()
    };
    let Some(vehicle) = vehicle else {
        return (
            StatusCode::NOT_FOUND,
            Json(json!({ "error": "vehicle not found" })),
        )
            .into_response();
    };
    let tick = state.step_seconds(0.0).await;
    Json(json!({ "ok": true, "vehicle": vehicle, "tick": tick })).into_response()
}

#[derive(Deserialize)]
#[serde(tag = "action", rename_all = "snake_case")]
enum FaultBody {
    RateLimit {
        #[serde(default = "default_rate_limit_count")]
        count: u32,
        #[serde(default = "default_retry_after")]
        retry_after_secs: u64,
    },
    ExpireToken,
    RevokeToken,
    Clear,
}

fn default_rate_limit_count() -> u32 {
    1
}

fn default_retry_after() -> u64 {
    2
}

async fn dev_set_fault(
    State(state): State<OemDevState>,
    Path(vin): Path<String>,
    Json(body): Json<FaultBody>,
) -> Response {
    let fault = match body {
        FaultBody::RateLimit {
            count,
            retry_after_secs,
        } => SimFault::RateLimit {
            remaining: count,
            retry_after_secs,
        },
        FaultBody::ExpireToken => SimFault::ExpireToken,
        FaultBody::RevokeToken => SimFault::RevokeToken,
        FaultBody::Clear => SimFault::None,
    };
    let vehicle = {
        let mut world = state.world.write().await;
        world.set_fault(&vin, fault).cloned()
    };
    let Some(vehicle) = vehicle else {
        return (
            StatusCode::NOT_FOUND,
            Json(json!({ "error": "vehicle not found" })),
        )
            .into_response();
    };
    Json(json!({ "ok": true, "vehicle": vehicle })).into_response()
}
