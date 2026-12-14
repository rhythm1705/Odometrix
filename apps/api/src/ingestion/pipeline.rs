use std::collections::HashSet;

use chrono::{DateTime, Utc};
use redis::AsyncCommands;
use serde::Serialize;
use sqlx::PgPool;
use uuid::Uuid;

use crate::{
    ingestion::{
        charge_detector::{
            detect_refuel_jump, validate_peak_ge_avg, ChargeDetectorState, ChargeEvent,
        },
        trip_detector::{compute_distance_odometer_or_gps, TripDetectorState, TripEvent},
        worker,
    },
    models::canonical::{EdgeUnitConverter, TelemetryFrame, VehicleCapabilities},
};

#[derive(Debug, Clone, Serialize)]
pub struct BatchIngestSummary {
    pub accepted: usize,
    pub deduplicated: usize,
    pub earliest_ts: Option<DateTime<Utc>>,
    pub latest_ts: Option<DateTime<Utc>>,
    pub trips_started: usize,
    pub trips_ended: usize,
    pub sessions_started: usize,
    pub sessions_ended: usize,
    pub refuel_jumps_detected: usize,
}

/// Provider-agnostic telemetry ingestion pipeline shared by all `CloudProvider`s
/// and `client_push` BLE batch uploads.
pub struct IngestionPipeline {
    pool: PgPool,
    redis: redis::Client,
    http_client: reqwest::Client,
    vehicle_id: Uuid,
    capabilities: VehicleCapabilities,
    trip_detector: TripDetectorState,
    charge_detector: ChargeDetectorState,
    last_fuel_pct: Option<f64>,
}

impl IngestionPipeline {
    pub fn new(
        pool: PgPool,
        redis: redis::Client,
        vehicle_id: Uuid,
        capabilities: VehicleCapabilities,
    ) -> Self {
        Self {
            pool,
            redis,
            http_client: reqwest::Client::new(),
            vehicle_id,
            capabilities,
            trip_detector: TripDetectorState::new(vehicle_id),
            charge_detector: ChargeDetectorState::new(vehicle_id),
            last_fuel_pct: None,
        }
    }

    /// Sorts out-of-order frames (e.g., offline BLE buffers) by timestamp, deduplicates
    /// identical `(vehicle_id, ts)` samples, persists canonical telemetry, and evaluates
    /// trip and energy-session transitions.
    pub async fn ingest_batch(
        &mut self,
        mut frames: Vec<TelemetryFrame>,
    ) -> anyhow::Result<BatchIngestSummary> {
        frames.sort_by_key(|f| f.ts);

        let mut seen_ts = HashSet::with_capacity(frames.len());
        let mut deduplicated = 0usize;
        let mut accepted = 0usize;
        let mut earliest_ts: Option<DateTime<Utc>> = None;
        let mut latest_ts: Option<DateTime<Utc>> = None;
        let mut trips_started = 0usize;
        let mut trips_ended = 0usize;
        let mut sessions_started = 0usize;
        let mut sessions_ended = 0usize;
        let mut refuel_jumps_detected = 0usize;

        for mut frame in frames {
            frame.vehicle_id = self.vehicle_id;
            if !seen_ts.insert(frame.ts) {
                deduplicated += 1;
                continue;
            }
            let outcome = self.ingest_frame(&frame).await?;
            accepted += 1;
            earliest_ts = Some(earliest_ts.map_or(frame.ts, |cur| cur.min(frame.ts)));
            latest_ts = Some(latest_ts.map_or(frame.ts, |cur| cur.max(frame.ts)));
            if outcome.trip_started {
                trips_started += 1;
            }
            if outcome.trip_ended {
                trips_ended += 1;
            }
            if outcome.session_started {
                sessions_started += 1;
            }
            if outcome.session_ended {
                sessions_ended += 1;
            }
            if outcome.refuel_jump.is_some() {
                refuel_jumps_detected += 1;
            }
        }

        Ok(BatchIngestSummary {
            accepted,
            deduplicated,
            earliest_ts,
            latest_ts,
            trips_started,
            trips_ended,
            sessions_started,
            sessions_ended,
            refuel_jumps_detected,
        })
    }

    pub async fn ingest_frame(&mut self, frame: &TelemetryFrame) -> anyhow::Result<FrameOutcome> {
        let trip_ev = self.trip_detector.process_frame(frame);
        let charge_ev = if self.capabilities.has_charging {
            self.charge_detector.process_frame(frame)
        } else {
            ChargeEvent::NoChange
        };

        let refuel_jump = if self.capabilities.has_fuel_tank {
            let fuel_pct = if self.capabilities.has_hv_battery {
                frame.secondary_energy_pct
            } else {
                frame.primary_energy_pct
            };
            let jump = detect_refuel_jump(self.last_fuel_pct, fuel_pct, frame.speed_mps);
            if let Some(level) = fuel_pct {
                self.last_fuel_pct = Some(level);
            }
            if let Some(delta_pct) = jump {
                self.record_refuel_session(frame, delta_pct).await?;
            }
            jump
        } else {
            None
        };

        if let ChargeEvent::SessionEnded(ref session) = charge_ev {
            validate_peak_ge_avg(session.peak_charge_kw, session.avg_charge_rate_kw)?;
            self.record_charge_session(session).await?;
            if let Err(err) = worker::persist_charge_session(&self.pool, session).await {
                tracing::warn!(vehicle_id = %self.vehicle_id, error = %err, "failed persisting canonical charge_session");
            }
        }

        let legacy = frame.to_legacy_event();

        if let TripEvent::TripEnded { ref trip } = trip_ev {
            let distance = compute_distance_odometer_or_gps(
                trip.start_odometer_mi,
                trip.end_odometer_mi,
                &trip.points,
            );
            if distance >= worker::MIN_TRIP_DISTANCE_MILES {
                if let Err(err) =
                    worker::persist_trip(&self.pool, &self.http_client, trip, distance).await
                {
                    tracing::warn!(vehicle_id = %self.vehicle_id, error = %err, "failed persisting trip");
                }
            }
        }

        if let Some(session_id) = self.charge_detector.active_session_id() {
            if let Err(err) = worker::ensure_active_charge_session(
                &self.pool,
                self.vehicle_id,
                session_id,
                &legacy,
            )
            .await
            {
                tracing::warn!(vehicle_id = %self.vehicle_id, error = %err, "failed materializing active charge session");
            }
        }

        self.persist_telemetry_row(frame).await?;
        worker::upsert_latest_status(&self.pool, &legacy).await?;
        let now = Utc::now();
        worker::upsert_seen(
            &self.pool,
            self.vehicle_id,
            legacy.is_online.unwrap_or(true),
            frame.ts,
            now,
            worker::SeenKind::Payload,
        )
        .await;
        let _ = sqlx::query(
            "UPDATE odometrix.vehicles
             SET last_seen_at = GREATEST(COALESCE(last_seen_at, $2), $2)
             WHERE id = $1",
        )
        .bind(self.vehicle_id)
        .bind(frame.ts)
        .execute(&self.pool)
        .await;

        self.publish_live_frame(&legacy).await;

        Ok(FrameOutcome {
            trip_started: matches!(trip_ev, TripEvent::TripStarted { .. }),
            trip_ended: matches!(trip_ev, TripEvent::TripEnded { .. }),
            session_started: matches!(charge_ev, ChargeEvent::SessionStarted),
            session_ended: matches!(charge_ev, ChargeEvent::SessionEnded(_)),
            refuel_jump,
        })
    }

    async fn persist_telemetry_row(&self, frame: &TelemetryFrame) -> anyhow::Result<()> {
        let tpms_json = frame.tpms.as_ref().map(serde_json::to_value).transpose()?;
        let status_flags_json = serde_json::to_value(&frame.status_flags)?;

        let speed_mph = frame.speed_mps.map(EdgeUnitConverter::mps_to_mph);
        let odometer_miles = frame.odometer_km.map(EdgeUnitConverter::km_to_mi);
        let range_mi = frame.primary_range_km.map(EdgeUnitConverter::km_to_mi);
        let tire_fl_psi = frame
            .tpms
            .as_ref()
            .and_then(|t| t.fl_kpa.or(t.front_kpa))
            .map(EdgeUnitConverter::kpa_to_psi);
        let tire_fr_psi = frame
            .tpms
            .as_ref()
            .and_then(|t| t.fr_kpa)
            .map(EdgeUnitConverter::kpa_to_psi);
        let tire_rl_psi = frame
            .tpms
            .as_ref()
            .and_then(|t| t.rl_kpa.or(t.rear_kpa))
            .map(EdgeUnitConverter::kpa_to_psi);
        let tire_rr_psi = frame
            .tpms
            .as_ref()
            .and_then(|t| t.rr_kpa)
            .map(EdgeUnitConverter::kpa_to_psi);

        sqlx::query(
            "INSERT INTO timeseries.telemetry (
                ts, vehicle_id, latitude, longitude, speed_mph, battery_level,
                distance_to_empty_mi, odometer_miles, heading_deg, outside_temp_c,
                power_kw, is_online, power_state, charger_state, gear_status, drive_mode,
                tire_fl_psi, tire_fr_psi, tire_rl_psi, tire_rr_psi,
                trip_id, charge_session_id,
                primary_energy_pct, secondary_energy_pct, primary_range_km,
                energy_rate_kw, fuel_flow_lph, odometer_km, speed_mps,
                battery_12v_v, tpms_json, status_flags_json, source_provider
            ) VALUES (
                $1, $2, $3, $4, $5, $6,
                $7, $8, $9, $10,
                $11, $12, $13, $14, $15, $16,
                $17, $18, $19, $20,
                $21, $22,
                $23, $24, $25,
                $26, $27, $28, $29,
                $30, $31, $32, $33
            ) ON CONFLICT (vehicle_id, ts) DO UPDATE SET
                primary_energy_pct = COALESCE(EXCLUDED.primary_energy_pct, timeseries.telemetry.primary_energy_pct),
                secondary_energy_pct = COALESCE(EXCLUDED.secondary_energy_pct, timeseries.telemetry.secondary_energy_pct),
                primary_range_km = COALESCE(EXCLUDED.primary_range_km, timeseries.telemetry.primary_range_km),
                energy_rate_kw = COALESCE(EXCLUDED.energy_rate_kw, timeseries.telemetry.energy_rate_kw),
                fuel_flow_lph = COALESCE(EXCLUDED.fuel_flow_lph, timeseries.telemetry.fuel_flow_lph),
                odometer_km = COALESCE(EXCLUDED.odometer_km, timeseries.telemetry.odometer_km),
                speed_mps = COALESCE(EXCLUDED.speed_mps, timeseries.telemetry.speed_mps),
                battery_12v_v = COALESCE(EXCLUDED.battery_12v_v, timeseries.telemetry.battery_12v_v),
                tpms_json = COALESCE(EXCLUDED.tpms_json, timeseries.telemetry.tpms_json),
                status_flags_json = COALESCE(EXCLUDED.status_flags_json, timeseries.telemetry.status_flags_json),
                source_provider = COALESCE(EXCLUDED.source_provider, timeseries.telemetry.source_provider)",
        )
        .bind(frame.ts)
        .bind(frame.vehicle_id)
        .bind(frame.lat)
        .bind(frame.lon)
        .bind(speed_mph)
        .bind(frame.primary_energy_pct)
        .bind(range_mi)
        .bind(odometer_miles)
        .bind(frame.heading_deg)
        .bind(frame.ambient_temp_c)
        .bind(frame.energy_rate_kw)
        .bind(frame.status_flags.is_online)
        .bind(frame.status_flags.power_state.as_deref())
        .bind(frame.status_flags.charger_state.as_deref())
        .bind(frame.status_flags.gear_status.as_deref())
        .bind(frame.status_flags.drive_mode.as_deref())
        .bind(tire_fl_psi)
        .bind(tire_fr_psi)
        .bind(tire_rl_psi)
        .bind(tire_rr_psi)
        .bind(self.trip_detector.active_trip_id())
        .bind(self.charge_detector.active_session_id())
        .bind(frame.primary_energy_pct)
        .bind(frame.secondary_energy_pct)
        .bind(frame.primary_range_km)
        .bind(frame.energy_rate_kw)
        .bind(frame.fuel_flow_lph)
        .bind(frame.odometer_km)
        .bind(frame.speed_mps)
        .bind(frame.battery_12v_v)
        .bind(tpms_json)
        .bind(status_flags_json)
        .bind(frame.source_provider.as_str())
        .execute(&self.pool)
        .await?;

        Ok(())
    }

    async fn record_charge_session(
        &self,
        session: &crate::ingestion::charge_detector::CompletedChargeSession,
    ) -> anyhow::Result<()> {
        let user_id: Option<Uuid> =
            sqlx::query_scalar("SELECT user_id FROM odometrix.vehicles WHERE id = $1")
                .bind(self.vehicle_id)
                .fetch_optional(&self.pool)
                .await?;
        let Some(user_id) = user_id else {
            return Ok(());
        };
        let added_kwh = session.energy_added_wh.map(|w| w / 1_000.0);
        let used_kwh = session.energy_used_wh.map(|w| w / 1_000.0);

        sqlx::query(
            "INSERT INTO odometrix.energy_sessions (
                id, vehicle_id, user_id, session_kind, started_at, ended_at,
                latitude, longitude, primary_energy_start_pct, primary_energy_end_pct,
                energy_added_kwh, energy_used_kwh, peak_kw, avg_kw, charger_type
            ) VALUES ($1, $2, $3, 'charge', $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, $14)
            ON CONFLICT (id) DO NOTHING",
        )
        .bind(session.session_id)
        .bind(self.vehicle_id)
        .bind(user_id)
        .bind(session.started_at)
        .bind(session.ended_at)
        .bind(session.location_lat)
        .bind(session.location_lng)
        .bind(session.soc_start)
        .bind(session.soc_end)
        .bind(added_kwh)
        .bind(used_kwh)
        .bind(session.peak_charge_kw)
        .bind(session.avg_charge_rate_kw)
        .bind(session.charger_type.as_deref())
        .execute(&self.pool)
        .await?;
        Ok(())
    }

    async fn record_refuel_session(
        &self,
        frame: &TelemetryFrame,
        delta_pct: f64,
    ) -> anyhow::Result<()> {
        let user_id: Option<Uuid> =
            sqlx::query_scalar("SELECT user_id FROM odometrix.vehicles WHERE id = $1")
                .bind(self.vehicle_id)
                .fetch_optional(&self.pool)
                .await?;
        let Some(user_id) = user_id else {
            return Ok(());
        };
        let fuel_end = if self.capabilities.has_hv_battery {
            frame.secondary_energy_pct
        } else {
            frame.primary_energy_pct
        };
        let fuel_start = fuel_end.map(|end| (end - delta_pct).max(0.0));

        sqlx::query(
            "INSERT INTO odometrix.energy_sessions (
                vehicle_id, user_id, session_kind, started_at, ended_at,
                latitude, longitude, primary_energy_start_pct, primary_energy_end_pct,
                odometer_km
            ) VALUES ($1, $2, 'refuel', $3, $3, $4, $5, $6, $7, $8)",
        )
        .bind(self.vehicle_id)
        .bind(user_id)
        .bind(frame.ts)
        .bind(frame.lat)
        .bind(frame.lon)
        .bind(fuel_start)
        .bind(fuel_end)
        .bind(frame.odometer_km)
        .execute(&self.pool)
        .await?;
        Ok(())
    }

    async fn publish_live_frame(&self, legacy: &crate::models::telemetry::TelemetryEvent) {
        let Ok(mut conn) = self.redis.get_multiplexed_async_connection().await else {
            return;
        };
        let payload = worker::build_snapshot(legacy, None);
        let channel = format!("vehicle:{}:status", self.vehicle_id);
        let _: Result<(), _> = conn.publish(channel, payload).await;
    }
}

#[derive(Debug, Clone, Default)]
pub struct FrameOutcome {
    pub trip_started: bool,
    pub trip_ended: bool,
    pub session_started: bool,
    pub session_ended: bool,
    pub refuel_jump: Option<f64>,
}
