package app.odometrix.android.wear

import app.odometrix.core.model.ExecuteVehicleActionRequest
import app.odometrix.core.model.WearRpcRequest
import app.odometrix.core.model.WearRpcResponse
import app.odometrix.core.model.WearRpcSnapshotPayload
import app.odometrix.core.network.AuthSessionStore
import app.odometrix.core.network.OdometrixApiClient
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import javax.inject.Inject

@AndroidEntryPoint
class WearSyncListenerService : WearableListenerService() {

    @Inject
    lateinit var wearAuthSyncManager: WearAuthSyncManager

    @Inject
    lateinit var apiClient: OdometrixApiClient

    @Inject
    lateinit var sessionStore: AuthSessionStore

    @Inject
    lateinit var json: Json

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.path == WearAuthSyncManager.AUTH_REQUEST_PATH) {
            serviceScope.launch {
                wearAuthSyncManager.pushCurrentSession()
            }
        }
    }

    override fun onRequest(nodeId: String, path: String, data: ByteArray): Task<ByteArray>? {
        if (path != RPC_PATH) {
            return super.onRequest(nodeId, path, data)
        }
        val tcs = TaskCompletionSource<ByteArray>()
        serviceScope.launch {
            val response = handleRpc(data)
            val encoded = json.encodeToString(response).encodeToByteArray()
            tcs.setResult(encoded)
        }
        return tcs.task
    }

    private suspend fun handleRpc(data: ByteArray): WearRpcResponse = runCatching {
        runCatching { sessionStore.hydrate() }
        val auth = sessionStore.state.value
        if (auth.activeServer == null || auth.accessToken.isNullOrBlank()) {
            return WearRpcResponse(ok = false, error = "Sign in on phone first")
        }

        val request = json.decodeFromString<WearRpcRequest>(data.decodeToString())
        when (request.method) {
            "snapshot" -> {
                val vehicles = apiClient.listVehicles().vehicles
                val preferredId = request.vehicleId ?: auth.defaultVehicleId
                val selected = vehicles.firstOrNull { it.id == preferredId }
                    ?: vehicles.firstOrNull { it.isDefault }
                    ?: vehicles.firstOrNull()
                val status = selected?.let { apiClient.getVehicleStatus(it.id) }
                val caps = selected?.let { runCatching { apiClient.getVehicleActions(it.id) }.getOrNull() }
                val payload = WearRpcSnapshotPayload(
                    vehicles = vehicles,
                    selectedVehicle = selected,
                    status = status,
                    capabilities = caps,
                )
                WearRpcResponse(ok = true, payloadJson = json.encodeToString(payload))
            }

            "execute_action" -> {
                val vehicleId = request.vehicleId
                    ?: return WearRpcResponse(ok = false, error = "Missing vehicle ID")
                val action = request.action
                    ?: return WearRpcResponse(ok = false, error = "Missing action")
                val params = request.paramsJson
                    ?.takeIf { it.isNotBlank() }
                    ?.let { runCatching { json.decodeFromString<JsonObject>(it) }.getOrNull() }
                    ?: buildJsonObject {}
                val execution = apiClient.executeVehicleAction(
                    vehicleId = vehicleId,
                    request = ExecuteVehicleActionRequest(action = action, params = params),
                )
                WearRpcResponse(ok = true, payloadJson = json.encodeToString(execution))
            }

            else -> WearRpcResponse(ok = false, error = "Unsupported RPC method: ${request.method}")
        }
    }.getOrElse { error ->
        WearRpcResponse(ok = false, error = error.message ?: "Phone request failed")
    }

    companion object {
        const val RPC_PATH = "/odometrix/rpc"
    }
}
