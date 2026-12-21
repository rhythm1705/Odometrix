//! Shared typed enums and helpers for charging slowdown/derate reasons
//! and 4-stage OTA update lifecycle tracking.

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ChargeSlowdownReason {
    None,
    ThermalPackHot,
    ThermalPackCold,
    ChargerLimited,
    CableLimited,
    GridLimited,
    SocTaper,
    VehicleLimited,
    Unknown,
}

impl ChargeSlowdownReason {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::None => "none",
            Self::ThermalPackHot => "thermal_pack_hot",
            Self::ThermalPackCold => "thermal_pack_cold",
            Self::ChargerLimited => "charger_limited",
            Self::CableLimited => "cable_limited",
            Self::GridLimited => "grid_limited",
            Self::SocTaper => "soc_taper",
            Self::VehicleLimited => "vehicle_limited",
            Self::Unknown => "unknown",
        }
    }

    pub fn from_raw(raw: &str) -> Self {
        match raw.trim().to_ascii_lowercase().as_str() {
            "" | "none" | "inactive" | "off" => Self::None,
            "thermal_pack_hot" | "pack_hot" | "over_temp" | "hot" => Self::ThermalPackHot,
            "thermal_pack_cold" | "pack_cold" | "cold" | "low_temp" => Self::ThermalPackCold,
            "charger_limited" | "evse_limited" | "station_limited" => Self::ChargerLimited,
            "cable_limited" | "connector_temp" => Self::CableLimited,
            "grid_limited" | "power_sharing" => Self::GridLimited,
            "soc_taper" | "high_soc" | "taper" => Self::SocTaper,
            "vehicle_limited" | "derate" | "battery_limited" => Self::VehicleLimited,
            _ => Self::Unknown,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum OtaStage {
    None,
    Flagged,
    Downloading,
    Preparing,
    Installing,
    Complete,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct OtaTrackerSummary {
    pub stage: OtaStage,
    pub current_version: Option<String>,
    pub available_version: Option<String>,
    pub status: Option<String>,
    pub download_progress: Option<f64>,
    pub install_progress: Option<f64>,
    pub install_ready: Option<String>,
    pub install_time: Option<String>,
    pub install_duration_min: Option<i32>,
    pub install_type: Option<String>,
}

/// Classifies raw Rivian OTA telemetry into the 4-stage tracker lifecycle:
/// `Flagged -> Downloading -> Preparing -> Installing`.
pub fn classify_ota_stage(
    available_version: Option<&str>,
    status: Option<&str>,
    current_status: Option<&str>,
    download_progress: Option<f64>,
    install_progress: Option<f64>,
    install_ready: Option<&str>,
) -> OtaStage {
    let status_lower = status.unwrap_or_default().to_ascii_lowercase();
    let current_lower = current_status.unwrap_or_default().to_ascii_lowercase();
    let ready_lower = install_ready.unwrap_or_default().to_ascii_lowercase();

    if install_progress.is_some_and(|p| p >= 100.0)
        || status_lower.contains("install_success")
        || current_lower.contains("install_success")
    {
        return OtaStage::Complete;
    }
    if install_progress.is_some_and(|p| p > 0.0)
        || status_lower.contains("installing")
        || current_lower.contains("installing")
    {
        return OtaStage::Installing;
    }
    if ready_lower == "ready"
        || ready_lower == "true"
        || status_lower.contains("ready_to_install")
        || status_lower.contains("prepare")
        || download_progress.is_some_and(|p| p >= 100.0)
    {
        return OtaStage::Preparing;
    }
    if download_progress.is_some_and(|p| p > 0.0) || status_lower.contains("download") {
        return OtaStage::Downloading;
    }
    if available_version.is_some_and(|v| !v.trim().is_empty() && v.trim() != "0.0.0")
        || status_lower.contains("available")
        || status_lower.contains("flagged")
    {
        return OtaStage::Flagged;
    }
    OtaStage::None
}

#[cfg(test)]
mod tests {
    use super::{classify_ota_stage, ChargeSlowdownReason, OtaStage};

    #[test]
    fn slowdown_reason_maps_known_variants() {
        assert_eq!(
            ChargeSlowdownReason::from_raw("pack_hot"),
            ChargeSlowdownReason::ThermalPackHot
        );
        assert_eq!(
            ChargeSlowdownReason::from_raw("power_sharing"),
            ChargeSlowdownReason::GridLimited
        );
        assert_eq!(
            ChargeSlowdownReason::from_raw("none"),
            ChargeSlowdownReason::None
        );
        assert_eq!(
            ChargeSlowdownReason::from_raw("mystery_code"),
            ChargeSlowdownReason::Unknown
        );
    }

    #[test]
    fn ota_stage_progresses_across_four_stages() {
        assert_eq!(
            classify_ota_stage(None, None, None, None, None, None),
            OtaStage::None
        );
        assert_eq!(
            classify_ota_stage(Some("2026.42.0"), None, None, None, None, None),
            OtaStage::Flagged
        );
        assert_eq!(
            classify_ota_stage(Some("2026.42.0"), None, None, Some(45.0), None, None),
            OtaStage::Downloading
        );
        assert_eq!(
            classify_ota_stage(
                Some("2026.42.0"),
                None,
                None,
                Some(100.0),
                None,
                Some("ready")
            ),
            OtaStage::Preparing
        );
        assert_eq!(
            classify_ota_stage(
                Some("2026.42.0"),
                Some("installing"),
                None,
                Some(100.0),
                Some(30.0),
                None
            ),
            OtaStage::Installing
        );
        assert_eq!(
            classify_ota_stage(
                Some("2026.42.0"),
                Some("install_success"),
                None,
                Some(100.0),
                Some(100.0),
                None
            ),
            OtaStage::Complete
        );
    }
}
