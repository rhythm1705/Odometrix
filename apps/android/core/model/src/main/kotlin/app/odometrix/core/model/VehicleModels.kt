package app.odometrix.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

enum class VehicleGateCapability {
    LIFTGATE,
    TAILGATE,
}

object VehicleCapabilities {
    fun resolveGateCapability(model: String?): VehicleGateCapability? {
        val normalized = model?.trim()?.uppercase().orEmpty()
        return when {
            "R1T" in normalized -> VehicleGateCapability.TAILGATE
            "R1S" in normalized || "R2S" in normalized || "R2" in normalized ->
                VehicleGateCapability.LIFTGATE
            else -> null
        }
    }

    fun isPickup(model: String?): Boolean =
        model?.trim()?.uppercase()?.contains("R1T") == true

    fun fallbackModelSlug(model: String?): String {
        val normalized = model?.trim()?.uppercase().orEmpty()
        return when {
            "R1T" in normalized -> "r1t"
            "R1S" in normalized -> "r1s"
            "R2" in normalized -> "r2s"
            else -> "r1s"
        }
    }
}

@Serializable
data class VehiclesListResponse(
    val vehicles: List<VehicleSummary> = emptyList(),
)

@Serializable
data class VehicleImagePair(
    val dark: String? = null,
    val light: String? = null,
)

@Serializable
data class VehicleArtworkCacheState(
    val status: String? = null,
    @SerialName("asset_count") val assetCount: Int = 0,
    @SerialName("ready_asset_count") val readyAssetCount: Int = 0,
    val attempts: Int? = null,
    @SerialName("last_error") val lastError: String? = null,
)

@Serializable
data class VehicleArtworkEntry(
    val id: String? = null,
    val placement: String? = null,
    val design: String? = null,
    val size: String? = null,
    val resolution: String? = null,
    val url: String? = null,
    @SerialName("cached_url") val cachedUrl: String? = null,
    @SerialName("mirror_key") val mirrorKey: String? = null,
    @SerialName("vehicle_id") val vehicleId: String? = null,
    val status: String? = null,
    val restoring: Boolean = false,
)

@Serializable
data class VehicleImages(
    val all: List<VehicleArtworkEntry> = emptyList(),
    val cache: VehicleArtworkCacheState? = null,
    val side: VehicleImagePair? = null,
    val overhead: VehicleImagePair? = null,
    val front: VehicleImagePair? = null,
    val rear: VehicleImagePair? = null,
)

@Serializable
data class VehicleSummary(
    val id: String,
    @SerialName("user_id") val userId: String? = null,
    @SerialName("rivian_vehicle_id") val rivianVehicleId: String? = null,
    @SerialName("is_demo") val isDemo: Boolean = false,
    val vin: String? = null,
    val name: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val model: String? = null,
    val year: Int? = null,
    val trim: String? = null,
    val color: String? = null,
    @SerialName("interior_color") val interiorColor: String? = null,
    @SerialName("wheel_option") val wheelOption: String? = null,
    @SerialName("max_vehicle_power_kw") val maxVehiclePowerKw: Double? = null,
    @SerialName("charge_port_type") val chargePortType: String? = null,
    @SerialName("battery_cell_type") val batteryCellType: String? = null,
    @SerialName("battery_capacity_kwh") val batteryCapacityKwh: Double? = null,
    @SerialName("target_tire_pressure_psi") val targetTirePressurePsi: Double? = null,
    @SerialName("battery_config") val batteryConfig: String? = null,
    @SerialName("membership_role") val membershipRole: String = "viewer",
    @SerialName("is_default") val isDefault: Boolean = false,
    @SerialName("collection_paused") val collectionPaused: Boolean = false,
    @SerialName("worker_health") val workerHealth: String? = null,
    @SerialName("worker_health_msg") val workerHealthMsg: String? = null,
    @SerialName("needs_reauth") val needsReauth: Boolean = false,
    @SerialName("auth_state") val authState: String? = null,
    @SerialName("auth_reason_code") val authReasonCode: String? = null,
    @SerialName("expected_renewal_at") val expectedRenewalAt: String? = null,
    @SerialName("renewal_state") val renewalState: String? = null,
    @SerialName("history_backfill_status") val historyBackfillStatus: String? = null,
    val images: VehicleImages? = null,
) {
    val effectiveName: String
        get() = displayName?.takeIf { it.isNotBlank() }
            ?: name?.takeIf { it.isNotBlank() }
            ?: listOfNotNull(year?.toString(), model, trim).joinToString(" ").ifBlank { "Rivian" }

    val canManage: Boolean
        get() = membershipRole == "owner" || membershipRole == "manager"

    val isOwner: Boolean
        get() = membershipRole == "owner"

    val renewalRecommended: Boolean
        get() = renewalState in setOf("renewal_soon", "renewal_due", "reauth_required")
}

@Serializable
data class VehicleImagesResponse(
    val images: VehicleImages? = null,
    val restoring: Boolean = false,
    val state: String? = null,
)

@Serializable
data class GpsLocation(
    val lat: Double? = null,
    val lng: Double? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val altitude: Double? = null,
    val bearing: Double? = null,
    val speed: Double? = null,
) {
    val resolvedLat: Double? get() = lat ?: latitude
    val resolvedLng: Double? get() = lng ?: longitude
}

@Serializable
data class VehicleStatusFieldAvailability(
    @SerialName("ever_seen") val everSeen: Boolean = false,
    @SerialName("last_seen_at") val lastSeenAt: String? = null,
    @SerialName("latest_event_at") val latestEventAt: String? = null,
    val availability: String = "never_seen",
    @SerialName("reason_code") val reasonCode: String? = null,
)

@Serializable
data class VehicleStatus(
    @SerialName("vehicle_id") val vehicleId: String? = null,
    val timestamp: String? = null,
    @SerialName("last_updated") val lastUpdated: String? = null,
    @SerialName("last_event_at") val lastEventAt: String? = null,
    @SerialName("is_online") val isOnline: Boolean? = null,
    @SerialName("power_state") val powerState: String? = null,
    @SerialName("worker_health") val workerHealth: String? = null,
    @SerialName("collection_paused") val collectionPaused: Boolean? = null,
    @SerialName("needs_reauth") val needsReauth: Boolean? = null,
    @SerialName("auth_state") val authState: String? = null,
    @SerialName("renewal_state") val renewalState: String? = null,
    @SerialName("telemetry_stale") val telemetryStale: Boolean? = null,
    @SerialName("telemetry_stale_reason") val telemetryStaleReason: String? = null,
    @SerialName("battery_level") val batteryLevel: Double? = null,
    @SerialName("battery_limit") val batteryLimit: Double? = null,
    @SerialName("range_miles") val rangeMiles: Double? = null,
    @SerialName("distance_to_empty") val distanceToEmpty: Double? = null,
    @SerialName("charger_state") val chargerState: String? = null,
    @SerialName("charger_status") val chargerStatus: String? = null,
    @SerialName("charger_derate_active") val chargerDerateActive: JsonElement? = null,
    @SerialName("time_to_end_of_charge_min") val timeToEndOfChargeMin: Double? = null,
    @SerialName("charge_port_open") val chargePortOpen: JsonElement? = null,
    @SerialName("charge_power_kw") val chargePowerKw: Double? = null,
    @SerialName("drive_mode") val driveMode: String? = null,
    val gear: String? = null,
    @SerialName("gear_status") val gearStatus: String? = null,
    @SerialName("speed_mph") val speedMph: Double? = null,
    val speed: Double? = null,
    @SerialName("heading_deg") val headingDeg: Double? = null,
    @SerialName("facing_deg") val facingDeg: Double? = null,
    @SerialName("odometer_miles") val odometerMiles: Double? = null,
    val odometer: Double? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @SerialName("altitude_m") val altitudeM: Double? = null,
    val location: GpsLocation? = null,
    @SerialName("cabin_temp_c") val cabinTempC: Double? = null,
    @SerialName("outside_temp_c") val outsideTempC: Double? = null,
    @SerialName("driver_temp_c") val driverTempC: Double? = null,
    @SerialName("cabin_precon_status") val cabinPreconStatus: String? = null,
    @SerialName("cabin_precon_type") val cabinPreconType: String? = null,
    @SerialName("defrost_active") val defrostActive: JsonElement? = null,
    @SerialName("pet_mode_active") val petModeActive: JsonElement? = null,
    @SerialName("pet_mode_temp_ok") val petModeTempOk: Boolean? = null,
    @SerialName("steering_wheel_heat") val steeringWheelHeat: Int? = null,
    @SerialName("seat_fl_heat") val seatFlHeat: Int? = null,
    @SerialName("seat_fr_heat") val seatFrHeat: Int? = null,
    @SerialName("seat_rl_heat") val seatRlHeat: Int? = null,
    @SerialName("seat_rr_heat") val seatRrHeat: Int? = null,
    @SerialName("seat_fl_vent") val seatFlVent: Int? = null,
    @SerialName("seat_fr_vent") val seatFrVent: Int? = null,
    @SerialName("gear_guard_video_status") val gearGuardVideoStatus: String? = null,
    @SerialName("gear_guard_locked") val gearGuardLocked: Boolean? = null,
    @SerialName("alarm_active") val alarmActive: Boolean? = null,
    @SerialName("service_mode") val serviceMode: Boolean? = null,
    @SerialName("brake_fluid_low") val brakeFluidLow: Boolean? = null,
    @SerialName("wiper_fluid_low") val wiperFluidLow: Boolean? = null,
    @SerialName("twelve_volt_health") val twelveVoltHealth: String? = null,
    @SerialName("hv_thermal_event") val hvThermalEvent: String? = null,
    @SerialName("tire_fl_psi") val tireFlPsi: Double? = null,
    @SerialName("tire_fr_psi") val tireFrPsi: Double? = null,
    @SerialName("tire_rl_psi") val tireRlPsi: Double? = null,
    @SerialName("tire_rr_psi") val tireRrPsi: Double? = null,
    @SerialName("tire_fl_status") val tireFlStatus: String? = null,
    @SerialName("tire_fr_status") val tireFrStatus: String? = null,
    @SerialName("tire_rl_status") val tireRlStatus: String? = null,
    @SerialName("tire_rr_status") val tireRrStatus: String? = null,
    @SerialName("doors_locked") val doorsLocked: Boolean? = null,
    @SerialName("open_closures") val openClosures: JsonElement? = null,
    @SerialName("door_front_left_locked") val doorFrontLeftLocked: Boolean? = null,
    @SerialName("door_front_right_locked") val doorFrontRightLocked: Boolean? = null,
    @SerialName("door_rear_left_locked") val doorRearLeftLocked: Boolean? = null,
    @SerialName("door_rear_right_locked") val doorRearRightLocked: Boolean? = null,
    @SerialName("door_front_left_closed") val doorFrontLeftClosed: Boolean? = null,
    @SerialName("door_front_right_closed") val doorFrontRightClosed: Boolean? = null,
    @SerialName("door_rear_left_closed") val doorRearLeftClosed: Boolean? = null,
    @SerialName("door_rear_right_closed") val doorRearRightClosed: Boolean? = null,
    @SerialName("closure_frunk_closed") val closureFrunkClosed: Boolean? = null,
    @SerialName("closure_frunk_locked") val closureFrunkLocked: Boolean? = null,
    @SerialName("closure_tailgate_closed") val closureTailgateClosed: Boolean? = null,
    @SerialName("closure_tailgate_locked") val closureTailgateLocked: Boolean? = null,
    @SerialName("closure_liftgate_closed") val closureLiftgateClosed: Boolean? = null,
    @SerialName("closure_liftgate_locked") val closureLiftgateLocked: Boolean? = null,
    @SerialName("tonneau_closed") val tonneauClosed: Boolean? = null,
    @SerialName("tonneau_locked") val tonneauLocked: Boolean? = null,
    @SerialName("side_bin_left_closed") val sideBinLeftClosed: Boolean? = null,
    @SerialName("side_bin_left_locked") val sideBinLeftLocked: Boolean? = null,
    @SerialName("side_bin_right_closed") val sideBinRightClosed: Boolean? = null,
    @SerialName("side_bin_right_locked") val sideBinRightLocked: Boolean? = null,
    @SerialName("window_fl_closed") val windowFlClosed: Boolean? = null,
    @SerialName("window_fr_closed") val windowFrClosed: Boolean? = null,
    @SerialName("window_rl_closed") val windowRlClosed: Boolean? = null,
    @SerialName("window_rr_closed") val windowRrClosed: Boolean? = null,
    @SerialName("window_rear_closed") val windowRearClosed: Boolean? = null,
    @SerialName("ota_current_version") val otaCurrentVersion: String? = null,
    @SerialName("ota_available_version") val otaAvailableVersion: String? = null,
    @SerialName("ota_status") val otaStatus: String? = null,
    @SerialName("field_availability") val fieldAvailability: Map<String, VehicleStatusFieldAvailability> = emptyMap(),
) {
    val effectiveTimestamp: String? get() = lastUpdated ?: lastEventAt ?: timestamp
    val effectiveRangeMiles: Double? get() = rangeMiles ?: distanceToEmpty
    val effectiveOdometerMiles: Double? get() = odometerMiles ?: odometer
    val effectiveSpeedMph: Double? get() = speedMph ?: speed
    val effectiveGear: String? get() = gearStatus ?: gear
    val resolvedLocation: GpsLocation?
        get() = when {
            latitude != null && longitude != null -> GpsLocation(lat = latitude, lng = longitude, altitude = altitudeM)
            location?.resolvedLat != null && location.resolvedLng != null -> location
            else -> null
        }

    val isPluggedIn: Boolean
        get() = chargerStatus?.lowercase()?.let { it.contains("connected") || it.contains("charging") } == true ||
            chargerState?.lowercase()?.let { it.contains("charging") || it.contains("connected") || it.contains("done") } == true

    val isCharging: Boolean
        get() = powerState == "charging" ||
            chargerState?.lowercase() == "charging" ||
            chargerStatus == "chrgr_sts_connected_charging" ||
            (chargePowerKw ?: 0.0) > 0.2

    val isDriving: Boolean
        get() {
            val gearNorm = effectiveGear?.trim()?.uppercase().orEmpty()
            val moving = (effectiveSpeedMph ?: 0.0) > 0.5
            val activeGear = gearNorm in setOf("D", "DRIVE", "R", "REVERSE", "N", "NEUTRAL")
            return moving || activeGear || powerState?.equals("go", ignoreCase = true) == true
        }

    val isChargePortOpen: Boolean?
        get() = jsonElementBoolean(chargePortOpen)

    val isDefrostActive: Boolean?
        get() = jsonElementBoolean(defrostActive) ?: run {
            val raw = (defrostActive as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()
                ?: return@run null
            when {
                raw.isEmpty() || raw in setOf("unknown", "unavailable", "null") -> null
                raw in setOf("off", "none", "inactive", "false", "0", "disabled") -> false
                else -> true
            }
        }

    val isPetModeActive: Boolean?
        get() = jsonElementBoolean(petModeActive)

    val isPreconditioningActive: Boolean
        get() = cabinPreconStatus?.trim()?.lowercase()?.let {
            it.isNotEmpty() &&
                it !in setOf("off", "none", "inactive", "false", "unavailable", "unknown", "idle", "undefined")
        } == true

    /**
     * Human-friendly label for active cabin preconditioning / climate mode, avoiding raw
     * telemetry enum phrasing such as "User Selected".
     */
    val resolvedPreconditioningLabel: String?
        get() {
            if (!isPreconditioningActive) return null
            val rawType = cabinPreconType?.trim()?.lowercase().orEmpty()
            val rawStatus = cabinPreconStatus?.trim()?.lowercase().orEmpty()
            return when {
                rawType == "user_selected" || rawStatus == "user_selected" -> "Climate: Manual"
                rawType.contains("sched") || rawStatus.contains("sched") -> "Scheduled Climate"
                rawType.contains("fast") || rawType.contains("charge") || rawType.contains("batt") -> "Battery Preconditioning"
                rawType.isNotEmpty() && rawType !in setOf("undefined", "unknown", "none", "off") ->
                    "Climate: ${cabinPreconType.humanizeTelemetry()}"
                rawStatus in setOf("on", "active", "running", "true", "preconditioning") -> "Preconditioning"
                else -> "Climate: ${cabinPreconStatus.humanizeTelemetry()}"
            }
        }

    val openDoorLabels: List<String>
        get() = listOfNotNull(
            "Front Left".takeIf { doorFrontLeftClosed == false },
            "Front Right".takeIf { doorFrontRightClosed == false },
            "Rear Left".takeIf { doorRearLeftClosed == false },
            "Rear Right".takeIf { doorRearRightClosed == false },
        )

    val allDoorsClosed: Boolean?
        get() {
            val known = listOfNotNull(doorFrontLeftClosed, doorFrontRightClosed, doorRearLeftClosed, doorRearRightClosed)
            return if (known.isEmpty()) null else known.all { it }
        }

    val openWindowLabels: List<String>
        get() = listOfNotNull(
            "Front Left".takeIf { windowFlClosed == false },
            "Front Right".takeIf { windowFrClosed == false },
            "Rear Left".takeIf { windowRlClosed == false },
            "Rear Right".takeIf { windowRrClosed == false },
            "Rear".takeIf { windowRearClosed == false },
        )

    val allWindowsClosed: Boolean?
        get() {
            val known = listOfNotNull(windowFlClosed, windowFrClosed, windowRlClosed, windowRrClosed, windowRearClosed)
            return if (known.isEmpty()) null else known.all { it }
        }

    val anySeatClimateActive: Boolean
        get() = listOfNotNull(
            steeringWheelHeat,
            seatFlHeat,
            seatFrHeat,
            seatRlHeat,
            seatRrHeat,
            seatFlVent,
            seatFrVent,
        ).any { it > 0 }

    fun jsonElementBoolean(el: JsonElement?): Boolean? {
        val prim = el as? JsonPrimitive ?: return null
        prim.booleanOrNull?.let { return it }
        return when (prim.contentOrNull?.trim()?.lowercase()) {
            "true", "open", "on", "active", "yes", "1" -> true
            "false", "closed", "off", "inactive", "none", "no", "0" -> false
            else -> null
        }
    }

    fun jsonElementLabel(el: JsonElement?, trueLabel: String = "Active", falseLabel: String = "Off"): String {
        val prim = el as? JsonPrimitive ?: return "Unavailable"
        prim.booleanOrNull?.let { return if (it) trueLabel else falseLabel }
        return prim.contentOrNull?.takeIf { it.isNotBlank() }?.humanizeTelemetry() ?: "Unavailable"
    }

    fun mergeDelta(patch: VehicleStatus): VehicleStatus = VehicleStatus(
        vehicleId = patch.vehicleId ?: vehicleId,
        timestamp = patch.timestamp ?: timestamp,
        lastUpdated = patch.lastUpdated ?: lastUpdated,
        lastEventAt = patch.lastEventAt ?: lastEventAt,
        isOnline = patch.isOnline ?: isOnline,
        powerState = patch.powerState ?: powerState,
        workerHealth = patch.workerHealth ?: workerHealth,
        collectionPaused = patch.collectionPaused ?: collectionPaused,
        needsReauth = patch.needsReauth ?: needsReauth,
        authState = patch.authState ?: authState,
        renewalState = patch.renewalState ?: renewalState,
        telemetryStale = patch.telemetryStale ?: telemetryStale,
        telemetryStaleReason = patch.telemetryStaleReason ?: telemetryStaleReason,
        batteryLevel = patch.batteryLevel ?: batteryLevel,
        batteryLimit = patch.batteryLimit ?: batteryLimit,
        rangeMiles = patch.rangeMiles ?: rangeMiles,
        distanceToEmpty = patch.distanceToEmpty ?: distanceToEmpty,
        chargerState = patch.chargerState ?: chargerState,
        chargerStatus = patch.chargerStatus ?: chargerStatus,
        chargerDerateActive = patch.chargerDerateActive ?: chargerDerateActive,
        timeToEndOfChargeMin = patch.timeToEndOfChargeMin ?: timeToEndOfChargeMin,
        chargePortOpen = patch.chargePortOpen ?: chargePortOpen,
        chargePowerKw = patch.chargePowerKw ?: chargePowerKw,
        driveMode = patch.driveMode ?: driveMode,
        gear = patch.gear ?: gear,
        gearStatus = patch.gearStatus ?: gearStatus,
        speedMph = patch.speedMph ?: speedMph,
        speed = patch.speed ?: speed,
        headingDeg = patch.headingDeg ?: headingDeg,
        facingDeg = patch.facingDeg ?: facingDeg,
        odometerMiles = patch.odometerMiles ?: odometerMiles,
        odometer = patch.odometer ?: odometer,
        latitude = patch.latitude ?: latitude,
        longitude = patch.longitude ?: longitude,
        altitudeM = patch.altitudeM ?: altitudeM,
        location = patch.location ?: location,
        cabinTempC = patch.cabinTempC ?: cabinTempC,
        outsideTempC = patch.outsideTempC ?: outsideTempC,
        driverTempC = patch.driverTempC ?: driverTempC,
        cabinPreconStatus = patch.cabinPreconStatus ?: cabinPreconStatus,
        cabinPreconType = patch.cabinPreconType ?: cabinPreconType,
        defrostActive = patch.defrostActive ?: defrostActive,
        petModeActive = patch.petModeActive ?: petModeActive,
        petModeTempOk = patch.petModeTempOk ?: petModeTempOk,
        steeringWheelHeat = patch.steeringWheelHeat ?: steeringWheelHeat,
        seatFlHeat = patch.seatFlHeat ?: seatFlHeat,
        seatFrHeat = patch.seatFrHeat ?: seatFrHeat,
        seatRlHeat = patch.seatRlHeat ?: seatRlHeat,
        seatRrHeat = patch.seatRrHeat ?: seatRrHeat,
        seatFlVent = patch.seatFlVent ?: seatFlVent,
        seatFrVent = patch.seatFrVent ?: seatFrVent,
        gearGuardVideoStatus = patch.gearGuardVideoStatus ?: gearGuardVideoStatus,
        gearGuardLocked = patch.gearGuardLocked ?: gearGuardLocked,
        alarmActive = patch.alarmActive ?: alarmActive,
        serviceMode = patch.serviceMode ?: serviceMode,
        brakeFluidLow = patch.brakeFluidLow ?: brakeFluidLow,
        wiperFluidLow = patch.wiperFluidLow ?: wiperFluidLow,
        twelveVoltHealth = patch.twelveVoltHealth ?: twelveVoltHealth,
        hvThermalEvent = patch.hvThermalEvent ?: hvThermalEvent,
        tireFlPsi = patch.tireFlPsi ?: tireFlPsi,
        tireFrPsi = patch.tireFrPsi ?: tireFrPsi,
        tireRlPsi = patch.tireRlPsi ?: tireRlPsi,
        tireRrPsi = patch.tireRrPsi ?: tireRrPsi,
        tireFlStatus = patch.tireFlStatus ?: tireFlStatus,
        tireFrStatus = patch.tireFrStatus ?: tireFrStatus,
        tireRlStatus = patch.tireRlStatus ?: tireRlStatus,
        tireRrStatus = patch.tireRrStatus ?: tireRrStatus,
        doorsLocked = patch.doorsLocked ?: doorsLocked,
        openClosures = patch.openClosures ?: openClosures,
        doorFrontLeftLocked = patch.doorFrontLeftLocked ?: doorFrontLeftLocked,
        doorFrontRightLocked = patch.doorFrontRightLocked ?: doorFrontRightLocked,
        doorRearLeftLocked = patch.doorRearLeftLocked ?: doorRearLeftLocked,
        doorRearRightLocked = patch.doorRearRightLocked ?: doorRearRightLocked,
        doorFrontLeftClosed = patch.doorFrontLeftClosed ?: doorFrontLeftClosed,
        doorFrontRightClosed = patch.doorFrontRightClosed ?: doorFrontRightClosed,
        doorRearLeftClosed = patch.doorRearLeftClosed ?: doorRearLeftClosed,
        doorRearRightClosed = patch.doorRearRightClosed ?: doorRearRightClosed,
        closureFrunkClosed = patch.closureFrunkClosed ?: closureFrunkClosed,
        closureFrunkLocked = patch.closureFrunkLocked ?: closureFrunkLocked,
        closureTailgateClosed = patch.closureTailgateClosed ?: closureTailgateClosed,
        closureTailgateLocked = patch.closureTailgateLocked ?: closureTailgateLocked,
        closureLiftgateClosed = patch.closureLiftgateClosed ?: closureLiftgateClosed,
        closureLiftgateLocked = patch.closureLiftgateLocked ?: closureLiftgateLocked,
        tonneauClosed = patch.tonneauClosed ?: tonneauClosed,
        tonneauLocked = patch.tonneauLocked ?: tonneauLocked,
        sideBinLeftClosed = patch.sideBinLeftClosed ?: sideBinLeftClosed,
        sideBinLeftLocked = patch.sideBinLeftLocked ?: sideBinLeftLocked,
        sideBinRightClosed = patch.sideBinRightClosed ?: sideBinRightClosed,
        sideBinRightLocked = patch.sideBinRightLocked ?: sideBinRightLocked,
        windowFlClosed = patch.windowFlClosed ?: windowFlClosed,
        windowFrClosed = patch.windowFrClosed ?: windowFrClosed,
        windowRlClosed = patch.windowRlClosed ?: windowRlClosed,
        windowRrClosed = patch.windowRrClosed ?: windowRrClosed,
        windowRearClosed = patch.windowRearClosed ?: windowRearClosed,
        otaCurrentVersion = patch.otaCurrentVersion ?: otaCurrentVersion,
        otaAvailableVersion = patch.otaAvailableVersion ?: otaAvailableVersion,
        otaStatus = patch.otaStatus ?: otaStatus,
        fieldAvailability = if (patch.fieldAvailability.isNotEmpty()) {
            fieldAvailability + patch.fieldAvailability
        } else {
            fieldAvailability
        },
    )
}

@Serializable
data class LiveNavigationStop(
    val kind: String = "place",
    val name: String? = null,
    val latitude: Double,
    val longitude: Double,
    @SerialName("arrival_at") val arrivalAt: String? = null,
)

@Serializable
data class LiveNavigationRoute(
    val id: String? = null,
    val polylines: List<String> = emptyList(),
    @SerialName("polyline_precision") val polylinePrecision: Int = 5,
    val stops: List<LiveNavigationStop> = emptyList(),
)

@Serializable
data class LiveNavigationState(
    val active: Boolean = false,
    @SerialName("route_id") val routeId: String? = null,
    @SerialName("destination_eta") val destinationEta: String? = null,
    val route: LiveNavigationRoute? = null,
)

@Serializable
data class LiveWebSocketEnvelope(
    val type: String,
    val ts: String? = null,
    val data: VehicleStatus? = null,
    val navigation: LiveNavigationState? = null,
)

@Serializable
data class RivianConnectRequest(
    val email: String,
    val password: String,
)

@Serializable
data class RivianConnectOtpRequest(
    @SerialName("challenge_id") val challengeId: String,
    @SerialName("otp_code") val otpCode: String,
)

@Serializable
data class RefreshVehicleCredentialsRequest(
    @SerialName("rivian_vehicle_id") val rivianVehicleId: String? = null,
)

@Serializable
data class RivianDiscoveredVehicle(
    val id: String = "",
    @SerialName("rivian_vehicle_id") val rivianVehicleIdLegacy: String? = null,
    val name: String? = null,
    val model: String? = null,
    @SerialName("model_year") val modelYear: Int? = null,
    val year: Int? = null,
    val vin: String? = null,
    val trim: String? = null,
) {
    val resolvedRivianId: String get() = id.ifBlank { rivianVehicleIdLegacy.orEmpty() }
    val resolvedYear: Int? get() = modelYear ?: year
}

@Serializable
data class RivianConnectResponse(
    val status: String? = null,
    @SerialName("requires_otp") val requiresOtp: Boolean = false,
    @SerialName("otp_required") val otpRequiredLegacy: Boolean = false,
    @SerialName("challenge_id") val challengeId: String? = null,
    val vehicles: List<RivianDiscoveredVehicle> = emptyList(),
    @SerialName("vehicle_id") val vehicleId: String? = null,
) {
    val needsOtp: Boolean get() = requiresOtp || otpRequiredLegacy
}

@Serializable
data class AddVehicleRequest(
    @SerialName("rivian_vehicle_id") val rivianVehicleId: String,
    val name: String? = null,
    val trim: String? = null,
)

@Serializable
data class VehicleHealthVehicleInfo(
    val name: String? = null,
    val model: String? = null,
    val trim: String? = null,
    val vin: String? = null,
)

@Serializable
data class VehicleHealthRuntime(
    @SerialName("is_online") val isOnline: Boolean? = null,
    @SerialName("last_event_at") val lastEventAt: String? = null,
    @SerialName("worker_health") val workerHealth: String? = null,
    @SerialName("worker_health_msg") val workerHealthMsg: String? = null,
    @SerialName("auth_state") val authState: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class VehicleHealthLatest(
    val ts: String? = null,
    @SerialName("twelve_volt_health") val twelveVoltHealth: String? = null,
    @SerialName("hv_thermal_event") val hvThermalEvent: String? = null,
    @SerialName("ota_current_version") val otaCurrentVersion: String? = null,
    @SerialName("ota_available_version") val otaAvailableVersion: String? = null,
    @SerialName("ota_status") val otaStatus: String? = null,
    @SerialName("is_online") val isOnline: Boolean? = null,
)

@Serializable
data class ExtendedCollectorInfo(
    val status: String? = null,
    val running: Boolean = false,
    @SerialName("last_event_at") val lastEventAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class ExtendedParallaxInfo(
    val status: String? = null,
    @SerialName("last_vehicle_reported_at") val lastVehicleReportedAt: String? = null,
    @SerialName("last_frame_at") val lastFrameAt: String? = null,
)

@Serializable
data class ExtendedNetworkInfo(
    @SerialName("wifi_connected") val wifiConnected: Boolean? = null,
    @SerialName("wifi_rssi_dbm") val wifiRssiDbm: Int? = null,
    @SerialName("wifi_link_speed_mbps") val wifiLinkSpeedMbps: Double? = null,
    @SerialName("wifi_frequency_mhz") val wifiFrequencyMhz: Int? = null,
    @SerialName("wifi_channel_width_mhz") val wifiChannelWidthMhz: Int? = null,
    @SerialName("cellular_access_technology") val cellularAccessTechnology: String? = null,
    @SerialName("cellular_signal_dbm") val cellularSignalDbm: Int? = null,
)

@Serializable
data class ExtendedEfficiencyInfo(
    @SerialName("reference_wh_per_km") val referenceWhPerKm: Double? = null,
    @SerialName("learned_wh_per_km") val learnedWhPerKm: Double? = null,
)

@Serializable
data class ExtendedMassInfo(
    @SerialName("estimated_mass_kg") val estimatedMassKg: Double? = null,
)

@Serializable
data class ExtendedColdWeatherInfo(
    @SerialName("available_soc_pct") val availableSocPct: Double? = null,
    @SerialName("cold_limited_soc_pct") val coldLimitedSocPct: Double? = null,
    @SerialName("cold_range_impact_km") val coldRangeImpactKm: Double? = null,
)

@Serializable
data class ExtendedHealthTelemetry(
    val collector: ExtendedCollectorInfo? = null,
    val parallax: ExtendedParallaxInfo? = null,
    val network: ExtendedNetworkInfo? = null,
    val efficiency: ExtendedEfficiencyInfo? = null,
    val mass: ExtendedMassInfo? = null,
    @SerialName("cold_weather") val coldWeather: ExtendedColdWeatherInfo? = null,
)

@Serializable
data class FirmwareHistoryEntry(
    val version: String? = null,
    @SerialName("installed_at") val installedAt: String? = null,
    @SerialName("observed_until") val observedUntil: String? = null,
    @SerialName("first_seen_at") val firstSeenAt: String? = null,
)

@Serializable
data class VehicleHealthTires(
    val ts: String? = null,
    @SerialName("tire_fl_psi") val tireFlPsi: Double? = null,
    @SerialName("tire_fr_psi") val tireFrPsi: Double? = null,
    @SerialName("tire_rl_psi") val tireRlPsi: Double? = null,
    @SerialName("tire_rr_psi") val tireRrPsi: Double? = null,
    @SerialName("tire_fl_status") val tireFlStatus: String? = null,
    @SerialName("tire_fr_status") val tireFrStatus: String? = null,
    @SerialName("tire_rl_status") val tireRlStatus: String? = null,
    @SerialName("tire_rr_status") val tireRrStatus: String? = null,
)

@Serializable
data class VehicleHealthClosures(
    val ts: String? = null,
    @SerialName("closure_frunk_closed") val closureFrunkClosed: Boolean? = null,
    @SerialName("closure_liftgate_closed") val closureLiftgateClosed: Boolean? = null,
    @SerialName("closure_tailgate_closed") val closureTailgateClosed: Boolean? = null,
    @SerialName("door_front_left_closed") val doorFrontLeftClosed: Boolean? = null,
    @SerialName("door_front_right_closed") val doorFrontRightClosed: Boolean? = null,
    @SerialName("door_rear_left_closed") val doorRearLeftClosed: Boolean? = null,
    @SerialName("door_rear_right_closed") val doorRearRightClosed: Boolean? = null,
)

@Serializable
data class VehicleHealthResponse(
    @SerialName("vehicle_id") val vehicleId: String? = null,
    val vehicle: VehicleHealthVehicleInfo? = null,
    @SerialName("generated_at") val generatedAt: String? = null,
    val runtime: VehicleHealthRuntime? = null,
    val latest: VehicleHealthLatest? = null,
    val tires: VehicleHealthTires? = null,
    val closures: VehicleHealthClosures? = null,
    @SerialName("current_software_version") val currentSoftwareVersion: String? = null,
    @SerialName("ota_release_notes_url") val otaReleaseNotesUrl: String? = null,
    @SerialName("thermal_events_30d") val thermalEvents30d: Int = 0,
    @SerialName("software_history") val softwareHistory: List<FirmwareHistoryEntry> = emptyList(),
    @SerialName("extended_telemetry") val extendedTelemetry: ExtendedHealthTelemetry? = null,
)
