use std::collections::{HashMap, HashSet};

use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

pub const DEV_TESLA_ACCESS_TOKEN: &str = "dev-tesla-access-token";
pub const DEV_TESLA_REFRESH_TOKEN: &str = "dev-tesla-refresh-token";
pub const DEV_VOLVO_ACCESS_TOKEN: &str = "dev-volvo-access-token";
pub const DEV_VOLVO_REFRESH_TOKEN: &str = "dev-volvo-refresh-token";
pub const DEV_VOLVO_VCC_KEY: &str = "dev-volvo-vcc-key";
pub const DEV_RIVIAN_ACCESS_TOKEN: &str = "dev-rivian-access-token";

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum SimProvider {
    Rivian,
    Tesla,
    Volvo,
}

impl SimProvider {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Rivian => "rivian",
            Self::Tesla => "tesla",
            Self::Volvo => "volvo",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum SimScenario {
    Parked,
    DriveLoop,
    ChargeAc,
    ChargeDc,
    Refuel,
    Sleep,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(tag = "kind", rename_all = "snake_case")]
pub enum SimFault {
    None,
    RateLimit {
        remaining: u32,
        retry_after_secs: u64,
    },
    ExpireToken,
    RevokeToken,
}

#[derive(Debug, Clone, Default, Deserialize)]
pub struct SimControlsPatch {
    pub soc_pct: Option<f64>,
    pub fuel_pct: Option<f64>,
    pub speed_mph: Option<f64>,
    pub power_kw: Option<f64>,
    pub doors_locked: Option<bool>,
    pub frunk_open: Option<bool>,
    pub liftgate_open: Option<bool>,
    pub tailgate_open: Option<bool>,
    pub tonneau_open: Option<bool>,
    pub climate_on: Option<bool>,
    pub low_tire_pressure: Option<bool>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SimVehicle {
    pub vin: String,
    pub provider_vehicle_id: String,
    pub provider: SimProvider,
    pub display_name: String,
    pub model: String,
    pub trim: String,
    pub color: String,
    pub year: i32,
    pub powertrain: String,
    pub battery_capacity_kwh: f64,
    pub max_range_mi: f64,
    pub has_fuel_tank: bool,
    pub fuel_tank_liters: Option<f64>,
    pub has_liftgate: bool,
    pub has_tailgate: bool,
    pub has_tonneau: bool,

    pub scenario: SimScenario,
    pub fault: SimFault,
    pub is_online: bool,
    pub soc_pct: f64,
    pub fuel_pct: Option<f64>,
    pub charge_limit_pct: f64,
    pub odometer_mi: f64,
    pub speed_mph: f64,
    pub power_kw: f64,
    pub lat: f64,
    pub lon: f64,
    pub heading_deg: f64,
    pub loop_angle_rad: f64,
    pub center_lat: f64,
    pub center_lon: f64,
    pub outside_temp_c: f64,
    pub cabin_temp_c: f64,
    pub gear: String,
    pub drive_mode: String,
    pub doors_locked: bool,
    pub frunk_open: bool,
    pub liftgate_open: bool,
    pub tailgate_open: bool,
    pub tonneau_open: bool,
    pub climate_on: bool,
    pub low_tire_pressure: bool,
    pub ota_version: String,
    pub updated_at: DateTime<Utc>,
}

impl SimVehicle {
    pub fn range_mi(&self) -> f64 {
        (self.soc_pct / 100.0) * self.max_range_mi
    }

    pub fn fuel_range_km(&self) -> Option<f64> {
        self.fuel_pct.map(|pct| (pct / 100.0) * 620.0)
    }

    pub fn tire_psi(&self) -> (f64, f64, f64, f64) {
        if self.low_tire_pressure {
            (28.5, 42.0, 41.5, 42.0)
        } else {
            (42.0, 42.0, 41.5, 42.0)
        }
    }
}

#[derive(Debug, Clone, Serialize)]
pub struct SimTick {
    pub seq: u64,
    pub ts: DateTime<Utc>,
}

#[derive(Debug)]
pub struct SimWorld {
    pub tick_seq: u64,
    pub vehicles: Vec<SimVehicle>,
    pub tesla_access_tokens: HashSet<String>,
    pub tesla_refresh_tokens: HashSet<String>,
    pub volvo_access_tokens: HashSet<String>,
    pub volvo_refresh_tokens: HashSet<String>,
    pub auth_codes: HashMap<String, SimProvider>,
}

impl Default for SimWorld {
    fn default() -> Self {
        Self::new()
    }
}

impl SimWorld {
    pub fn new() -> Self {
        let now = Utc::now();
        let vehicles = vec![
            SimVehicle {
                vin: "7PDSGABA7SN000001".to_owned(),
                provider_vehicle_id: "sim-rivian-r1s".to_owned(),
                provider: SimProvider::Rivian,
                display_name: "Rivian R1S Tri-Max (Demo)".to_owned(),
                model: "R1S".to_owned(),
                trim: "Tri-Max".to_owned(),
                color: "Forest Green".to_owned(),
                year: 2025,
                powertrain: "ev".to_owned(),
                battery_capacity_kwh: 141.5,
                max_range_mi: 371.0,
                has_fuel_tank: false,
                fuel_tank_liters: None,
                has_liftgate: true,
                has_tailgate: false,
                has_tonneau: false,
                scenario: SimScenario::Parked,
                fault: SimFault::None,
                is_online: true,
                soc_pct: 78.0,
                fuel_pct: None,
                charge_limit_pct: 85.0,
                odometer_mi: 12_480.4,
                speed_mph: 0.0,
                power_kw: 0.0,
                lat: 37.7749,
                lon: -122.4194,
                heading_deg: 90.0,
                loop_angle_rad: 0.0,
                center_lat: 37.7749,
                center_lon: -122.4194,
                outside_temp_c: 17.5,
                cabin_temp_c: 21.0,
                gear: "park".to_owned(),
                drive_mode: "everyday".to_owned(),
                doors_locked: true,
                frunk_open: false,
                liftgate_open: false,
                tailgate_open: false,
                tonneau_open: false,
                climate_on: false,
                low_tire_pressure: false,
                ota_version: "2026.06.0".to_owned(),
                updated_at: now,
            },
            SimVehicle {
                vin: "7FCTGAAA4SN000002".to_owned(),
                provider_vehicle_id: "sim-rivian-r1t".to_owned(),
                provider: SimProvider::Rivian,
                display_name: "Rivian R1T Dual-Max (Demo)".to_owned(),
                model: "R1T".to_owned(),
                trim: "Dual-Max".to_owned(),
                color: "Limestone".to_owned(),
                year: 2025,
                powertrain: "ev".to_owned(),
                battery_capacity_kwh: 141.5,
                max_range_mi: 410.0,
                has_fuel_tank: false,
                fuel_tank_liters: None,
                has_liftgate: false,
                has_tailgate: true,
                has_tonneau: true,
                scenario: SimScenario::Parked,
                fault: SimFault::None,
                is_online: true,
                soc_pct: 64.0,
                fuel_pct: None,
                charge_limit_pct: 80.0,
                odometer_mi: 18_920.1,
                speed_mph: 0.0,
                power_kw: 0.0,
                lat: 37.3382,
                lon: -121.8863,
                heading_deg: 0.0,
                loop_angle_rad: 0.0,
                center_lat: 37.3382,
                center_lon: -121.8863,
                outside_temp_c: 19.0,
                cabin_temp_c: 20.5,
                gear: "park".to_owned(),
                drive_mode: "all_purpose".to_owned(),
                doors_locked: true,
                frunk_open: false,
                liftgate_open: false,
                tailgate_open: false,
                tonneau_open: false,
                climate_on: false,
                low_tire_pressure: false,
                ota_version: "2026.06.0".to_owned(),
                updated_at: now,
            },
            SimVehicle {
                vin: "7PDR2ABA2TN000003".to_owned(),
                provider_vehicle_id: "sim-rivian-r2".to_owned(),
                provider: SimProvider::Rivian,
                display_name: "Rivian R2 (Demo)".to_owned(),
                model: "R2".to_owned(),
                trim: "Dual-Motor".to_owned(),
                color: "Glacier White".to_owned(),
                year: 2026,
                powertrain: "ev".to_owned(),
                battery_capacity_kwh: 82.0,
                max_range_mi: 300.0,
                has_fuel_tank: false,
                fuel_tank_liters: None,
                has_liftgate: true,
                has_tailgate: false,
                has_tonneau: false,
                scenario: SimScenario::Parked,
                fault: SimFault::None,
                is_online: true,
                soc_pct: 83.0,
                fuel_pct: None,
                charge_limit_pct: 90.0,
                odometer_mi: 3_110.8,
                speed_mph: 0.0,
                power_kw: 0.0,
                lat: 33.6846,
                lon: -117.8265,
                heading_deg: 45.0,
                loop_angle_rad: 0.0,
                center_lat: 33.6846,
                center_lon: -117.8265,
                outside_temp_c: 22.0,
                cabin_temp_c: 21.5,
                gear: "park".to_owned(),
                drive_mode: "everyday".to_owned(),
                doors_locked: true,
                frunk_open: false,
                liftgate_open: false,
                tailgate_open: false,
                tonneau_open: false,
                climate_on: false,
                low_tire_pressure: false,
                ota_version: "2026.10.1".to_owned(),
                updated_at: now,
            },
            SimVehicle {
                vin: "7SAYGDEE5SF000001".to_owned(),
                provider_vehicle_id: "sim-tesla-modely".to_owned(),
                provider: SimProvider::Tesla,
                display_name: "Tesla Model Y Long Range (Demo)".to_owned(),
                model: "Model Y".to_owned(),
                trim: "Long Range AWD".to_owned(),
                color: "Stealth Grey".to_owned(),
                year: 2025,
                powertrain: "ev".to_owned(),
                battery_capacity_kwh: 75.0,
                max_range_mi: 310.0,
                has_fuel_tank: false,
                fuel_tank_liters: None,
                has_liftgate: true,
                has_tailgate: false,
                has_tonneau: false,
                scenario: SimScenario::Parked,
                fault: SimFault::None,
                is_online: true,
                soc_pct: 72.0,
                fuel_pct: None,
                charge_limit_pct: 80.0,
                odometer_mi: 14_250.0,
                speed_mph: 0.0,
                power_kw: 0.0,
                lat: 37.4419,
                lon: -122.1430,
                heading_deg: 180.0,
                loop_angle_rad: 0.0,
                center_lat: 37.4419,
                center_lon: -122.1430,
                outside_temp_c: 16.5,
                cabin_temp_c: 20.0,
                gear: "P".to_owned(),
                drive_mode: "standard".to_owned(),
                doors_locked: true,
                frunk_open: false,
                liftgate_open: false,
                tailgate_open: false,
                tonneau_open: false,
                climate_on: false,
                low_tire_pressure: false,
                ota_version: "2026.8.4".to_owned(),
                updated_at: now,
            },
            SimVehicle {
                vin: "5YJ3E1EC9TF000002".to_owned(),
                provider_vehicle_id: "sim-tesla-model3".to_owned(),
                provider: SimProvider::Tesla,
                display_name: "Tesla Model 3 Performance (Demo)".to_owned(),
                model: "Model 3".to_owned(),
                trim: "Performance".to_owned(),
                color: "Ultra Red".to_owned(),
                year: 2026,
                powertrain: "ev".to_owned(),
                battery_capacity_kwh: 82.0,
                max_range_mi: 303.0,
                has_fuel_tank: false,
                fuel_tank_liters: None,
                has_liftgate: false,
                has_tailgate: false,
                has_tonneau: false,
                scenario: SimScenario::ChargeDc,
                fault: SimFault::None,
                is_online: true,
                soc_pct: 34.0,
                fuel_pct: None,
                charge_limit_pct: 90.0,
                odometer_mi: 5_812.5,
                speed_mph: 0.0,
                power_kw: 180.0,
                lat: 37.3861,
                lon: -122.0839,
                heading_deg: 270.0,
                loop_angle_rad: 0.0,
                center_lat: 37.3861,
                center_lon: -122.0839,
                outside_temp_c: 18.0,
                cabin_temp_c: 21.0,
                gear: "P".to_owned(),
                drive_mode: "track".to_owned(),
                doors_locked: true,
                frunk_open: false,
                liftgate_open: false,
                tailgate_open: false,
                tonneau_open: false,
                climate_on: false,
                low_tire_pressure: false,
                ota_version: "2026.8.4".to_owned(),
                updated_at: now,
            },
            SimVehicle {
                vin: "YV4ED3GM7S2000001".to_owned(),
                provider_vehicle_id: "YV4ED3GM7S2000001".to_owned(),
                provider: SimProvider::Volvo,
                display_name: "Volvo EX40 Recharge (Demo)".to_owned(),
                model: "EX40".to_owned(),
                trim: "Twin Motor".to_owned(),
                color: "Cloud Blue".to_owned(),
                year: 2025,
                powertrain: "ev".to_owned(),
                battery_capacity_kwh: 82.0,
                max_range_mi: 296.0,
                has_fuel_tank: false,
                fuel_tank_liters: None,
                has_liftgate: true,
                has_tailgate: false,
                has_tonneau: false,
                scenario: SimScenario::Parked,
                fault: SimFault::None,
                is_online: true,
                soc_pct: 81.0,
                fuel_pct: None,
                charge_limit_pct: 90.0,
                odometer_mi: 9_410.0,
                speed_mph: 0.0,
                power_kw: 0.0,
                lat: 47.6101,
                lon: -122.2015,
                heading_deg: 0.0,
                loop_angle_rad: 0.0,
                center_lat: 47.6101,
                center_lon: -122.2015,
                outside_temp_c: 12.5,
                cabin_temp_c: 20.5,
                gear: "P".to_owned(),
                drive_mode: "everyday".to_owned(),
                doors_locked: true,
                frunk_open: false,
                liftgate_open: false,
                tailgate_open: false,
                tonneau_open: false,
                climate_on: false,
                low_tire_pressure: false,
                ota_version: "3.4.4".to_owned(),
                updated_at: now,
            },
            SimVehicle {
                vin: "YV4H60RM3S1000002".to_owned(),
                provider_vehicle_id: "YV4H60RM3S1000002".to_owned(),
                provider: SimProvider::Volvo,
                display_name: "Volvo XC60 Recharge T8 (Demo)".to_owned(),
                model: "XC60".to_owned(),
                trim: "T8 Recharge Ultimate".to_owned(),
                color: "Onyx Black".to_owned(),
                year: 2025,
                powertrain: "phev".to_owned(),
                battery_capacity_kwh: 18.8,
                max_range_mi: 35.0,
                has_fuel_tank: true,
                fuel_tank_liters: Some(71.0),
                has_liftgate: true,
                has_tailgate: false,
                has_tonneau: false,
                scenario: SimScenario::Parked,
                fault: SimFault::None,
                is_online: true,
                soc_pct: 64.0,
                fuel_pct: Some(58.0),
                charge_limit_pct: 100.0,
                odometer_mi: 21_750.3,
                speed_mph: 0.0,
                power_kw: 0.0,
                lat: 47.6062,
                lon: -122.3321,
                heading_deg: 135.0,
                loop_angle_rad: 0.0,
                center_lat: 47.6062,
                center_lon: -122.3321,
                outside_temp_c: 13.0,
                cabin_temp_c: 21.0,
                gear: "P".to_owned(),
                drive_mode: "hybrid".to_owned(),
                doors_locked: true,
                frunk_open: false,
                liftgate_open: false,
                tailgate_open: false,
                tonneau_open: false,
                climate_on: false,
                low_tire_pressure: false,
                ota_version: "3.4.4".to_owned(),
                updated_at: now,
            },
        ];

        let mut tesla_access_tokens = HashSet::new();
        tesla_access_tokens.insert(DEV_TESLA_ACCESS_TOKEN.to_owned());
        let mut tesla_refresh_tokens = HashSet::new();
        tesla_refresh_tokens.insert(DEV_TESLA_REFRESH_TOKEN.to_owned());
        let mut volvo_access_tokens = HashSet::new();
        volvo_access_tokens.insert(DEV_VOLVO_ACCESS_TOKEN.to_owned());
        let mut volvo_refresh_tokens = HashSet::new();
        volvo_refresh_tokens.insert(DEV_VOLVO_REFRESH_TOKEN.to_owned());

        Self {
            tick_seq: 0,
            vehicles,
            tesla_access_tokens,
            tesla_refresh_tokens,
            volvo_access_tokens,
            volvo_refresh_tokens,
            auth_codes: HashMap::new(),
        }
    }

    pub fn find_vehicle(&self, vin_or_id: &str) -> Option<&SimVehicle> {
        self.vehicles
            .iter()
            .find(|v| v.vin.eq_ignore_ascii_case(vin_or_id) || v.provider_vehicle_id == vin_or_id)
    }

    pub fn find_vehicle_mut(&mut self, vin_or_id: &str) -> Option<&mut SimVehicle> {
        self.vehicles
            .iter_mut()
            .find(|v| v.vin.eq_ignore_ascii_case(vin_or_id) || v.provider_vehicle_id == vin_or_id)
    }

    pub fn set_scenario(&mut self, vin_or_id: &str, scenario: SimScenario) -> Option<&SimVehicle> {
        let now = Utc::now();
        let v = self.find_vehicle_mut(vin_or_id)?;
        v.scenario = scenario;
        v.updated_at = now;
        match scenario {
            SimScenario::Parked => {
                v.is_online = true;
                v.speed_mph = 0.0;
                v.power_kw = 0.0;
                v.gear = if v.provider == SimProvider::Rivian {
                    "park"
                } else {
                    "P"
                }
                .to_owned();
            }
            SimScenario::Sleep => {
                v.is_online = false;
                v.speed_mph = 0.0;
                v.power_kw = 0.0;
                v.gear = if v.provider == SimProvider::Rivian {
                    "park"
                } else {
                    "P"
                }
                .to_owned();
            }
            SimScenario::DriveLoop => {
                v.is_online = true;
                v.speed_mph = 38.0;
                v.power_kw = 24.0;
                v.gear = if v.provider == SimProvider::Rivian {
                    "drive"
                } else {
                    "D"
                }
                .to_owned();
            }
            SimScenario::ChargeAc => {
                v.is_online = true;
                v.speed_mph = 0.0;
                v.power_kw = 11.0;
                v.gear = if v.provider == SimProvider::Rivian {
                    "park"
                } else {
                    "P"
                }
                .to_owned();
            }
            SimScenario::ChargeDc => {
                v.is_online = true;
                v.speed_mph = 0.0;
                v.power_kw = dc_taper_kw(v.soc_pct);
                v.gear = if v.provider == SimProvider::Rivian {
                    "park"
                } else {
                    "P"
                }
                .to_owned();
            }
            SimScenario::Refuel => {
                v.is_online = true;
                v.speed_mph = 0.0;
                v.power_kw = 0.0;
                v.gear = if v.provider == SimProvider::Rivian {
                    "park"
                } else {
                    "P"
                }
                .to_owned();
                if let Some(fuel) = v.fuel_pct.as_mut() {
                    *fuel = (*fuel + 38.0).min(100.0);
                }
                v.scenario = SimScenario::Parked;
            }
        }
        self.find_vehicle(vin_or_id)
    }

    pub fn apply_controls(
        &mut self,
        vin_or_id: &str,
        patch: &SimControlsPatch,
    ) -> Option<&SimVehicle> {
        let now = Utc::now();
        let v = self.find_vehicle_mut(vin_or_id)?;
        if let Some(soc) = patch.soc_pct {
            v.soc_pct = soc.clamp(1.0, 100.0);
        }
        if let Some(fuel) = patch.fuel_pct {
            if v.has_fuel_tank {
                v.fuel_pct = Some(fuel.clamp(1.0, 100.0));
            }
        }
        if let Some(speed) = patch.speed_mph {
            v.speed_mph = speed.max(0.0);
        }
        if let Some(kw) = patch.power_kw {
            v.power_kw = kw;
        }
        if let Some(locked) = patch.doors_locked {
            v.doors_locked = locked;
        }
        if let Some(open) = patch.frunk_open {
            v.frunk_open = open;
        }
        if let Some(open) = patch.liftgate_open {
            if v.has_liftgate {
                v.liftgate_open = open;
            }
        }
        if let Some(open) = patch.tailgate_open {
            if v.has_tailgate {
                v.tailgate_open = open;
            }
        }
        if let Some(open) = patch.tonneau_open {
            if v.has_tonneau {
                v.tonneau_open = open;
            }
        }
        if let Some(climate) = patch.climate_on {
            v.climate_on = climate;
        }
        if let Some(low) = patch.low_tire_pressure {
            v.low_tire_pressure = low;
        }
        v.updated_at = now;
        self.find_vehicle(vin_or_id)
    }

    pub fn set_fault(&mut self, vin_or_id: &str, fault: SimFault) -> Option<&SimVehicle> {
        let v = self.find_vehicle_mut(vin_or_id)?;
        v.fault = fault;
        v.updated_at = Utc::now();
        self.find_vehicle(vin_or_id)
    }

    pub fn consume_fault_for(&mut self, vin_or_id: &str) -> Result<(), (u16, Option<u64>, String)> {
        let Some(v) = self.find_vehicle_mut(vin_or_id) else {
            return Ok(());
        };
        match v.fault.clone() {
            SimFault::None => Ok(()),
            SimFault::RateLimit {
                remaining,
                retry_after_secs,
            } => {
                if remaining <= 1 {
                    v.fault = SimFault::None;
                } else {
                    v.fault = SimFault::RateLimit {
                        remaining: remaining - 1,
                        retry_after_secs,
                    };
                }
                Err((
                    429,
                    Some(retry_after_secs),
                    "simulated OEM rate limit".to_owned(),
                ))
            }
            SimFault::ExpireToken => Err((401, None, "simulated expired access token".to_owned())),
            SimFault::RevokeToken => Err((401, None, "simulated revoked token".to_owned())),
        }
    }

    pub fn advance_tick(&mut self, dt_secs: f64) -> SimTick {
        self.tick_seq += 1;
        let now = Utc::now();
        let hours = (dt_secs / 3600.0).max(0.0);

        for v in &mut self.vehicles {
            v.updated_at = now;
            match v.scenario {
                SimScenario::Parked | SimScenario::Sleep | SimScenario::Refuel => {}
                SimScenario::DriveLoop => {
                    v.is_online = true;
                    v.loop_angle_rad = (v.loop_angle_rad + 0.08 * dt_secs) % std::f64::consts::TAU;
                    let radius = 0.012;
                    v.lat = v.center_lat + radius * v.loop_angle_rad.sin();
                    v.lon = v.center_lon + radius * v.loop_angle_rad.cos();
                    v.heading_deg = (v.loop_angle_rad.to_degrees() + 90.0) % 360.0;
                    v.speed_mph = 34.0 + 18.0 * (v.loop_angle_rad * 2.0).sin();
                    v.power_kw = if (v.loop_angle_rad * 2.0).cos() >= -0.3 {
                        22.0 + 15.0 * (v.loop_angle_rad).cos().abs()
                    } else {
                        -18.0
                    };
                    let delta_mi = v.speed_mph * hours;
                    v.odometer_mi += delta_mi;
                    let energy_kwh = delta_mi * 0.31;
                    let delta_soc = (energy_kwh / v.battery_capacity_kwh) * 100.0;
                    v.soc_pct = (v.soc_pct - delta_soc).max(5.0);
                    if v.has_fuel_tank && v.soc_pct <= 15.0 {
                        if let Some(fuel) = v.fuel_pct.as_mut() {
                            *fuel = (*fuel - delta_mi * 0.12).max(5.0);
                        }
                    }
                }
                SimScenario::ChargeAc => {
                    v.is_online = true;
                    v.speed_mph = 0.0;
                    if v.soc_pct >= v.charge_limit_pct {
                        v.power_kw = 0.0;
                        v.scenario = SimScenario::Parked;
                    } else {
                        v.power_kw = 11.0;
                        let kwh = v.power_kw * hours;
                        v.soc_pct = (v.soc_pct + (kwh / v.battery_capacity_kwh) * 100.0).min(100.0);
                    }
                }
                SimScenario::ChargeDc => {
                    v.is_online = true;
                    v.speed_mph = 0.0;
                    if v.soc_pct >= v.charge_limit_pct {
                        v.power_kw = 0.0;
                        v.scenario = SimScenario::Parked;
                    } else {
                        v.power_kw = dc_taper_kw(v.soc_pct);
                        let kwh = v.power_kw * hours;
                        v.soc_pct = (v.soc_pct + (kwh / v.battery_capacity_kwh) * 100.0).min(100.0);
                    }
                }
            }
        }

        SimTick {
            seq: self.tick_seq,
            ts: now,
        }
    }

    pub fn issue_auth_code(&mut self, provider: SimProvider) -> String {
        let code = format!("dev-code-{}", Uuid::new_v4());
        self.auth_codes.insert(code.clone(), provider);
        code
    }

    pub fn any_revoked(&self, provider: SimProvider) -> bool {
        self.vehicles
            .iter()
            .any(|v| v.provider == provider && matches!(v.fault, SimFault::RevokeToken))
    }

    pub fn clear_expired_tokens(&mut self, provider: SimProvider) {
        for v in &mut self.vehicles {
            if v.provider == provider && matches!(v.fault, SimFault::ExpireToken) {
                v.fault = SimFault::None;
            }
        }
    }
}

fn dc_taper_kw(soc_pct: f64) -> f64 {
    if soc_pct < 50.0 {
        180.0
    } else if soc_pct < 70.0 {
        115.0
    } else if soc_pct < 85.0 {
        62.0
    } else {
        22.0
    }
}
