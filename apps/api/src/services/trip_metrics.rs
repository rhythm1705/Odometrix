//! Pure math helpers for Phase 2 trip enrichment metrics:
//! energy-weighted RMS speed, downhill net energy gain, and headwind/tailwind projection.

/// Computes root-mean-square speed (mph) across valid non-negative speed samples.
pub fn compute_rms_speed_mph(speeds_mph: &[f64]) -> Option<f64> {
    let valid: Vec<f64> = speeds_mph
        .iter()
        .copied()
        .filter(|v| v.is_finite() && *v >= 0.0)
        .collect();
    if valid.is_empty() {
        return None;
    }
    let sum_sq: f64 = valid.iter().map(|v| v * v).sum();
    Some((sum_sq / valid.len() as f64).sqrt())
}

/// Computes downhill net energy gain (Wh, returned as positive magnitude) when
/// elevation drops (`elevation_delta_m < 0`) and net trip energy is regenerative (`net_energy_wh < 0`).
pub fn compute_downhill_net_gain_wh(elevation_delta_m: f64, net_energy_wh: f64) -> Option<f64> {
    if !elevation_delta_m.is_finite() || !net_energy_wh.is_finite() {
        return None;
    }
    if elevation_delta_m < 0.0 && net_energy_wh < 0.0 {
        Some(-net_energy_wh)
    } else {
        Some(0.0)
    }
}

/// Projects meteorological wind speed (mph) and direction (degrees *from* which wind blows)
/// onto a vehicle's GPS bearing (degrees *toward* which the vehicle travels).
///
/// Positive return = **headwind**, negative return = **tailwind**.
pub fn project_headwind_mph(wind_speed_mph: f64, wind_from_deg: f64, trip_bearing_deg: f64) -> f64 {
    if !wind_speed_mph.is_finite() || wind_speed_mph <= 0.0 {
        return 0.0;
    }
    let delta_rad = (wind_from_deg - trip_bearing_deg).to_radians();
    wind_speed_mph * delta_rad.cos()
}

/// Detects unrecorded odometer gaps larger than `threshold_mi` between chronologically
/// ordered trip odometer readings `(trip_id, ended_at, end_odo, next_trip_id, next_started_at, next_start_odo)`.
#[derive(Debug, Clone, PartialEq, serde::Serialize)]
pub struct OdometerGap {
    pub from_trip_id: uuid::Uuid,
    pub to_trip_id: uuid::Uuid,
    pub started_at: chrono::DateTime<chrono::Utc>,
    pub ended_at: chrono::DateTime<chrono::Utc>,
    pub gap_miles: f64,
}

pub struct TripOdometerSpan {
    pub id: uuid::Uuid,
    pub started_at: chrono::DateTime<chrono::Utc>,
    pub ended_at: chrono::DateTime<chrono::Utc>,
    pub odometer_start_mi: Option<f64>,
    pub odometer_end_mi: Option<f64>,
}

pub fn detect_odometer_gaps(rows: &[TripOdometerSpan], threshold_mi: f64) -> Vec<OdometerGap> {
    let mut gaps = Vec::new();
    for pair in rows.windows(2) {
        let prev = &pair[0];
        let next = &pair[1];
        if let (Some(a), Some(b)) = (prev.odometer_end_mi, next.odometer_start_mi) {
            let delta = b - a;
            if delta.is_finite() && delta > threshold_mi {
                gaps.push(OdometerGap {
                    from_trip_id: prev.id,
                    to_trip_id: next.id,
                    started_at: prev.ended_at,
                    ended_at: next.started_at,
                    gap_miles: (delta * 10.0).round() / 10.0,
                });
            }
        }
    }
    gaps
}

#[cfg(test)]
mod tests {
    use super::*;
    use chrono::Utc;
    use uuid::Uuid;

    #[test]
    fn rms_speed_matches_expected_value() {
        let rms = compute_rms_speed_mph(&[30.0, 40.0]).unwrap();
        assert!((rms - 35.3553).abs() < 0.01);
        assert!(compute_rms_speed_mph(&[]).is_none());
    }

    #[test]
    fn downhill_gain_reports_regen_only_when_descending() {
        assert_eq!(compute_downhill_net_gain_wh(-200.0, -1450.0), Some(1450.0));
        assert_eq!(compute_downhill_net_gain_wh(-200.0, 500.0), Some(0.0));
        assert_eq!(compute_downhill_net_gain_wh(100.0, -300.0), Some(0.0));
    }

    #[test]
    fn headwind_projection_handles_head_tail_and_crosswind() {
        // Driving north (0°), wind from north (0°) => full headwind
        assert!((project_headwind_mph(20.0, 0.0, 0.0) - 20.0).abs() < 0.01);
        // Driving north (0°), wind from south (180°) => full tailwind
        assert!((project_headwind_mph(20.0, 180.0, 0.0) + 20.0).abs() < 0.01);
        // Driving north (0°), wind from east (90°) => zero headwind
        assert!(project_headwind_mph(20.0, 90.0, 0.0).abs() < 0.01);
    }

    #[test]
    fn odometer_gap_detection_flags_gaps_above_threshold() {
        let now = Utc::now();
        let t1 = Uuid::new_v4();
        let t2 = Uuid::new_v4();
        let rows = vec![
            TripOdometerSpan {
                id: t1,
                started_at: now,
                ended_at: now,
                odometer_start_mi: Some(100.0),
                odometer_end_mi: Some(112.0),
            },
            TripOdometerSpan {
                id: t2,
                started_at: now,
                ended_at: now,
                odometer_start_mi: Some(118.4),
                odometer_end_mi: Some(125.0),
            },
        ];
        let gaps = detect_odometer_gaps(&rows, 1.5);
        assert_eq!(gaps.len(), 1);
        assert_eq!(gaps[0].from_trip_id, t1);
        assert_eq!(gaps[0].to_trip_id, t2);
        assert!((gaps[0].gap_miles - 6.4).abs() < 0.01);
    }
}
