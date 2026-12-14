use std::collections::HashMap;

use axum::{
    extract::{
        ws::{Message, WebSocket},
        Path, Query, State, WebSocketUpgrade,
    },
    http::{HeaderMap, StatusCode},
    response::{IntoResponse, Redirect, Response},
    routing::{get, post},
    Form, Json, Router,
};
use serde::Deserialize;
use serde_json::{json, Value};
use uuid::Uuid;

use super::{
    sim::{SimProvider, SimScenario, SimVehicle},
    OemDevState,
};

pub fn router() -> Router<OemDevState> {
    Router::new()
        .route("/oauth2/v3/authorize", get(oauth_authorize))
        .route("/oauth2/v3/token", post(oauth_token))
        .route("/api/1/vehicles", get(list_vehicles))
        .route("/api/1/vehicles/{vin}/vehicle_data", get(vehicle_data))
        .route("/ws/fleet-telemetry/{vin}", get(fleet_telemetry_ws))
}

#[derive(Deserialize)]
struct AuthorizeQuery {
    redirect_uri: String,
    state: Option<String>,
}

async fn oauth_authorize(
    State(state): State<OemDevState>,
    Query(query): Query<AuthorizeQuery>,
) -> Response {
    let code = {
        let mut world = state.world.write().await;
        world.issue_auth_code(SimProvider::Tesla)
    };
    let sep = if query.redirect_uri.contains('?') {
        '&'
    } else {
        '?'
    };
    let mut url = format!("{}{sep}code={code}", query.redirect_uri);
    if let Some(st) = query.state {
        url.push_str(&format!("&state={st}"));
    }
    Redirect::temporary(&url).into_response()
}

async fn oauth_token(
    State(state): State<OemDevState>,
    Form(form): Form<HashMap<String, String>>,
) -> Response {
    let grant_type = form
        .get("grant_type")
        .map(String::as_str)
        .unwrap_or_default();
    let mut world = state.world.write().await;

    match grant_type {
        "authorization_code" => {
            let code = form.get("code").map(String::as_str).unwrap_or_default();
            if world.auth_codes.remove(code) != Some(SimProvider::Tesla) {
                return (
                    StatusCode::BAD_REQUEST,
                    Json(json!({ "error": "invalid_grant" })),
                )
                    .into_response();
            }
        }
        "refresh_token" => {
            let rt = form
                .get("refresh_token")
                .map(String::as_str)
                .unwrap_or_default();
            if world.any_revoked(SimProvider::Tesla) || !world.tesla_refresh_tokens.contains(rt) {
                return (
                    StatusCode::UNAUTHORIZED,
                    Json(json!({ "error": "invalid_grant", "error_description": "refresh token revoked" })),
                )
                    .into_response();
            }
        }
        _ => {
            return (
                StatusCode::BAD_REQUEST,
                Json(json!({ "error": "unsupported_grant_type" })),
            )
                .into_response();
        }
    }

    world.clear_expired_tokens(SimProvider::Tesla);
    let access_token = format!("dev-tesla-acc-{}", Uuid::new_v4());
    let refresh_token = format!("dev-tesla-ref-{}", Uuid::new_v4());
    world.tesla_access_tokens.insert(access_token.clone());
    world.tesla_refresh_tokens.insert(refresh_token.clone());

    Json(json!({
        "access_token": access_token,
        "refresh_token": refresh_token,
        "expires_in": 28800,
        "token_type": "Bearer"
    }))
    .into_response()
}

fn extract_bearer(headers: &HeaderMap) -> Option<&str> {
    headers
        .get(axum::http::header::AUTHORIZATION)
        .and_then(|v| v.to_str().ok())
        .and_then(|v| v.strip_prefix("Bearer "))
}

async fn list_vehicles(State(state): State<OemDevState>, headers: HeaderMap) -> Response {
    let Some(token) = extract_bearer(&headers) else {
        return (
            StatusCode::UNAUTHORIZED,
            Json(json!({ "error": "missing bearer token" })),
        )
            .into_response();
    };
    let world = state.world.read().await;
    if !world.tesla_access_tokens.contains(token) {
        return (
            StatusCode::UNAUTHORIZED,
            Json(json!({ "error": "invalid bearer token" })),
        )
            .into_response();
    }
    let response: Vec<Value> = world
        .vehicles
        .iter()
        .filter(|v| v.provider == SimProvider::Tesla)
        .map(|v| {
            json!({
                "id": v.provider_vehicle_id,
                "vin": v.vin,
                "display_name": v.display_name,
                "state": if v.is_online { "online" } else { "asleep" },
                "vehicle_config": {
                    "car_type": v.model,
                    "trim_badging": v.trim,
                    "exterior_color": v.color,
                    "battery_capacity_kwh": v.battery_capacity_kwh,
                }
            })
        })
        .collect();
    Json(json!({ "response": response, "count": response.len() })).into_response()
}

async fn vehicle_data(
    State(state): State<OemDevState>,
    Path(vin): Path<String>,
    headers: HeaderMap,
) -> Response {
    let Some(token) = extract_bearer(&headers) else {
        return (
            StatusCode::UNAUTHORIZED,
            Json(json!({ "error": "missing bearer token" })),
        )
            .into_response();
    };
    let mut world = state.world.write().await;
    if !world.tesla_access_tokens.contains(token) {
        return (
            StatusCode::UNAUTHORIZED,
            Json(json!({ "error": "invalid bearer token" })),
        )
            .into_response();
    }
    if let Err((status, retry_after, msg)) = world.consume_fault_for(&vin) {
        let mut resp = (
            StatusCode::from_u16(status).unwrap_or(StatusCode::BAD_REQUEST),
            Json(json!({ "error": msg })),
        )
            .into_response();
        if let Some(secs) = retry_after {
            if let Ok(val) = secs.to_string().parse() {
                resp.headers_mut().insert("retry-after", val);
            }
        }
        return resp;
    }

    let Some(v) = world
        .find_vehicle(&vin)
        .filter(|v| v.provider == SimProvider::Tesla)
    else {
        return (
            StatusCode::NOT_FOUND,
            Json(json!({ "error": "vehicle not found" })),
        )
            .into_response();
    };

    Json(json!({ "response": tesla_vehicle_data_json(v) })).into_response()
}

fn tesla_charging_state(v: &SimVehicle) -> &'static str {
    match v.scenario {
        SimScenario::ChargeAc | SimScenario::ChargeDc if v.power_kw > 0.1 => "Charging",
        _ if v.soc_pct >= v.charge_limit_pct && v.power_kw == 0.0 => "Complete",
        _ => "Disconnected",
    }
}

fn tesla_vehicle_data_json(v: &SimVehicle) -> Value {
    let (fl_psi, fr_psi, rl_psi, rr_psi) = v.tire_psi();
    let psi_to_bar = |psi: f64| psi / 14.503_773_8;
    let charging_state = tesla_charging_state(v);

    json!({
        "vin": v.vin,
        "display_name": v.display_name,
        "state": if v.is_online { "online" } else { "asleep" },
        "charge_state": {
            "battery_level": v.soc_pct,
            "battery_range": v.range_mi(),
            "charger_power": v.power_kw.max(0.0),
            "charging_state": charging_state,
            "charge_limit_soc": v.charge_limit_pct,
            "charge_port_door_open": matches!(v.scenario, SimScenario::ChargeAc | SimScenario::ChargeDc),
            "minutes_to_full_charge": if v.power_kw > 0.5 {
                (((v.charge_limit_pct - v.soc_pct).max(0.0) / 100.0) * v.battery_capacity_kwh / v.power_kw * 60.0) as i32
            } else { 0 }
        },
        "drive_state": {
            "latitude": v.lat,
            "longitude": v.lon,
            "speed": if v.speed_mph > 0.1 { Some(v.speed_mph) } else { None::<f64> },
            "heading": v.heading_deg,
            "power": v.power_kw,
            "shift_state": v.gear,
        },
        "vehicle_state": {
            "odometer": v.odometer_mi,
            "locked": v.doors_locked,
            "ft": if v.frunk_open { 1 } else { 0 },
            "rt": if v.liftgate_open { 1 } else { 0 },
            "tpms_pressure_fl": psi_to_bar(fl_psi),
            "tpms_pressure_fr": psi_to_bar(fr_psi),
            "tpms_pressure_rl": psi_to_bar(rl_psi),
            "tpms_pressure_rr": psi_to_bar(rr_psi),
            "car_version": v.ota_version,
        },
        "climate_state": {
            "outside_temp": v.outside_temp_c,
            "inside_temp": v.cabin_temp_c,
            "is_climate_on": v.climate_on,
        }
    })
}

fn tesla_fleet_telemetry_frame(v: &SimVehicle) -> Value {
    let (fl_psi, fr_psi, rl_psi, rr_psi) = v.tire_psi();
    let psi_to_kpa = |psi: f64| psi * 6.894_757;
    let mut data = json!({
        "BatteryLevel": v.soc_pct,
        "EstBatteryRange": v.range_mi(),
        "Odometer": v.odometer_mi,
        "VehicleSpeed": v.speed_mph,
        "OutsideTemp": v.outside_temp_c,
        "InsideTemp": v.cabin_temp_c,
        "GpsHeading": v.heading_deg,
        "Location": { "latitude": v.lat, "longitude": v.lon },
        "TpmsPressureFl": psi_to_kpa(fl_psi),
        "TpmsPressureFr": psi_to_kpa(fr_psi),
        "TpmsPressureRl": psi_to_kpa(rl_psi),
        "TpmsPressureRr": psi_to_kpa(rr_psi),
        "ChargeState": tesla_charging_state(v),
        "Gear": v.gear,
        "Power": v.power_kw,
    });
    if matches!(v.scenario, SimScenario::ChargeAc) {
        data["AcChargingPower"] = json!(v.power_kw.max(0.0));
    } else if matches!(v.scenario, SimScenario::ChargeDc) {
        data["DcChargingPower"] = json!(v.power_kw.max(0.0));
    }
    json!({
        "createdAt": v.updated_at.to_rfc3339(),
        "vin": v.vin,
        "data": data,
    })
}

async fn fleet_telemetry_ws(
    State(state): State<OemDevState>,
    Path(vin): Path<String>,
    ws: WebSocketUpgrade,
) -> Response {
    ws.on_upgrade(move |socket| handle_tesla_ws(socket, state, vin))
}

async fn handle_tesla_ws(mut socket: WebSocket, state: OemDevState, vin: String) {
    let mut rx = state.tick_tx.subscribe();
    {
        let world = state.world.read().await;
        if let Some(v) = world
            .find_vehicle(&vin)
            .filter(|v| v.provider == SimProvider::Tesla)
        {
            let payload = tesla_fleet_telemetry_frame(v).to_string();
            if socket.send(Message::Text(payload.into())).await.is_err() {
                return;
            }
        }
    }

    while rx.recv().await.is_ok() {
        let payload = {
            let world = state.world.read().await;
            world
                .find_vehicle(&vin)
                .filter(|v| v.provider == SimProvider::Tesla)
                .map(|v| tesla_fleet_telemetry_frame(v).to_string())
        };
        if let Some(text) = payload {
            if socket.send(Message::Text(text.into())).await.is_err() {
                break;
            }
        }
    }
}
