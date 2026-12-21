//! Rivian vehicle actions, R2-aware capability registry, phone-key crypto,
//! and Parallax command envelope scaffolding.
//!
//! Tier A (`cloud`) actions work immediately using existing Rivian account
//! credentials (`refresh_state`, `precondition_now`, `send_location`).
//! Tier B (`signed`) actions require a paired digital phone key
//! (`enrollment_state = 'paired'`) and route via Parallax on R2/Gen 2 vehicles.

use anyhow::{anyhow, Result};
use aws_lc_rs::{
    rand::SystemRandom,
    signature::{EcdsaKeyPair, KeyPair, ECDSA_P256_SHA256_ASN1_SIGNING},
};
use base64::{engine::general_purpose::STANDARD as BASE64, Engine};
use chrono::{DateTime, Datelike, Duration as ChronoDuration, Timelike, Utc};
use prost::Message as ProstMessage;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use sqlx::PgPool;
use uuid::Uuid;

use crate::ingestion::{
    rivian_poll::{self, DepartureScheduleInput},
    session_store::{decrypt_json, encrypt_json, RivianTokenBundle},
};

const RIVIAN_GATEWAY_URL: &str = "https://rivian.com/api/gql/gateway/graphql";

/// High-level actions exposed by Odometrix's vehicle action API.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum VehicleActionKind {
    // Tier A — cloud-only (no phone key required)
    RefreshState,
    PreconditionNow,
    SendLocation,
    // Tier B — signed vehicle controls (require paired phone key)
    Lock,
    Unlock,
    Wake,
    PanicAlarm,
    OpenFrunk,
    CloseFrunk,
    OpenLiftgate,
    CloseLiftgate,
    OpenChargePort,
    CloseChargePort,
    VentWindows,
    CloseWindows,
    OpenTonneau,
    CloseTonneau,
    OpenSideBinLeft,
    OpenSideBinRight,
    ClimateOn,
    ClimateOff,
    DefrostOn,
    DefrostOff,
    PetModeOn,
    PetModeOff,
    StartCharging,
    StopCharging,
    SetChargeLimit,
}

impl VehicleActionKind {
    pub const ALL: &'static [Self] = &[
        Self::RefreshState,
        Self::PreconditionNow,
        Self::SendLocation,
        Self::Lock,
        Self::Unlock,
        Self::Wake,
        Self::PanicAlarm,
        Self::OpenFrunk,
        Self::CloseFrunk,
        Self::OpenLiftgate,
        Self::CloseLiftgate,
        Self::OpenChargePort,
        Self::CloseChargePort,
        Self::VentWindows,
        Self::CloseWindows,
        Self::OpenTonneau,
        Self::CloseTonneau,
        Self::OpenSideBinLeft,
        Self::OpenSideBinRight,
        Self::ClimateOn,
        Self::ClimateOff,
        Self::DefrostOn,
        Self::DefrostOff,
        Self::PetModeOn,
        Self::PetModeOff,
        Self::StartCharging,
        Self::StopCharging,
        Self::SetChargeLimit,
    ];

    pub fn as_str(self) -> &'static str {
        match self {
            Self::RefreshState => "refresh_state",
            Self::PreconditionNow => "precondition_now",
            Self::SendLocation => "send_location",
            Self::Lock => "lock",
            Self::Unlock => "unlock",
            Self::Wake => "wake",
            Self::PanicAlarm => "panic_alarm",
            Self::OpenFrunk => "open_frunk",
            Self::CloseFrunk => "close_frunk",
            Self::OpenLiftgate => "open_liftgate",
            Self::CloseLiftgate => "close_liftgate",
            Self::OpenChargePort => "open_charge_port",
            Self::CloseChargePort => "close_charge_port",
            Self::VentWindows => "vent_windows",
            Self::CloseWindows => "close_windows",
            Self::OpenTonneau => "open_tonneau",
            Self::CloseTonneau => "close_tonneau",
            Self::OpenSideBinLeft => "open_side_bin_left",
            Self::OpenSideBinRight => "open_side_bin_right",
            Self::ClimateOn => "climate_on",
            Self::ClimateOff => "climate_off",
            Self::DefrostOn => "defrost_on",
            Self::DefrostOff => "defrost_off",
            Self::PetModeOn => "pet_mode_on",
            Self::PetModeOff => "pet_mode_off",
            Self::StartCharging => "start_charging",
            Self::StopCharging => "stop_charging",
            Self::SetChargeLimit => "set_charge_limit",
        }
    }

    pub fn label(self) -> &'static str {
        match self {
            Self::RefreshState => "Refresh state",
            Self::PreconditionNow => "Precondition now",
            Self::SendLocation => "Send location",
            Self::Lock => "Lock",
            Self::Unlock => "Unlock",
            Self::Wake => "Wake vehicle",
            Self::PanicAlarm => "Panic alarm",
            Self::OpenFrunk => "Open frunk",
            Self::CloseFrunk => "Close frunk",
            Self::OpenLiftgate => "Open liftgate",
            Self::CloseLiftgate => "Close liftgate",
            Self::OpenChargePort => "Open charge port",
            Self::CloseChargePort => "Close charge port",
            Self::VentWindows => "Vent windows",
            Self::CloseWindows => "Close windows",
            Self::OpenTonneau => "Open tonneau",
            Self::CloseTonneau => "Close tonneau",
            Self::OpenSideBinLeft => "Open left side bin",
            Self::OpenSideBinRight => "Open right side bin",
            Self::ClimateOn => "Climate on",
            Self::ClimateOff => "Climate off",
            Self::DefrostOn => "Defrost on",
            Self::DefrostOff => "Defrost off",
            Self::PetModeOn => "Pet mode on",
            Self::PetModeOff => "Pet mode off",
            Self::StartCharging => "Start charging",
            Self::StopCharging => "Stop charging",
            Self::SetChargeLimit => "Set charge limit",
        }
    }

    pub fn category(self) -> &'static str {
        match self {
            Self::RefreshState | Self::SendLocation => "status",
            Self::Lock | Self::Unlock | Self::Wake | Self::PanicAlarm => "security",
            Self::OpenFrunk
            | Self::CloseFrunk
            | Self::OpenLiftgate
            | Self::CloseLiftgate
            | Self::OpenChargePort
            | Self::CloseChargePort
            | Self::VentWindows
            | Self::CloseWindows
            | Self::OpenTonneau
            | Self::CloseTonneau
            | Self::OpenSideBinLeft
            | Self::OpenSideBinRight => "closures",
            Self::PreconditionNow
            | Self::ClimateOn
            | Self::ClimateOff
            | Self::DefrostOn
            | Self::DefrostOff
            | Self::PetModeOn
            | Self::PetModeOff => "climate",
            Self::StartCharging | Self::StopCharging | Self::SetChargeLimit => "charging",
        }
    }

    pub fn tier(self) -> &'static str {
        match self {
            Self::RefreshState | Self::PreconditionNow | Self::SendLocation => "cloud",
            _ => "signed",
        }
    }

    pub fn requires_confirmation(self) -> bool {
        matches!(
            self,
            Self::Unlock
                | Self::PanicAlarm
                | Self::OpenFrunk
                | Self::OpenLiftgate
                | Self::OpenTonneau
                | Self::VentWindows
        )
    }

    /// Parallax RVM domain topic for R2/Gen 2 commands.
    pub fn parallax_rvm_topic(self) -> Option<&'static str> {
        match self {
            Self::Lock | Self::Unlock => Some("body.locks.command"),
            Self::OpenFrunk
            | Self::CloseFrunk
            | Self::OpenLiftgate
            | Self::CloseLiftgate
            | Self::OpenChargePort
            | Self::CloseChargePort => Some("body.closures.command"),
            Self::ClimateOn
            | Self::ClimateOff
            | Self::DefrostOn
            | Self::DefrostOff
            | Self::PetModeOn
            | Self::PetModeOff => Some("comfort.cabin.command"),
            Self::StartCharging | Self::StopCharging | Self::SetChargeLimit => {
                Some("charging.session.command")
            }
            Self::Wake | Self::PanicAlarm => Some("vehicle.power.command"),
            Self::VentWindows
            | Self::CloseWindows
            | Self::OpenTonneau
            | Self::CloseTonneau
            | Self::OpenSideBinLeft
            | Self::OpenSideBinRight
            | Self::RefreshState
            | Self::PreconditionNow
            | Self::SendLocation => None,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct VehicleActionDescriptor {
    pub action: VehicleActionKind,
    pub label: String,
    pub category: String,
    pub tier: String,
    pub supported: bool,
    pub available: bool,
    pub unavailable_reason: Option<String>,
    pub requires_confirmation: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct VehicleActionCapabilities {
    pub vehicle_id: Uuid,
    pub provider: String,
    pub model: Option<String>,
    pub transport: String,
    pub phone_key_paired: bool,
    pub phone_key_state: Option<String>,
    pub actions: Vec<VehicleActionDescriptor>,
}

/// Normalize Rivian model string into `R2`, `R1S`, `R1T`, or uppercase fallback.
pub fn normalize_model(model: Option<&str>) -> Option<String> {
    let raw = model?.trim().to_ascii_uppercase();
    if raw.is_empty() {
        return None;
    }
    if raw.contains("R2") {
        Some("R2".to_owned())
    } else if raw.contains("R1T") {
        Some("R1T".to_owned())
    } else if raw.contains("R1S") {
        Some("R1S".to_owned())
    } else {
        Some(raw)
    }
}

/// Compute vehicle-model-aware action capabilities.
///
/// R2 vehicles route direct commands via Parallax and omit remote window,
/// power tonneau, and side-bin/gear-tunnel controls.
pub fn capabilities_for_vehicle(
    vehicle_id: Uuid,
    provider: &str,
    model: Option<&str>,
    phone_key_state: Option<&str>,
    is_demo: bool,
) -> VehicleActionCapabilities {
    let normalized = normalize_model(model);
    let phone_key_paired = phone_key_state == Some("paired");
    let is_r2 = normalized.as_deref() == Some("R2");
    let is_r1t = normalized.as_deref() == Some("R1T");

    let transport = if is_r2 {
        "parallax".to_owned()
    } else {
        "legacy_gql".to_owned()
    };

    let supports_windows = !is_r2;
    let supports_tonneau = is_r1t;
    let supports_side_bins = is_r1t;

    let actions = VehicleActionKind::ALL
        .iter()
        .copied()
        .map(|action| {
            let supported = match action {
                VehicleActionKind::VentWindows | VehicleActionKind::CloseWindows => {
                    supports_windows
                }
                VehicleActionKind::OpenTonneau | VehicleActionKind::CloseTonneau => {
                    supports_tonneau
                }
                VehicleActionKind::OpenSideBinLeft | VehicleActionKind::OpenSideBinRight => {
                    supports_side_bins
                }
                _ => true,
            };

            let (available, unavailable_reason) = if is_demo {
                (
                    false,
                    Some("Demo vehicles do not support live Rivian actions".to_owned()),
                )
            } else if !supported {
                let reason = match normalized.as_deref() {
                    Some(m) => format!("Not supported on {m}"),
                    None => "Not supported on this vehicle model".to_owned(),
                };
                (false, Some(reason))
            } else if action.tier() == "cloud" || phone_key_paired {
                (true, None)
            } else {
                (
                    false,
                    Some("Pair a Rivian phone key to enable direct vehicle controls".to_owned()),
                )
            };

            VehicleActionDescriptor {
                action,
                label: action.label().to_owned(),
                category: action.category().to_owned(),
                tier: action.tier().to_owned(),
                supported,
                available,
                unavailable_reason,
                requires_confirmation: action.requires_confirmation(),
            }
        })
        .collect();

    VehicleActionCapabilities {
        vehicle_id,
        provider: provider.to_owned(),
        model: normalized,
        transport,
        phone_key_paired,
        phone_key_state: phone_key_state.map(str::to_owned),
        actions,
    }
}

/// Validated parameters for `send_location`.
#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct SendLocationParams {
    pub latitude: f64,
    pub longitude: f64,
    #[serde(default)]
    pub name: Option<String>,
    #[serde(default)]
    pub address: Option<String>,
}

impl SendLocationParams {
    pub fn validate(&self) -> Result<()> {
        if !self.latitude.is_finite() || !(-90.0..=90.0).contains(&self.latitude) {
            anyhow::bail!("latitude must be between -90 and 90");
        }
        if !self.longitude.is_finite() || !(-180.0..=180.0).contains(&self.longitude) {
            anyhow::bail!("longitude must be between -180 and 180");
        }
        Ok(())
    }
}

/// Validated parameters for `precondition_now`.
#[derive(Debug, Clone, Deserialize, Serialize, Default)]
pub struct PreconditionNowParams {
    /// Target cabin temperature in Celsius (default: 21.0°C / ~70°F).
    #[serde(default)]
    pub target_temp_c: Option<f64>,
    #[serde(default)]
    pub defrost: Option<bool>,
}

impl PreconditionNowParams {
    pub fn validate(&self) -> Result<(f64, bool)> {
        let temp_c = self.target_temp_c.unwrap_or(21.0);
        if !temp_c.is_finite() || !(15.0..=30.0).contains(&temp_c) {
            anyhow::bail!("target_temp_c must be between 15.0 and 30.0");
        }
        Ok((temp_c, self.defrost.unwrap_or(false)))
    }
}

// ── Phone key crypto (P-256 + age encryption) ────────────────────────────────

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StoredPhoneKeyMaterial {
    pub private_key_pkcs8_b64: String,
    pub shared_secret_b64: Option<String>,
}

pub struct GeneratedPhoneKey {
    pub public_key_pem: String,
    pub encrypted_key_material: Vec<u8>,
}

/// Generate a P-256 (`secp256r1`) phone keypair and encrypt private material with `age`.
pub fn generate_encrypted_phone_key(age_key: &str) -> Result<GeneratedPhoneKey> {
    let rng = SystemRandom::new();
    let pkcs8 = EcdsaKeyPair::generate_pkcs8(&ECDSA_P256_SHA256_ASN1_SIGNING, &rng)
        .map_err(|_| anyhow!("failed to generate P-256 phone keypair"))?;
    let pair = EcdsaKeyPair::from_pkcs8(&ECDSA_P256_SHA256_ASN1_SIGNING, pkcs8.as_ref())
        .map_err(|_| anyhow!("failed to parse generated P-256 phone keypair"))?;

    let pub_b64 = BASE64.encode(pair.public_key().as_ref());
    let public_key_pem = format!(
        "-----BEGIN PUBLIC KEY-----\n{}\n-----END PUBLIC KEY-----",
        pub_b64
    );

    let material = StoredPhoneKeyMaterial {
        private_key_pkcs8_b64: BASE64.encode(pkcs8.as_ref()),
        shared_secret_b64: None,
    };

    let identity: age::x25519::Identity = age_key
        .parse()
        .map_err(|e| anyhow!("invalid age key: {e}"))?;
    let encrypted_key_material = encrypt_json(&material, &identity)?;

    Ok(GeneratedPhoneKey {
        public_key_pem,
        encrypted_key_material,
    })
}

pub fn decrypt_phone_key_material(
    ciphertext: &[u8],
    age_key: &str,
) -> Result<StoredPhoneKeyMaterial> {
    let identity: age::x25519::Identity = age_key
        .parse()
        .map_err(|e| anyhow!("invalid age key: {e}"))?;
    decrypt_json(ciphertext, &identity)
}

pub fn update_phone_key_shared_secret(
    existing_ciphertext: &[u8],
    shared_secret_b64: String,
    age_key: &str,
) -> Result<Vec<u8>> {
    let mut material = decrypt_phone_key_material(existing_ciphertext, age_key)?;
    material.shared_secret_b64 = Some(shared_secret_b64);
    let identity: age::x25519::Identity = age_key
        .parse()
        .map_err(|e| anyhow!("invalid age key: {e}"))?;
    encrypt_json(&material, &identity)
}

// ── Parallax command protobuf envelope (R2 / Gen 2) ──────────────────────────

#[derive(Clone, PartialEq, ProstMessage)]
pub struct ParallaxOperationRequest {
    #[prost(string, tag = "1")]
    pub command_id: String,
    #[prost(string, tag = "2")]
    pub rvm_topic: String,
    #[prost(string, tag = "3")]
    pub action: String,
    #[prost(int64, tag = "4")]
    pub timestamp_ms: i64,
    #[prost(string, tag = "5")]
    pub payload_json: String,
}

/// Build a base64-encoded Parallax protobuf command envelope ready for
/// `sendParallaxPayload`.
pub fn build_parallax_command_envelope(
    command_id: &str,
    action: VehicleActionKind,
    params: &Value,
    now: DateTime<Utc>,
) -> Result<(String, String)> {
    let rvm_topic = action
        .parallax_rvm_topic()
        .ok_or_else(|| anyhow!("action {} has no Parallax RVM topic", action.as_str()))?;
    let envelope = ParallaxOperationRequest {
        command_id: command_id.to_owned(),
        rvm_topic: rvm_topic.to_owned(),
        action: action.as_str().to_owned(),
        timestamp_ms: now.timestamp_millis(),
        payload_json: serde_json::to_string(params)?,
    };
    let encoded = envelope.encode_to_vec();
    Ok((rvm_topic.to_owned(), BASE64.encode(encoded)))
}

// ── Rivian GraphQL operations ────────────────────────────────────────────────

const GET_VEHICLE_STATE_QUERY: &str = r#"
    query GetVehicleState($id: String!) {
      vehicleState(id: $id) {
        gnssLocation { latitude longitude timeStamp }
        batteryLevel { value timeStamp }
        distanceToEmpty { value timeStamp }
        vehicleMileage { value timeStamp }
        powerState { value timeStamp }
        chargerState { value timeStamp }
      }
    }
"#;

const SEND_LOCATION_MUTATION: &str = r#"
    mutation sendVehicleOperation($attrs: VehicleOperationAttributes!) {
      sendVehicleOperation(attrs: $attrs) {
        id
        state
      }
    }
"#;

const SEND_PARALLAX_PAYLOAD_MUTATION: &str = r#"
    mutation sendParallaxPayload($vehicleId: String!, $rvm: String!, $payload: String!) {
      sendParallaxPayload(vehicleId: $vehicleId, rvm: $rvm, payload: $payload) {
        id
        state
      }
    }
"#;

const GET_USER_ENROLLMENT_INFO_QUERY: &str = r#"
    query getUserInfo {
      currentUser {
        id
        vehicles {
          id
          vas {
            vasVehicleId
            vehiclePublicKey
          }
        }
      }
    }
"#;

const ENROLL_PHONE_MUTATION: &str = r#"
    mutation EnrollPhone($attrs: EnrollPhoneAttributes!) {
      enrollPhone(attrs: $attrs) {
        __typename
        success
      }
    }
"#;

const DISENROLL_PHONE_MUTATION: &str = r#"
    mutation disenrollPhone($phoneId: String!) {
      disenrollPhone(phoneId: $phoneId) {
        success
      }
    }
"#;

/// Trigger an immediate Rivian `GetVehicleState` cloud refresh.
pub async fn refresh_vehicle_state_for_vehicle(
    vehicle_id: Uuid,
    pool: &PgPool,
    client: &reqwest::Client,
    age_key: &str,
) -> Result<Value> {
    rivian_poll::with_vehicle_auth_retry(
        vehicle_id,
        pool,
        client,
        age_key,
        "refresh_vehicle_state",
        move |rivian_vehicle_id, tokens: &RivianTokenBundle, _pool, client| {
            let ext_id = rivian_vehicle_id.to_owned();
            Box::pin(async move {
                let raw: Value = rivian_poll::gql_request(
                    client,
                    RIVIAN_GATEWAY_URL,
                    tokens,
                    "GetVehicleState",
                    GET_VEHICLE_STATE_QUERY,
                    json!({ "id": ext_id }),
                )
                .await?;
                Ok(raw)
            })
        },
    )
    .await
}

/// Push a destination coordinate directly to Rivian navigation (Tier A).
pub async fn send_location_for_vehicle(
    vehicle_id: Uuid,
    params: &SendLocationParams,
    pool: &PgPool,
    client: &reqwest::Client,
    age_key: &str,
) -> Result<Option<String>> {
    params.validate()?;
    let params = params.clone();
    rivian_poll::with_vehicle_auth_retry(
        vehicle_id,
        pool,
        client,
        age_key,
        "send_location",
        move |rivian_vehicle_id, tokens: &RivianTokenBundle, _pool, client| {
            let ext_id = rivian_vehicle_id.to_owned();
            let params = params.clone();
            Box::pin(async move {
                let raw: Value = rivian_poll::gql_request(
                    client,
                    RIVIAN_GATEWAY_URL,
                    tokens,
                    "sendVehicleOperation",
                    SEND_LOCATION_MUTATION,
                    json!({
                        "attrs": {
                            "vehicleId": ext_id,
                            "operation": "NAVIGATION_DESTINATION",
                            "params": {
                                "latitude": params.latitude,
                                "longitude": params.longitude,
                                "name": params.name,
                                "address": params.address,
                            }
                        }
                    }),
                )
                .await?;
                Ok(raw
                    .pointer("/sendVehicleOperation/id")
                    .and_then(Value::as_str)
                    .map(str::to_owned))
            })
        },
    )
    .await
}

/// Start a quick cabin preconditioning session via a short-lived departure
/// schedule (mirrors `home-assistant-rivian` v2.1+ quick preconditioning).
pub async fn precondition_now_for_vehicle(
    vehicle_id: Uuid,
    params: &PreconditionNowParams,
    pool: &PgPool,
    client: &reqwest::Client,
    age_key: &str,
) -> Result<String> {
    let (temp_c, defrost) = params.validate()?;
    let start = Utc::now() + ChronoDuration::minutes(2);
    let weekday = start.weekday().to_string().to_ascii_uppercase();
    let start_minutes = (start.hour() * 60 + start.minute()) as i32;

    let input = DepartureScheduleInput {
        name: Some("Odometrix Precondition Now".to_owned()),
        enabled: true,
        occurrence: Some(json!({
            "type": "ONCE",
            "days": [weekday],
            "startTimeMinutes": start_minutes,
        })),
        comfort_settings: Some(json!({
            "cabinTemperatureC": temp_c,
            "frontDefrost": defrost,
        })),
    };

    rivian_poll::create_departure_schedule_for_vehicle(vehicle_id, &input, pool, client, age_key)
        .await
}

/// Send a base64-encoded Parallax protobuf command payload (Tier B, R2 / Gen 2).
pub async fn send_parallax_command_for_vehicle(
    vehicle_id: Uuid,
    command_id: &str,
    action: VehicleActionKind,
    params: &Value,
    pool: &PgPool,
    client: &reqwest::Client,
    age_key: &str,
) -> Result<Option<String>> {
    let (rvm_topic, payload_b64) =
        build_parallax_command_envelope(command_id, action, params, Utc::now())?;
    rivian_poll::with_vehicle_auth_retry(
        vehicle_id,
        pool,
        client,
        age_key,
        "send_parallax_payload",
        move |rivian_vehicle_id, tokens: &RivianTokenBundle, _pool, client| {
            let ext_id = rivian_vehicle_id.to_owned();
            let rvm_topic = rvm_topic.clone();
            let payload_b64 = payload_b64.clone();
            Box::pin(async move {
                let raw: Value = rivian_poll::gql_request(
                    client,
                    RIVIAN_GATEWAY_URL,
                    tokens,
                    "sendParallaxPayload",
                    SEND_PARALLAX_PAYLOAD_MUTATION,
                    json!({
                        "vehicleId": ext_id,
                        "rvm": rvm_topic,
                        "payload": payload_b64,
                    }),
                )
                .await?;
                Ok(raw
                    .pointer("/sendParallaxPayload/id")
                    .and_then(Value::as_str)
                    .map(str::to_owned))
            })
        },
    )
    .await
}

/// Register a generated P-256 public key with Rivian via `EnrollPhone`.
pub async fn enroll_phone_key(
    vehicle_id: Uuid,
    public_key_pem: &str,
    device_name: &str,
    pool: &PgPool,
    client: &reqwest::Client,
    age_key: &str,
) -> Result<(String, Option<String>)> {
    let pub_key = public_key_pem.to_owned();
    let device_name = device_name.to_owned();
    rivian_poll::with_vehicle_auth_retry(
        vehicle_id,
        pool,
        client,
        age_key,
        "enroll_phone",
        move |rivian_vehicle_id, tokens: &RivianTokenBundle, _pool, client| {
            let ext_id = rivian_vehicle_id.to_owned();
            let pub_key = pub_key.clone();
            let device_name = device_name.clone();
            Box::pin(async move {
                let user_info: Value = rivian_poll::gql_request(
                    client,
                    RIVIAN_GATEWAY_URL,
                    tokens,
                    "getUserInfo",
                    GET_USER_ENROLLMENT_INFO_QUERY,
                    json!({}),
                )
                .await
                .map_err(|e| {
                    tracing::warn!(vehicle_id = %ext_id, error = %e, "rivian getUserInfo failed before EnrollPhone");
                    anyhow!("Could not fetch Rivian account info for phone key enrollment: {e}")
                })?;

                let user_id = user_info
                    .pointer("/currentUser/id")
                    .and_then(Value::as_str)
                    .map(str::to_owned)
                    .ok_or_else(|| anyhow!("Rivian account info missing user ID"))?;

                let vas_vehicle_id_before = extract_vas_vehicle_id(&user_info, &ext_id);

                let raw: Value = rivian_poll::gql_request(
                    client,
                    RIVIAN_GATEWAY_URL,
                    tokens,
                    "EnrollPhone",
                    ENROLL_PHONE_MUTATION,
                    json!({
                        "attrs": {
                            "userId": user_id,
                            "vehicleId": ext_id,
                            "publicKey": pub_key,
                            "type": "Android",
                            "name": device_name,
                        }
                    }),
                )
                .await
                .map_err(|e| {
                    tracing::warn!(vehicle_id = %ext_id, error = %e, "rivian EnrollPhone mutation failed");
                    anyhow!("Rivian EnrollPhone rejected: {e}")
                })?;

                let success = raw
                    .pointer("/enrollPhone/success")
                    .and_then(Value::as_bool)
                    .unwrap_or(false);
                if !success {
                    tracing::warn!(vehicle_id = %ext_id, response = %raw, "rivian EnrollPhone returned non-success");
                    return Err(anyhow!(
                        "Rivian declined phone key enrollment. Make sure your vehicle has an open key slot."
                    ));
                }

                // Re-query user info best-effort to capture the assigned vasVehicleId.
                let vas_vehicle_id = match rivian_poll::gql_request(
                    client,
                    RIVIAN_GATEWAY_URL,
                    tokens,
                    "getUserInfo",
                    GET_USER_ENROLLMENT_INFO_QUERY,
                    json!({}),
                )
                .await
                {
                    Ok(after) => extract_vas_vehicle_id(&after, &ext_id).or(vas_vehicle_id_before),
                    Err(_) => vas_vehicle_id_before,
                };

                let phone_id = raw
                    .pointer("/enrollPhone/phoneId")
                    .and_then(Value::as_str)
                    .map(str::to_owned)
                    .unwrap_or_else(|| format!("odx-{}", Uuid::new_v4()));

                Ok((phone_id, vas_vehicle_id))
            })
        },
    )
    .await
}

fn extract_vas_vehicle_id(user_info: &Value, rivian_vehicle_id: &str) -> Option<String> {
    user_info
        .pointer("/currentUser/vehicles")
        .and_then(Value::as_array)
        .and_then(|vehicles| {
            vehicles
                .iter()
                .find(|v| v.get("id").and_then(Value::as_str) == Some(rivian_vehicle_id))
        })
        .and_then(|v| v.pointer("/vas/vasVehicleId").and_then(Value::as_str))
        .map(str::to_owned)
}

/// Best-effort `disenrollPhone` call when removing a phone key.
pub async fn disenroll_phone_key(
    vehicle_id: Uuid,
    phone_id: &str,
    pool: &PgPool,
    client: &reqwest::Client,
    age_key: &str,
) -> Result<()> {
    let phone_id = phone_id.to_owned();
    rivian_poll::with_vehicle_auth_retry(
        vehicle_id,
        pool,
        client,
        age_key,
        "disenroll_phone",
        move |_rivian_vehicle_id, tokens: &RivianTokenBundle, _pool, client| {
            let phone_id = phone_id.clone();
            Box::pin(async move {
                let _: Value = rivian_poll::gql_request(
                    client,
                    RIVIAN_GATEWAY_URL,
                    tokens,
                    "disenrollPhone",
                    DISENROLL_PHONE_MUTATION,
                    json!({ "phoneId": phone_id }),
                )
                .await?;
                Ok(())
            })
        },
    )
    .await
}

#[cfg(test)]
mod tests {
    use super::*;

    fn find_action(
        caps: &VehicleActionCapabilities,
        kind: VehicleActionKind,
    ) -> &VehicleActionDescriptor {
        caps.actions
            .iter()
            .find(|a| a.action == kind)
            .expect("action present")
    }

    #[test]
    fn r2_capabilities_use_parallax_and_omit_unsupported_hardware() {
        let vid = Uuid::new_v4();
        let unpaired = capabilities_for_vehicle(vid, "rivian", Some("R2"), None, false);
        assert_eq!(unpaired.model.as_deref(), Some("R2"));
        assert_eq!(unpaired.transport, "parallax");
        assert!(!unpaired.phone_key_paired);

        // Tier A works without phone key.
        assert!(find_action(&unpaired, VehicleActionKind::RefreshState).available);
        assert!(find_action(&unpaired, VehicleActionKind::PreconditionNow).available);
        assert!(find_action(&unpaired, VehicleActionKind::SendLocation).available);

        // R2 omits windows, tonneau, and side bins.
        assert!(!find_action(&unpaired, VehicleActionKind::VentWindows).supported);
        assert!(!find_action(&unpaired, VehicleActionKind::CloseWindows).supported);
        assert!(!find_action(&unpaired, VehicleActionKind::OpenTonneau).supported);
        assert!(!find_action(&unpaired, VehicleActionKind::OpenSideBinLeft).supported);

        // Tier B supported actions unlock once paired.
        let lock_unpaired = find_action(&unpaired, VehicleActionKind::Lock);
        assert!(lock_unpaired.supported);
        assert!(!lock_unpaired.available);
        assert!(lock_unpaired.unavailable_reason.is_some());

        let paired = capabilities_for_vehicle(vid, "rivian", Some("R2"), Some("paired"), false);
        assert!(paired.phone_key_paired);
        assert!(find_action(&paired, VehicleActionKind::Lock).available);
        assert!(find_action(&paired, VehicleActionKind::OpenFrunk).available);
        assert!(!find_action(&paired, VehicleActionKind::VentWindows).available);
    }

    #[test]
    fn r1t_and_r1s_capabilities_differ_appropriately() {
        let vid = Uuid::new_v4();
        let r1t = capabilities_for_vehicle(vid, "rivian", Some("R1T"), Some("paired"), false);
        assert_eq!(r1t.transport, "legacy_gql");
        assert!(find_action(&r1t, VehicleActionKind::VentWindows).supported);
        assert!(find_action(&r1t, VehicleActionKind::OpenTonneau).supported);
        assert!(find_action(&r1t, VehicleActionKind::OpenSideBinLeft).supported);

        let r1s = capabilities_for_vehicle(vid, "rivian", Some("R1S"), Some("paired"), false);
        assert!(find_action(&r1s, VehicleActionKind::VentWindows).supported);
        assert!(!find_action(&r1s, VehicleActionKind::OpenTonneau).supported);
        assert!(!find_action(&r1s, VehicleActionKind::OpenSideBinLeft).supported);
    }

    #[test]
    fn demo_vehicles_disable_all_actions() {
        let vid = Uuid::new_v4();
        let caps = capabilities_for_vehicle(vid, "rivian", Some("R2"), Some("paired"), true);
        assert!(caps.actions.iter().all(|a| !a.available));
    }

    #[test]
    fn send_location_validates_coordinates() {
        let ok = SendLocationParams {
            latitude: 37.7749,
            longitude: -122.4194,
            name: Some("SF".into()),
            address: None,
        };
        assert!(ok.validate().is_ok());

        let bad_lat = SendLocationParams {
            latitude: 95.0,
            longitude: -122.0,
            name: None,
            address: None,
        };
        assert!(bad_lat.validate().is_err());

        let bad_lng = SendLocationParams {
            latitude: 37.0,
            longitude: 200.0,
            name: None,
            address: None,
        };
        assert!(bad_lng.validate().is_err());
    }

    #[test]
    fn precondition_now_validates_temperature() {
        assert_eq!(
            PreconditionNowParams::default().validate().unwrap(),
            (21.0, false)
        );
        let ok = PreconditionNowParams {
            target_temp_c: Some(22.5),
            defrost: Some(true),
        };
        assert_eq!(ok.validate().unwrap(), (22.5, true));
        let too_cold = PreconditionNowParams {
            target_temp_c: Some(5.0),
            defrost: None,
        };
        assert!(too_cold.validate().is_err());
    }

    #[test]
    fn parallax_envelope_round_trips_protobuf() {
        let now = Utc::now();
        let (topic, encoded_b64) =
            build_parallax_command_envelope("cmd-123", VehicleActionKind::Lock, &json!({}), now)
                .unwrap();
        assert_eq!(topic, "body.locks.command");
        let bytes = BASE64.decode(encoded_b64).unwrap();
        let decoded = ParallaxOperationRequest::decode(bytes.as_slice()).unwrap();
        assert_eq!(decoded.command_id, "cmd-123");
        assert_eq!(decoded.rvm_topic, "body.locks.command");
        assert_eq!(decoded.action, "lock");
        assert_eq!(decoded.timestamp_ms, now.timestamp_millis());
    }

    #[test]
    fn phone_key_generation_and_age_round_trip() {
        use age::secrecy::ExposeSecret;
        let identity = age::x25519::Identity::generate();
        let key_box = identity.to_string();
        let key_str = key_box.expose_secret();
        let generated = generate_encrypted_phone_key(key_str).unwrap();
        assert!(generated
            .public_key_pem
            .starts_with("-----BEGIN PUBLIC KEY-----"));

        let decrypted =
            decrypt_phone_key_material(&generated.encrypted_key_material, key_str).unwrap();
        assert!(!decrypted.private_key_pkcs8_b64.is_empty());
        assert!(decrypted.shared_secret_b64.is_none());

        let updated = update_phone_key_shared_secret(
            &generated.encrypted_key_material,
            BASE64.encode([1u8; 32]),
            key_str,
        )
        .unwrap();
        let decrypted2 = decrypt_phone_key_material(&updated, key_str).unwrap();
        assert!(decrypted2.shared_secret_b64.is_some());
    }
}
