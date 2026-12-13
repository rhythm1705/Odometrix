use async_trait::async_trait;
use tokio::sync::{broadcast, mpsc};
use uuid::Uuid;

use crate::{
    config::Config,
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

/// Wraps the existing Rivian GraphQL poll + WebSocket ingestion and adapts emitted
/// `TelemetryEvent`s into canonical SI-metric `TelemetryFrame`s.
pub struct RivianProvider {
    config: Config,
    client: reqwest::Client,
}

impl RivianProvider {
    pub fn new(config: Config) -> Self {
        Self {
            config,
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
        let mut bundle = Self::decode_bundle(encrypted_credentials, identity)?;
        let csrf = rivian_auth::rivian_refresh_csrf(&self.client, &self.config.rivian)
            .await
            .map_err(|e| ProviderError::AuthFailed(e.to_string()))?;
        bundle.csrf_token = csrf.csrf_token;
        bundle.app_session_token = csrf.app_session_token;
        let wrapped = DecryptedCredentials::Rivian(bundle.clone());
        let blob = encrypt_provider_credentials(&wrapped, identity).or_else(|_| {
            encrypt_tokens(&bundle, identity)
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
        let raw =
            rivian_poll::fetch_vehicle_state(&self.client, &self.config.rivian, bundle, ext_id)
                .await
                .map_err(|e| ProviderError::Transport(e.to_string()))?;
        let parsed = parser::parse_ws_message(&raw.to_string(), vehicle.vehicle_id)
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
