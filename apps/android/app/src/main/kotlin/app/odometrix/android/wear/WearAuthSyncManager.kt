package app.odometrix.android.wear

import android.content.Context
import app.odometrix.core.model.WearAuthSyncPayload
import app.odometrix.core.model.WearLiveActivityPayload
import app.odometrix.core.network.AuthSessionStore
import app.odometrix.core.network.StoredAuthState
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Mirrors the phone's active Odometrix session to paired Wear OS watches
 * via the Wearable Data Layer. Safe no-op if Play Services is unavailable.
 */
@Singleton
class WearAuthSyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionStore: AuthSessionStore,
    private val json: Json,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var observing = false

    fun startObserving() {
        if (observing) return
        observing = true
        scope.launch {
            sessionStore.state
                .collect { state -> pushState(state) }
        }
    }

    suspend fun pushCurrentSession() {
        runCatching { sessionStore.hydrate() }
        pushState(sessionStore.state.value)
    }

    private suspend fun pushState(state: StoredAuthState) {
        val dataClient = runCatching { Wearable.getDataClient(context) }.getOrNull() ?: return
        val server = state.activeServer
        if (server == null || state.accessToken.isNullOrBlank()) {
            runCatching {
                dataClient.deleteDataItems(
                    android.net.Uri.Builder()
                        .scheme(com.google.android.gms.wearable.PutDataRequest.WEAR_URI_SCHEME)
                        .path(AUTH_SESSION_PATH)
                        .build(),
                ).await()
            }
            return
        }

        val payload = WearAuthSyncPayload(
            serverId = server.id,
            serverLabel = server.label,
            serverUrl = server.baseUrl,
            accessToken = state.accessToken,
            accessTokenExpiresAtMs = state.accessTokenExpiresAtMs,
            refreshToken = state.refreshToken,
            userId = state.userId,
            defaultVehicleId = state.defaultVehicleId,
        )
        val encoded = json.encodeToString(payload)
        val request = PutDataMapRequest.create(AUTH_SESSION_PATH).apply {
            dataMap.putString(KEY_PAYLOAD_JSON, encoded)
            dataMap.putLong(KEY_UPDATED_AT_MS, System.currentTimeMillis())
        }.asPutDataRequest().setUrgent()

        runCatching { dataClient.putDataItem(request).await() }
    }

    fun pushLiveActivity(payload: WearLiveActivityPayload) {
        scope.launch {
            val dataClient = runCatching { Wearable.getDataClient(context) }.getOrNull() ?: return@launch
            val encoded = json.encodeToString(payload)
            val request = PutDataMapRequest.create(LIVE_ACTIVITY_PATH).apply {
                dataMap.putString(KEY_PAYLOAD_JSON, encoded)
                dataMap.putLong(KEY_UPDATED_AT_MS, System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            runCatching { dataClient.putDataItem(request).await() }
        }
    }

    companion object {
        const val AUTH_SESSION_PATH = "/odometrix/auth/session"
        const val AUTH_REQUEST_PATH = "/odometrix/auth/request"
        const val LIVE_ACTIVITY_PATH = "/odometrix/live_activity"
        const val KEY_PAYLOAD_JSON = "payload_json"
        const val KEY_UPDATED_AT_MS = "updated_at_ms"
    }
}
