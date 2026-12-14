pub mod endpoint_policy;
pub mod rivian;
pub mod tesla;
pub mod volvo;

use std::{collections::HashMap, sync::Arc};

use async_trait::async_trait;
use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use thiserror::Error;
use tokio::sync::{broadcast, mpsc};
use uuid::Uuid;

use crate::{
    config::Config,
    ingestion::session_store::{decrypt_json, encrypt_json, RivianTokenBundle},
    models::canonical::{ProviderKind, TelemetryFrame, VehicleCapabilities},
};

#[derive(Debug, Error)]
pub enum ProviderError {
    #[error("credentials missing or invalid: {0}")]
    CredentialsInvalid(String),
    #[error("provider authentication failed: {0}")]
    AuthFailed(String),
    #[error("provider rate limited (retry after {retry_after_secs}s): {message}")]
    RateLimited {
        retry_after_secs: u64,
        message: String,
    },
    #[error("provider transport error: {0}")]
    Transport(String),
    #[error("provider payload error: {0}")]
    Payload(String),
    #[error("unsupported operation: {0}")]
    Unsupported(String),
}

#[derive(Debug, Clone)]
pub struct ProviderVehicleContext {
    pub vehicle_id: Uuid,
    pub provider_vehicle_id: Option<String>,
    pub vin: Option<String>,
    pub capabilities: VehicleCapabilities,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DiscoveredProviderVehicle {
    pub provider_vehicle_id: String,
    pub vin: Option<String>,
    pub display_name: String,
    pub model: String,
    pub trim: Option<String>,
    pub color: Option<String>,
    pub year: Option<i32>,
    pub vehicle_type: crate::models::canonical::VehicleType,
    pub powertrain: crate::models::canonical::Powertrain,
    pub battery_capacity_kwh: Option<f64>,
    pub capabilities: VehicleCapabilities,
    pub state: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "kind", rename_all = "snake_case")]
pub enum DecryptedCredentials {
    Rivian(RivianTokenBundle),
    RivianDev(RivianDevCredentials),
    Tesla(TeslaCredentials),
    Volvo(VolvoCredentials),
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct RivianDevCredentials {
    pub api_base_url: String,
    pub ws_url: String,
    pub access_token: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub poll_interval_secs: Option<u64>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TeslaCredentials {
    pub access_token: String,
    pub refresh_token: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub client_id: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub client_secret: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub region_base_url: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub token_url: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub fleet_telemetry_ws_url: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub poll_interval_secs: Option<u64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub expires_at: Option<DateTime<Utc>>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct VolvoCredentials {
    pub access_token: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub refresh_token: Option<String>,
    pub vcc_api_key: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub client_id: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub client_secret: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub api_base_url: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub token_url: Option<String>,
    #[serde(default)]
    pub sandbox_demo: bool,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub poll_interval_secs: Option<u64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub expires_at: Option<DateTime<Utc>>,
}

#[derive(Debug, Clone)]
pub struct RefreshedCredentials {
    pub credentials: DecryptedCredentials,
    pub encrypted_blob: Vec<u8>,
    pub expires_at: Option<DateTime<Utc>>,
}

pub fn encrypt_provider_credentials(
    creds: &DecryptedCredentials,
    identity: &age::x25519::Identity,
) -> Result<Vec<u8>, ProviderError> {
    encrypt_json(creds, identity).map_err(|e| ProviderError::CredentialsInvalid(e.to_string()))
}

pub fn decrypt_provider_credentials(
    ciphertext: &[u8],
    identity: &age::x25519::Identity,
) -> Result<DecryptedCredentials, ProviderError> {
    decrypt_json(ciphertext, identity).map_err(|e| ProviderError::CredentialsInvalid(e.to_string()))
}

/// Pluggable cloud telemetry source emitting canonical `TelemetryFrame`s.
#[async_trait]
pub trait CloudProvider: Send + Sync {
    fn kind(&self) -> ProviderKind;

    async fn discover_vehicles(
        &self,
        _credentials: &DecryptedCredentials,
    ) -> Result<Vec<DiscoveredProviderVehicle>, ProviderError> {
        Err(ProviderError::Unsupported(format!(
            "vehicle discovery not supported for {}",
            self.kind().as_str()
        )))
    }

    async fn refresh_credentials(
        &self,
        vehicle_id: Uuid,
        encrypted_credentials: &[u8],
        identity: &age::x25519::Identity,
    ) -> Result<RefreshedCredentials, ProviderError>;

    async fn fetch_snapshot(
        &self,
        vehicle: &ProviderVehicleContext,
        credentials: &DecryptedCredentials,
    ) -> Result<Option<TelemetryFrame>, ProviderError>;

    async fn stream_telemetry(
        &self,
        vehicle: &ProviderVehicleContext,
        credentials: &DecryptedCredentials,
        tx: mpsc::Sender<TelemetryFrame>,
        shutdown: broadcast::Receiver<()>,
    ) -> Result<(), ProviderError>;
}

#[derive(Clone, Default)]
pub struct ProviderRegistry {
    providers: HashMap<String, Arc<dyn CloudProvider>>,
}

impl ProviderRegistry {
    pub fn with_defaults(_config: &Config) -> Self {
        let mut reg = Self::default();
        reg.register(Arc::new(rivian::RivianProvider::new()));
        reg.register(Arc::new(tesla::TeslaProvider::new()));
        reg.register(Arc::new(volvo::VolvoProvider::new()));
        reg
    }

    pub fn register(&mut self, provider: Arc<dyn CloudProvider>) {
        self.providers
            .insert(provider.kind().as_str().to_owned(), provider);
    }

    pub fn get(&self, kind: ProviderKind) -> Option<Arc<dyn CloudProvider>> {
        self.providers.get(kind.as_str()).cloned()
    }
}
