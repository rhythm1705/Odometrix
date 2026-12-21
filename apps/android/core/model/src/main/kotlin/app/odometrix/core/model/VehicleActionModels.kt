package app.odometrix.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject

@Serializable
data class VehicleActionDescriptor(
    val action: String,
    val label: String,
    val category: String,
    val tier: String,
    val supported: Boolean,
    val available: Boolean,
    @SerialName("unavailable_reason") val unavailableReason: String? = null,
    @SerialName("requires_confirmation") val requiresConfirmation: Boolean = false,
)

@Serializable
data class VehicleActionCapabilities(
    @SerialName("vehicle_id") val vehicleId: String,
    val provider: String,
    val model: String? = null,
    val transport: String,
    @SerialName("phone_key_paired") val phoneKeyPaired: Boolean,
    @SerialName("phone_key_state") val phoneKeyState: String? = null,
    val actions: List<VehicleActionDescriptor> = emptyList(),
)

@Serializable
data class ExecuteVehicleActionRequest(
    val action: String,
    val params: JsonObject = buildJsonObject {},
)

@Serializable
data class VehicleCommandExecution(
    val id: String,
    @SerialName("vehicle_id") val vehicleId: String,
    @SerialName("user_id") val userId: String,
    val action: String,
    @SerialName("params_json") val paramsJson: JsonObject = buildJsonObject {},
    val transport: String,
    @SerialName("rivian_command_id") val rivianCommandId: String? = null,
    val status: String,
    @SerialName("error_message") val errorMessage: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("completed_at") val completedAt: String? = null,
)

@Serializable
data class RivianPhoneKeyStatus(
    @SerialName("vehicle_id") val vehicleId: String,
    val enrolled: Boolean,
    val paired: Boolean,
    @SerialName("enrollment_state") val enrollmentState: String? = null,
    @SerialName("phone_id") val phoneId: String? = null,
    @SerialName("vas_vehicle_id") val vasVehicleId: String? = null,
    @SerialName("public_key_pem") val publicKeyPem: String? = null,
    @SerialName("enrolled_at") val enrolledAt: String? = null,
    @SerialName("paired_at") val pairedAt: String? = null,
)

@Serializable
data class WearAuthSyncPayload(
    val serverId: String,
    val serverLabel: String,
    val serverUrl: String,
    val accessToken: String? = null,
    val accessTokenExpiresAtMs: Long = 0L,
    val refreshToken: String? = null,
    val userId: String? = null,
    val defaultVehicleId: String? = null,
)

@Serializable
data class WearRpcRequest(
    val method: String,
    val vehicleId: String? = null,
    val action: String? = null,
    val paramsJson: String? = null,
)

@Serializable
data class WearRpcSnapshotPayload(
    val vehicles: List<VehicleSummary> = emptyList(),
    val selectedVehicle: VehicleSummary? = null,
    val status: VehicleStatus? = null,
    val capabilities: VehicleActionCapabilities? = null,
)

@Serializable
data class WearRpcResponse(
    val ok: Boolean,
    val payloadJson: String? = null,
    val error: String? = null,
)

@Serializable
data class WearLiveActivityPayload(
    val active: Boolean,
    val mode: String = "",
    val title: String = "",
    val subtitle: String = "",
    val progressPct: Int? = null,
    val vehicleId: String? = null,
)
