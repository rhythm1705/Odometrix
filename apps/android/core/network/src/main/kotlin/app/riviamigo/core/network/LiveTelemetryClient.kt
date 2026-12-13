package app.riviamigo.core.network

import app.riviamigo.core.model.LiveNavigationState
import app.riviamigo.core.model.LiveWebSocketEnvelope
import app.riviamigo.core.model.VehicleStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import kotlin.math.min

enum class LiveConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    FORBIDDEN_EVICTED,
}

class LiveTelemetryClient(
    private val okHttpClientProvider: () -> OkHttpClient,
    private val sessionStore: AuthSessionStore,
    private val refreshCoordinator: RiviamigoRefreshCoordinator,
    private val json: Json,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeWebSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var livenessJob: Job? = null
    private var navGraceJob: Job? = null
    private var activeVehicleId: String? = null
    private var backoffMs: Long = 1_000L
    @Volatile private var lastMessageAtMs: Long = 0L

    private val _connectionState = MutableStateFlow(LiveConnectionState.DISCONNECTED)
    val connectionState: StateFlow<LiveConnectionState> = _connectionState.asStateFlow()

    private val _status = MutableStateFlow<VehicleStatus?>(null)
    val status: StateFlow<VehicleStatus?> = _status.asStateFlow()

    private val _navigation = MutableStateFlow(LiveNavigationState(active = false))
    val navigation: StateFlow<LiveNavigationState> = _navigation.asStateFlow()

    fun seedFromRest(snapshot: VehicleStatus) {
        val current = _status.value
        if (current == null || (snapshot.effectiveTimestamp ?: "") >= (current.effectiveTimestamp ?: "")) {
            _status.value = current?.mergeDelta(snapshot) ?: snapshot
        }
    }

    fun connect(vehicleId: String) {
        if (activeVehicleId == vehicleId && _connectionState.value == LiveConnectionState.CONNECTED) {
            return
        }
        disconnect()
        activeVehicleId = vehicleId
        backoffMs = 1_000L
        openSocket(vehicleId)
    }

    fun disconnect() {
        reconnectJob?.cancel()
        livenessJob?.cancel()
        activeWebSocket?.close(1000, "Client disconnected")
        activeWebSocket = null
        activeVehicleId = null
        _connectionState.value = LiveConnectionState.DISCONNECTED
    }

    fun reconnectNow() {
        val vid = activeVehicleId ?: return
        backoffMs = 1_000L
        reconnectJob?.cancel()
        activeWebSocket?.cancel()
        openSocket(vid)
    }

    private fun openSocket(vehicleId: String) {
        val auth = sessionStore.state.value
        val baseUrl = auth.activeServer?.baseUrl?.trimEnd('/') ?: return
        val jwt = auth.accessToken ?: return
        val wsBase = when {
            baseUrl.startsWith("https://") -> "wss://${baseUrl.removePrefix("https://")}"
            baseUrl.startsWith("http://") -> "ws://${baseUrl.removePrefix("http://")}"
            else -> "wss://$baseUrl"
        }
        val request = Request.Builder()
            .url("$wsBase/v1/vehicles/live?vehicle_id=$vehicleId")
            // Riviamigo API negotiates "bearer" while extracting JWT from "bearer.<jwt>"
            .header("Sec-WebSocket-Protocol", "bearer, bearer.$jwt")
            .build()

        _connectionState.value = if (backoffMs > 1_000L) {
            LiveConnectionState.RECONNECTING
        } else {
            LiveConnectionState.CONNECTING
        }

        activeWebSocket = okHttpClientProvider().newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    backoffMs = 1_000L
                    lastMessageAtMs = System.currentTimeMillis()
                    _connectionState.value = LiveConnectionState.CONNECTED
                    navGraceJob?.cancel()
                    webSocket.send("""{"type":"probe"}""")
                    startLivenessWatchdog(vehicleId)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    lastMessageAtMs = System.currentTimeMillis()
                    val envelope = runCatching {
                        json.decodeFromString<LiveWebSocketEnvelope>(text)
                    }.getOrNull() ?: return

                    when (envelope.type) {
                        "status" -> envelope.data?.let { delta ->
                            _status.value = _status.value?.mergeDelta(delta) ?: delta
                        }
                        "navigation" -> envelope.navigation?.let { nav ->
                            val prev = _navigation.value
                            _navigation.value = if (nav.active && nav.route == null && prev.route != null) {
                                nav.copy(route = prev.route)
                            } else {
                                nav
                            }
                        }
                        "keepalive" -> Unit
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, reason)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    handleDisconnect(vehicleId, code)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    handleDisconnect(vehicleId, response?.code ?: 1006)
                }
            },
        )
    }

    private fun startLivenessWatchdog(vehicleId: String) {
        livenessJob?.cancel()
        livenessJob = scope.launch {
            while (isActive) {
                delay(30_000L)
                val silentMs = System.currentTimeMillis() - lastMessageAtMs
                if (silentMs >= 90_000L) {
                    activeWebSocket?.cancel()
                    scheduleReconnect(vehicleId, refreshFirst = false)
                    break
                }
                activeWebSocket?.send("""{"type":"probe"}""")
            }
        }
    }

    private fun handleDisconnect(vehicleId: String, closeCode: Int) {
        livenessJob?.cancel()
        if (activeVehicleId != vehicleId) return

        // Retain navigation route for 60s grace period after disconnect (per branding contract)
        navGraceJob?.cancel()
        navGraceJob = scope.launch {
            delay(60_000L)
            if (_connectionState.value != LiveConnectionState.CONNECTED) {
                _navigation.value = LiveNavigationState(active = false)
            }
        }

        when (closeCode) {
            4403 -> {
                _connectionState.value = LiveConnectionState.FORBIDDEN_EVICTED
                _status.value = null
            }
            4401, 401 -> {
                _connectionState.value = LiveConnectionState.RECONNECTING
                scheduleReconnect(vehicleId, refreshFirst = true)
            }
            else -> {
                _connectionState.value = LiveConnectionState.RECONNECTING
                scheduleReconnect(vehicleId, refreshFirst = false)
            }
        }
    }

    private fun scheduleReconnect(vehicleId: String, refreshFirst: Boolean) {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            if (refreshFirst) {
                refreshCoordinator.refreshAccessToken(sessionStore.state.value.accessToken)
            } else {
                delay(backoffMs)
                backoffMs = min(backoffMs * 2L, 60_000L)
            }
            if (activeVehicleId == vehicleId && isActive) {
                openSocket(vehicleId)
            }
        }
    }
}
