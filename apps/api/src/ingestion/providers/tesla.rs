use async_trait::async_trait;
use chrono::{DateTime, Duration, Utc};
use futures::StreamExt;
use serde::Deserialize;
use serde_json::Value;
use tokio::sync::{broadcast, mpsc};
use tokio_tungstenite::{connect_async, tungstenite::Message};
use uuid::Uuid;

use crate::models::canonical::{
    EdgeUnitConverter, ProviderKind, StatusFlags, TelemetryFrame, TpmsSnapshot,
};

use super::{
    decrypt_provider_credentials, encrypt_provider_credentials, CloudProvider,
    DecryptedCredentials, ProviderError, ProviderVehicleContext, RefreshedCredentials,
};

const DEFAULT_TESLA_FLEET_BASE: &str = "https://fleet-api.prd.na.vn.cloud.tesla.com";
const DEFAULT_TESLA_TOKEN_URL: &str = "https://fleet-auth.prd.vn.cloud.tesla.com/oauth2/v3/token";

/// Tesla Fleet API provider prioritizing **Fleet Telemetry** streaming over costly
/// `vehicle_data` REST polling so self-hosted users stay well within Tesla's $10/mo usage credit.
pub struct TeslaProvider {
    client: reqwest::Client,
}

impl Default for TeslaProvider {
    fn default() -> Self {
        Self::new()
    }
}

impl TeslaProvider {
    pub fn new() -> Self {
        Self {
            client: reqwest::Client::new(),
        }
    }

    /// Parses a Fleet Telemetry JSON frame (e.g. from a Fleet Telemetry relay / WebSocket)
    /// into a canonical SI-metric `TelemetryFrame`.
    pub fn parse_fleet_telemetry_json(
        vehicle_id: Uuid,
        raw: &Value,
    ) -> Result<TelemetryFrame, ProviderError> {
        let ts = raw
            .get("createdAt")
            .or_else(|| raw.get("ts"))
            .and_then(Value::as_str)
            .and_then(|s| DateTime::parse_from_rfc3339(s).ok())
            .map(|dt| dt.with_timezone(&Utc))
            .unwrap_or_else(Utc::now);

        let data = raw.get("data").unwrap_or(raw);
        let mut frame = TelemetryFrame::empty(vehicle_id, ts, ProviderKind::Tesla);

        frame.primary_energy_pct = data
            .get("BatteryLevel")
            .or_else(|| data.get("Soc"))
            .and_then(Value::as_f64);
        frame.primary_range_km = data
            .get("EstBatteryRange")
            .and_then(Value::as_f64)
            .map(EdgeUnitConverter::mi_to_km);
        frame.odometer_km = data
            .get("Odometer")
            .and_then(Value::as_f64)
            .map(EdgeUnitConverter::mi_to_km);
        frame.speed_mps = data
            .get("VehicleSpeed")
            .and_then(Value::as_f64)
            .map(EdgeUnitConverter::mph_to_mps);
        frame.ambient_temp_c = data.get("OutsideTemp").and_then(Value::as_f64);
        frame.heading_deg = data.get("GpsHeading").and_then(Value::as_f64);
        frame.energy_rate_kw = data
            .get("ChargerPower")
            .or_else(|| data.get("AcChargingPower"))
            .or_else(|| data.get("DcChargingPower"))
            .and_then(Value::as_f64);

        if let Some(loc) = data.get("Location") {
            frame.lat = loc.get("latitude").and_then(Value::as_f64);
            frame.lon = loc.get("longitude").and_then(Value::as_f64);
        }

        let tpms = TpmsSnapshot {
            fl_kpa: data.get("TpmsPressureFl").and_then(Value::as_f64),
            fr_kpa: data.get("TpmsPressureFr").and_then(Value::as_f64),
            rl_kpa: data.get("TpmsPressureRl").and_then(Value::as_f64),
            rr_kpa: data.get("TpmsPressureRr").and_then(Value::as_f64),
            front_kpa: None,
            rear_kpa: None,
        };
        if tpms.fl_kpa.is_some()
            || tpms.fr_kpa.is_some()
            || tpms.rl_kpa.is_some()
            || tpms.rr_kpa.is_some()
        {
            frame.tpms = Some(tpms);
        }

        frame.status_flags = StatusFlags::default();
        frame.status_flags.charger_state = data
            .get("ChargeState")
            .and_then(Value::as_str)
            .map(|s| s.to_ascii_lowercase());
        frame.status_flags.gear_status =
            data.get("Gear").and_then(Value::as_str).map(str::to_owned);
        frame.status_flags.is_online = Some(true);

        Ok(frame)
    }

    fn parse_rest_vehicle_data(
        vehicle_id: Uuid,
        raw: &Value,
    ) -> Result<TelemetryFrame, ProviderError> {
        let resp = raw.get("response").unwrap_or(raw);
        let charge = resp.get("charge_state");
        let drive = resp.get("drive_state");
        let vehicle_state = resp.get("vehicle_state");
        let climate = resp.get("climate_state");

        let mut frame = TelemetryFrame::empty(vehicle_id, Utc::now(), ProviderKind::Tesla);
        frame.primary_energy_pct = charge
            .and_then(|c| c.get("battery_level"))
            .and_then(Value::as_f64);
        frame.primary_range_km = charge
            .and_then(|c| c.get("battery_range"))
            .and_then(Value::as_f64)
            .map(EdgeUnitConverter::mi_to_km);
        frame.energy_rate_kw = charge
            .and_then(|c| c.get("charger_power"))
            .and_then(Value::as_f64);
        frame.odometer_km = vehicle_state
            .and_then(|v| v.get("odometer"))
            .and_then(Value::as_f64)
            .map(EdgeUnitConverter::mi_to_km);
        frame.lat = drive
            .and_then(|d| d.get("latitude"))
            .and_then(Value::as_f64);
        frame.lon = drive
            .and_then(|d| d.get("longitude"))
            .and_then(Value::as_f64);
        frame.speed_mps = drive
            .and_then(|d| d.get("speed"))
            .and_then(Value::as_f64)
            .map(EdgeUnitConverter::mph_to_mps);
        frame.heading_deg = drive.and_then(|d| d.get("heading")).and_then(Value::as_f64);
        frame.ambient_temp_c = climate
            .and_then(|c| c.get("outside_temp"))
            .and_then(Value::as_f64);
        frame.status_flags.is_online = resp
            .get("state")
            .and_then(Value::as_str)
            .map(|s| s == "online");
        Ok(frame)
    }
}

#[derive(Debug, Deserialize)]
struct TeslaTokenResponse {
    access_token: String,
    #[serde(default)]
    refresh_token: Option<String>,
    #[serde(default)]
    expires_in: Option<i64>,
}

#[async_trait]
impl CloudProvider for TeslaProvider {
    fn kind(&self) -> ProviderKind {
        ProviderKind::Tesla
    }

    async fn refresh_credentials(
        &self,
        _vehicle_id: Uuid,
        encrypted_credentials: &[u8],
        identity: &age::x25519::Identity,
    ) -> Result<RefreshedCredentials, ProviderError> {
        let DecryptedCredentials::Tesla(mut creds) =
            decrypt_provider_credentials(encrypted_credentials, identity)?
        else {
            return Err(ProviderError::CredentialsInvalid(
                "expected Tesla credentials".to_owned(),
            ));
        };

        let client_id = creds.client_id.as_deref().ok_or_else(|| {
            ProviderError::CredentialsInvalid("Tesla client_id missing for refresh".to_owned())
        })?;
        let mut form = vec![
            ("grant_type", "refresh_token"),
            ("client_id", client_id),
            ("refresh_token", creds.refresh_token.as_str()),
        ];
        if let Some(secret) = creds.client_secret.as_deref() {
            form.push(("client_secret", secret));
        }

        let encoded = url::form_urlencoded::Serializer::new(String::new())
            .extend_pairs(form)
            .finish();
        let res = self
            .client
            .post(DEFAULT_TESLA_TOKEN_URL)
            .header(
                reqwest::header::CONTENT_TYPE,
                "application/x-www-form-urlencoded",
            )
            .body(encoded)
            .send()
            .await
            .map_err(|e| ProviderError::Transport(e.to_string()))?;
        if !res.status().is_success() {
            let status = res.status();
            let body = res.text().await.unwrap_or_default();
            return Err(ProviderError::AuthFailed(format!(
                "Tesla token refresh failed ({status}): {body}"
            )));
        }

        let tok: TeslaTokenResponse = res
            .json()
            .await
            .map_err(|e| ProviderError::Payload(e.to_string()))?;
        creds.access_token = tok.access_token;
        if let Some(rt) = tok.refresh_token {
            creds.refresh_token = rt;
        }
        let expires_at = tok
            .expires_in
            .map(|secs| Utc::now() + Duration::seconds(secs));
        creds.expires_at = expires_at;

        let wrapped = DecryptedCredentials::Tesla(creds);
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
        let DecryptedCredentials::Tesla(creds) = credentials else {
            return Err(ProviderError::CredentialsInvalid(
                "expected Tesla credentials".to_owned(),
            ));
        };
        let vin_or_id = vehicle
            .vin
            .as_deref()
            .or(vehicle.provider_vehicle_id.as_deref())
            .ok_or_else(|| ProviderError::Payload("missing Tesla VIN/ID".to_owned()))?;
        let base = creds
            .region_base_url
            .as_deref()
            .unwrap_or(DEFAULT_TESLA_FLEET_BASE)
            .trim_end_matches('/');
        let url = format!("{base}/api/1/vehicles/{vin_or_id}/vehicle_data");

        let res = self
            .client
            .get(&url)
            .bearer_auth(&creds.access_token)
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
                message: "Tesla Fleet API rate limited".to_owned(),
            });
        }
        if !res.status().is_success() {
            return Err(ProviderError::Transport(format!(
                "Tesla vehicle_data returned {}",
                res.status()
            )));
        }

        let body: Value = res
            .json()
            .await
            .map_err(|e| ProviderError::Payload(e.to_string()))?;
        Ok(Some(Self::parse_rest_vehicle_data(
            vehicle.vehicle_id,
            &body,
        )?))
    }

    async fn stream_telemetry(
        &self,
        vehicle: &ProviderVehicleContext,
        credentials: &DecryptedCredentials,
        tx: mpsc::Sender<TelemetryFrame>,
        mut shutdown: broadcast::Receiver<()>,
    ) -> Result<(), ProviderError> {
        let DecryptedCredentials::Tesla(creds) = credentials else {
            return Err(ProviderError::CredentialsInvalid(
                "expected Tesla credentials".to_owned(),
            ));
        };

        let Some(ws_url) = creds.fleet_telemetry_ws_url.as_deref() else {
            // Without a Fleet Telemetry WS endpoint configured, fetch a single snapshot
            // and wait for shutdown rather than polling costly REST `vehicle_data`.
            if let Some(frame) = self.fetch_snapshot(vehicle, credentials).await? {
                let _ = tx.send(frame).await;
            }
            let _ = shutdown.recv().await;
            return Ok(());
        };

        let (mut ws_stream, _) = connect_async(ws_url)
            .await
            .map_err(|e| ProviderError::Transport(format!("Tesla Fleet Telemetry WS: {e}")))?;

        loop {
            tokio::select! {
                _ = shutdown.recv() => break,
                msg = ws_stream.next() => {
                    match msg {
                        Some(Ok(Message::Text(text))) => {
                            if let Ok(json) = serde_json::from_str::<Value>(&text) {
                                if let Ok(frame) = Self::parse_fleet_telemetry_json(vehicle.vehicle_id, &json) {
                                    if tx.send(frame).await.is_err() {
                                        break;
                                    }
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
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::ingestion::providers::{
        decrypt_provider_credentials, encrypt_provider_credentials, TeslaCredentials,
    };

    #[test]
    fn parses_tesla_fleet_telemetry_json_to_canonical_si_frame() {
        let vid = Uuid::new_v4();
        let payload = serde_json::json!({
            "createdAt": "2026-12-13T17:00:00Z",
            "data": {
                "BatteryLevel": 81.5,
                "EstBatteryRange": 250.0,
                "Odometer": 15000.0,
                "VehicleSpeed": 65.0,
                "OutsideTemp": 16.5,
                "GpsHeading": 180.0,
                "AcChargingPower": 11.2,
                "Location": { "latitude": 37.7749, "longitude": -122.4194 },
                "TpmsPressureFl": 290.0,
                "ChargeState": "Charging",
                "Gear": "P"
            }
        });

        let frame = TeslaProvider::parse_fleet_telemetry_json(vid, &payload).unwrap();
        assert_eq!(frame.vehicle_id, vid);
        assert_eq!(frame.source_provider, ProviderKind::Tesla);
        assert_eq!(frame.primary_energy_pct, Some(81.5));
        assert!((frame.primary_range_km.unwrap() - 402.336).abs() < 1e-2);
        assert!((frame.odometer_km.unwrap() - 24_140.16).abs() < 1e-1);
        assert_eq!(frame.tpms.as_ref().unwrap().fl_kpa, Some(290.0));
        assert_eq!(
            frame.status_flags.charger_state.as_deref(),
            Some("charging")
        );
    }

    #[test]
    fn tesla_credentials_round_trip_with_age_encryption() {
        let identity = age::x25519::Identity::generate();
        let creds = DecryptedCredentials::Tesla(TeslaCredentials {
            access_token: "acc".to_owned(),
            refresh_token: "ref".to_owned(),
            client_id: Some("cid".to_owned()),
            client_secret: None,
            region_base_url: None,
            fleet_telemetry_ws_url: Some("wss://telemetry.example.com/ws".to_owned()),
            expires_at: None,
        });
        let encrypted = encrypt_provider_credentials(&creds, &identity).unwrap();
        let decrypted = decrypt_provider_credentials(&encrypted, &identity).unwrap();
        let DecryptedCredentials::Tesla(inner) = decrypted else {
            panic!("expected Tesla credentials");
        };
        assert_eq!(inner.access_token, "acc");
        assert_eq!(
            inner.fleet_telemetry_ws_url.as_deref(),
            Some("wss://telemetry.example.com/ws")
        );
    }
}
