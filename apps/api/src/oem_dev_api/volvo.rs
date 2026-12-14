use std::collections::HashMap;

use axum::{
    extract::{Path, Query, State},
    http::{HeaderMap, StatusCode},
    response::{IntoResponse, Redirect, Response},
    routing::{get, post},
    Form, Json, Router,
};
use serde::Deserialize;
use serde_json::json;
use uuid::Uuid;

use super::{
    sim::{SimProvider, SimScenario, SimVehicle},
    OemDevState,
};

pub fn router() -> Router<OemDevState> {
    Router::new()
        .route("/as/authorization.oauth2", get(oauth_authorize))
        .route("/as/token.oauth2", post(oauth_token))
        .route("/connected-vehicle/v2/vehicles", get(list_vehicles))
        .route("/connected-vehicle/v2/vehicles/{vin}", get(vehicle_detail))
        .route(
            "/connected-vehicle/v2/vehicles/{vin}/odometer",
            get(vehicle_odometer),
        )
        .route(
            "/connected-vehicle/v2/vehicles/{vin}/fuel",
            get(vehicle_fuel),
        )
        .route(
            "/connected-vehicle/v2/vehicles/{vin}/battery-charge-level",
            get(vehicle_battery),
        )
        .route(
            "/connected-vehicle/v2/vehicles/{vin}/location",
            get(vehicle_location),
        )
        .route(
            "/connected-vehicle/v2/vehicles/{vin}/recharge-status",
            get(vehicle_recharge_status),
        )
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
        world.issue_auth_code(SimProvider::Volvo)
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
            if world.auth_codes.remove(code) != Some(SimProvider::Volvo) {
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
            if world.any_revoked(SimProvider::Volvo) || !world.volvo_refresh_tokens.contains(rt) {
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

    world.clear_expired_tokens(SimProvider::Volvo);
    let access_token = format!("dev-volvo-acc-{}", Uuid::new_v4());
    let refresh_token = format!("dev-volvo-ref-{}", Uuid::new_v4());
    world.volvo_access_tokens.insert(access_token.clone());
    world.volvo_refresh_tokens.insert(refresh_token.clone());

    Json(json!({
        "access_token": access_token,
        "refresh_token": refresh_token,
        "expires_in": 1800,
        "token_type": "Bearer"
    }))
    .into_response()
}

#[allow(clippy::result_large_err)]
fn validate_volvo_headers(
    headers: &HeaderMap,
    tokens: &std::collections::HashSet<String>,
) -> Result<(), Response> {
    let vcc_key = headers
        .get("vcc-api-key")
        .and_then(|v| v.to_str().ok())
        .map(str::trim)
        .unwrap_or_default();
    if vcc_key.is_empty() {
        return Err((
            StatusCode::UNAUTHORIZED,
            Json(json!({ "error": { "message": "missing vcc-api-key header" } })),
        )
            .into_response());
    }
    let bearer = headers
        .get(axum::http::header::AUTHORIZATION)
        .and_then(|v| v.to_str().ok())
        .and_then(|v| v.strip_prefix("Bearer "));
    match bearer {
        Some(tok) if tokens.contains(tok) => Ok(()),
        _ => Err((
            StatusCode::UNAUTHORIZED,
            Json(json!({ "error": { "message": "invalid or missing bearer token" } })),
        )
            .into_response()),
    }
}

#[allow(clippy::result_large_err)]
async fn check_fault_and_get<'a>(
    world: &'a mut super::sim::SimWorld,
    headers: &HeaderMap,
    vin: &str,
) -> Result<&'a SimVehicle, Response> {
    validate_volvo_headers(headers, &world.volvo_access_tokens)?;
    if let Err((status, retry_after, msg)) = world.consume_fault_for(vin) {
        let mut resp = (
            StatusCode::from_u16(status).unwrap_or(StatusCode::BAD_REQUEST),
            Json(json!({ "error": { "message": msg } })),
        )
            .into_response();
        if let Some(secs) = retry_after {
            if let Ok(val) = secs.to_string().parse() {
                resp.headers_mut().insert("retry-after", val);
            }
        }
        return Err(resp);
    }
    world
        .find_vehicle(vin)
        .filter(|v| v.provider == SimProvider::Volvo)
        .ok_or_else(|| {
            (
                StatusCode::NOT_FOUND,
                Json(json!({ "error": { "message": "vehicle not found" } })),
            )
                .into_response()
        })
}

async fn list_vehicles(State(state): State<OemDevState>, headers: HeaderMap) -> Response {
    let world = state.world.read().await;
    if let Err(resp) = validate_volvo_headers(&headers, &world.volvo_access_tokens) {
        return resp;
    }
    let data: Vec<_> = world
        .vehicles
        .iter()
        .filter(|v| v.provider == SimProvider::Volvo)
        .map(|v| json!({ "vin": v.vin }))
        .collect();
    Json(json!({ "data": data })).into_response()
}

async fn vehicle_detail(
    State(state): State<OemDevState>,
    Path(vin): Path<String>,
    headers: HeaderMap,
) -> Response {
    let mut world = state.world.write().await;
    let v = match check_fault_and_get(&mut world, &headers, &vin).await {
        Ok(v) => v,
        Err(resp) => return resp,
    };
    let fuel_type = if v.has_fuel_tank {
        "PETROL/ELECTRIC"
    } else {
        "ELECTRIC"
    };
    Json(json!({
        "data": {
            "vin": v.vin,
            "modelYear": v.year,
            "fuelType": fuel_type,
            "batteryCapacityKWH": v.battery_capacity_kwh,
            "externalColour": v.color,
            "descriptions": {
                "model": v.model,
                "steering": "LEFT",
            }
        }
    }))
    .into_response()
}

async fn vehicle_odometer(
    State(state): State<OemDevState>,
    Path(vin): Path<String>,
    headers: HeaderMap,
) -> Response {
    let mut world = state.world.write().await;
    let v = match check_fault_and_get(&mut world, &headers, &vin).await {
        Ok(v) => v,
        Err(resp) => return resp,
    };
    let km = v.odometer_mi * 1.609_344;
    Json(json!({
        "data": {
            "odometer": {
                "value": (km * 10.0).round() / 10.0,
                "unit": "km",
                "timestamp": v.updated_at.to_rfc3339(),
            }
        }
    }))
    .into_response()
}

async fn vehicle_fuel(
    State(state): State<OemDevState>,
    Path(vin): Path<String>,
    headers: HeaderMap,
) -> Response {
    let mut world = state.world.write().await;
    let v = match check_fault_and_get(&mut world, &headers, &vin).await {
        Ok(v) => v,
        Err(resp) => return resp,
    };
    let Some(fuel_pct) = v.fuel_pct else {
        return (
            StatusCode::NOT_FOUND,
            Json(json!({ "error": { "message": "fuel endpoint not available for pure EV" } })),
        )
            .into_response();
    };
    let dte_km = v.fuel_range_km().unwrap_or(0.0);
    Json(json!({
        "data": {
            "fuelAmount": {
                "value": (fuel_pct * 10.0).round() / 10.0,
                "unit": "percentage",
                "timestamp": v.updated_at.to_rfc3339(),
            },
            "distanceToEmpty": {
                "value": dte_km.round(),
                "unit": "km",
                "timestamp": v.updated_at.to_rfc3339(),
            }
        }
    }))
    .into_response()
}

async fn vehicle_battery(
    State(state): State<OemDevState>,
    Path(vin): Path<String>,
    headers: HeaderMap,
) -> Response {
    let mut world = state.world.write().await;
    let v = match check_fault_and_get(&mut world, &headers, &vin).await {
        Ok(v) => v,
        Err(resp) => return resp,
    };
    let range_km = v.range_mi() * 1.609_344;
    Json(json!({
        "data": {
            "batteryChargeLevel": {
                "value": (v.soc_pct * 10.0).round() / 10.0,
                "unit": "percentage",
                "timestamp": v.updated_at.to_rfc3339(),
            },
            "distanceToEmpty": {
                "value": range_km.round(),
                "unit": "km",
                "timestamp": v.updated_at.to_rfc3339(),
            }
        }
    }))
    .into_response()
}

async fn vehicle_location(
    State(state): State<OemDevState>,
    Path(vin): Path<String>,
    headers: HeaderMap,
) -> Response {
    let mut world = state.world.write().await;
    let v = match check_fault_and_get(&mut world, &headers, &vin).await {
        Ok(v) => v,
        Err(resp) => return resp,
    };
    Json(json!({
        "data": {
            "type": "Feature",
            "geometry": {
                "type": "Point",
                "coordinates": [v.lon, v.lat, 12.0],
            },
            "properties": {
                "heading": v.heading_deg,
                "timestamp": v.updated_at.to_rfc3339(),
            }
        }
    }))
    .into_response()
}

async fn vehicle_recharge_status(
    State(state): State<OemDevState>,
    Path(vin): Path<String>,
    headers: HeaderMap,
) -> Response {
    let mut world = state.world.write().await;
    let v = match check_fault_and_get(&mut world, &headers, &vin).await {
        Ok(v) => v,
        Err(resp) => return resp,
    };
    let is_charging = matches!(v.scenario, SimScenario::ChargeAc | SimScenario::ChargeDc);
    let conn_status = if is_charging {
        "CONNECTION_STATUS_CONNECTED_AC"
    } else {
        "CONNECTION_STATUS_DISCONNECTED"
    };
    let sys_status = if is_charging && v.power_kw > 0.1 {
        "CHARGING_SYSTEM_CHARGING"
    } else if is_charging {
        "CHARGING_SYSTEM_DONE"
    } else {
        "CHARGING_SYSTEM_IDLE"
    };
    Json(json!({
        "data": {
            "chargingConnectionStatus": { "value": conn_status },
            "chargingSystemStatus": { "value": sys_status },
            "chargingPower": { "value": v.power_kw.max(0.0), "unit": "kW" },
            "estimatedChargingTime": {
                "value": if v.power_kw > 0.5 {
                    (((v.charge_limit_pct - v.soc_pct).max(0.0) / 100.0) * v.battery_capacity_kwh / v.power_kw * 60.0) as i32
                } else { 0 },
                "unit": "minutes"
            }
        }
    }))
    .into_response()
}
