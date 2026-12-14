use std::collections::HashMap;

use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use sqlx::PgPool;
use uuid::Uuid;

use crate::errors::AppError;

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct ImportedVehicle {
    pub id: Uuid,
    pub vin: Option<String>,
    pub model: String,
    pub name: Option<String>,
    #[serde(default = "default_provider")]
    pub provider: String,
    pub provider_vehicle_id: Option<String>,
    #[serde(default = "default_vehicle_type")]
    pub vehicle_type: String,
    #[serde(default = "default_powertrain")]
    pub powertrain: String,
    #[serde(default = "default_connection_mode")]
    pub connection_mode: String,
    pub display_name: Option<String>,
}

fn default_provider() -> String {
    "rivian".into()
}

fn default_vehicle_type() -> String {
    "car".into()
}

fn default_powertrain() -> String {
    "ev".into()
}

fn default_connection_mode() -> String {
    "cloud".into()
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct ImportedTrip {
    pub id: Uuid,
    pub vehicle_id: Uuid,
    pub started_at: DateTime<Utc>,
    pub ended_at: DateTime<Utc>,
    pub start_lat: Option<f64>,
    pub start_lng: Option<f64>,
    pub end_lat: Option<f64>,
    pub end_lng: Option<f64>,
    pub distance_miles: Option<f64>,
    pub duration_seconds: Option<i32>,
    pub soc_start: Option<f64>,
    pub soc_end: Option<f64>,
    pub efficiency_wh_per_mile: Option<f64>,
    pub max_speed_mph: Option<f64>,
    pub drive_mode: Option<String>,
    pub outside_temp_c: Option<f64>,
    pub avg_speed_mph: Option<f64>,
    pub energy_wh: Option<f64>,
    pub regen_wh: Option<f64>,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct ImportedChargeSession {
    pub id: Uuid,
    pub vehicle_id: Uuid,
    pub started_at: DateTime<Utc>,
    pub ended_at: Option<DateTime<Utc>>,
    pub location_lat: Option<f64>,
    pub location_lng: Option<f64>,
    pub is_home: Option<bool>,
    pub charger_type: Option<String>,
    pub kwh_added: Option<f64>,
    pub soc_start: Option<f64>,
    pub soc_end: Option<f64>,
    pub max_charge_rate_kw: Option<f64>,
    pub avg_charge_rate_kw: Option<f64>,
    pub duration_minutes: Option<i32>,
    pub cost_usd: Option<f64>,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct ImportedTelemetryRow {
    pub ts: DateTime<Utc>,
    pub vehicle_id: Uuid,
    pub latitude: Option<f64>,
    pub longitude: Option<f64>,
    pub speed_mph: Option<f64>,
    pub battery_level: Option<f64>,
    pub distance_to_empty_mi: Option<f64>,
    pub power_state: Option<String>,
    pub charger_state: Option<String>,
    pub odometer_miles: Option<f64>,
    pub outside_temp_c: Option<f64>,
    pub cabin_temp_c: Option<f64>,
    pub power_kw: Option<f64>,
    pub trip_id: Option<Uuid>,
    pub charge_session_id: Option<Uuid>,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct ImportedCostProfile {
    pub name: String,
    pub billing_type: String,
    pub rate: f64,
    pub session_fee: f64,
    #[serde(default = "default_currency")]
    pub currency: String,
}

fn default_currency() -> String {
    "USD".into()
}

#[derive(Debug, Clone, Deserialize, Serialize, Default)]
pub struct RiviamigoUserBundle {
    #[serde(default)]
    pub vehicles: Vec<ImportedVehicle>,
    #[serde(default)]
    pub trips: Vec<ImportedTrip>,
    #[serde(default)]
    pub charge_sessions: Vec<ImportedChargeSession>,
    #[serde(default)]
    pub telemetry: Vec<ImportedTelemetryRow>,
    #[serde(default)]
    pub cost_profiles: Vec<ImportedCostProfile>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ImportSummary {
    pub vehicles_imported: usize,
    pub trips_imported: usize,
    pub charge_sessions_imported: usize,
    pub telemetry_rows_imported: usize,
    pub cost_profiles_imported: usize,
}

/// Remap every vehicle, trip, and charge session UUID to fresh IDs while
/// keeping all internal foreign keys consistent, so importing a self-hosted
/// Riviamigo bundle into a multi-tenant SaaS user never collides with another
/// tenant's IDs.
pub fn remap_bundle_ids(mut bundle: RiviamigoUserBundle) -> RiviamigoUserBundle {
    let mut vehicle_map = HashMap::with_capacity(bundle.vehicles.len());
    for v in &mut bundle.vehicles {
        let new_id = Uuid::new_v4();
        vehicle_map.insert(v.id, new_id);
        v.id = new_id;
    }

    let mut trip_map = HashMap::with_capacity(bundle.trips.len());
    for t in &mut bundle.trips {
        let new_id = Uuid::new_v4();
        trip_map.insert(t.id, new_id);
        t.id = new_id;
        if let Some(mapped) = vehicle_map.get(&t.vehicle_id) {
            t.vehicle_id = *mapped;
        }
    }

    let mut charge_map = HashMap::with_capacity(bundle.charge_sessions.len());
    for c in &mut bundle.charge_sessions {
        let new_id = Uuid::new_v4();
        charge_map.insert(c.id, new_id);
        c.id = new_id;
        if let Some(mapped) = vehicle_map.get(&c.vehicle_id) {
            c.vehicle_id = *mapped;
        }
    }

    for row in &mut bundle.telemetry {
        if let Some(mapped) = vehicle_map.get(&row.vehicle_id) {
            row.vehicle_id = *mapped;
        }
        if let Some(tid) = row.trip_id {
            row.trip_id = trip_map.get(&tid).copied();
        }
        if let Some(cid) = row.charge_session_id {
            row.charge_session_id = charge_map.get(&cid).copied();
        }
    }

    bundle
}

pub async fn import_bundle_for_user(
    pool: &PgPool,
    target_user_id: Uuid,
    bundle: RiviamigoUserBundle,
) -> Result<ImportSummary, AppError> {
    let remapped = remap_bundle_ids(bundle);
    let mut tx = pool.begin().await?;

    let user_exists: bool =
        sqlx::query_scalar("SELECT EXISTS(SELECT 1 FROM odometrix.users WHERE id = $1)")
            .bind(target_user_id)
            .fetch_one(&mut *tx)
            .await?;
    if !user_exists {
        return Err(AppError::NotFound);
    }

    for v in &remapped.vehicles {
        let display_name = v
            .display_name
            .as_deref()
            .or(v.name.as_deref())
            .unwrap_or(&v.model);
        sqlx::query(
            "INSERT INTO odometrix.vehicles
                (id, user_id, vin, model, name, provider, provider_vehicle_id, vehicle_type, powertrain, connection_mode, display_name)
             VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11)",
        )
        .bind(v.id)
        .bind(target_user_id)
        .bind(v.vin.as_deref())
        .bind(&v.model)
        .bind(display_name)
        .bind(&v.provider)
        .bind(v.provider_vehicle_id.as_deref())
        .bind(&v.vehicle_type)
        .bind(&v.powertrain)
        .bind(&v.connection_mode)
        .bind(display_name)
        .execute(&mut *tx)
        .await?;

        sqlx::query(
            "INSERT INTO odometrix.vehicle_memberships (vehicle_id, user_id, role, is_default)
             VALUES ($1, $2, 'owner', FALSE)
             ON CONFLICT (vehicle_id, user_id) DO NOTHING",
        )
        .bind(v.id)
        .bind(target_user_id)
        .execute(&mut *tx)
        .await?;
    }

    for t in &remapped.trips {
        sqlx::query(
            "INSERT INTO odometrix.trips
                (id, vehicle_id, started_at, ended_at, start_lat, start_lng, end_lat, end_lng,
                 distance_miles, duration_seconds, soc_start, soc_end, efficiency_wh_per_mile,
                 max_speed_mph, drive_mode, outside_temp_c, avg_speed_mph, energy_wh, regen_wh)
             VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, $14, $15, $16, $17, $18, $19)",
        )
        .bind(t.id)
        .bind(t.vehicle_id)
        .bind(t.started_at)
        .bind(t.ended_at)
        .bind(t.start_lat)
        .bind(t.start_lng)
        .bind(t.end_lat)
        .bind(t.end_lng)
        .bind(t.distance_miles)
        .bind(t.duration_seconds)
        .bind(t.soc_start)
        .bind(t.soc_end)
        .bind(t.efficiency_wh_per_mile)
        .bind(t.max_speed_mph)
        .bind(t.drive_mode.as_deref())
        .bind(t.outside_temp_c)
        .bind(t.avg_speed_mph)
        .bind(t.energy_wh)
        .bind(t.regen_wh)
        .execute(&mut *tx)
        .await?;
    }

    for c in &remapped.charge_sessions {
        sqlx::query(
            "INSERT INTO odometrix.charge_sessions
                (id, vehicle_id, started_at, ended_at, location_lat, location_lng, is_home,
                 charger_type, kwh_added, soc_start, soc_end, max_charge_rate_kw,
                 avg_charge_rate_kw, duration_minutes, cost_usd)
             VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, $14, $15)",
        )
        .bind(c.id)
        .bind(c.vehicle_id)
        .bind(c.started_at)
        .bind(c.ended_at)
        .bind(c.location_lat)
        .bind(c.location_lng)
        .bind(c.is_home)
        .bind(c.charger_type.as_deref())
        .bind(c.kwh_added)
        .bind(c.soc_start)
        .bind(c.soc_end)
        .bind(c.max_charge_rate_kw)
        .bind(c.avg_charge_rate_kw)
        .bind(c.duration_minutes)
        .bind(c.cost_usd)
        .execute(&mut *tx)
        .await?;
    }

    for row in &remapped.telemetry {
        sqlx::query(
            "INSERT INTO timeseries.telemetry
                (ts, vehicle_id, latitude, longitude, speed_mph, battery_level,
                 distance_to_empty_mi, power_state, charger_state, odometer_miles,
                 outside_temp_c, cabin_temp_c, power_kw, trip_id, charge_session_id)
             VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, $14, $15)",
        )
        .bind(row.ts)
        .bind(row.vehicle_id)
        .bind(row.latitude)
        .bind(row.longitude)
        .bind(row.speed_mph)
        .bind(row.battery_level)
        .bind(row.distance_to_empty_mi)
        .bind(row.power_state.as_deref())
        .bind(row.charger_state.as_deref())
        .bind(row.odometer_miles)
        .bind(row.outside_temp_c)
        .bind(row.cabin_temp_c)
        .bind(row.power_kw)
        .bind(row.trip_id)
        .bind(row.charge_session_id)
        .execute(&mut *tx)
        .await?;
    }

    for cp in &remapped.cost_profiles {
        sqlx::query(
            "INSERT INTO odometrix.cost_profiles (user_id, owner_id, name, billing_type, rate, session_fee, currency)
             VALUES ($1, $1, $2, $3, $4, $5, $6)",
        )
        .bind(target_user_id)
        .bind(&cp.name)
        .bind(&cp.billing_type)
        .bind(cp.rate)
        .bind(cp.session_fee)
        .bind(&cp.currency)
        .execute(&mut *tx)
        .await?;
    }

    tx.commit().await?;

    Ok(ImportSummary {
        vehicles_imported: remapped.vehicles.len(),
        trips_imported: remapped.trips.len(),
        charge_sessions_imported: remapped.charge_sessions.len(),
        telemetry_rows_imported: remapped.telemetry.len(),
        cost_profiles_imported: remapped.cost_profiles.len(),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn remap_bundle_ids_preserves_relationships_with_fresh_uuids() {
        let old_v = Uuid::new_v4();
        let old_t = Uuid::new_v4();
        let old_c = Uuid::new_v4();
        let now = Utc::now();

        let bundle = RiviamigoUserBundle {
            vehicles: vec![ImportedVehicle {
                id: old_v,
                vin: Some("7PDSGABA1PN000001".into()),
                model: "R1S".into(),
                name: Some("My R1S".into()),
                provider: "rivian".into(),
                provider_vehicle_id: Some("riv-1".into()),
                vehicle_type: "car".into(),
                powertrain: "ev".into(),
                connection_mode: "cloud".into(),
                display_name: None,
            }],
            trips: vec![ImportedTrip {
                id: old_t,
                vehicle_id: old_v,
                started_at: now,
                ended_at: now,
                start_lat: None,
                start_lng: None,
                end_lat: None,
                end_lng: None,
                distance_miles: Some(12.5),
                duration_seconds: Some(900),
                soc_start: Some(80.0),
                soc_end: Some(75.0),
                efficiency_wh_per_mile: Some(450.0),
                max_speed_mph: Some(65.0),
                drive_mode: Some("All-Purpose".into()),
                outside_temp_c: Some(20.0),
                avg_speed_mph: Some(45.0),
                energy_wh: Some(5625.0),
                regen_wh: Some(900.0),
            }],
            charge_sessions: vec![ImportedChargeSession {
                id: old_c,
                vehicle_id: old_v,
                started_at: now,
                ended_at: Some(now),
                location_lat: None,
                location_lng: None,
                is_home: Some(true),
                charger_type: Some("ac".into()),
                kwh_added: Some(22.0),
                soc_start: Some(50.0),
                soc_end: Some(80.0),
                max_charge_rate_kw: Some(11.5),
                avg_charge_rate_kw: Some(11.0),
                duration_minutes: Some(120),
                cost_usd: Some(3.30),
            }],
            telemetry: vec![ImportedTelemetryRow {
                ts: now,
                vehicle_id: old_v,
                latitude: Some(37.77),
                longitude: Some(-122.41),
                speed_mph: Some(0.0),
                battery_level: Some(80.0),
                distance_to_empty_mi: Some(250.0),
                power_state: Some("ready".into()),
                charger_state: Some("charging_ready".into()),
                odometer_miles: Some(10000.0),
                outside_temp_c: Some(20.0),
                cabin_temp_c: Some(21.0),
                power_kw: Some(0.0),
                trip_id: Some(old_t),
                charge_session_id: Some(old_c),
            }],
            cost_profiles: vec![],
        };

        let remapped = remap_bundle_ids(bundle);
        let new_v = remapped.vehicles[0].id;
        let new_t = remapped.trips[0].id;
        let new_c = remapped.charge_sessions[0].id;

        assert_ne!(new_v, old_v);
        assert_ne!(new_t, old_t);
        assert_ne!(new_c, old_c);
        assert_eq!(remapped.trips[0].vehicle_id, new_v);
        assert_eq!(remapped.charge_sessions[0].vehicle_id, new_v);
        assert_eq!(remapped.telemetry[0].vehicle_id, new_v);
        assert_eq!(remapped.telemetry[0].trip_id, Some(new_t));
        assert_eq!(remapped.telemetry[0].charge_session_id, Some(new_c));
    }
}
