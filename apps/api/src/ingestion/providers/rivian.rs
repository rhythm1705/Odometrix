use async_trait::async_trait;
use futures::StreamExt;
use tokio::sync::{broadcast, mpsc};
use tokio_tungstenite::{connect_async, tungstenite::Message};
use uuid::Uuid;

use crate::{
    ingestion::{
        parser, rivian_auth, rivian_poll,
        session_store::{decrypt_tokens, encrypt_tokens, RivianTokenBundle},
    },
    models::canonical::{
        ConnectionMode, Powertrain, ProviderKind, TelemetryFrame, VehicleCapabilities, VehicleType,
    },
};

use super::{
    decrypt_provider_credentials, encrypt_provider_credentials, CloudProvider,
    DecryptedCredentials, DiscoveredProviderVehicle, ProviderError, ProviderVehicleContext,
    RefreshedCredentials, RivianDevCredentials,
};

const RIVIAN_GATEWAY_URL: &str = "https://rivian.com/api/gql/gateway/graphql";

const GET_VEHICLE_STATE_QUERY: &str = "query GetVehicleState($id: String!) { \
    vehicleState(id: $id) { \
        gnssLocation { latitude longitude timeStamp } \
        batteryLevel { value timeStamp } \
        distanceToEmpty { value timeStamp } \
        vehicleMileage { value timeStamp } \
        powerState { value timeStamp } \
        chargerState { value timeStamp } \
    } \
}";

/// Wraps the existing Rivian GraphQL poll + WebSocket ingestion and adapts emitted
/// `TelemetryEvent`s into canonical SI-metric `TelemetryFrame`s.
pub struct RivianProvider {
    client: reqwest::Client,
}

impl Default for RivianProvider {
    fn default() -> Self {
        Self::new()
    }
}

impl RivianProvider {
    pub fn new() -> Self {
        Self {
            client: reqwest::Client::builder()
                .no_proxy()
                .build()
                .unwrap_or_else(|_| reqwest::Client::new()),
        }
    }

    fn decode_bundle(
        encrypted_credentials: &[u8],
        identity: &age::x25519::Identity,
    ) -> Result<RivianTokenBundle, ProviderError> {
        if let Ok(DecryptedCredentials::Rivian(bundle)) =
            decrypt_provider_credentials(encrypted_credentials, identity)
        {
            bundle
                .validate()
                .map_err(|e| ProviderError::CredentialsInvalid(e.to_string()))?;
            return Ok(bundle);
        }
        let legacy = decrypt_tokens(encrypted_credentials, identity)
            .map_err(|e| ProviderError::CredentialsInvalid(e.to_string()))?;
        legacy
            .validate()
            .map_err(|e| ProviderError::CredentialsInvalid(e.to_string()))?;
        Ok(legacy)
    }
}

#[async_trait]
impl CloudProvider for RivianProvider {
    fn kind(&self) -> ProviderKind {
        ProviderKind::Rivian
    }

    async fn discover_vehicles(
        &self,
        credentials: &DecryptedCredentials,
    ) -> Result<Vec<DiscoveredProviderVehicle>, ProviderError> {
        let DecryptedCredentials::RivianDev(dev) = credentials else {
            return Err(ProviderError::Unsupported(
                "production Rivian discovery uses /v1/vehicles/connect".to_owned(),
            ));
        };
        let url = format!("{}/graphql", dev.api_base_url.trim_end_matches('/'));
        let res = self
            .client
            .post(&url)
            .bearer_auth(&dev.access_token)
            .json(&serde_json::json!({
                "operationName": "getUserInfo",
                "query": "query getUserInfo { currentUser { id vehicles { id vin name vehicle { id model modelYear mobileConfiguration { trim exteriorColor } } } } }",
                "variables": {}
            }))
            .send()
            .await
            .map_err(|e| ProviderError::Transport(e.to_string()))?;
        if !res.status().is_success() {
            return Err(ProviderError::Transport(format!(
                "Rivian dev getUserInfo returned {}",
                res.status()
            )));
        }
        let body: serde_json::Value = res
            .json()
            .await
            .map_err(|e| ProviderError::Payload(e.to_string()))?;
        let items = body
            .pointer("/data/currentUser/vehicles")
            .and_then(serde_json::Value::as_array)
            .ok_or_else(|| ProviderError::Payload("Rivian dev response missing vehicles".into()))?;
        let mut out = Vec::with_capacity(items.len());
        for item in items {
            let Some(id) = item.get("id").and_then(serde_json::Value::as_str) else {
                continue;
            };
            let vin = item
                .get("vin")
                .and_then(serde_json::Value::as_str)
                .map(str::to_owned);
            let model = item
                .pointer("/vehicle/model")
                .and_then(serde_json::Value::as_str)
                .unwrap_or("R1S")
                .to_owned();
            let display_name = item
                .get("name")
                .and_then(serde_json::Value::as_str)
                .map(str::to_owned)
                .unwrap_or_else(|| model.clone());
            let trim = item
                .pointer("/vehicle/mobileConfiguration/trim")
                .and_then(serde_json::Value::as_str)
                .map(str::to_owned);
            let color = item
                .pointer("/vehicle/mobileConfiguration/exteriorColor")
                .and_then(serde_json::Value::as_str)
                .map(str::to_owned);
            let year = item
                .pointer("/vehicle/modelYear")
                .and_then(serde_json::Value::as_i64)
                .map(|y| y as i32)
                .or_else(|| {
                    vin.as_deref()
                        .and_then(crate::models::vehicle::model_year_from_vin)
                });
            let battery_capacity_kwh = match model.as_str() {
                "R2" => Some(82.0),
                _ => Some(141.5),
            };
            out.push(DiscoveredProviderVehicle {
                provider_vehicle_id: id.to_owned(),
                vin,
                display_name,
                model,
                trim,
                color,
                year,
                vehicle_type: VehicleType::Car,
                powertrain: Powertrain::Ev,
                battery_capacity_kwh,
                capabilities: VehicleCapabilities::default_for(
                    VehicleType::Car,
                    Powertrain::Ev,
                    ConnectionMode::Cloud,
                ),
                state: Some("online".to_owned()),
            });
        }
        Ok(out)
    }

    async fn refresh_credentials(
        &self,
        _vehicle_id: Uuid,
        encrypted_credentials: &[u8],
        identity: &age::x25519::Identity,
    ) -> Result<RefreshedCredentials, ProviderError> {
        let bundle = Self::decode_bundle(encrypted_credentials, identity)?;
        let refreshed = rivian_auth::rivian_refresh_csrf(&self.client, &bundle)
            .await
            .map_err(|e| ProviderError::AuthFailed(e.to_string()))?;
        let wrapped = DecryptedCredentials::Rivian(refreshed.clone());
        let blob = encrypt_provider_credentials(&wrapped, identity).or_else(|_| {
            encrypt_tokens(&refreshed, identity)
                .map_err(|e| ProviderError::CredentialsInvalid(e.to_string()))
        })?;
        Ok(RefreshedCredentials {
            credentials: wrapped,
            encrypted_blob: blob,
            expires_at: None,
        })
    }

    async fn fetch_snapshot(
        &self,
        vehicle: &ProviderVehicleContext,
        credentials: &DecryptedCredentials,
    ) -> Result<Option<TelemetryFrame>, ProviderError> {
        match credentials {
            DecryptedCredentials::RivianDev(dev) => self.fetch_dev_snapshot(vehicle, dev).await,
            DecryptedCredentials::Rivian(bundle) => {
                let ext_id = vehicle.provider_vehicle_id.as_deref().ok_or_else(|| {
                    ProviderError::Payload("missing rivian provider_vehicle_id".into())
                })?;
                let raw: serde_json::Value = rivian_poll::gql_request(
                    &self.client,
                    RIVIAN_GATEWAY_URL,
                    bundle,
                    "GetVehicleState",
                    GET_VEHICLE_STATE_QUERY,
                    serde_json::json!({ "id": ext_id }),
                )
                .await
                .map_err(|e| ProviderError::Transport(e.to_string()))?;
                let envelope = serde_json::json!({ "type": "next", "payload": { "data": raw } });
                let parsed = parser::parse_ws_message(&envelope.to_string(), vehicle.vehicle_id)
                    .map_err(|e| ProviderError::Payload(e.to_string()))?;
                Ok(parsed.map(|ev| TelemetryFrame::from_rivian_event(&ev)))
            }
            _ => Err(ProviderError::CredentialsInvalid(
                "expected Rivian credentials".to_owned(),
            )),
        }
    }

    async fn stream_telemetry(
        &self,
        vehicle: &ProviderVehicleContext,
        credentials: &DecryptedCredentials,
        tx: mpsc::Sender<TelemetryFrame>,
        mut shutdown: broadcast::Receiver<()>,
    ) -> Result<(), ProviderError> {
        if let DecryptedCredentials::RivianDev(dev) = credentials {
            if let Some(frame) = self.fetch_dev_snapshot(vehicle, dev).await? {
                if tx.send(frame).await.is_err() {
                    return Ok(());
                }
            }
            let (mut ws_stream, _) = connect_async(&dev.ws_url)
                .await
                .map_err(|e| ProviderError::Transport(format!("Rivian dev WS: {e}")))?;
            loop {
                tokio::select! {
                    _ = shutdown.recv() => break,
                    msg = ws_stream.next() => {
                        match msg {
                            Some(Ok(Message::Text(text))) => {
                                if let Ok(Some(ev)) = parser::parse_ws_message(&text, vehicle.vehicle_id) {
                                    let frame = TelemetryFrame::from_rivian_event(&ev);
                                    if tx.send(frame).await.is_err() {
                                        break;
                                    }
                                }
                            }
                            Some(Ok(Message::Close(_))) | None => break,
                            Some(Err(e)) => return Err(ProviderError::Transport(e.to_string())),
                            _ => {}
                        }
                    }
                }
            }
            return Ok(());
        }
        // Initial snapshot poll; full WS loop continues to run via `worker::run_vehicle_worker`
        // for Rivian vehicles during the transition so zero existing WS features regress.
        if let Some(frame) = self.fetch_snapshot(vehicle, credentials).await? {
            let _ = tx.send(frame).await;
        }
        let _ = shutdown.recv().await;
        Ok(())
    }
}

impl RivianProvider {
    async fn fetch_dev_snapshot(
        &self,
        vehicle: &ProviderVehicleContext,
        dev: &RivianDevCredentials,
    ) -> Result<Option<TelemetryFrame>, ProviderError> {
        let ext_id = vehicle
            .provider_vehicle_id
            .as_deref()
            .or(vehicle.vin.as_deref())
            .ok_or_else(|| ProviderError::Payload("missing rivian provider_vehicle_id".into()))?;
        let url = format!("{}/graphql", dev.api_base_url.trim_end_matches('/'));
        let res = self
            .client
            .post(&url)
            .bearer_auth(&dev.access_token)
            .json(&serde_json::json!({
                "operationName": "GetVehicleState",
                "query": GET_VEHICLE_STATE_QUERY,
                "variables": { "id": ext_id },
            }))
            .send()
            .await
            .map_err(|e| ProviderError::Transport(e.to_string()))?;
        if !res.status().is_success() {
            return Err(ProviderError::Transport(format!(
                "Rivian dev GetVehicleState returned {}",
                res.status()
            )));
        }
        let body: serde_json::Value = res
            .json()
            .await
            .map_err(|e| ProviderError::Payload(e.to_string()))?;
        let raw = body.get("data").cloned().unwrap_or(body);
        let envelope = serde_json::json!({ "type": "next", "payload": { "data": raw } });
        let parsed = parser::parse_ws_message(&envelope.to_string(), vehicle.vehicle_id)
            .map_err(|e| ProviderError::Payload(e.to_string()))?;
        Ok(parsed.map(|ev| TelemetryFrame::from_rivian_event(&ev)))
    }
}
