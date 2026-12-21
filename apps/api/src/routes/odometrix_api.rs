use axum::{
    extract::{Path, Query, State},
    routing::{get, post},
    Json, Router,
};
use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::{
    db::vehicles::{require_vehicle_manager_access, require_vehicle_read_access},
    errors::AppError,
    middleware::auth::{AppState, AuthUser},
    models::canonical::{
        ConnectionMode, EdgeUnitConverter, Powertrain, ProviderKind, VehicleCapabilities,
        VehicleType,
    },
};

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/vehicles", get(list_vehicles).post(create_vehicle))
        .route(
            "/vehicles/{vehicle_id}/energy-sessions",
            get(list_energy_sessions).post(create_energy_session),
        )
        .route("/openapi.json", get(openapi_spec))
        .route("/mcp", post(mcp_dispatch))
}

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
pub struct OdometrixVehicleDto {
    pub id: Uuid,
    pub display_name: Option<String>,
    pub vin: Option<String>,
    pub provider: String,
    pub vehicle_type: String,
    pub powertrain: String,
    pub connection_mode: String,
    pub capabilities: serde_json::Value,
    pub connection_status: Option<String>,
    pub last_telemetry_at: Option<DateTime<Utc>>,
}

#[derive(Debug, Deserialize)]
pub struct CreateVehicleRequest {
    pub display_name: String,
    pub vin: Option<String>,
    pub provider: String,
    pub provider_vehicle_id: Option<String>,
    pub vehicle_type: String,
    pub powertrain: String,
    pub connection_mode: String,
    pub capabilities: Option<VehicleCapabilities>,
}

#[derive(Debug, Deserialize)]
pub struct EnergySessionListQuery {
    pub session_kind: Option<String>,
    pub limit: Option<i64>,
    pub units: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, sqlx::FromRow)]
struct EnergySessionRow {
    pub id: Uuid,
    pub vehicle_id: Uuid,
    pub session_kind: String,
    pub started_at: DateTime<Utc>,
    pub ended_at: Option<DateTime<Utc>>,
    pub latitude: Option<f64>,
    pub longitude: Option<f64>,
    pub location_name: Option<String>,
    pub primary_energy_start_pct: Option<f64>,
    pub primary_energy_end_pct: Option<f64>,
    pub energy_added_kwh: Option<f64>,
    pub energy_used_kwh: Option<f64>,
    pub peak_kw: Option<f64>,
    pub avg_kw: Option<f64>,
    pub charger_type: Option<String>,
    pub fuel_added_liters: Option<f64>,
    pub fuel_grade: Option<String>,
    pub odometer_km: Option<f64>,
    pub total_cost: Option<f64>,
    pub currency_code: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
pub struct EnergySessionDto {
    pub id: Uuid,
    pub vehicle_id: Uuid,
    pub session_kind: String,
    pub started_at: DateTime<Utc>,
    pub ended_at: Option<DateTime<Utc>>,
    pub latitude: Option<f64>,
    pub longitude: Option<f64>,
    pub location_name: Option<String>,
    pub primary_energy_start_pct: Option<f64>,
    pub primary_energy_end_pct: Option<f64>,
    pub energy_added_kwh: Option<f64>,
    pub energy_used_kwh: Option<f64>,
    pub peak_kw: Option<f64>,
    pub avg_kw: Option<f64>,
    pub charger_type: Option<String>,
    pub fuel_added_liters: Option<f64>,
    pub fuel_added_gallons: Option<f64>,
    pub fuel_grade: Option<String>,
    pub odometer_km: Option<f64>,
    pub odometer_mi: Option<f64>,
    pub total_cost: Option<f64>,
    pub currency_code: Option<String>,
    pub unit_system: &'static str,
}

impl EnergySessionDto {
    fn from_row(row: EnergySessionRow, imperial: bool) -> Self {
        let fuel_added_gallons = row
            .fuel_added_liters
            .map(EdgeUnitConverter::liters_to_gallons);
        let odometer_mi = row.odometer_km.map(EdgeUnitConverter::km_to_mi);
        Self {
            id: row.id,
            vehicle_id: row.vehicle_id,
            session_kind: row.session_kind,
            started_at: row.started_at,
            ended_at: row.ended_at,
            latitude: row.latitude,
            longitude: row.longitude,
            location_name: row.location_name,
            primary_energy_start_pct: row.primary_energy_start_pct,
            primary_energy_end_pct: row.primary_energy_end_pct,
            energy_added_kwh: row.energy_added_kwh,
            energy_used_kwh: row.energy_used_kwh,
            peak_kw: row.peak_kw,
            avg_kw: row.avg_kw,
            charger_type: row.charger_type,
            fuel_added_liters: row.fuel_added_liters,
            fuel_added_gallons,
            fuel_grade: row.fuel_grade,
            odometer_km: row.odometer_km,
            odometer_mi,
            total_cost: row.total_cost,
            currency_code: row.currency_code,
            unit_system: if imperial { "imperial" } else { "metric" },
        }
    }
}

#[derive(Debug, Deserialize)]
pub struct CreateEnergySessionRequest {
    pub session_kind: String,
    pub started_at: DateTime<Utc>,
    pub ended_at: Option<DateTime<Utc>>,
    pub latitude: Option<f64>,
    pub longitude: Option<f64>,
    pub location_name: Option<String>,
    pub primary_energy_start_pct: Option<f64>,
    pub primary_energy_end_pct: Option<f64>,
    pub energy_added_kwh: Option<f64>,
    pub energy_used_kwh: Option<f64>,
    pub peak_kw: Option<f64>,
    pub avg_kw: Option<f64>,
    pub charger_type: Option<String>,
    pub fuel_added_liters: Option<f64>,
    pub fuel_grade: Option<String>,
    pub odometer_km: Option<f64>,
    pub total_cost: Option<f64>,
    pub currency_code: Option<String>,
}

fn parse_vehicle_type(raw: &str) -> Result<VehicleType, AppError> {
    match raw.trim().to_ascii_lowercase().as_str() {
        "car" => Ok(VehicleType::Car),
        "motorcycle" => Ok(VehicleType::Motorcycle),
        "ebike" => Ok(VehicleType::Ebike),
        _ => Err(AppError::Validation(format!(
            "unsupported vehicle_type '{raw}'; expected car, motorcycle, or ebike"
        ))),
    }
}

fn parse_powertrain(raw: &str) -> Result<Powertrain, AppError> {
    match raw.trim().to_ascii_lowercase().as_str() {
        "ev" => Ok(Powertrain::Ev),
        "ice" => Ok(Powertrain::Ice),
        "phev" => Ok(Powertrain::Phev),
        "hybrid" => Ok(Powertrain::Hybrid),
        _ => Err(AppError::Validation(format!(
            "unsupported powertrain '{raw}'; expected ev, ice, phev, or hybrid"
        ))),
    }
}

fn validate_energy_session_request(req: &CreateEnergySessionRequest) -> Result<(), AppError> {
    if req.session_kind != "charge" && req.session_kind != "refuel" {
        return Err(AppError::Validation(
            "session_kind must be 'charge' or 'refuel'".to_owned(),
        ));
    }
    if let (Some(peak), Some(avg)) = (req.peak_kw, req.avg_kw) {
        if peak < avg {
            return Err(AppError::Validation(
                "peak_kw must be greater than or equal to avg_kw".to_owned(),
            ));
        }
    }
    if let Some(ended_at) = req.ended_at {
        if ended_at < req.started_at {
            return Err(AppError::Validation(
                "ended_at must not precede started_at".to_owned(),
            ));
        }
    }
    Ok(())
}

async fn list_vehicles(
    State(state): State<AppState>,
    auth: AuthUser,
) -> Result<Json<Vec<OdometrixVehicleDto>>, AppError> {
    let rows = sqlx::query_as::<_, OdometrixVehicleDto>(
        "SELECT
            v.id,
            COALESCE(v.display_name, v.name, v.model) AS display_name,
            v.vin,
            v.provider,
            v.vehicle_type,
            v.powertrain,
            v.connection_mode,
            v.capabilities,
            vc.status AS connection_status,
            v.last_seen_at AS last_telemetry_at
         FROM odometrix.vehicles v
         JOIN odometrix.vehicle_memberships vm
           ON vm.vehicle_id = v.id AND vm.user_id = $1
         LEFT JOIN odometrix.vehicle_connections vc
           ON vc.vehicle_id = v.id
         WHERE ($2::uuid IS NULL OR v.id = $2)
         ORDER BY v.created_at ASC",
    )
    .bind(auth.user_id)
    .bind(auth.api_vehicle_id)
    .fetch_all(&state.pool)
    .await?;

    Ok(Json(rows))
}

async fn create_vehicle(
    State(state): State<AppState>,
    auth: AuthUser,
    Json(req): Json<CreateVehicleRequest>,
) -> Result<Json<OdometrixVehicleDto>, AppError> {
    if auth.api_access_level.as_deref() == Some("view") {
        return Err(AppError::Forbidden);
    }

    let display_name = req.display_name.trim();
    if display_name.is_empty() {
        return Err(AppError::Validation(
            "display_name must not be empty".to_owned(),
        ));
    }

    let provider = ProviderKind::parse(&req.provider)
        .ok_or_else(|| AppError::Validation(format!("unsupported provider '{}'", req.provider)))?;
    let vehicle_type = parse_vehicle_type(&req.vehicle_type)?;
    let powertrain = parse_powertrain(&req.powertrain)?;
    let connection_mode = ConnectionMode::parse(&req.connection_mode).ok_or_else(|| {
        AppError::Validation(format!(
            "unsupported connection_mode '{}'; expected cloud or client_push",
            req.connection_mode
        ))
    })?;

    let capabilities = req.capabilities.unwrap_or_else(|| {
        VehicleCapabilities::default_for(vehicle_type, powertrain, connection_mode)
    });
    let capabilities_json = serde_json::to_value(&capabilities)
        .map_err(|e| AppError::Validation(format!("invalid capabilities: {e}")))?;

    let mut tx = state.pool.begin().await?;

    let (user_role, max_vehicles): (String, i32) =
        sqlx::query_as("SELECT role, max_vehicles FROM odometrix.users WHERE id = $1")
            .bind(auth.user_id)
            .fetch_one(&mut *tx)
            .await?;

    if !matches!(user_role.as_str(), "admin" | "super_user") {
        let owned_count: i64 = sqlx::query_scalar(
            "SELECT COUNT(*) FROM odometrix.vehicle_memberships WHERE user_id = $1 AND role = 'owner'",
        )
        .bind(auth.user_id)
        .fetch_one(&mut *tx)
        .await?;
        if owned_count >= i64::from(max_vehicles) {
            return Err(AppError::ResourceLimited("vehicle quota reached"));
        }
    }

    let vehicle_id: Uuid = sqlx::query_scalar(
        "INSERT INTO odometrix.vehicles
            (user_id, model, vin, name, provider, provider_vehicle_id, vehicle_type, powertrain, connection_mode, display_name, capabilities)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11)
         RETURNING id",
    )
    .bind(auth.user_id)
    .bind(display_name)
    .bind(req.vin.as_deref())
    .bind(display_name)
    .bind(provider.as_str())
    .bind(req.provider_vehicle_id.as_deref())
    .bind(vehicle_type.as_str())
    .bind(powertrain.as_str())
    .bind(connection_mode.as_str())
    .bind(display_name)
    .bind(&capabilities_json)
    .fetch_one(&mut *tx)
    .await?;

    sqlx::query(
        "INSERT INTO odometrix.vehicle_memberships (vehicle_id, user_id, role)
         VALUES ($1, $2, 'owner')
         ON CONFLICT (vehicle_id, user_id) DO NOTHING",
    )
    .bind(vehicle_id)
    .bind(auth.user_id)
    .execute(&mut *tx)
    .await?;

    let initial_status = if connection_mode == ConnectionMode::ClientPush {
        "client_push_ready"
    } else {
        "needs_reauth"
    };
    if connection_mode == ConnectionMode::ClientPush {
        sqlx::query(
            "INSERT INTO odometrix.vehicle_connections
                (vehicle_id, user_id, provider, connection_mode, status)
             VALUES ($1, $2, $3, $4, $5)",
        )
        .bind(vehicle_id)
        .bind(auth.user_id)
        .bind(provider.as_str())
        .bind(connection_mode.as_str())
        .bind(initial_status)
        .execute(&mut *tx)
        .await?;
    }

    tx.commit().await?;

    Ok(Json(OdometrixVehicleDto {
        id: vehicle_id,
        display_name: Some(display_name.to_owned()),
        vin: req.vin,
        provider: provider.as_str().to_owned(),
        vehicle_type: vehicle_type.as_str().to_owned(),
        powertrain: powertrain.as_str().to_owned(),
        connection_mode: connection_mode.as_str().to_owned(),
        capabilities: capabilities_json,
        connection_status: Some(initial_status.to_owned()),
        last_telemetry_at: None,
    }))
}

async fn list_energy_sessions(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
    Query(query): Query<EnergySessionListQuery>,
) -> Result<Json<Vec<EnergySessionDto>>, AppError> {
    require_vehicle_read_access(&state.pool, &auth, vehicle_id).await?;

    if let Some(kind) = query.session_kind.as_deref() {
        if kind != "charge" && kind != "refuel" {
            return Err(AppError::Validation(
                "session_kind filter must be 'charge' or 'refuel'".to_owned(),
            ));
        }
    }

    let limit = query.limit.unwrap_or(50).clamp(1, 200);
    let imperial = query
        .units
        .as_deref()
        .is_none_or(|u| !u.eq_ignore_ascii_case("metric"));

    let rows = sqlx::query_as::<_, EnergySessionRow>(
        "SELECT
            id, vehicle_id, session_kind, started_at, ended_at,
            latitude, longitude, location_name,
            primary_energy_start_pct, primary_energy_end_pct,
            energy_added_kwh, energy_used_kwh, peak_kw, avg_kw, charger_type,
            fuel_added_liters, fuel_grade, odometer_km, total_cost, currency_code
         FROM odometrix.energy_sessions
         WHERE vehicle_id = $1
           AND ($2::text IS NULL OR session_kind = $2)
         ORDER BY started_at DESC
         LIMIT $3",
    )
    .bind(vehicle_id)
    .bind(query.session_kind.as_deref())
    .bind(limit)
    .fetch_all(&state.pool)
    .await?;

    let dtos = rows
        .into_iter()
        .map(|row| EnergySessionDto::from_row(row, imperial))
        .collect();
    Ok(Json(dtos))
}

async fn create_energy_session(
    State(state): State<AppState>,
    auth: AuthUser,
    Path(vehicle_id): Path<Uuid>,
    Json(req): Json<CreateEnergySessionRequest>,
) -> Result<Json<EnergySessionDto>, AppError> {
    if auth.api_access_level.is_some() {
        return Err(AppError::Forbidden);
    }
    require_vehicle_manager_access(&state.pool, &auth, vehicle_id).await?;
    validate_energy_session_request(&req)?;

    let row = sqlx::query_as::<_, EnergySessionRow>(
        "INSERT INTO odometrix.energy_sessions (
            vehicle_id, user_id, session_kind, started_at, ended_at,
            latitude, longitude, location_name,
            primary_energy_start_pct, primary_energy_end_pct,
            energy_added_kwh, energy_used_kwh, peak_kw, avg_kw, charger_type,
            fuel_added_liters, fuel_grade, odometer_km, total_cost, currency_code
         )
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, $14, $15, $16, $17, $18, $19, $20)
         RETURNING
            id, vehicle_id, session_kind, started_at, ended_at,
            latitude, longitude, location_name,
            primary_energy_start_pct, primary_energy_end_pct,
            energy_added_kwh, energy_used_kwh, peak_kw, avg_kw, charger_type,
            fuel_added_liters, fuel_grade, odometer_km, total_cost, currency_code",
    )
    .bind(vehicle_id)
    .bind(auth.user_id)
    .bind(&req.session_kind)
    .bind(req.started_at)
    .bind(req.ended_at)
    .bind(req.latitude)
    .bind(req.longitude)
    .bind(req.location_name.as_deref())
    .bind(req.primary_energy_start_pct)
    .bind(req.primary_energy_end_pct)
    .bind(req.energy_added_kwh)
    .bind(req.energy_used_kwh)
    .bind(req.peak_kw)
    .bind(req.avg_kw)
    .bind(req.charger_type.as_deref())
    .bind(req.fuel_added_liters)
    .bind(req.fuel_grade.as_deref())
    .bind(req.odometer_km)
    .bind(req.total_cost)
    .bind(req.currency_code.as_deref().or(Some("USD")))
    .fetch_one(&state.pool)
    .await?;

    Ok(Json(EnergySessionDto::from_row(row, true)))
}

pub fn build_openapi_document() -> serde_json::Value {
    serde_json::json!({
        "openapi": "3.1.0",
        "info": {
            "title": "Odometrix Multi-Vehicle Telemetry API",
            "version": "1.0.0",
            "description": "Capability-aware multi-vehicle telemetry, energy sessions, client-push ingestion, and read-only MCP surface."
        },
        "paths": {
            "/api/v1/vehicles": {
                "get": {
                    "summary": "List accessible vehicles with capability matrices",
                    "responses": { "200": { "description": "Array of OdometrixVehicleDto" } }
                },
                "post": {
                    "summary": "Register a cloud or client_push vehicle",
                    "responses": { "200": { "description": "Created OdometrixVehicleDto" } }
                }
            },
            "/api/v1/vehicles/{vehicle_id}/telemetry/batch": {
                "post": {
                    "summary": "Ingest a plain or gzip-compressed batch of canonical TelemetryFrames",
                    "responses": { "200": { "description": "BatchIngestSummary" } }
                }
            },
            "/api/v1/vehicles/{vehicle_id}/energy-sessions": {
                "get": {
                    "summary": "List charge and refuel sessions for a vehicle",
                    "responses": { "200": { "description": "Array of EnergySessionDto" } }
                },
                "post": {
                    "summary": "Record a charge or refuel session with Peak >= Avg validation",
                    "responses": { "200": { "description": "Created EnergySessionDto" } }
                }
            },
            "/api/v1/openapi.json": {
                "get": {
                    "summary": "OpenAPI 3.1 specification for Odometrix /api/v1 endpoints",
                    "responses": { "200": { "description": "OpenAPI JSON" } }
                }
            },
            "/api/v1/mcp": {
                "post": {
                    "summary": "Read-only Model Context Protocol (JSON-RPC 2.0) endpoint",
                    "responses": { "200": { "description": "JSON-RPC 2.0 response" } }
                }
            }
        }
    })
}

async fn openapi_spec() -> Json<serde_json::Value> {
    Json(build_openapi_document())
}

#[derive(Debug, Deserialize)]
pub struct McpRequest {
    pub jsonrpc: String,
    pub id: Option<serde_json::Value>,
    pub method: String,
    pub params: Option<serde_json::Value>,
}

#[derive(Debug, Serialize)]
pub struct McpResponse {
    pub jsonrpc: &'static str,
    pub id: serde_json::Value,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub result: Option<serde_json::Value>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub error: Option<McpError>,
}

#[derive(Debug, Serialize)]
pub struct McpError {
    pub code: i32,
    pub message: String,
}

fn mcp_ok(id: serde_json::Value, result: serde_json::Value) -> McpResponse {
    McpResponse {
        jsonrpc: "2.0",
        id,
        result: Some(result),
        error: None,
    }
}

fn mcp_err(id: serde_json::Value, code: i32, message: impl Into<String>) -> McpResponse {
    McpResponse {
        jsonrpc: "2.0",
        id,
        result: None,
        error: Some(McpError {
            code,
            message: message.into(),
        }),
    }
}

pub fn mcp_tools_manifest() -> serde_json::Value {
    serde_json::json!({
        "tools": [
            {
                "name": "list_vehicles",
                "description": "List vehicles accessible to the authenticated user along with powertrain and capabilities.",
                "inputSchema": { "type": "object", "properties": {}, "additionalProperties": false }
            },
            {
                "name": "get_latest_telemetry",
                "description": "Fetch the latest canonical telemetry snapshot for a specific vehicle.",
                "inputSchema": {
                    "type": "object",
                    "properties": { "vehicle_id": { "type": "string", "format": "uuid" } },
                    "required": ["vehicle_id"]
                }
            },
            {
                "name": "list_energy_sessions",
                "description": "List recent charge or refuel sessions for a specific vehicle.",
                "inputSchema": {
                    "type": "object",
                    "properties": {
                        "vehicle_id": { "type": "string", "format": "uuid" },
                        "session_kind": { "type": "string", "enum": ["charge", "refuel"] },
                        "limit": { "type": "integer", "minimum": 1, "maximum": 50 }
                    },
                    "required": ["vehicle_id"]
                }
            }
        ]
    })
}

#[derive(Debug, Serialize, sqlx::FromRow)]
struct LatestTelemetryRow {
    pub recorded_at: DateTime<Utc>,
    pub primary_energy_pct: Option<f64>,
    pub secondary_energy_pct: Option<f64>,
    pub primary_range_km: Option<f64>,
    pub energy_rate_kw: Option<f64>,
    pub fuel_flow_lph: Option<f64>,
    pub odometer_km: Option<f64>,
    pub speed_mps: Option<f64>,
    pub battery_12v_v: Option<f64>,
    pub source_provider: Option<String>,
}

async fn mcp_dispatch(
    State(state): State<AppState>,
    auth: AuthUser,
    Json(req): Json<McpRequest>,
) -> Json<McpResponse> {
    let id = req.id.unwrap_or(serde_json::Value::Null);
    if req.jsonrpc != "2.0" {
        return Json(mcp_err(id, -32600, "jsonrpc must be '2.0'"));
    }

    match req.method.as_str() {
        "initialize" => Json(mcp_ok(
            id,
            serde_json::json!({
                "protocolVersion": "2024-11-05",
                "capabilities": { "tools": {} },
                "serverInfo": { "name": "odometrix-mcp", "version": "1.0.0" }
            }),
        )),
        "tools/list" => Json(mcp_ok(id, mcp_tools_manifest())),
        "tools/call" => {
            let params = req.params.unwrap_or_default();
            let name = params
                .get("name")
                .and_then(|v| v.as_str())
                .unwrap_or_default();
            let args = params
                .get("arguments")
                .cloned()
                .unwrap_or_else(|| serde_json::json!({}));

            match name {
                "list_vehicles" => match list_vehicles(State(state), auth).await {
                    Ok(Json(vehicles)) => Json(mcp_ok(
                        id,
                        serde_json::json!({
                            "content": [{ "type": "text", "text": serde_json::to_string(&vehicles).unwrap_or_default() }]
                        }),
                    )),
                    Err(e) => Json(mcp_err(id, -32000, e.to_string())),
                },
                "get_latest_telemetry" => {
                    let Some(vid_str) = args.get("vehicle_id").and_then(|v| v.as_str()) else {
                        return Json(mcp_err(id, -32602, "missing vehicle_id"));
                    };
                    let Ok(vehicle_id) = Uuid::parse_str(vid_str) else {
                        return Json(mcp_err(id, -32602, "invalid vehicle_id UUID"));
                    };
                    if let Err(e) =
                        require_vehicle_read_access(&state.pool, &auth, vehicle_id).await
                    {
                        return Json(mcp_err(id, -32001, e.to_string()));
                    }
                    let row = sqlx::query_as::<_, LatestTelemetryRow>(
                        "SELECT
                            time AS recorded_at,
                            primary_energy_pct,
                            secondary_energy_pct,
                            primary_range_km,
                            energy_rate_kw,
                            fuel_flow_lph,
                            odometer_km,
                            speed_mps,
                            battery_12v_v,
                            source_provider
                         FROM timeseries.telemetry
                         WHERE vehicle_id = $1
                         ORDER BY time DESC
                         LIMIT 1",
                    )
                    .bind(vehicle_id)
                    .fetch_optional(&state.pool)
                    .await;

                    match row {
                        Ok(data) => Json(mcp_ok(
                            id,
                            serde_json::json!({
                                "content": [{ "type": "text", "text": serde_json::to_string(&data).unwrap_or_default() }]
                            }),
                        )),
                        Err(e) => Json(mcp_err(id, -32000, e.to_string())),
                    }
                }
                "list_energy_sessions" => {
                    let Some(vid_str) = args.get("vehicle_id").and_then(|v| v.as_str()) else {
                        return Json(mcp_err(id, -32602, "missing vehicle_id"));
                    };
                    let Ok(vehicle_id) = Uuid::parse_str(vid_str) else {
                        return Json(mcp_err(id, -32602, "invalid vehicle_id UUID"));
                    };
                    let query = EnergySessionListQuery {
                        session_kind: args
                            .get("session_kind")
                            .and_then(|v| v.as_str())
                            .map(str::to_owned),
                        limit: args
                            .get("limit")
                            .and_then(|v| v.as_i64())
                            .map(|l| l.clamp(1, 50)),
                        units: Some("metric".to_owned()),
                    };
                    match list_energy_sessions(State(state), auth, Path(vehicle_id), Query(query))
                        .await
                    {
                        Ok(Json(sessions)) => Json(mcp_ok(
                            id,
                            serde_json::json!({
                                "content": [{ "type": "text", "text": serde_json::to_string(&sessions).unwrap_or_default() }]
                            }),
                        )),
                        Err(e) => Json(mcp_err(id, -32000, e.to_string())),
                    }
                }
                other => Json(mcp_err(id, -32601, format!("unknown MCP tool '{other}'"))),
            }
        }
        other => Json(mcp_err(id, -32601, format!("method not found: {other}"))),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn openapi_document_includes_phase5_paths() {
        let doc = build_openapi_document();
        assert_eq!(doc["openapi"], "3.1.0");
        assert!(doc["paths"]["/api/v1/vehicles"].is_object());
        assert!(doc["paths"]["/api/v1/vehicles/{vehicle_id}/energy-sessions"].is_object());
        assert!(doc["paths"]["/api/v1/vehicles/{vehicle_id}/telemetry/batch"].is_object());
        assert!(doc["paths"]["/api/v1/openapi.json"].is_object());
        assert!(doc["paths"]["/api/v1/mcp"].is_object());
    }

    #[test]
    fn energy_session_validation_enforces_peak_ge_avg() {
        let valid = CreateEnergySessionRequest {
            session_kind: "charge".to_owned(),
            started_at: Utc::now(),
            ended_at: None,
            latitude: None,
            longitude: None,
            location_name: None,
            primary_energy_start_pct: Some(20.0),
            primary_energy_end_pct: Some(80.0),
            energy_added_kwh: Some(60.0),
            energy_used_kwh: None,
            peak_kw: Some(150.0),
            avg_kw: Some(110.0),
            charger_type: Some("DCFC".to_owned()),
            fuel_added_liters: None,
            fuel_grade: None,
            odometer_km: Some(12000.0),
            total_cost: Some(24.0),
            currency_code: Some("USD".to_owned()),
        };
        assert!(validate_energy_session_request(&valid).is_ok());

        let invalid = CreateEnergySessionRequest {
            peak_kw: Some(50.0),
            avg_kw: Some(90.0),
            ..valid
        };
        assert!(matches!(
            validate_energy_session_request(&invalid),
            Err(AppError::Validation(_))
        ));
    }

    #[test]
    fn mcp_manifest_exposes_three_readonly_tools() {
        let manifest = mcp_tools_manifest();
        let tools = manifest["tools"].as_array().unwrap();
        let names: Vec<&str> = tools.iter().filter_map(|t| t["name"].as_str()).collect();
        assert_eq!(
            names,
            vec![
                "list_vehicles",
                "get_latest_telemetry",
                "list_energy_sessions"
            ]
        );
    }
}
