use async_trait::async_trait;
use chrono::{Duration, Utc};
use serde::Deserialize;
use serde_json::Value;
use tokio::sync::{broadcast, mpsc};
use uuid::Uuid;

use crate::models::canonical::{ProviderKind, TelemetryFrame};

use super::{
    decrypt_provider_credentials, encrypt_provider_credentials, CloudProvider,
    DecryptedCredentials, ProviderError, ProviderVehicleContext, RefreshedCredentials,
};

const DEFAULT_VOLVO_API_BASE: &str = "https://api.volvocars.com/connected-vehicle/v2";
const DEFAULT_VOLVO_TOKEN_URL: &str = "https://volvoid.eu.volvocars.com/as/token.oauth2";

/// Volvo Connected Vehicle API v2 client (`api.volvocars.com/connected-vehicle/v2`)
/// supporting OAuth2 Bearer + `vcc-api-key`, `Retry-After` rate-limit backoff,
/// and Volvo's virtual demo vehicle / sandbox tokens.
pub struct VolvoProvider {
    client: reqwest::Client,
}

impl Default for VolvoProvider {
    fn default() -> Self {
        Self::new()
    }
}

impl VolvoProvider {
    pub fn new() -> Self {
        Self {
            client: reqwest::Client::new(),
        }
    }

    /// Parses Volvo Connected Vehicle v2 JSON endpoints (`/odometer`, `/fuel`, `/battery-charge-level`, `/statistics`)
    /// into a canonical SI-metric `TelemetryFrame`.
    pub fn parse_v2_responses(
        vehicle_id: Uuid,
        odometer_json: Option<&Value>,
        fuel_json: Option<&Value>,
        battery_json: Option<&Value>,
        location_json: Option<&Value>,
    ) -> TelemetryFrame {
        let mut frame = TelemetryFrame::empty(vehicle_id, Utc::now(), ProviderKind::Volvo);

        frame.odometer_km = odometer_json
            .and_then(|v| v.pointer("/data/odometer/value"))
            .and_then(Value::as_f64);

        let battery_pct = battery_json
            .and_then(|v| v.pointer("/data/batteryChargeLevel/value"))
            .and_then(Value::as_f64);
        let fuel_pct = fuel_json
            .and_then(|v| {
                v.pointer("/data/fuelAmount/value")
                    .or_else(|| v.pointer("/data/fuelLevel/value"))
            })
            .and_then(Value::as_f64);

        if let Some(soc) = battery_pct {
            frame.primary_energy_pct = Some(soc);
            frame.secondary_energy_pct = fuel_pct;
        } else {
            frame.primary_energy_pct = fuel_pct;
        }

        frame.primary_range_km = battery_json
            .and_then(|v| v.pointer("/data/distanceToEmpty/value"))
            .or_else(|| fuel_json.and_then(|v| v.pointer("/data/distanceToEmpty/value")))
            .and_then(Value::as_f64);

        if let Some(loc) = location_json {
            frame.lat = loc
                .pointer("/data/geometry/coordinates/1")
                .and_then(Value::as_f64);
            frame.lon = loc
                .pointer("/data/geometry/coordinates/0")
                .and_then(Value::as_f64);
            frame.heading_deg = loc
                .pointer("/data/properties/heading")
                .and_then(Value::as_f64);
        }

        frame.status_flags.is_online = Some(true);
        frame
    }

    async fn get_v2_json(
        &self,
        base_url: &str,
        vin: &str,
        suffix: &str,
        access_token: &str,
        vcc_api_key: &str,
    ) -> Result<Option<Value>, ProviderError> {
        let url = format!("{}/{vin}/{suffix}", base_url.trim_end_matches('/'));
        let res = self
            .client
            .get(&url)
            .bearer_auth(access_token)
            .header("vcc-api-key", vcc_api_key)
            .send()
            .await
            .map_err(|e| ProviderError::Transport(e.to_string()))?;

        if res.status().as_u16() == 429 {
            let retry_after = res
                .headers()
                .get("retry-after")
                .and_then(|v| v.to_str().ok())
                .and_then(|s| s.parse::<u64>().ok())
                .unwrap_or(60);
            return Err(ProviderError::RateLimited {
                retry_after_secs: retry_after,
                message: format!("Volvo Connected Vehicle v2 rate limited on {suffix}"),
            });
        }
        if res.status().as_u16() == 404 {
            return Ok(None);
        }
        if !res.status().is_success() {
            return Err(ProviderError::Transport(format!(
                "Volvo v2 {suffix} returned {}",
                res.status()
            )));
        }

        res.json::<Value>()
            .await
            .map(Some)
            .map_err(|e| ProviderError::Payload(e.to_string()))
    }
}

#[derive(Debug, Deserialize)]
struct VolvoTokenResponse {
    access_token: String,
    #[serde(default)]
    refresh_token: Option<String>,
    #[serde(default)]
    expires_in: Option<i64>,
}

#[async_trait]
impl CloudProvider for VolvoProvider {
    fn kind(&self) -> ProviderKind {
        ProviderKind::Volvo
    }

    async fn refresh_credentials(
        &self,
        _vehicle_id: Uuid,
        encrypted_credentials: &[u8],
        identity: &age::x25519::Identity,
    ) -> Result<RefreshedCredentials, ProviderError> {
        let DecryptedCredentials::Volvo(mut creds) =
            decrypt_provider_credentials(encrypted_credentials, identity)?
        else {
            return Err(ProviderError::CredentialsInvalid(
                "expected Volvo credentials".to_owned(),
            ));
        };

        if creds.sandbox_demo && creds.refresh_token.is_none() {
            let wrapped = DecryptedCredentials::Volvo(creds);
            let blob = encrypt_provider_credentials(&wrapped, identity)?;
            return Ok(RefreshedCredentials {
                credentials: wrapped,
                encrypted_blob: blob,
                expires_at: None,
            });
        }

        let refresh_token = creds.refresh_token.as_deref().ok_or_else(|| {
            ProviderError::CredentialsInvalid("Volvo refresh_token missing".to_owned())
        })?;
        let client_id = creds.client_id.as_deref().ok_or_else(|| {
            ProviderError::CredentialsInvalid("Volvo client_id missing".to_owned())
        })?;
        let mut form = vec![
            ("grant_type", "refresh_token"),
            ("client_id", client_id),
            ("refresh_token", refresh_token),
        ];
        if let Some(secret) = creds.client_secret.as_deref() {
            form.push(("client_secret", secret));
        }

        let encoded = url::form_urlencoded::Serializer::new(String::new())
            .extend_pairs(form)
            .finish();
        let res = self
            .client
            .post(DEFAULT_VOLVO_TOKEN_URL)
            .header(
                reqwest::header::CONTENT_TYPE,
                "application/x-www-form-urlencoded",
            )
            .body(encoded)
            .send()
            .await
            .map_err(|e| ProviderError::Transport(e.to_string()))?;
        if !res.status().is_success() {
            return Err(ProviderError::AuthFailed(format!(
                "Volvo OAuth2 refresh returned {}",
                res.status()
            )));
        }

        let tok: VolvoTokenResponse = res
            .json()
            .await
            .map_err(|e| ProviderError::Payload(e.to_string()))?;
        creds.access_token = tok.access_token;
        if let Some(rt) = tok.refresh_token {
            creds.refresh_token = Some(rt);
        }
        let expires_at = tok
            .expires_in
            .map(|secs| Utc::now() + Duration::seconds(secs));
        creds.expires_at = expires_at;

        let wrapped = DecryptedCredentials::Volvo(creds);
        let blob = encrypt_provider_credentials(&wrapped, identity)?;
        Ok(RefreshedCredentials {
            credentials: wrapped,
            encrypted_blob: blob,
            expires_at,
        })
    }

    async fn fetch_snapshot(
        &self,
        vehicle: &ProviderVehicleContext,
        credentials: &DecryptedCredentials,
    ) -> Result<Option<TelemetryFrame>, ProviderError> {
        let DecryptedCredentials::Volvo(creds) = credentials else {
            return Err(ProviderError::CredentialsInvalid(
                "expected Volvo credentials".to_owned(),
            ));
        };
        let vin = vehicle
            .vin
            .as_deref()
            .or(vehicle.provider_vehicle_id.as_deref())
            .ok_or_else(|| ProviderError::Payload("missing Volvo VIN".to_owned()))?;
        let base = format!(
            "{}/vehicles",
            creds
                .api_base_url
                .as_deref()
                .unwrap_or(DEFAULT_VOLVO_API_BASE)
                .trim_end_matches('/')
        );

        let odometer = self
            .get_v2_json(
                &base,
                vin,
                "odometer",
                &creds.access_token,
                &creds.vcc_api_key,
            )
            .await?;
        let fuel = if vehicle.capabilities.has_fuel_tank {
            self.get_v2_json(&base, vin, "fuel", &creds.access_token, &creds.vcc_api_key)
                .await?
        } else {
            None
        };
        let battery = if vehicle.capabilities.has_hv_battery {
            self.get_v2_json(
                &base,
                vin,
                "battery-charge-level",
                &creds.access_token,
                &creds.vcc_api_key,
            )
            .await?
        } else {
            None
        };

        Ok(Some(Self::parse_v2_responses(
            vehicle.vehicle_id,
            odometer.as_ref(),
            fuel.as_ref(),
            battery.as_ref(),
            None,
        )))
    }

    async fn stream_telemetry(
        &self,
        vehicle: &ProviderVehicleContext,
        credentials: &DecryptedCredentials,
        tx: mpsc::Sender<TelemetryFrame>,
        mut shutdown: broadcast::Receiver<()>,
    ) -> Result<(), ProviderError> {
        // Rate-limit-aware polling loop (5-minute cadence by default, honoring Retry-After).
        let mut interval = tokio::time::interval(std::time::Duration::from_secs(300));
        loop {
            tokio::select! {
                _ = shutdown.recv() => break,
                _ = interval.tick() => {
                    match self.fetch_snapshot(vehicle, credentials).await {
                        Ok(Some(frame)) => {
                            if tx.send(frame).await.is_err() {
                                break;
                            }
                        }
                        Ok(None) => {}
                        Err(ProviderError::RateLimited { retry_after_secs, .. }) => {
                            tokio::time::sleep(std::time::Duration::from_secs(retry_after_secs.max(5))).await;
                        }
                        Err(err) => return Err(err),
                    }
                }
            }
        }
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_volvo_v2_phev_payload_into_canonical_frame() {
        let vid = Uuid::new_v4();
        let odo =
            serde_json::json!({ "data": { "odometer": { "value": 42_150.0, "unit": "km" } } });
        let fuel = serde_json::json!({ "data": { "fuelAmount": { "value": 64.0, "unit": "percentage" }, "distanceToEmpty": { "value": 410.0, "unit": "km" } } });
        let batt = serde_json::json!({ "data": { "batteryChargeLevel": { "value": 88.0, "unit": "percentage" }, "distanceToEmpty": { "value": 52.0, "unit": "km" } } });

        let frame =
            VolvoProvider::parse_v2_responses(vid, Some(&odo), Some(&fuel), Some(&batt), None);
        assert_eq!(frame.source_provider, ProviderKind::Volvo);
        assert_eq!(frame.odometer_km, Some(42_150.0));
        assert_eq!(frame.primary_energy_pct, Some(88.0));
        assert_eq!(frame.secondary_energy_pct, Some(64.0));
        assert_eq!(frame.primary_range_km, Some(52.0));
    }
}
