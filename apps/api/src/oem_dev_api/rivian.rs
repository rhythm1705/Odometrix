use axum::{
    extract::{
        ws::{Message, WebSocket},
        Path, State, WebSocketUpgrade,
    },
    http::StatusCode,
    response::{IntoResponse, Response},
    routing::{get, post},
    Json, Router,
};
use serde::Deserialize;
use serde_json::{json, Value};

use super::{
    sim::{SimProvider, SimScenario, SimVehicle},
    OemDevState,
};

pub fn router() -> Router<OemDevState> {
    Router::new()
        .route("/graphql", post(graphql_handler))
        .route("/ws/telemetry/{vin}", get(rivian_ws))
}

#[derive(Deserialize)]
struct GqlRequest {
    #[serde(rename = "operationName")]
    operation_name: Option<String>,
    variables: Option<Value>,
}

async fn graphql_handler(
    State(state): State<OemDevState>,
    Json(req): Json<GqlRequest>,
) -> Response {
    let op = req.operation_name.as_deref().unwrap_or_default();
    let world = state.world.read().await;

    if op.eq_ignore_ascii_case("getUserInfo") {
        let vehicles: Vec<Value> = world
            .vehicles
            .iter()
            .filter(|v| v.provider == SimProvider::Rivian)
            .map(|v| {
                json!({
                    "id": v.provider_vehicle_id,
                    "vin": v.vin,
                    "name": v.display_name,
                    "vehicle": {
                        "id": v.provider_vehicle_id,
                        "model": v.model,
                        "modelYear": v.year,
                        "mobileConfiguration": {
                            "trim": v.trim,
                            "exteriorColor": v.color,
                        }
                    }
                })
            })
            .collect();
        return Json(json!({
            "data": {
                "currentUser": {
                    "id": "sim-rivian-user",
                    "vehicles": vehicles
                }
            }
        }))
        .into_response();
    }

    let id = req
        .variables
        .as_ref()
        .and_then(|v| v.get("id"))
        .and_then(Value::as_str)
        .unwrap_or("sim-rivian-r1s");
    let Some(v) = world
        .find_vehicle(id)
        .filter(|v| v.provider == SimProvider::Rivian)
    else {
        return (
            StatusCode::NOT_FOUND,
            Json(json!({ "errors": [{ "message": "Rivian vehicle not found" }] })),
        )
            .into_response();
    };

    Json(json!({
        "data": {
            "vehicleState": rivian_vehicle_state_json(v)
        }
    }))
    .into_response()
}

pub fn rivian_vehicle_state_json(v: &SimVehicle) -> Value {
    let ts = v.updated_at.to_rfc3339();
    let (fl_psi, fr_psi, rl_psi, rr_psi) = v.tire_psi();
    let power_state = if !v.is_online {
        "sleep"
    } else if matches!(v.scenario, SimScenario::ChargeAc | SimScenario::ChargeDc)
        && v.power_kw > 0.1
    {
        "charging"
    } else if v.speed_mph > 0.5 || v.gear == "drive" {
        "drive"
    } else {
        "ready"
    };
    let charger_state = match v.scenario {
        SimScenario::ChargeAc | SimScenario::ChargeDc if v.power_kw > 0.1 => "charging",
        SimScenario::ChargeAc | SimScenario::ChargeDc => "done",
        _ => "disconnected",
    };
    let closed_str = |open: bool| if open { "open" } else { "closed" };
    let locked_str = if v.doors_locked { "locked" } else { "unlocked" };

    json!({
        "gnssLocation": {
            "latitude": v.lat,
            "longitude": v.lon,
            "timeStamp": ts,
        },
        "gnssSpeed": { "value": v.speed_mph * 0.447_04, "timeStamp": ts },
        "gnssBearing": { "value": v.heading_deg, "timeStamp": ts },
        "batteryLevel": { "value": v.soc_pct, "timeStamp": ts },
        "batteryCapacity": { "value": v.battery_capacity_kwh, "timeStamp": ts },
        "batteryLimit": { "value": v.charge_limit_pct, "timeStamp": ts },
        "distanceToEmpty": { "value": v.range_mi() * 1.609_344, "timeStamp": ts },
        "vehicleMileage": { "value": v.odometer_mi * 1609.344, "timeStamp": ts },
        "powerState": { "value": power_state, "timeStamp": ts },
        "chargerState": { "value": charger_state, "timeStamp": ts },
        "gearStatus": { "value": v.gear, "timeStamp": ts },
        "driveMode": { "value": v.drive_mode, "timeStamp": ts },
        "cabinClimateInteriorTemperature": { "value": v.cabin_temp_c, "timeStamp": ts },
        "tirePressureFrontLeft": { "value": fl_psi, "timeStamp": ts },
        "tirePressureFrontRight": { "value": fr_psi, "timeStamp": ts },
        "tirePressureRearLeft": { "value": rl_psi, "timeStamp": ts },
        "tirePressureRearRight": { "value": rr_psi, "timeStamp": ts },
        "doorFrontLeftLocked": { "value": locked_str, "timeStamp": ts },
        "doorFrontRightLocked": { "value": locked_str, "timeStamp": ts },
        "doorRearLeftLocked": { "value": locked_str, "timeStamp": ts },
        "doorRearRightLocked": { "value": locked_str, "timeStamp": ts },
        "closureFrunkClosed": { "value": closed_str(v.frunk_open), "timeStamp": ts },
        "closureLiftgateClosed": { "value": closed_str(v.liftgate_open), "timeStamp": ts },
        "closureTailgateClosed": { "value": closed_str(v.tailgate_open), "timeStamp": ts },
        "closureTonneauClosed": { "value": closed_str(v.tonneau_open), "timeStamp": ts },
        "otaCurrentVersion": { "value": v.ota_version, "timeStamp": ts },
    })
}

async fn rivian_ws(
    State(state): State<OemDevState>,
    Path(vin): Path<String>,
    ws: WebSocketUpgrade,
) -> Response {
    ws.on_upgrade(move |socket| handle_rivian_ws(socket, state, vin))
}

async fn handle_rivian_ws(mut socket: WebSocket, state: OemDevState, vin: String) {
    let mut rx = state.tick_tx.subscribe();
    {
        let world = state.world.read().await;
        if let Some(v) = world
            .find_vehicle(&vin)
            .filter(|v| v.provider == SimProvider::Rivian)
        {
            let msg = json!({
                "type": "next",
                "payload": { "data": { "vehicleState": rivian_vehicle_state_json(v) } }
            })
            .to_string();
            if socket.send(Message::Text(msg.into())).await.is_err() {
                return;
            }
        }
    }

    while rx.recv().await.is_ok() {
        let payload = {
            let world = state.world.read().await;
            world
                .find_vehicle(&vin)
                .filter(|v| v.provider == SimProvider::Rivian)
                .map(|v| {
                    json!({
                        "type": "next",
                        "payload": { "data": { "vehicleState": rivian_vehicle_state_json(v) } }
                    })
                    .to_string()
                })
        };
        if let Some(text) = payload {
            if socket.send(Message::Text(text.into())).await.is_err() {
                break;
            }
        }
    }
}
