use async_trait::async_trait;
use tokio::sync::{broadcast, mpsc};
use uuid::Uuid;

use crate::{
    ingestion::{
        parser, rivian_auth, rivian_poll,
        session_store::{decrypt_tokens, encrypt_tokens, RivianTokenBundle},
    },
    models::canonical::{ProviderKind, TelemetryFrame},
};

use super::{
    decrypt_provider_credentials, encrypt_provider_credentials, CloudProvider,
    DecryptedCredentials, ProviderError, ProviderVehicleContext, RefreshedCredentials,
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
            client: reqwest::Client::new(),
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
        let DecryptedCredentials::Rivian(bundle) = credentials else {
            return Err(ProviderError::CredentialsInvalid(
                "expected Rivian credentials".to_owned(),
            ));
        };
        let ext_id = vehicle
            .provider_vehicle_id
            .as_deref()
            .ok_or_else(|| ProviderError::Payload("missing rivian provider_vehicle_id".into()))?;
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
        let envelope = serde_json::json!({ "payload": { "data": raw } });
        let parsed = parser::parse_ws_message(&envelope.to_string(), vehicle.vehicle_id)
            .map_err(|e| ProviderError::Payload(e.to_string()))?;
        Ok(parsed.map(|ev| TelemetryFrame::from_rivian_event(&ev)))
    }

    async fn stream_telemetry(
        &self,
        vehicle: &ProviderVehicleContext,
        credentials: &DecryptedCredentials,
        tx: mpsc::Sender<TelemetryFrame>,
        mut shutdown: broadcast::Receiver<()>,
    ) -> Result<(), ProviderError> {
        // Initial snapshot poll; full WS loop continues to run via `worker::run_vehicle_worker`
        // for Rivian vehicles during the transition so zero existing WS features regress.
        if let Some(frame) = self.fetch_snapshot(vehicle, credentials).await? {
            let _ = tx.send(frame).await;
        }
        let _ = shutdown.recv().await;
        Ok(())
    }
}
