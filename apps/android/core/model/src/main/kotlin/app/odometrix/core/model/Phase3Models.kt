package app.odometrix.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RoadTripSummary(
    val id: String,
    @SerialName("vehicle_id") val vehicleId: String,
    val title: String,
    val notes: String? = null,
    val status: String = "completed",
    @SerialName("keep_open") val keepOpen: Boolean = false,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String? = null,
    @SerialName("day_count") val dayCount: Long = 1,
    @SerialName("current_day") val currentDay: Long? = null,
    @SerialName("leg_count") val legCount: Long = 0,
    @SerialName("charge_count") val chargeCount: Long = 0,
    @SerialName("total_distance_miles") val totalDistanceMiles: Double = 0.0,
    @SerialName("total_drive_seconds") val totalDriveSeconds: Long = 0,
    @SerialName("total_dwell_seconds") val totalDwellSeconds: Long = 0,
    @SerialName("total_kwh_charged") val totalKwhCharged: Double = 0.0,
    @SerialName("charge_spend_by_currency") val chargeSpendByCurrency: Map<String, Double> = emptyMap(),
    @SerialName("estimated_gas_savings_usd") val estimatedGasSavingsUsd: Double = 0.0,
)

@Serializable
data class RoadTripLegSummary(
    val id: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String,
    @SerialName("distance_miles") val distanceMiles: Double? = null,
    @SerialName("duration_seconds") val durationSeconds: Int? = null,
    @SerialName("efficiency_wh_per_mile") val efficiencyWhPerMile: Double? = null,
    @SerialName("start_label") val startLabel: String = "Start",
    @SerialName("end_label") val endLabel: String = "Stop",
    @SerialName("start_lat") val startLat: Double? = null,
    @SerialName("start_lng") val startLng: Double? = null,
    @SerialName("end_lat") val endLat: Double? = null,
    @SerialName("end_lng") val endLng: Double? = null,
    @SerialName("elevation_gain_m") val elevationGainM: Double? = null,
)

@Serializable
data class RoadTripChargeSummary(
    val id: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String? = null,
    @SerialName("kwh_added") val kwhAdded: Double? = null,
    @SerialName("cost_usd") val costUsd: Double? = null,
    @SerialName("currency_code") val currencyCode: String = "USD",
    @SerialName("location_name") val locationName: String = "Charger",
)

@Serializable
data class RoadTripDaySummary(
    val date: String,
    @SerialName("distance_miles") val distanceMiles: Double = 0.0,
    @SerialName("drive_seconds") val driveSeconds: Long = 0,
    @SerialName("leg_count") val legCount: Int = 0,
    @SerialName("charge_count") val chargeCount: Int = 0,
    @SerialName("kwh_charged") val kwhCharged: Double = 0.0,
    val legs: List<RoadTripLegSummary> = emptyList(),
    val charges: List<RoadTripChargeSummary> = emptyList(),
)

@Serializable
data class RoadTripDetail(
    val summary: RoadTripSummary,
    @SerialName("elevation_gain_m") val elevationGainM: Double = 0.0,
    val days: List<RoadTripDaySummary> = emptyList(),
)

@Serializable
data class CreateRoadTripRequest(
    val title: String,
    val notes: String? = null,
    val status: String = "live",
    @SerialName("keep_open") val keepOpen: Boolean = true,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String? = null,
)

@Serializable
data class TireSetSummary(
    val id: String,
    @SerialName("vehicle_id") val vehicleId: String,
    val name: String,
    val brand: String? = null,
    val model: String? = null,
    @SerialName("size_spec") val sizeSpec: String? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("rotation_interval_miles") val rotationIntervalMiles: Double = 7500.0,
    @SerialName("miles_on_set") val milesOnSet: Double = 0.0,
    @SerialName("miles_since_rotation") val milesSinceRotation: Double = 0.0,
    @SerialName("rotation_progress_pct") val rotationProgressPct: Double = 0.0,
    @SerialName("rotation_status") val rotationStatus: String = "ok",
    @SerialName("projected_rotation_date") val projectedRotationDate: String? = null,
    @SerialName("avg_efficiency_wh_per_mile") val avgEfficiencyWhPerMile: Double? = null,
)

@Serializable
data class TiresOverviewResponse(
    @SerialName("vehicle_id") val vehicleId: String,
    @SerialName("current_odometer_miles") val currentOdometerMiles: Double? = null,
    @SerialName("wheel_tire_config") val wheelTireConfig: String? = null,
    @SerialName("swap_detected") val swapDetected: Boolean = false,
    val sets: List<TireSetSummary> = emptyList(),
)

@Serializable
data class TirePressureDayPoint(
    val day: String,
    @SerialName("fl_psi") val flPsi: Double? = null,
    @SerialName("fr_psi") val frPsi: Double? = null,
    @SerialName("rl_psi") val rlPsi: Double? = null,
    @SerialName("rr_psi") val rrPsi: Double? = null,
)

@Serializable
data class CreateTireSetRequest(
    val name: String,
    val brand: String? = null,
    val model: String? = null,
    @SerialName("size_spec") val sizeSpec: String? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("rotation_interval_miles") val rotationIntervalMiles: Double = 7500.0,
)

@Serializable
data class MileageGoalRow(
    val id: String,
    @SerialName("vehicle_id") val vehicleId: String,
    @SerialName("goal_type") val goalType: String = "lease",
    @SerialName("allowance_miles") val allowanceMiles: Double,
    @SerialName("start_odometer_miles") val startOdometerMiles: Double,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ends_at") val endsAt: String,
    @SerialName("exclude_road_trips") val excludeRoadTrips: Boolean = true,
)

@Serializable
data class PacePoint(
    val date: String,
    @SerialName("cumulative_miles") val cumulativeMiles: Double,
    @SerialName("allowance_line_miles") val allowanceLineMiles: Double,
)

@Serializable
data class MileageGoalResponse(
    val goal: MileageGoalRow,
    @SerialName("current_odometer_miles") val currentOdometerMiles: Double,
    @SerialName("miles_driven") val milesDriven: Double,
    @SerialName("expected_miles_to_date") val expectedMilesToDate: Double,
    @SerialName("pace_delta_miles") val paceDeltaMiles: Double,
    @SerialName("remaining_miles") val remainingMiles: Double,
    @SerialName("days_remaining") val daysRemaining: Long,
    @SerialName("usual_daily_miles") val usualDailyMiles: Double,
    @SerialName("projected_end_miles") val projectedEndMiles: Double,
    val status: String = "on_pace",
    val series: List<PacePoint> = emptyList(),
)

@Serializable
data class UpsertMileageGoalRequest(
    @SerialName("goal_type") val goalType: String = "lease",
    @SerialName("allowance_miles") val allowanceMiles: Double,
    @SerialName("start_odometer_miles") val startOdometerMiles: Double,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ends_at") val endsAt: String,
    @SerialName("exclude_road_trips") val excludeRoadTrips: Boolean = true,
)

@Serializable
data class NotificationItem(
    val id: String,
    @SerialName("vehicle_id") val vehicleId: String? = null,
    @SerialName("rule_key") val ruleKey: String,
    val severity: String = "info",
    val title: String,
    val body: String,
    @SerialName("deep_link") val deepLink: String? = null,
    @SerialName("read_at") val readAt: String? = null,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class NotificationsResponse(
    @SerialName("unread_count") val unreadCount: Long = 0,
    val items: List<NotificationItem> = emptyList(),
)

@Serializable
data class NotificationRuleItem(
    @SerialName("rule_key") val ruleKey: String,
    val enabled: Boolean = false,
    @SerialName("push_enabled") val pushEnabled: Boolean = true,
    @SerialName("email_enabled") val emailEnabled: Boolean = false,
)

@Serializable
data class UpsertRulesRequest(
    val rules: List<NotificationRuleItem>,
)

@Serializable
data class PushTokenRequest(
    val platform: String = "android_unifiedpush",
    @SerialName("token_or_url") val tokenOrUrl: String,
    @SerialName("device_name") val deviceName: String? = null,
)
