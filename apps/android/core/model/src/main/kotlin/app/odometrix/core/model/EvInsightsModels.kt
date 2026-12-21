package app.odometrix.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class ColdWeatherSnapshot(
    @SerialName("observed_at") val observedAt: String? = null,
    @SerialName("available_soc_pct") val availableSocPct: Double? = null,
    @SerialName("cold_limited_soc_pct") val coldLimitedSocPct: Double? = null,
    @SerialName("cold_range_impact_km") val coldRangeImpactKm: Double? = null,
)

@Serializable
data class OtaTrackerSummary(
    val stage: String = "none",
    @SerialName("current_version") val currentVersion: String? = null,
    @SerialName("available_version") val availableVersion: String? = null,
    val status: String? = null,
    @SerialName("download_progress") val downloadProgress: Double? = null,
    @SerialName("install_progress") val installProgress: Double? = null,
    @SerialName("install_ready") val installReady: String? = null,
    @SerialName("install_time") val installTime: String? = null,
    @SerialName("install_duration_min") val installDurationMin: Int? = null,
    @SerialName("install_type") val installType: String? = null,
) {
    val hasActiveUpdate: Boolean
        get() = stage in setOf("flagged", "downloading", "preparing", "installing")
}

@Serializable
data class EvInsightsResponse(
    @SerialName("vehicle_id") val vehicleId: String,
    @SerialName("cold_weather") val coldWeather: ColdWeatherSnapshot? = null,
    @SerialName("mode_ranges_km") val modeRangesKm: JsonElement? = null,
    @SerialName("pack_temp_min_c") val packTempMinC: Double? = null,
    @SerialName("pack_temp_max_c") val packTempMaxC: Double? = null,
    @SerialName("wheel_tire_config") val wheelTireConfig: String? = null,
    @SerialName("free_ran_expires_at") val freeRanExpiresAt: String? = null,
    @SerialName("free_ran_active") val freeRanActive: Boolean = false,
    @SerialName("ota_tracker") val otaTracker: OtaTrackerSummary = OtaTrackerSummary(),
)

@Serializable
data class ChargeLevelTargetBand(
    val low: Double = 20.0,
    val high: Double = 80.0,
)

@Serializable
data class ChargeLevelDayPoint(
    val date: String,
    @SerialName("min_soc") val minSoc: Double,
    @SerialName("max_soc") val maxSoc: Double,
    @SerialName("avg_soc") val avgSoc: Double,
    @SerialName("sample_count") val sampleCount: Long = 0,
)

@Serializable
data class ChargeLevelHistoryResponse(
    @SerialName("vehicle_id") val vehicleId: String,
    @SerialName("target_band") val targetBand: ChargeLevelTargetBand = ChargeLevelTargetBand(),
    val days: List<ChargeLevelDayPoint> = emptyList(),
)

@Serializable
data class TripRecordDto(
    @SerialName("trip_id") val tripId: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("distance_miles") val distanceMiles: Double? = null,
    @SerialName("efficiency_wh_per_mile") val efficiencyWhPerMile: Double? = null,
    @SerialName("duration_seconds") val durationSeconds: Int? = null,
)

@Serializable
data class ChargeRecordDto(
    @SerialName("session_id") val sessionId: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("max_charge_rate_kw") val maxChargeRateKw: Double? = null,
    @SerialName("kwh_added") val kwhAdded: Double? = null,
    @SerialName("duration_minutes") val durationMinutes: Int? = null,
)

@Serializable
data class VehicleRecordsResponse(
    @SerialName("vehicle_id") val vehicleId: String,
    @SerialName("longest_trip") val longestTrip: TripRecordDto? = null,
    @SerialName("best_efficiency_trip") val bestEfficiencyTrip: TripRecordDto? = null,
    @SerialName("highest_peak_charge_rate") val highestPeakChargeRate: ChargeRecordDto? = null,
    @SerialName("largest_energy_charge") val largestEnergyCharge: ChargeRecordDto? = null,
    @SerialName("longest_charge_duration") val longestChargeDuration: ChargeRecordDto? = null,
    @SerialName("total_distance_miles") val totalDistanceMiles: Double = 0.0,
    @SerialName("total_energy_charged_kwh") val totalEnergyChargedKwh: Double = 0.0,
)

@Serializable
data class TripUpdateRequest(
    val notes: String? = null,
    @SerialName("place_override") val placeOverride: String? = null,
    @SerialName("drive_mode") val driveMode: String? = null,
    @SerialName("trailer_active") val trailerActive: Boolean? = null,
    @SerialName("wheel_tire_config") val wheelTireConfig: String? = null,
)

@Serializable
data class OdometerGapDto(
    @SerialName("from_trip_id") val fromTripId: String,
    @SerialName("to_trip_id") val toTripId: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String,
    @SerialName("gap_miles") val gapMiles: Double,
)

@Serializable
data class DailyTimelineSpan(
    val state: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String? = null,
    @SerialName("duration_seconds") val durationSeconds: Long = 0,
)

@Serializable
data class DailyTimelineSocPoint(
    val ts: String,
    @SerialName("soc_pct") val socPct: Double,
    val state: String,
)

@Serializable
data class DailyTimelineAggregateBar(
    val bucket: String,
    @SerialName("durations_by_state") val durationsByState: Map<String, Long> = emptyMap(),
)

@Serializable
data class DailyTimelineResponse(
    @SerialName("vehicle_id") val vehicleId: String,
    val from: String,
    val to: String,
    val granularity: String = "raw",
    val spans: List<DailyTimelineSpan> = emptyList(),
    @SerialName("totals_by_state") val totalsByState: Map<String, Long> = emptyMap(),
    @SerialName("soc_points") val socPoints: List<DailyTimelineSocPoint> = emptyList(),
    @SerialName("aggregate_bars") val aggregateBars: List<DailyTimelineAggregateBar> = emptyList(),
)

@Serializable
data class ChargeSlowdownBandDto(
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String? = null,
    val reason: String,
    @SerialName("power_kw") val powerKw: Double? = null,
    @SerialName("soc_pct") val socPct: Double? = null,
    @SerialName("pack_temp_max_c") val packTempMaxC: Double? = null,
)

@Serializable
data class ChargeEnergyBreakdownDto(
    @SerialName("dispensed_kwh") val dispensedKwh: Double? = null,
    @SerialName("delivered_kwh") val deliveredKwh: Double? = null,
    @SerialName("cable_loss_kwh") val cableLossKwh: Double? = null,
    @SerialName("cable_loss_pct") val cableLossPct: Double? = null,
)

@Serializable
data class CurrencyTotalDto(
    val currency: String,
    val total: Double,
    @SerialName("session_count") val sessionCount: Int = 0,
)
