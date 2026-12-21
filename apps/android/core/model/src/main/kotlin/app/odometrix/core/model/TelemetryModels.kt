package app.odometrix.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class OverviewLiveTile(
    @SerialName("battery_level") val batteryLevel: Double? = null,
    @SerialName("distance_to_empty_mi") val distanceToEmptyMi: Double? = null,
    @SerialName("power_state") val powerState: String? = null,
    @SerialName("odometer_miles") val odometerMiles: Double? = null,
    @SerialName("outside_temp_c") val outsideTempC: Double? = null,
    val ts: String? = null,
) {
    fun toVehicleStatus(vehicleId: String): VehicleStatus = VehicleStatus(
        vehicleId = vehicleId,
        batteryLevel = batteryLevel,
        rangeMiles = distanceToEmptyMi,
        powerState = powerState,
        odometerMiles = odometerMiles,
        outsideTempC = outsideTempC,
        timestamp = ts,
    )
}

@Serializable
data class DashboardOverviewResponse(
    @SerialName("vehicle_id") val vehicleId: String,
    @SerialName("generated_at") val generatedAt: String? = null,
    val live: OverviewLiveTile? = null,
    @SerialName("last_trip") val lastTrip: TripSummary? = null,
    @SerialName("last_charge") val lastCharge: ChargeSessionSummary? = null,
    val today: TodayDrivingSummary? = null,
)

@Serializable
data class TodayDrivingSummary(
    val date: String? = null,
    @SerialName("miles_driven") val milesDriven: Double? = null,
)

@Serializable
data class TimeSeriesPoint(
    val ts: String? = null,
    val timestamp: String? = null,
    val time: String? = null,
    val date: String? = null,
    val day: String? = null,
    val value: Double? = null,
    @SerialName("drain_pct") val drainPct: Double? = null,
    @SerialName("total_soc_lost") val totalSocLost: Double? = null,
    @SerialName("avg_drain_rate") val avgDrainRate: Double? = null,
    @SerialName("hours_parked") val hoursParked: Double? = null,
    @SerialName("usable_kwh") val usableKwh: Double? = null,
    @SerialName("rated_kwh") val ratedKwh: Double? = null,
    @SerialName("capacity_pct") val capacityPct: Double? = null,
    @SerialName("range_mi") val rangeMi: Double? = null,
    @SerialName("projected_max_range_mi") val projectedMaxRangeMi: Double? = null,
    @SerialName("degradation_pct") val degradationPct: Double? = null,
    @SerialName("odometer_mi") val odometerMi: Double? = null,
    @SerialName("trip_efficiency_wh_mi") val tripEfficiencyWhMi: Double? = null,
    @SerialName("rolling_24h_wh_mi") val rolling24hWhMi: Double? = null,
    @SerialName("avg_efficiency_wh_mi") val avgEfficiencyWhMi: Double? = null,
    @SerialName("temp_c_low") val tempCLow: Double? = null,
    @SerialName("temp_c_high") val tempCHigh: Double? = null,
    @SerialName("trip_count") val tripCount: Int? = null,
    val x: Double? = null,
    val y: Double? = null,
    val label: String? = null,
    val extra: Map<String, JsonElement> = emptyMap(),
) {
    val resolvedTimestamp: String? get() = ts ?: timestamp ?: time ?: date ?: day
    val resolvedValue: Double?
        get() = value ?: y ?: projectedMaxRangeMi ?: usableKwh ?: capacityPct ?: degradationPct
            ?: totalSocLost ?: avgDrainRate ?: drainPct ?: rangeMi
            ?: rolling24hWhMi ?: tripEfficiencyWhMi ?: avgEfficiencyWhMi
}

@Serializable
data class BatteryHealthResponse(
    @SerialName("battery_health_pct") val batteryHealthPct: Double? = null,
    @SerialName("health_pct") val healthPctLegacy: Double? = null,
    @SerialName("estimated_degradation_pct") val estimatedDegradationPct: Double? = null,
    @SerialName("usable_now_kwh") val usableNowKwh: Double? = null,
    @SerialName("usable_new_kwh") val usableNewKwh: Double? = null,
    @SerialName("usable_capacity_kwh") val usableCapacityKwhLegacy: Double? = null,
    @SerialName("max_range_miles") val maxRangeMiles: Double? = null,
    @SerialName("charge_count") val chargeCount: Int? = null,
    @SerialName("charging_cycles") val chargingCycles: Double? = null,
    @SerialName("total_energy_added_kwh") val totalEnergyAddedKwh: Double? = null,
    @SerialName("charging_efficiency_pct") val chargingEfficiencyPct: Double? = null,
) {
    val healthPct: Double? get() = batteryHealthPct ?: healthPctLegacy
    val usableCapacityKwh: Double? get() = usableNowKwh ?: usableCapacityKwhLegacy
    val energyAddedKwh: Double? get() = totalEnergyAddedKwh
    val chargeEfficiencyPct: Double? get() = chargingEfficiencyPct
}

@Serializable
data class IdleDrainPeriod(
    val id: String? = null,
    @SerialName("period_start") val periodStart: String? = null,
    @SerialName("period_end") val periodEnd: String? = null,
    @SerialName("duration_hours") val durationHours: Double? = null,
    @SerialName("sleep_share_pct") val sleepSharePct: Double? = null,
    @SerialName("state_coverage_pct") val stateCoveragePct: Double? = null,
    @SerialName("soc_start") val socStart: Double? = null,
    @SerialName("soc_end") val socEnd: Double? = null,
    @SerialName("soc_lost_pct") val socLostPct: Double? = null,
    @SerialName("drain_pct_per_hour") val drainPctPerHour: Double? = null,
    @SerialName("range_start_mi") val rangeStartMi: Double? = null,
    @SerialName("range_end_mi") val rangeEndMi: Double? = null,
    @SerialName("range_lost_mi") val rangeLostMi: Double? = null,
    @SerialName("range_lost_per_hour_mi") val rangeLostPerHourMi: Double? = null,
    @SerialName("energy_drained_kwh") val energyDrainedKwh: Double? = null,
    @SerialName("avg_power_w") val avgPowerW: Double? = null,
    @SerialName("sample_count") val sampleCount: Int? = null,
    @SerialName("validation_status") val validationStatus: String? = null,
    @SerialName("validation_reason") val validationReason: String? = null,
    @SerialName("has_reduced_range") val hasReducedRange: Boolean? = null,
    @SerialName("movement_detected") val movementDetected: Boolean? = null,
    @SerialName("overlaps_trip") val overlapsTrip: Boolean? = null,
    @SerialName("overlaps_charge") val overlapsCharge: Boolean? = null,
) {
    val startedAt: String get() = periodStart.orEmpty()
    val reducedRange: Boolean get() = hasReducedRange == true
    val isExcluded: Boolean
        get() = validationStatus?.equals("excluded", ignoreCase = true) == true ||
            !validationReason.isNullOrBlank()
}

@Serializable
data class IdleDrainResponse(
    @SerialName("vehicle_id") val vehicleId: String? = null,
    val periods: List<IdleDrainPeriod> = emptyList(),
)

@Serializable
data class ParkedEnergySample(
    val window: String? = null,
    @SerialName("source_at") val sourceAt: String? = null,
    @SerialName("received_at") val receivedAt: String? = null,
    @SerialName("parked_started_at") val parkedStartedAt: String? = null,
    @SerialName("duration_minutes") val durationMinutes: Double? = null,
    @SerialName("total_kwh") val totalKwh: Double? = null,
    @SerialName("total_range_impact_km") val totalRangeImpactKm: Double? = null,
    @SerialName("vehicle_systems_kwh") val vehicleSystemsKwh: Double? = null,
    @SerialName("climate_kwh") val climateKwh: Double? = null,
    @SerialName("gear_guard_kwh") val gearGuardKwh: Double? = null,
    @SerialName("outlets_kwh") val outletsKwh: Double? = null,
    @SerialName("vehicle_systems_range_impact_km") val vehicleSystemsRangeImpactKm: Double? = null,
    @SerialName("climate_range_impact_km") val climateRangeImpactKm: Double? = null,
    @SerialName("gear_guard_range_impact_km") val gearGuardRangeImpactKm: Double? = null,
    @SerialName("outlets_range_impact_km") val outletsRangeImpactKm: Double? = null,
) {
    val rangeImpactMiles: Double? get() = totalRangeImpactKm?.let { it / UnitConverter.MILES_TO_KM }
    val systemsKwh: Double get() = vehicleSystemsKwh ?: 0.0
    val safeClimateKwh: Double get() = climateKwh ?: 0.0
    val safeGearGuardKwh: Double get() = gearGuardKwh ?: 0.0
    val safeOutletsKwh: Double get() = outletsKwh ?: 0.0
}

@Serializable
data class ParkedEnergyResponse(
    @SerialName("vehicle_id") val vehicleId: String? = null,
    @SerialName("generated_at") val generatedAt: String? = null,
    val source: String? = null,
    val samples: List<ParkedEnergySample> = emptyList(),
)

@Serializable
data class TripTag(
    val id: String,
    val name: String,
    @SerialName("color_token") val colorToken: String = "accent",
)

@Serializable
data class TripTagListResponse(
    val tags: List<TripTag> = emptyList(),
)

@Serializable
data class TripTagCreateRequest(
    val name: String,
    @SerialName("color_token") val colorToken: String = "accent",
)

@Serializable
data class TripTagBatchAssignRequest(
    @SerialName("trip_ids") val tripIds: List<String>,
    @SerialName("tag_ids") val tagIds: List<String>,
    val mode: String, // add | remove | replace
)

@Serializable
data class TripSummary(
    val id: String,
    @SerialName("vehicle_id") val vehicleId: String? = null,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("ended_at") val endedAt: String? = null,
    @SerialName("duration_min") val durationMin: Double? = null,
    @SerialName("duration_seconds") val durationSecondsLegacy: Long? = null,
    @SerialName("distance_mi") val distanceMi: Double? = null,
    @SerialName("distance_miles") val distanceMilesLegacy: Double? = null,
    @SerialName("energy_used_kwh") val energyUsedKwh: Double? = null,
    @SerialName("energy_wh") val energyWh: Double? = null,
    @SerialName("battery_capacity_wh") val batteryCapacityWh: Double? = null,
    @SerialName("efficiency_wh_mi") val efficiencyWhMi: Double? = null,
    @SerialName("efficiency_wh_per_mile") val efficiencyWhPerMileLegacy: Double? = null,
    @SerialName("avg_speed_mph") val avgSpeedMph: Double? = null,
    @SerialName("max_speed_mph") val maxSpeedMph: Double? = null,
    @SerialName("soc_start") val socStart: Double? = null,
    @SerialName("soc_end") val socEnd: Double? = null,
    @SerialName("start_lat") val startLat: Double? = null,
    @SerialName("start_lng") val startLng: Double? = null,
    @SerialName("end_lat") val endLat: Double? = null,
    @SerialName("end_lng") val endLng: Double? = null,
    @SerialName("start_address") val startAddress: String? = null,
    @SerialName("end_address") val endAddress: String? = null,
    @SerialName("start_place") val startPlace: String? = null,
    @SerialName("end_place") val endPlace: String? = null,
    @SerialName("outside_temp_c") val outsideTempC: Double? = null,
    @SerialName("drive_mode") val driveMode: String? = null,
    val tags: List<TripTag> = emptyList(),
) {
    val distanceMiles: Double? get() = distanceMi ?: distanceMilesLegacy
    val durationSeconds: Long? get() = durationSecondsLegacy ?: durationMin?.let { (it * 60.0).toLong() }
    val resolvedEfficiencyWhMi: Double? get() = efficiencyWhMi ?: efficiencyWhPerMileLegacy
    val resolvedAvgSpeedMph: Double?
        get() = avgSpeedMph ?: run {
            val dist = distanceMiles ?: return@run null
            val secs = durationSeconds?.takeIf { it > 0L } ?: return@run null
            dist / (secs / 3600.0)
        }
    val startLabel: String
        get() = startPlace?.takeIf { it.isNotBlank() }
            ?: startAddress?.takeIf { it.isNotBlank() }
            ?: "Start unavailable"
    val endLabel: String
        get() = endPlace?.takeIf { it.isNotBlank() }
            ?: endAddress?.takeIf { it.isNotBlank() }
            ?: "Destination unavailable"
    val compactStartLabel: String
        get() = startPlace?.takeIf { it.isNotBlank() }
            ?: TelemetryLabelFormatter.compactLocationLabel(startAddress, "Start unavailable")
    val compactEndLabel: String
        get() = endPlace?.takeIf { it.isNotBlank() }
            ?: TelemetryLabelFormatter.compactLocationLabel(endAddress, "Destination unavailable")
}

@Serializable
data class PaginatedTripsResponse(
    val data: List<TripSummary> = emptyList(),
    val total: Int = 0,
    val limit: Int = 50,
    val offset: Int = 0,
    val page: Int = 1,
    @SerialName("per_page") val perPage: Int = 50,
)

@Serializable
data class TripTrackPoint(
    val ts: String? = null,
    val lat: Double,
    val lng: Double,
    @SerialName("speed_mph") val speedMph: Double? = null,
    @SerialName("elevation_m") val elevationM: Double? = null,
    @SerialName("power_kw") val powerKw: Double? = null,
    @SerialName("outside_temp_c") val outsideTempC: Double? = null,
    @SerialName("cabin_temp_c") val cabinTempC: Double? = null,
    @SerialName("driver_temp_c") val driverTempC: Double? = null,
    @SerialName("tire_pressure_fl") val tirePressureFl: Double? = null,
    @SerialName("tire_pressure_fr") val tirePressureFr: Double? = null,
    @SerialName("tire_pressure_rl") val tirePressureRl: Double? = null,
    @SerialName("tire_pressure_rr") val tirePressureRr: Double? = null,
)

@Serializable
data class TripDetailSamples(
    @SerialName("elapsed_s") val elapsedS: List<Double> = emptyList(),
    val lat: List<Double?> = emptyList(),
    val lng: List<Double?> = emptyList(),
    @SerialName("altitude_m") val altitudeM: List<Double?> = emptyList(),
    @SerialName("speed_mph") val speedMph: List<Double?> = emptyList(),
    @SerialName("power_kw") val powerKw: List<Double?> = emptyList(),
    @SerialName("estimated_net_power_kw") val estimatedNetPowerKw: List<Double?> = emptyList(),
    @SerialName("battery_level") val batteryLevel: List<Double?> = emptyList(),
    @SerialName("outside_temp_c") val outsideTempC: List<Double?> = emptyList(),
    @SerialName("cabin_temp_c") val cabinTempC: List<Double?> = emptyList(),
    @SerialName("driver_temp_c") val driverTempC: List<Double?> = emptyList(),
    @SerialName("tire_fl_psi") val tireFlPsi: List<Double?> = emptyList(),
    @SerialName("tire_fr_psi") val tireFrPsi: List<Double?> = emptyList(),
    @SerialName("tire_rl_psi") val tireRlPsi: List<Double?> = emptyList(),
    @SerialName("tire_rr_psi") val tireRrPsi: List<Double?> = emptyList(),
)

@Serializable
data class TripDetailResponse(
    val trip: TripSummary,
    @SerialName("sample_interval_seconds") val sampleIntervalSeconds: Double? = null,
    val samples: TripDetailSamples? = null,
) {
    fun toTrackPoints(): List<TripTrackPoint> {
        val s = samples ?: return emptyList()
        val n = s.elapsedS.size
        val out = ArrayList<TripTrackPoint>(n)
        var lastLat = 0.0
        var lastLng = 0.0
        for (i in 0 until n) {
            val la = s.lat.getOrNull(i) ?: lastLat
            val ln = s.lng.getOrNull(i) ?: lastLng
            lastLat = la
            lastLng = ln
            out.add(
                TripTrackPoint(
                    lat = la,
                    lng = ln,
                    speedMph = s.speedMph.getOrNull(i),
                    elevationM = s.altitudeM.getOrNull(i),
                    powerKw = s.powerKw.getOrNull(i) ?: s.estimatedNetPowerKw.getOrNull(i),
                    outsideTempC = s.outsideTempC.getOrNull(i),
                    cabinTempC = s.cabinTempC.getOrNull(i),
                    driverTempC = s.driverTempC.getOrNull(i),
                    tirePressureFl = s.tireFlPsi.getOrNull(i),
                    tirePressureFr = s.tireFrPsi.getOrNull(i),
                    tirePressureRl = s.tireRlPsi.getOrNull(i),
                    tirePressureRr = s.tireRrPsi.getOrNull(i),
                ),
            )
        }
        return out
    }
}

@Serializable
data class TripMapRoute(
    @SerialName("trip_id") val tripId: String,
    val coordinates: List<List<Double>> = emptyList(),
)

@Serializable
data class TripsMapResponse(
    val routes: List<TripMapRoute> = emptyList(),
)

@Serializable
data class ChargeSessionSummary(
    val id: String,
    @SerialName("vehicle_id") val vehicleId: String? = null,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("ended_at") val endedAt: String? = null,
    @SerialName("duration_minutes") val durationMinutes: Double? = null,
    @SerialName("duration_min") val durationMin: Double? = null,
    @SerialName("duration_seconds") val durationSecondsWire: Long? = null,
    @SerialName("soc_start") val socStart: Double? = null,
    @SerialName("soc_end") val socEnd: Double? = null,
    @SerialName("charge_limit") val chargeLimit: Double? = null,
    @SerialName("kwh_added") val kwhAdded: Double? = null,
    @SerialName("energy_added_kwh") val energyAddedKwh: Double? = null,
    @SerialName("total_energy_kwh") val totalEnergyKwh: Double? = null,
    @SerialName("energy_kwh") val energyKwh: Double? = null,
    @SerialName("energy_added_wh") val energyAddedWhLegacy: Double? = null,
    @SerialName("range_added_km") val rangeAddedKm: Double? = null,
    @SerialName("range_added_mi") val rangeAddedMi: Double? = null,
    @SerialName("range_added_miles") val rangeAddedMilesWire: Double? = null,
    @SerialName("max_charge_rate_kw") val maxChargeRateKw: Double? = null,
    @SerialName("peak_power_kw") val peakPowerKw: Double? = null,
    @SerialName("avg_charge_rate_kw") val avgChargeRateKw: Double? = null,
    @SerialName("average_power_kw") val averagePowerKw: Double? = null,
    @SerialName("avg_power_kw") val avgPowerKw: Double? = null,
    @SerialName("charger_type") val chargerType: String? = null,
    @SerialName("rivian_charger_type") val rivianChargerType: String? = null,
    @SerialName("network_vendor") val networkVendor: String? = null,
    @SerialName("charger_id") val chargerId: String? = null,
    @SerialName("is_rivian_network") val isRivianNetwork: Boolean? = null,
    @SerialName("location_name") val locationName: String? = null,
    @SerialName("is_home") val isHome: Boolean? = null,
    @SerialName("is_public") val isPublic: Boolean? = null,
    @SerialName("location_lat") val locationLat: Double? = null,
    @SerialName("location_lng") val locationLng: Double? = null,
    @SerialName("source_location_lat") val sourceLocationLat: Double? = null,
    @SerialName("source_location_lng") val sourceLocationLng: Double? = null,
    @SerialName("location_override_mode") val locationOverrideMode: String? = null,
    @SerialName("cost_override_mode") val costOverrideMode: String? = null,
    @SerialName("cost_override_usd") val costOverrideUsd: Double? = null,
    @SerialName("cost_usd") val costUsd: Double? = null,
    @SerialName("estimated_cost_usd") val estimatedCostUsd: Double? = null,
    @SerialName("rivian_paid_total") val rivianPaidTotal: Double? = null,
    @SerialName("cost_currency") val costCurrency: String? = null,
    @SerialName("currency_code") val currencyCode: String? = null,
    @SerialName("is_free_session") val isFreeSession: Boolean? = null,
    val source: String? = null,
    @SerialName("telemetry_sample_count") val telemetrySampleCount: Int? = null,
    @SerialName("rivian_city") val rivianCity: String? = null,
    @SerialName("session_day_local") val sessionDayLocal: String? = null,
    // Live in-progress session fields returned by /v1/charging/sessions & /v1/charging/sessions/:id
    @SerialName("live_total_charged_kwh") val liveTotalChargedKwh: Double? = null,
    @SerialName("live_soc_pct") val liveSocPct: Double? = null,
    @SerialName("live_power_kw") val livePowerKw: Double? = null,
    @SerialName("live_range_added_km") val liveRangeAddedKm: Double? = null,
    @SerialName("live_charge_rate_kph") val liveChargeRateKph: Double? = null,
    @SerialName("live_time_elapsed_seconds") val liveTimeElapsedSeconds: Long? = null,
    @SerialName("live_time_remaining_min") val liveTimeRemainingMin: Double? = null,
    @SerialName("live_current_price") val liveCurrentPrice: Double? = null,
    @SerialName("live_current_currency") val liveCurrentCurrency: String? = null,
    @SerialName("live_started_at") val liveStartedAt: String? = null,
    @SerialName("live_charger_state") val liveChargerState: String? = null,
    @SerialName("live_charger_status") val liveChargerStatus: String? = null,
) {
    val isLive: Boolean get() = endedAt == null
    val isFree: Boolean get() = isFreeSession == true
    val resolvedLat: Double? get() = locationLat ?: sourceLocationLat
    val resolvedLng: Double? get() = locationLng ?: sourceLocationLng
    val resolvedCurrency: String? get() = costCurrency ?: currencyCode ?: liveCurrentCurrency
    val resolvedCostUsd: Double?
        get() = costUsd
            ?: costOverrideUsd
            ?: estimatedCostUsd
            ?: rivianPaidTotal
            ?: liveCurrentPrice

    val resolvedChargerType: String?
        get() = chargerType?.takeIf { it.isNotBlank() }
            ?: rivianChargerType?.takeIf { it.isNotBlank() }

    val resolvedSocEnd: Double?
        get() = socEnd ?: liveSocPct

    val resolvedSocDelta: Double?
        get() {
            val start = socStart ?: return null
            val end = resolvedSocEnd ?: return null
            return end - start
        }

    fun resolvedDurationSeconds(nowEpochMs: Long = System.currentTimeMillis()): Long? {
        durationSecondsWire?.takeIf { it > 0L }?.let { return it }
        (durationMinutes ?: durationMin)?.takeIf { it.isFinite() && it > 0.0 }?.let { return (it * 60.0).toLong() }
        liveTimeElapsedSeconds?.takeIf { it > 0L }?.let { return it }
        val startMs = UnitConverter.parseIsoEpochMillis(startedAt ?: liveStartedAt) ?: return null
        val endMs = UnitConverter.parseIsoEpochMillis(endedAt) ?: if (isLive) nowEpochMs else return null
        val diffSec = (endMs - startMs) / 1000L
        return diffSec.takeIf { it > 0L }
    }

    val durationSeconds: Long? get() = resolvedDurationSeconds()

    val resolvedEnergyKwh: Double?
        get() = kwhAdded?.takeIf { it.isFinite() }
            ?: energyAddedKwh?.takeIf { it.isFinite() }
            ?: totalEnergyKwh?.takeIf { it.isFinite() }
            ?: energyKwh?.takeIf { it.isFinite() }
            ?: liveTotalChargedKwh?.takeIf { it.isFinite() }
            ?: energyAddedWhLegacy?.takeIf { it.isFinite() }?.let { it / 1000.0 }

    val resolvedAveragePowerKw: Double?
        get() {
            val explicit = (avgChargeRateKw ?: averagePowerKw ?: avgPowerKw)?.takeIf { it.isFinite() && it > 0.0 }
            if (explicit != null) return explicit
            val kwh = resolvedEnergyKwh?.takeIf { it > 0.0 } ?: return null
            val secs = durationSeconds?.takeIf { it >= 60L } ?: return null
            val avg = kwh / (secs / 3600.0)
            return avg.takeIf { it.isFinite() && it > 0.0 }
        }

    val resolvedPeakPowerKw: Double?
        get() {
            val rawPeak = (maxChargeRateKw ?: peakPowerKw)?.takeIf { it.isFinite() && it > 0.0 }
            val liveKw = livePowerKw?.takeIf { it.isFinite() && it > 0.0 }
            val avg = resolvedAveragePowerKw
            return listOfNotNull(rawPeak, liveKw, avg).maxOrNull()
        }

    val rangeAddedMiles: Double?
        get() = (rangeAddedMi ?: rangeAddedMilesWire)?.takeIf { it.isFinite() }
            ?: (rangeAddedKm ?: liveRangeAddedKm)?.takeIf { it.isFinite() }?.let { it / UnitConverter.MILES_TO_KM }

    val displayLocation: String
        get() = locationName?.takeIf { it.isNotBlank() }
            ?: "Home".takeIf { isHome == true }
            ?: networkVendor?.takeIf { it.isNotBlank() }
            ?: rivianCity?.takeIf { it.isNotBlank() }
            ?: "Charge Session"
    val compactLocation: String
        get() = when {
            isHome == true && (locationName.isNullOrBlank() || ',' in locationName) -> "Home"
            !locationName.isNullOrBlank() -> TelemetryLabelFormatter.compactLocationLabel(locationName, displayLocation)
            !networkVendor.isNullOrBlank() && !rivianCity.isNullOrBlank() -> "$networkVendor · $rivianCity"
            else -> displayLocation
        }
}

@Serializable
data class ChargeSessionDetailResponse(
    val session: ChargeSessionSummary,
    val curve: List<ChargeCurvePoint> = emptyList(),
)

@Serializable
data class PaginatedChargingResponse(
    val data: List<ChargeSessionSummary> = emptyList(),
    val items: List<ChargeSessionSummary> = emptyList(),
    val total: Int = 0,
    val limit: Int = 50,
    val offset: Int = 0,
    val page: Int = 1,
    @SerialName("per_page") val perPage: Int = 50,
) {
    val resolvedSessions: List<ChargeSessionSummary>
        get() = if (data.isNotEmpty()) data else items
}

@Serializable
data class LiveChargeSessionResponse(
    @SerialName("power_kw") val powerKw: Double? = null,
    @SerialName("live_power_kw") val livePowerKw: Double? = null,
    @SerialName("energy_kwh") val energyKwh: Double? = null,
    @SerialName("total_energy_kwh") val totalEnergyKwh: Double? = null,
    @SerialName("kwh_added") val kwhAdded: Double? = null,
    @SerialName("live_total_charged_kwh") val liveTotalChargedKwh: Double? = null,
    @SerialName("pack_energy_kwh") val packEnergyKwh: Double? = null,
    @SerialName("thermal_energy_kwh") val thermalEnergyKwh: Double? = null,
    @SerialName("time_remaining_min") val timeRemainingMin: Double? = null,
    @SerialName("live_time_remaining_min") val liveTimeRemainingMin: Double? = null,
    @SerialName("time_elapsed_seconds") val timeElapsedSeconds: Long? = null,
    @SerialName("live_time_elapsed_seconds") val liveTimeElapsedSeconds: Long? = null,
    @SerialName("charge_rate_mph") val chargeRateMph: Double? = null,
    @SerialName("charge_rate_kph") val chargeRateKph: Double? = null,
    @SerialName("live_charge_rate_kph") val liveChargeRateKph: Double? = null,
    @SerialName("soc_pct") val socPct: Double? = null,
    @SerialName("live_soc_pct") val liveSocPct: Double? = null,
    @SerialName("current_price") val currentPrice: Double? = null,
    @SerialName("live_current_price") val liveCurrentPrice: Double? = null,
    @SerialName("current_currency") val currentCurrency: String? = null,
    @SerialName("live_current_currency") val liveCurrentCurrency: String? = null,
    @SerialName("charger_state") val chargerState: String? = null,
    @SerialName("live_charger_state") val liveChargerState: String? = null,
    val provenance: JsonElement? = null,
) {
    val resolvedPowerKw: Double?
        get() = (powerKw ?: livePowerKw)?.takeIf { it.isFinite() }

    val resolvedEnergyKwh: Double?
        get() = (energyKwh ?: totalEnergyKwh ?: kwhAdded ?: liveTotalChargedKwh)?.takeIf { it.isFinite() }

    val resolvedTimeRemainingMin: Double?
        get() = (timeRemainingMin ?: liveTimeRemainingMin)?.takeIf { it.isFinite() && it >= 0.0 }

    val resolvedTimeElapsedSeconds: Long?
        get() = (timeElapsedSeconds ?: liveTimeElapsedSeconds)?.takeIf { it > 0L }

    val resolvedChargeRateMph: Double?
        get() = chargeRateMph?.takeIf { it.isFinite() }
            ?: (chargeRateKph ?: liveChargeRateKph)?.takeIf { it.isFinite() }?.let { it / UnitConverter.MILES_TO_KM }

    val resolvedSocPct: Double?
        get() = (socPct ?: liveSocPct)?.takeIf { it.isFinite() }

    val resolvedCurrentPrice: Double?
        get() = (currentPrice ?: liveCurrentPrice)?.takeIf { it.isFinite() }

    val resolvedChargerState: String?
        get() = chargerState?.takeIf { it.isNotBlank() } ?: liveChargerState?.takeIf { it.isNotBlank() }
}

@Serializable
data class ChargeCurvePoint(
    val ts: String? = null,
    @SerialName("minutes_elapsed") val minutesElapsed: Double? = null,
    val soc: Double? = null,
    @SerialName("soc_pct") val socPct: Double? = null,
    @SerialName("charge_rate_kw") val chargeRateKw: Double? = null,
    @SerialName("power_kw") val powerKw: Double? = null,
    @SerialName("power_method") val powerMethod: String? = null,
    @SerialName("sample_source") val sampleSource: String? = null,
) {
    val resolvedSoc: Double? get() = soc ?: socPct
    val resolvedPowerKw: Double? get() = chargeRateKw ?: powerKw
    val estimated: Boolean get() = powerMethod == "soc_delta"
}

@Serializable
data class ChargePowerReading(
    val ts: String,
    val kw: Double,
)

@Serializable
data class ChargeBatteryReading(
    val ts: String,
    val soc: Double,
)

@Serializable
data class ChargeSessionReadingsResponse(
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("ended_at") val endedAt: String? = null,
    @SerialName("power_source") val powerSource: String? = null,
    val power: List<ChargePowerReading> = emptyList(),
    val battery: List<ChargeBatteryReading> = emptyList(),
    val thinned: Boolean = false,
) {
    fun toCurvePoints(): List<ChargeCurvePoint> {
        val socByTs = battery.associate { it.ts to it.soc }
        if (power.isEmpty()) {
            return battery.map { b -> ChargeCurvePoint(ts = b.ts, socPct = b.soc) }
        }
        return power.mapIndexed { idx, p ->
            val soc = socByTs[p.ts] ?: battery.getOrNull(
                if (battery.isEmpty()) 0 else ((idx.toDouble() / power.size) * battery.size).toInt().coerceIn(0, battery.lastIndex),
            )?.soc
            ChargeCurvePoint(
                ts = p.ts,
                socPct = soc,
                powerKw = p.kw,
                powerMethod = if (powerSource == null) "soc_delta" else "recorded",
            )
        }
    }
}

@Serializable
data class ChargeSessionCorrectionRequest(
    @SerialName("place_id") val placeId: String? = null,
    @SerialName("location_mode") val locationMode: String? = null,
    @SerialName("cost_mode") val costMode: String? = null,
    @SerialName("cost_usd") val costUsd: Double? = null,
    @SerialName("network_vendor") val networkVendor: String? = null,
)

@Serializable
data class ChargingNetworkBreakdownRow(
    @SerialName("network_vendor") val networkVendor: String? = null,
    @SerialName("session_count") val sessionCount: Int = 0,
    @SerialName("energy_kwh") val energyKwh: Double? = null,
    @SerialName("cost_usd") val costUsd: Double? = null,
    @SerialName("free_sessions") val freeSessions: Int = 0,
)

@Serializable
data class ChargingByTypeBreakdown(
    @SerialName("ac_kwh") val acKwh: Double? = null,
    @SerialName("ac_l2_kwh") val acL2Kwh: Double? = null,
    @SerialName("dc_kwh") val dcKwh: Double? = null,
)

@Serializable
data class ChargingWeeklyRow(
    @SerialName("week_start") val weekStart: String? = null,
    val kwh: Double? = null,
    @SerialName("energy_kwh") val energyKwh: Double? = null,
    @SerialName("cost_usd") val costUsd: Double? = null,
    val sessions: Int = 0,
) {
    val resolvedEnergyKwh: Double get() = energyKwh ?: kwh ?: 0.0
}

@Serializable
data class ChargingChartDayRow(
    @SerialName("day_local") val dayLocal: String? = null,
    @SerialName("day_start") val dayStart: String? = null,
    @SerialName("total_energy_kwh") val totalEnergyKwh: Double = 0.0,
    @SerialName("session_count") val sessionCount: Int = 0,
)

@Serializable
data class ChargingChartSeriesResponse(
    val daily: List<ChargingChartDayRow> = emptyList(),
)

@Serializable
data class ChargingSummaryResponse(
    @SerialName("session_count") val sessionCount: Int = 0,
    @SerialName("total_energy_kwh") val totalEnergyKwh: Double = 0.0,
    @SerialName("total_cost_usd") val totalCostUsd: Double? = null,
    @SerialName("home_kwh") val homeKwh: Double? = null,
    @SerialName("dc_kwh") val dcKwh: Double? = null,
    @SerialName("by_type") val byType: ChargingByTypeBreakdown? = null,
    @SerialName("charging_cycles") val chargingCycles: Double? = null,
    @SerialName("charging_efficiency_pct") val chargingEfficiencyPct: Double? = null,
    @SerialName("max_charge_rate_kw") val maxChargeRateKw: Double? = null,
    @SerialName("max_charge_limit_pct") val maxChargeLimitPct: Double? = null,
    @SerialName("network_breakdown") val networkBreakdown: List<ChargingNetworkBreakdownRow> = emptyList(),
    val weekly: List<ChargingWeeklyRow> = emptyList(),
) {
    val avgSessionKwh: Double? get() = if (sessionCount > 0) totalEnergyKwh / sessionCount else null
    val homeSharePct: Double? get() = if (totalEnergyKwh > 0 && homeKwh != null) (homeKwh / totalEnergyKwh) * 100.0 else null
    val resolvedDcKwh: Double? get() = dcKwh ?: byType?.dcKwh
    val dcSharePct: Double? get() = if (totalEnergyKwh > 0 && resolvedDcKwh != null) (resolvedDcKwh!! / totalEnergyKwh) * 100.0 else null
    val networks: List<ChargingNetworkStat>
        get() = networkBreakdown.map { row ->
            val kwh = row.energyKwh ?: 0.0
            ChargingNetworkStat(
                vendor = row.networkVendor ?: "Other",
                label = row.networkVendor ?: "Other",
                sessionCount = row.sessionCount,
                totalKwh = kwh,
                totalCostUsd = row.costUsd ?: 0.0,
                sharePct = if (totalEnergyKwh > 0) (kwh / totalEnergyKwh) * 100.0 else 0.0,
                freeSessions = row.freeSessions,
            )
        }
}

@Serializable
data class ChargingNetworkStat(
    @SerialName("network_vendor") val vendor: String = "Other",
    val label: String? = null,
    @SerialName("session_count") val sessionCount: Int = 0,
    @SerialName("total_kwh") val totalKwh: Double? = null,
    @SerialName("energy_kwh") val energyKwh: Double? = null,
    @SerialName("total_cost_usd") val totalCostUsd: Double? = null,
    @SerialName("cost_usd") val costUsd: Double? = null,
    @SerialName("share_pct") val sharePct: Double = 0.0,
    @SerialName("cost_mode") val costMode: String = "automatic",
    @SerialName("free_sessions") val freeSessions: Int = 0,
) {
    val resolvedKwh: Double get() = totalKwh ?: energyKwh ?: 0.0
    val resolvedCostUsd: Double get() = totalCostUsd ?: costUsd ?: 0.0
}

@Serializable
data class EfficiencySummaryResponse(
    @SerialName("avg_wh_per_mi") val avgWhPerMi: Double? = null,
    @SerialName("p10_wh_per_mi") val p10WhPerMi: Double? = null,
    @SerialName("p90_wh_per_mi") val p90WhPerMi: Double? = null,
    val avg: Double? = null,
    val p10: Double? = null,
    val p90: Double? = null,
    @SerialName("total_miles") val totalMiles: Double = 0.0,
    @SerialName("efficiency_miles") val efficiencyMiles: Double = 0.0,
    @SerialName("coverage_percent") val coveragePercent: Double = 0.0,
) {
    val avgEfficiencyWhMi: Double? get() = (avgWhPerMi ?: avg)?.takeIf { it.isFinite() && it > 0.0 }
    val resolvedP10WhMi: Double? get() = (p10WhPerMi ?: p10)?.takeIf { it.isFinite() && it > 0.0 }
    val resolvedP90WhMi: Double? get() = (p90WhPerMi ?: p90)?.takeIf { it.isFinite() && it > 0.0 }
}

@Serializable
data class EfficiencyByModePoint(
    @SerialName("drive_mode") val driveMode: String,
    @SerialName("avg_wh_per_mi") val avgWhPerMi: Double? = null,
    @SerialName("avg_efficiency") val avgEfficiency: Double? = null,
    @SerialName("total_miles") val totalMiles: Double? = null,
    @SerialName("trip_count") val tripCount: Int = 0,
) {
    val resolvedEfficiencyWhMi: Double? get() = (avgWhPerMi ?: avgEfficiency)?.takeIf { it.isFinite() && it > 0.0 }
}

@Serializable
data class EfficiencyByTagPoint(
    @SerialName("tag_id") val tagId: String? = null,
    @SerialName("tag_name") val tagName: String,
    @SerialName("avg_efficiency_wh_mi") val avgEfficiencyWhMi: Double? = null,
    @SerialName("total_miles") val totalMiles: Double = 0.0,
    @SerialName("trip_count") val tripCount: Int = 0,
)

@Serializable
data class MetricsBatchRequest(
    @SerialName("vehicle_id") val vehicleId: String,
    val metrics: List<MetricBatchItem>,
    val from: String? = null,
    val to: String? = null,
    val lifetime: Boolean? = null,
    val bucket: String? = "auto",
    val density: String? = "compact",
    @SerialName("max_points") val maxPoints: Int? = 96,
    @SerialName("tag_ids") val tagIds: String? = null,
    @SerialName("tag_match") val tagMatch: String? = null,
    val untagged: Boolean? = null,
)

@Serializable
data class MetricBatchItem(
    val metric: String,
    @SerialName("include_latest") val includeLatest: Boolean = true,
    @SerialName("include_series") val includeSeries: Boolean = true,
)

@Serializable
data class MetricValueResponse(
    val metric: String,
    val value: Double? = null,
    val unit: String? = null,
    val label: String? = null,
    val ts: String? = null,
)

@Serializable
data class MetricBatchSeriesResponse(
    val metric: String,
    val points: List<TimeSeriesPoint> = emptyList(),
)

@Serializable
data class MetricsBatchResponse(
    val values: List<MetricValueResponse> = emptyList(),
    val series: List<MetricBatchSeriesResponse> = emptyList(),
)

@Serializable
data class ChargingSchedulePayload(
    val enabled: Boolean = false,
    @SerialName("start_time") val startTime: String = "22:00",
    @SerialName("duration_hours") val durationHours: Double = 8.0,
    val amperage: Int = 48,
    val days: List<String> = emptyList(),
)

@Serializable
data class DepartureSchedule(
    val id: String? = null,
    val name: String = "Morning Departure",
    val enabled: Boolean = true,
    val time: String = "07:30",
    val days: List<String> = listOf("mon", "tue", "wed", "thu", "fri"),
    @SerialName("cabin_temp_c") val cabinTempC: Double = 21.0,
    @SerialName("seat_fl") val seatFl: String = "off",
    @SerialName("seat_fr") val seatFr: String = "off",
    val defrost: Boolean = false,
)

@Serializable
data class StateTimelinePeriod(
    val id: String? = null,
    val state: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String,
    @SerialName("duration_seconds") val durationSeconds: Long = 0,
)

@Serializable
data class StateTimelineResponse(
    @SerialName("vehicle_id") val vehicleId: String? = null,
    val periods: List<StateTimelinePeriod> = emptyList(),
)
