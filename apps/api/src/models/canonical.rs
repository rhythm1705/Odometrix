use std::collections::BTreeMap;

use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::models::telemetry::{ChargerState, DriveMode, PowerState, TelemetryEvent};

pub const KM_PER_MILE: f64 = 1.609_344;
pub const MPS_PER_MPH: f64 = 0.447_04;
pub const KPA_PER_PSI: f64 = 6.894_757_293_168_361;
pub const LITERS_PER_US_GALLON: f64 = 3.785_411_784;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, sqlx::Type)]
#[sqlx(type_name = "text")]
#[serde(rename_all = "snake_case")]
pub enum ProviderKind {
    Rivian,
    Tesla,
    Volvo,
    BleObd2,
    BleEbike,
}

impl ProviderKind {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Rivian => "rivian",
            Self::Tesla => "tesla",
            Self::Volvo => "volvo",
            Self::BleObd2 => "ble_obd2",
            Self::BleEbike => "ble_ebike",
        }
    }

    pub fn parse(raw: &str) -> Option<Self> {
        match raw.trim().to_ascii_lowercase().as_str() {
            "rivian" => Some(Self::Rivian),
            "tesla" => Some(Self::Tesla),
            "volvo" => Some(Self::Volvo),
            "ble_obd2" => Some(Self::BleObd2),
            "ble_ebike" => Some(Self::BleEbike),
            _ => None,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, sqlx::Type)]
#[sqlx(type_name = "text")]
#[serde(rename_all = "snake_case")]
pub enum VehicleType {
    Car,
    Motorcycle,
    Ebike,
}

impl VehicleType {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Car => "car",
            Self::Motorcycle => "motorcycle",
            Self::Ebike => "ebike",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, sqlx::Type)]
#[sqlx(type_name = "text")]
#[serde(rename_all = "snake_case")]
pub enum Powertrain {
    Ev,
    Ice,
    Phev,
    Hybrid,
}

impl Powertrain {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Ev => "ev",
            Self::Ice => "ice",
            Self::Phev => "phev",
            Self::Hybrid => "hybrid",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, sqlx::Type)]
#[sqlx(type_name = "text")]
#[serde(rename_all = "snake_case")]
pub enum ConnectionMode {
    Cloud,
    ClientPush,
}

impl ConnectionMode {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Cloud => "cloud",
            Self::ClientPush => "client_push",
        }
    }

    pub fn parse(raw: &str) -> Option<Self> {
        match raw.trim().to_ascii_lowercase().as_str() {
            "cloud" => Some(Self::Cloud),
            "client_push" => Some(Self::ClientPush),
            _ => None,
        }
    }
}

/// Capability matrix describing which telemetry subsystems a vehicle exposes.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct VehicleCapabilities {
    pub has_hv_battery: bool,
    pub has_fuel_tank: bool,
    pub has_charging: bool,
    pub has_phantom_drain: bool,
    pub has_tpms: bool,
    pub has_closures: bool,
    pub supports_live_stream: bool,
}

impl VehicleCapabilities {
    pub fn default_for(
        vehicle_type: VehicleType,
        powertrain: Powertrain,
        connection_mode: ConnectionMode,
    ) -> Self {
        let is_cloud = connection_mode == ConnectionMode::Cloud;
        let has_hv_battery = matches!(powertrain, Powertrain::Ev | Powertrain::Phev);
        let has_fuel_tank = matches!(
            powertrain,
            Powertrain::Ice | Powertrain::Phev | Powertrain::Hybrid
        );
        let has_charging = has_hv_battery;
        let has_phantom_drain = has_hv_battery && is_cloud;
        let has_tpms = vehicle_type != VehicleType::Ebike;
        let has_closures = vehicle_type == VehicleType::Car && is_cloud;

        Self {
            has_hv_battery,
            has_fuel_tank,
            has_charging,
            has_phantom_drain,
            has_tpms,
            has_closures,
            supports_live_stream: is_cloud,
        }
    }
}

/// Tire pressures in canonical kPa, supporting both 4-wheel cars and 2-wheel motorcycles.
#[derive(Debug, Clone, Default, PartialEq, Serialize, Deserialize)]
pub struct TpmsSnapshot {
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub fl_kpa: Option<f64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub fr_kpa: Option<f64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub rl_kpa: Option<f64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub rr_kpa: Option<f64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub front_kpa: Option<f64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub rear_kpa: Option<f64>,
}

/// Provider-agnostic status flags persisted as JSONB in `status_flags_json`.
#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct StatusFlags {
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub power_state: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub charger_state: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub charger_status: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub gear_status: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub drive_mode: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub is_online: Option<bool>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub ignition_on: Option<bool>,
    #[serde(default, skip_serializing_if = "BTreeMap::is_empty")]
    pub extra: BTreeMap<String, serde_json::Value>,
}

/// Canonical SI-metric telemetry frame emitted by every `CloudProvider` and `client_push` client.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct TelemetryFrame {
    pub vehicle_id: Uuid,
    pub ts: DateTime<Utc>,
    pub source_provider: ProviderKind,

    /// Primary energy % (HV SoC % for EV/PHEV/e-bike, or fuel tank % for ICE/hybrid).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub primary_energy_pct: Option<f64>,
    /// Secondary energy % (fuel tank % for PHEV when HV battery is primary).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub secondary_energy_pct: Option<f64>,
    /// Estimated remaining range in kilometers.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub primary_range_km: Option<f64>,
    /// Electrical power flow in kW (+ traction / - regen / charging).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub energy_rate_kw: Option<f64>,
    /// Instantaneous fuel flow in liters per hour (ICE / hybrid / PHEV).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub fuel_flow_lph: Option<f64>,
    /// Canonical odometer in kilometers.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub odometer_km: Option<f64>,

    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub lat: Option<f64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub lon: Option<f64>,
    /// Ground speed in meters per second.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub speed_mps: Option<f64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub heading_deg: Option<f64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub ambient_temp_c: Option<f64>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub battery_12v_v: Option<f64>,

    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub tpms: Option<TpmsSnapshot>,
    #[serde(default)]
    pub status_flags: StatusFlags,
}

impl TelemetryFrame {
    pub fn empty(vehicle_id: Uuid, ts: DateTime<Utc>, source_provider: ProviderKind) -> Self {
        Self {
            vehicle_id,
            ts,
            source_provider,
            primary_energy_pct: None,
            secondary_energy_pct: None,
            primary_range_km: None,
            energy_rate_kw: None,
            fuel_flow_lph: None,
            odometer_km: None,
            lat: None,
            lon: None,
            speed_mps: None,
            heading_deg: None,
            ambient_temp_c: None,
            battery_12v_v: None,
            tpms: None,
            status_flags: StatusFlags::default(),
        }
    }

    pub fn is_actively_charging(&self) -> bool {
        matches!(self.status_flags.power_state.as_deref(), Some("charging"))
            || matches!(self.status_flags.charger_state.as_deref(), Some("charging"))
            || self.status_flags.charger_status.as_deref() == Some("chrgr_sts_connected_charging")
    }

    /// Converts a legacy Rivian `TelemetryEvent` into a canonical SI-metric `TelemetryFrame`.
    pub fn from_rivian_event(event: &TelemetryEvent) -> Self {
        let tpms = if event.tire_fl_psi.is_some()
            || event.tire_fr_psi.is_some()
            || event.tire_rl_psi.is_some()
            || event.tire_rr_psi.is_some()
        {
            Some(TpmsSnapshot {
                fl_kpa: event.tire_fl_psi.map(EdgeUnitConverter::psi_to_kpa),
                fr_kpa: event.tire_fr_psi.map(EdgeUnitConverter::psi_to_kpa),
                rl_kpa: event.tire_rl_psi.map(EdgeUnitConverter::psi_to_kpa),
                rr_kpa: event.tire_rr_psi.map(EdgeUnitConverter::psi_to_kpa),
                front_kpa: None,
                rear_kpa: None,
            })
        } else {
            None
        };

        let status_flags = StatusFlags {
            power_state: event.power_state.as_ref().map(|p| match p {
                PowerState::Sleep => "sleep".to_owned(),
                PowerState::Ready => "ready".to_owned(),
                PowerState::Go => "go".to_owned(),
                PowerState::Drive => "drive".to_owned(),
                PowerState::Charging => "charging".to_owned(),
                PowerState::Unknown => "unknown".to_owned(),
            }),
            charger_state: event.charger_state.as_ref().map(|c| match c {
                ChargerState::Disconnected => "disconnected".to_owned(),
                ChargerState::Connected => "connected".to_owned(),
                ChargerState::Charging => "charging".to_owned(),
                ChargerState::Done => "done".to_owned(),
                ChargerState::Unknown => "unknown".to_owned(),
            }),
            charger_status: event.charger_status.clone(),
            gear_status: event.gear_status.clone(),
            drive_mode: event.drive_mode.as_ref().map(|d| d.as_str().to_owned()),
            is_online: event.is_online,
            ignition_on: event.power_state.as_ref().map(|p| {
                matches!(
                    p,
                    PowerState::Ready | PowerState::Go | PowerState::Drive | PowerState::Charging
                )
            }),
            extra: BTreeMap::new(),
        };

        Self {
            vehicle_id: event.vehicle_id,
            ts: event.ts,
            source_provider: ProviderKind::Rivian,
            primary_energy_pct: event.battery_level,
            secondary_energy_pct: None,
            primary_range_km: event.distance_to_empty_mi.map(EdgeUnitConverter::mi_to_km),
            energy_rate_kw: event.power_kw,
            fuel_flow_lph: None,
            odometer_km: event.odometer_miles.map(EdgeUnitConverter::mi_to_km),
            lat: event.latitude,
            lon: event.longitude,
            speed_mps: event.speed_mph.map(EdgeUnitConverter::mph_to_mps),
            heading_deg: event.heading_deg,
            ambient_temp_c: event.outside_temp_c,
            battery_12v_v: None,
            tpms,
            status_flags,
        }
    }

    /// Projects a canonical `TelemetryFrame` into a `TelemetryEvent` for legacy detectors/queries.
    pub fn to_legacy_event(&self) -> TelemetryEvent {
        let mut event = TelemetryEvent::empty(self.vehicle_id, self.ts);
        event.latitude = self.lat;
        event.longitude = self.lon;
        if self.lat.is_some() && self.lon.is_some() {
            event.location_ts = Some(self.ts);
        }
        event.speed_mph = self.speed_mps.map(EdgeUnitConverter::mps_to_mph);
        if event.speed_mph.is_some() {
            event.speed_mph_ts = Some(self.ts);
        }
        event.battery_level = self.primary_energy_pct;
        if event.battery_level.is_some() {
            event.battery_level_ts = Some(self.ts);
        }
        event.distance_to_empty_mi = self.primary_range_km.map(EdgeUnitConverter::km_to_mi);
        if event.distance_to_empty_mi.is_some() {
            event.distance_to_empty_mi_ts = Some(self.ts);
        }
        event.power_kw = self.energy_rate_kw;
        event.odometer_miles = self.odometer_km.map(EdgeUnitConverter::km_to_mi);
        if event.odometer_miles.is_some() {
            event.odometer_miles_ts = Some(self.ts);
        }
        event.heading_deg = self.heading_deg;
        event.outside_temp_c = self.ambient_temp_c;
        event.is_online = self.status_flags.is_online;
        event.gear_status = self.status_flags.gear_status.clone();
        event.charger_status = self.status_flags.charger_status.clone();
        event.power_state = self
            .status_flags
            .power_state
            .as_deref()
            .and_then(|s| s.parse::<PowerState>().ok());
        if event.power_state.is_some() {
            event.power_state_ts = Some(self.ts);
        }
        event.charger_state = self
            .status_flags
            .charger_state
            .as_deref()
            .and_then(|s| s.parse::<ChargerState>().ok());
        if event.charger_state.is_some() {
            event.charger_state_ts = Some(self.ts);
        }
        event.drive_mode = self
            .status_flags
            .drive_mode
            .as_deref()
            .and_then(|s| s.parse::<DriveMode>().ok());
        if let Some(tpms) = &self.tpms {
            event.tire_fl_psi = tpms
                .fl_kpa
                .or(tpms.front_kpa)
                .map(EdgeUnitConverter::kpa_to_psi);
            event.tire_fr_psi = tpms.fr_kpa.map(EdgeUnitConverter::kpa_to_psi);
            event.tire_rl_psi = tpms
                .rl_kpa
                .or(tpms.rear_kpa)
                .map(EdgeUnitConverter::kpa_to_psi);
            event.tire_rr_psi = tpms.rr_kpa.map(EdgeUnitConverter::kpa_to_psi);
        }
        event
    }
}

/// Edge-boundary unit conversion helpers from canonical SI storage to user display units.
pub struct EdgeUnitConverter;

impl EdgeUnitConverter {
    pub fn km_to_mi(km: f64) -> f64 {
        km / KM_PER_MILE
    }

    pub fn mi_to_km(mi: f64) -> f64 {
        mi * KM_PER_MILE
    }

    pub fn mps_to_mph(mps: f64) -> f64 {
        mps / MPS_PER_MPH
    }

    pub fn mph_to_mps(mph: f64) -> f64 {
        mph * MPS_PER_MPH
    }

    pub fn mps_to_kph(mps: f64) -> f64 {
        mps * 3.6
    }

    pub fn c_to_f(celsius: f64) -> f64 {
        celsius * 9.0 / 5.0 + 32.0
    }

    pub fn kpa_to_psi(kpa: f64) -> f64 {
        kpa / KPA_PER_PSI
    }

    pub fn psi_to_kpa(psi: f64) -> f64 {
        psi * KPA_PER_PSI
    }

    pub fn liters_to_gallons(liters: f64) -> f64 {
        liters / LITERS_PER_US_GALLON
    }

    pub fn kwh_per_km_to_mi_per_kwh(kwh_used: f64, distance_km: f64) -> Option<f64> {
        if kwh_used <= 0.0 || distance_km <= 0.0 {
            return None;
        }
        Some(Self::km_to_mi(distance_km) / kwh_used)
    }

    pub fn liters_per_km_to_mpg(liters_used: f64, distance_km: f64) -> Option<f64> {
        if liters_used <= 0.0 || distance_km <= 0.0 {
            return None;
        }
        Some(Self::km_to_mi(distance_km) / Self::liters_to_gallons(liters_used))
    }

    pub fn liters_per_km_to_l_per_100km(liters_used: f64, distance_km: f64) -> Option<f64> {
        if liters_used <= 0.0 || distance_km <= 0.0 {
            return None;
        }
        Some((liters_used / distance_km) * 100.0)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn vehicle_capabilities_defaults_reflect_vehicle_type_and_powertrain() {
        let rivian = VehicleCapabilities::default_for(
            VehicleType::Car,
            Powertrain::Ev,
            ConnectionMode::Cloud,
        );
        assert!(rivian.has_hv_battery);
        assert!(!rivian.has_fuel_tank);
        assert!(rivian.has_charging);
        assert!(rivian.has_phantom_drain);
        assert!(rivian.has_tpms);
        assert!(rivian.has_closures);
        assert!(rivian.supports_live_stream);

        let moto_ice = VehicleCapabilities::default_for(
            VehicleType::Motorcycle,
            Powertrain::Ice,
            ConnectionMode::ClientPush,
        );
        assert!(!moto_ice.has_hv_battery);
        assert!(moto_ice.has_fuel_tank);
        assert!(!moto_ice.has_charging);
        assert!(!moto_ice.has_phantom_drain);
        assert!(moto_ice.has_tpms);
        assert!(!moto_ice.has_closures);
        assert!(!moto_ice.supports_live_stream);

        let ebike = VehicleCapabilities::default_for(
            VehicleType::Ebike,
            Powertrain::Ev,
            ConnectionMode::ClientPush,
        );
        assert!(ebike.has_hv_battery);
        assert!(ebike.has_charging);
        assert!(!ebike.has_tpms);
        assert!(!ebike.has_closures);
        assert!(!ebike.has_phantom_drain);
    }

    #[test]
    fn edge_unit_conversions_match_standard_factors() {
        assert!((EdgeUnitConverter::km_to_mi(160.9344) - 100.0).abs() < 1e-6);
        assert!((EdgeUnitConverter::mps_to_mph(26.8224) - 60.0).abs() < 1e-6);
        assert!((EdgeUnitConverter::mps_to_kph(10.0) - 36.0).abs() < 1e-6);
        assert!((EdgeUnitConverter::c_to_f(0.0) - 32.0).abs() < 1e-6);
        assert!((EdgeUnitConverter::c_to_f(100.0) - 212.0).abs() < 1e-6);
        assert!((EdgeUnitConverter::kpa_to_psi(275.79029) - 40.0).abs() < 1e-4);

        let mi_per_kwh = EdgeUnitConverter::kwh_per_km_to_mi_per_kwh(10.0, 48.28032).unwrap();
        assert!((mi_per_kwh - 3.0).abs() < 1e-5);

        let mpg = EdgeUnitConverter::liters_per_km_to_mpg(3.785411784, 48.28032).unwrap();
        assert!((mpg - 30.0).abs() < 1e-5);

        let l100 = EdgeUnitConverter::liters_per_km_to_l_per_100km(8.0, 100.0).unwrap();
        assert!((l100 - 8.0).abs() < 1e-6);
    }

    #[test]
    fn rivian_event_round_trips_through_canonical_telemetry_frame() {
        let vid = Uuid::new_v4();
        let ts = Utc::now();
        let mut legacy = TelemetryEvent::empty(vid, ts);
        legacy.latitude = Some(47.6062);
        legacy.longitude = Some(-122.3321);
        legacy.speed_mph = Some(60.0);
        legacy.battery_level = Some(78.5);
        legacy.distance_to_empty_mi = Some(220.0);
        legacy.odometer_miles = Some(12_345.0);
        legacy.outside_temp_c = Some(18.0);
        legacy.tire_fl_psi = Some(48.0);
        legacy.power_state = Some(PowerState::Drive);

        let frame = TelemetryFrame::from_rivian_event(&legacy);
        assert_eq!(frame.source_provider, ProviderKind::Rivian);
        assert!((frame.primary_energy_pct.unwrap() - 78.5).abs() < 1e-6);
        assert!((frame.speed_mps.unwrap() - 26.8224).abs() < 1e-4);

        let back = frame.to_legacy_event();
        assert!((back.speed_mph.unwrap() - 60.0).abs() < 1e-4);
        assert!((back.distance_to_empty_mi.unwrap() - 220.0).abs() < 1e-4);
        assert!((back.odometer_miles.unwrap() - 12_345.0).abs() < 1e-3);
        assert!((back.tire_fl_psi.unwrap() - 48.0).abs() < 1e-4);
        assert_eq!(back.power_state, Some(PowerState::Drive));
    }
}
