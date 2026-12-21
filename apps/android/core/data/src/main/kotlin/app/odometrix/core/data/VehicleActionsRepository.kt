package app.odometrix.core.data

import app.odometrix.core.model.ExecuteVehicleActionRequest
import app.odometrix.core.model.RivianPhoneKeyStatus
import app.odometrix.core.model.VehicleActionCapabilities
import app.odometrix.core.model.VehicleCommandExecution
import app.odometrix.core.network.OdometrixApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VehicleActionsRepository @Inject constructor(
    private val apiClient: OdometrixApiClient,
) {
    private val _capabilitiesByVehicle = MutableStateFlow<Map<String, VehicleActionCapabilities>>(emptyMap())
    val capabilitiesByVehicle: StateFlow<Map<String, VehicleActionCapabilities>> = _capabilitiesByVehicle.asStateFlow()

    suspend fun getCapabilities(vehicleId: String): Result<VehicleActionCapabilities> = runCatching {
        val caps = apiClient.getVehicleActions(vehicleId)
        _capabilitiesByVehicle.update { it + (vehicleId to caps) }
        caps
    }

    suspend fun executeAction(
        vehicleId: String,
        action: String,
        params: JsonObject = buildJsonObject {},
    ): Result<VehicleCommandExecution> = runCatching {
        apiClient.executeVehicleAction(
            vehicleId = vehicleId,
            request = ExecuteVehicleActionRequest(action = action, params = params),
        )
    }

    suspend fun getHistory(vehicleId: String): Result<List<VehicleCommandExecution>> = runCatching {
        apiClient.getVehicleActionHistory(vehicleId)
    }

    suspend fun getPhoneKeyStatus(vehicleId: String): Result<RivianPhoneKeyStatus> = runCatching {
        apiClient.getRivianPhoneKeyStatus(vehicleId)
    }

    suspend fun enrollPhoneKey(
        vehicleId: String,
        deviceName: String = "Odometrix Android",
    ): Result<RivianPhoneKeyStatus> = runCatching {
        val status = apiClient.enrollRivianPhoneKey(vehicleId, deviceName)
        runCatching { getCapabilities(vehicleId) }
        status
    }

    suspend fun deletePhoneKey(vehicleId: String): Result<Unit> = runCatching {
        apiClient.deleteRivianPhoneKey(vehicleId)
        runCatching { getCapabilities(vehicleId) }
    }
}
