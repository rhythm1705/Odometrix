package app.odometrix.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ProviderKind {
    @SerialName("rivian") RIVIAN,
    @SerialName("tesla") TESLA,
    @SerialName("volvo") VOLVO,
    @SerialName("ble_obd2") BLE_OBD2,
    @SerialName("ble_ebike") BLE_EBIKE,
}

@Serializable
enum class VehicleType {
    @SerialName("car") CAR,
    @SerialName("motorcycle") MOTORCYCLE,
    @SerialName("ebike") EBIKE,
}

@Serializable
enum class Powertrain {
    @SerialName("ev") EV,
    @SerialName("ice") ICE,
    @SerialName("phev") PHEV,
    @SerialName("hybrid") HYBRID,
}

@Serializable
enum class ConnectionMode {
    @SerialName("cloud") CLOUD,
    @SerialName("client_push") CLIENT_PUSH,
}

@Serializable
data class VehicleCapabilityMatrix(
    @SerialName("has_hv_battery") val hasHvBattery: Boolean = true,
    @SerialName("has_fuel_tank") val hasFuelTank: Boolean = false,
    @SerialName("has_charging") val hasCharging: Boolean = true,
    @SerialName("has_phantom_drain") val hasPhantomDrain: Boolean = true,
    @SerialName("has_tpms") val hasTpms: Boolean = true,
    @SerialName("has_closures") val hasClosures: Boolean = true,
    @SerialName("supports_live_stream") val supportsLiveStream: Boolean = true,
) {
    companion object {
        fun defaultFor(
            vehicleType: VehicleType,
            powertrain: Powertrain,
            connectionMode: ConnectionMode,
        ): VehicleCapabilityMatrix {
            val isEvLike = powertrain == Powertrain.EV || powertrain == Powertrain.PHEV
            val hasFuel = powertrain == Powertrain.ICE ||
                powertrain == Powertrain.PHEV ||
                powertrain == Powertrain.HYBRID
            val isCloudCar = vehicleType == VehicleType.CAR && connectionMode == ConnectionMode.CLOUD
            return VehicleCapabilityMatrix(
                hasHvBattery = isEvLike || powertrain == Powertrain.HYBRID,
                hasFuelTank = hasFuel,
                hasCharging = isEvLike,
                hasPhantomDrain = isEvLike && vehicleType == VehicleType.CAR,
                hasTpms = vehicleType != VehicleType.EBIKE,
                hasClosures = isCloudCar,
                supportsLiveStream = connectionMode == ConnectionMode.CLOUD,
            )
        }
    }
}

@Serializable
data class OdometrixVehicleDto(
    val id: String,
    @SerialName("display_name") val displayName: String? = null,
    val vin: String? = null,
    val provider: ProviderKind,
    @SerialName("vehicle_type") val vehicleType: VehicleType,
    val powertrain: Powertrain,
    @SerialName("connection_mode") val connectionMode: ConnectionMode,
    val capabilities: VehicleCapabilityMatrix = VehicleCapabilityMatrix(),
    @SerialName("connection_status") val connectionStatus: String? = null,
    @SerialName("last_telemetry_at") val lastTelemetryAt: String? = null,
)

@Serializable
data class CreateOdometrixVehicleRequest(
    @SerialName("display_name") val displayName: String,
    val vin: String? = null,
    val provider: ProviderKind,
    @SerialName("provider_vehicle_id") val providerVehicleId: String? = null,
    @SerialName("vehicle_type") val vehicleType: VehicleType,
    val powertrain: Powertrain,
    @SerialName("connection_mode") val connectionMode: ConnectionMode,
    val capabilities: VehicleCapabilityMatrix? = null,
)

@Serializable
data class TpmsSnapshotDto(
    @SerialName("fl_kpa") val flKpa: Double? = null,
    @SerialName("fr_kpa") val frKpa: Double? = null,
    @SerialName("rl_kpa") val rlKpa: Double? = null,
    @SerialName("rr_kpa") val rrKpa: Double? = null,
)

@Serializable
data class StatusFlagsDto(
    @SerialName("power_state") val powerState: String? = null,
    @SerialName("gear") val gear: String? = null,
    @SerialName("charger_state") val chargerState: String? = null,
    @SerialName("is_locked") val isLocked: Boolean? = null,
    @SerialName("is_plugged_in") val isPluggedIn: Boolean? = null,
)

@Serializable
data class CanonicalTelemetryFrame(
    @SerialName("vehicle_id") val vehicleId: String,
    @SerialName("recorded_at") val recordedAt: String,
    @SerialName("source_provider") val sourceProvider: ProviderKind = ProviderKind.BLE_OBD2,
    @SerialName("primary_energy_pct") val primaryEnergyPct: Double? = null,
    @SerialName("secondary_energy_pct") val secondaryEnergyPct: Double? = null,
    @SerialName("primary_range_km") val primaryRangeKm: Double? = null,
    @SerialName("energy_rate_kw") val energyRateKw: Double? = null,
    @SerialName("fuel_flow_lph") val fuelFlowLph: Double? = null,
    @SerialName("odometer_km") val odometerKm: Double? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    @SerialName("speed_mps") val speedMps: Double? = null,
    @SerialName("heading_deg") val headingDeg: Double? = null,
    @SerialName("ambient_temp_c") val ambientTempC: Double? = null,
    @SerialName("battery_12v_v") val battery12vV: Double? = null,
    val tpms: TpmsSnapshotDto? = null,
    @SerialName("status_flags") val statusFlags: StatusFlagsDto = StatusFlagsDto(),
    @SerialName("raw_extra") val rawExtra: Map<String, String> = emptyMap(),
)

@Serializable
data class TelemetryBatchRequest(
    val frames: List<CanonicalTelemetryFrame>,
)

@Serializable
data class TelemetryBatchResponse(
    @SerialName("vehicle_id") val vehicleId: String,
    @SerialName("accepted_frames") val acceptedFrames: Int = 0,
    @SerialName("persisted_frames") val persistedFrames: Int = 0,
    @SerialName("latest_recorded_at") val latestRecordedAt: String? = null,
)

@Serializable
data class EnergySessionDto(
    val id: String,
    @SerialName("vehicle_id") val vehicleId: String,
    @SerialName("session_kind") val sessionKind: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @SerialName("location_name") val locationName: String? = null,
    @SerialName("primary_energy_start_pct") val primaryEnergyStartPct: Double? = null,
    @SerialName("primary_energy_end_pct") val primaryEnergyEndPct: Double? = null,
    @SerialName("energy_added_kwh") val energyAddedKwh: Double? = null,
    @SerialName("energy_used_kwh") val energyUsedKwh: Double? = null,
    @SerialName("peak_kw") val peakKw: Double? = null,
    @SerialName("avg_kw") val avgKw: Double? = null,
    @SerialName("charger_type") val chargerType: String? = null,
    @SerialName("fuel_added_liters") val fuelAddedLiters: Double? = null,
    @SerialName("fuel_added_gallons") val fuelAddedGallons: Double? = null,
    @SerialName("fuel_grade") val fuelGrade: String? = null,
    @SerialName("odometer_km") val odometerKm: Double? = null,
    @SerialName("odometer_mi") val odometerMi: Double? = null,
    @SerialName("total_cost") val totalCost: Double? = null,
    @SerialName("currency_code") val currencyCode: String? = null,
    @SerialName("unit_system") val unitSystem: String = "imperial",
)

@Serializable
data class CreateEnergySessionRequest(
    @SerialName("session_kind") val sessionKind: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("ended_at") val endedAt: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    @SerialName("location_name") val locationName: String? = null,
    @SerialName("primary_energy_start_pct") val primaryEnergyStartPct: Double? = null,
    @SerialName("primary_energy_end_pct") val primaryEnergyEndPct: Double? = null,
    @SerialName("energy_added_kwh") val energyAddedKwh: Double? = null,
    @SerialName("energy_used_kwh") val energyUsedKwh: Double? = null,
    @SerialName("peak_kw") val peakKw: Double? = null,
    @SerialName("avg_kw") val avgKw: Double? = null,
    @SerialName("charger_type") val chargerType: String? = null,
    @SerialName("fuel_added_liters") val fuelAddedLiters: Double? = null,
    @SerialName("fuel_grade") val fuelGrade: String? = null,
    @SerialName("odometer_km") val odometerKm: Double? = null,
    @SerialName("total_cost") val totalCost: Double? = null,
    @SerialName("currency_code") val currencyCode: String? = null,
) {
    fun validate(): Result<Unit> {
        if (sessionKind != "charge" && sessionKind != "refuel") {
            return Result.failure(
                IllegalArgumentException("session_kind must be 'charge' or 'refuel'"),
            )
        }
        if (peakKw != null && avgKw != null && peakKw < avgKw) {
            return Result.failure(
                IllegalArgumentException("peak_kw must be greater than or equal to avg_kw"),
            )
        }
        return Result.success(Unit)
    }
}

data class VehicleCapabilityUiPolicy(
    val showHvBatteryCard: Boolean,
    val showFuelTankCard: Boolean,
    val showChargingTab: Boolean,
    val showRefuelAction: Boolean,
    val showPhantomDrainCard: Boolean,
    val showTpmsCard: Boolean,
    val showClosuresCard: Boolean,
    val primaryEnergyLabel: String,
    val energyTabLabel: String,
) {
    companion object {
        fun from(
            capabilities: VehicleCapabilityMatrix,
            powertrain: Powertrain,
        ): VehicleCapabilityUiPolicy {
            val showRefuel = capabilities.hasFuelTank
            val showCharging = capabilities.hasCharging
            val primaryLabel = when (powertrain) {
                Powertrain.ICE -> "Fuel"
                Powertrain.HYBRID -> "Fuel & Hybrid"
                Powertrain.PHEV -> "Battery & Fuel"
                Powertrain.EV -> "Battery"
            }
            val tabLabel = when {
                showCharging && showRefuel -> "Energy"
                showRefuel -> "Refuel"
                else -> "Charging"
            }
            return VehicleCapabilityUiPolicy(
                showHvBatteryCard = capabilities.hasHvBattery,
                showFuelTankCard = capabilities.hasFuelTank,
                showChargingTab = showCharging || showRefuel,
                showRefuelAction = showRefuel,
                showPhantomDrainCard = capabilities.hasPhantomDrain,
                showTpmsCard = capabilities.hasTpms,
                showClosuresCard = capabilities.hasClosures,
                primaryEnergyLabel = primaryLabel,
                energyTabLabel = tabLabel,
            )
        }
    }
}
