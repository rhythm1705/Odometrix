package app.odometrix.wear.sync

import android.content.Context
import app.odometrix.core.model.ServerProfile
import app.odometrix.core.model.WearAuthSyncPayload
import app.odometrix.core.model.WearRpcRequest
import app.odometrix.core.model.WearRpcResponse
import app.odometrix.core.network.AuthSessionStore
import com.google.android.gms.wearable.Wearable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WearSessionSyncClient @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionStore: AuthSessionStore,
    private val json: Json,
) {
    suspend fun applySyncPayloadJson(payloadJson: String): Boolean {
        val payload = runCatching {
            json.decodeFromString<WearAuthSyncPayload>(payloadJson)
        }.getOrNull() ?: return false
        if (payload.accessToken.isNullOrBlank()) return false

        sessionStore.update { current ->
            val profile = ServerProfile(
                id = payload.serverId,
                label = payload.serverLabel,
                baseUrl = payload.serverUrl,
            )
            val updatedServers = current.servers
                .filterNot { it.id == profile.id } + profile
            current.copy(
                activeServerId = profile.id,
                servers = updatedServers,
                accessToken = payload.accessToken,
                accessTokenExpiresAtMs = payload.accessTokenExpiresAtMs,
                refreshToken = payload.refreshToken,
                userId = payload.userId,
                defaultVehicleId = payload.defaultVehicleId ?: current.defaultVehicleId,
                explicitLogout = false,
            )
        }
        return true
    }

    suspend fun requestSyncFromPhone(): Result<Unit> = runCatching {
        val nodeClient = Wearable.getNodeClient(context)
        val messageClient = Wearable.getMessageClient(context)
        val nodes = nodeClient.connectedNodes.await()
        if (nodes.isEmpty()) {
            error("No connected phone found")
        }
        nodes.forEach { node ->
            messageClient.sendMessage(node.id, AUTH_REQUEST_PATH, ByteArray(0)).await()
        }
    }

    suspend fun sendRpc(request: WearRpcRequest): Result<WearRpcResponse> = runCatching {
        val nodeClient = Wearable.getNodeClient(context)
        val messageClient = Wearable.getMessageClient(context)
        val nodes = nodeClient.connectedNodes.await()
        val node = nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull()
            ?: error("No connected phone found")
        val payload = json.encodeToString(request).encodeToByteArray()
        val bytes = messageClient.sendRequest(node.id, RPC_PATH, payload).await()
        json.decodeFromString<WearRpcResponse>(bytes.decodeToString())
    }

    companion object {
        const val AUTH_SESSION_PATH = "/odometrix/auth/session"
        const val AUTH_REQUEST_PATH = "/odometrix/auth/request"
        const val RPC_PATH = "/odometrix/rpc"
        const val KEY_PAYLOAD_JSON = "payload_json"
    }
}
