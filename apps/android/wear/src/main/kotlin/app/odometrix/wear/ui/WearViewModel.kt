package app.odometrix.wear.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.odometrix.core.model.ExecuteVehicleActionRequest
import app.odometrix.core.model.VehicleActionCapabilities
import app.odometrix.core.model.VehicleActionDescriptor
import app.odometrix.core.model.VehicleCommandExecution
import app.odometrix.core.model.VehicleStatus
import app.odometrix.core.model.VehicleSummary
import app.odometrix.core.model.WearRpcRequest
import app.odometrix.core.model.WearRpcSnapshotPayload
import app.odometrix.core.network.AuthSessionStore
import app.odometrix.core.network.OdometrixApiClient
import app.odometrix.wear.sync.WearSessionSyncClient
import app.odometrix.wear.sync.WearSnapshotStore
import app.odometrix.wear.sync.WearVehicleSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

data class WearUiState(
    val isSignedIn: Boolean = false,
    val isSyncingAuth: Boolean = false,
    val isLoading: Boolean = false,
    val vehicles: List<VehicleSummary> = emptyList(),
    val selectedVehicle: VehicleSummary? = null,
    val status: VehicleStatus? = null,
    val capabilities: VehicleActionCapabilities? = null,
    val executingAction: String? = null,
    val feedbackMessage: String? = null,
    val feedbackIsError: Boolean = false,
) {
    val orderedActions: List<VehicleActionDescriptor>
        get() = capabilities?.actions
            ?.filter { it.supported }
            ?.sortedWith(
                compareByDescending<VehicleActionDescriptor> { it.tier == "cloud" }
                    .thenByDescending { it.available }
                    .thenBy { it.label },
            )
            .orEmpty()
}

@HiltViewModel
class WearViewModel @Inject constructor(
    private val sessionStore: AuthSessionStore,
    private val apiClient: OdometrixApiClient,
    private val syncClient: WearSessionSyncClient,
    private val snapshotStore: WearSnapshotStore,
) : ViewModel() {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val _uiState = MutableStateFlow(WearUiState())
    val uiState: StateFlow<WearUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching { sessionStore.hydrate() }
            sessionStore.state.collect { auth ->
                val signedIn = !auth.accessToken.isNullOrBlank() && auth.activeServer != null
                if (signedIn) {
                    _uiState.update { it.copy(isSignedIn = true) }
                    if (_uiState.value.vehicles.isEmpty() && !_uiState.value.isLoading) {
                        refresh()
                    }
                }
            }
        }
    }

    fun requestPhoneSync() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingAuth = true, feedbackMessage = null, feedbackIsError = false) }
            // Also kick off Data Layer auth sync for standalone caching
            runCatching { syncClient.requestSyncFromPhone() }
            // Immediately pull snapshot via the phone's Tailscale connection
            val rpcResult = syncClient.sendRpc(WearRpcRequest(method = "snapshot"))
            rpcResult.onSuccess { response ->
                val payloadJson = response.payloadJson
                if (response.ok && !payloadJson.isNullOrBlank()) {
                    val snapshot = runCatching {
                        json.decodeFromString<WearRpcSnapshotPayload>(payloadJson)
                    }.getOrNull()
                    if (snapshot != null) {
                        applySnapshot(snapshot)
                        _uiState.update { it.copy(isSyncingAuth = false, isSignedIn = true) }
                        return@launch
                    }
                }
                _uiState.update {
                    it.copy(
                        isSyncingAuth = false,
                        feedbackMessage = response.error ?: "Sync failed",
                        feedbackIsError = true,
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isSyncingAuth = false,
                        feedbackMessage = error.message ?: "Could not reach phone",
                        feedbackIsError = true,
                    )
                }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, feedbackMessage = null, feedbackIsError = false) }
            val preferredId = _uiState.value.selectedVehicle?.id
                ?: sessionStore.state.value.defaultVehicleId

            // Prefer proxying through the paired phone so Tailscale-only backends work seamlessly.
            val rpcResult = syncClient.sendRpc(
                WearRpcRequest(method = "snapshot", vehicleId = preferredId),
            )
            if (rpcResult.isSuccess) {
                val response = rpcResult.getOrThrow()
                val payloadJson = response.payloadJson
                if (response.ok && !payloadJson.isNullOrBlank()) {
                    val snapshot = runCatching {
                        json.decodeFromString<WearRpcSnapshotPayload>(payloadJson)
                    }.getOrNull()
                    if (snapshot != null) {
                        applySnapshot(snapshot)
                        _uiState.update { it.copy(isLoading = false, isSignedIn = true) }
                        return@launch
                    }
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        feedbackMessage = response.error ?: "Refresh failed",
                        feedbackIsError = true,
                    )
                }
                return@launch
            }

            // Fallback to direct HTTP when standalone (no connected phone node).
            runCatching {
                val list = apiClient.listVehicles().vehicles
                val selected = list.firstOrNull { it.id == preferredId }
                    ?: list.firstOrNull { it.isDefault }
                    ?: list.firstOrNull()
                if (selected != null) {
                    val status = apiClient.getVehicleStatus(selected.id)
                    val caps = runCatching { apiClient.getVehicleActions(selected.id) }.getOrNull()
                    WearRpcSnapshotPayload(
                        vehicles = list,
                        selectedVehicle = selected,
                        status = status,
                        capabilities = caps,
                    )
                } else {
                    WearRpcSnapshotPayload(vehicles = list)
                }
            }.onSuccess { snapshot ->
                applySnapshot(snapshot)
                _uiState.update { it.copy(isLoading = false) }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        feedbackMessage = error.message ?: "Refresh failed",
                        feedbackIsError = true,
                    )
                }
            }
        }
    }

    private suspend fun applySnapshot(snapshot: WearRpcSnapshotPayload) {
        val selected = snapshot.selectedVehicle
        val status = snapshot.status
        if (selected != null && status != null) {
            snapshotStore.save(
                WearVehicleSnapshot(
                    vehicleId = selected.id,
                    name = selected.effectiveName,
                    model = selected.model,
                    batteryLevel = status.batteryLevel,
                    rangeMiles = status.rangeMiles ?: status.distanceToEmpty,
                    powerState = status.powerState,
                    chargerState = status.chargerState,
                    updatedAtMs = System.currentTimeMillis(),
                ),
            )
        }
        _uiState.update {
            it.copy(
                vehicles = snapshot.vehicles,
                selectedVehicle = selected,
                status = status,
                capabilities = snapshot.capabilities,
            )
        }
    }

    fun selectNextVehicle() {
        val list = _uiState.value.vehicles
        if (list.size <= 1) return
        val currentIdx = list.indexOfFirst { it.id == _uiState.value.selectedVehicle?.id }.coerceAtLeast(0)
        val next = list[(currentIdx + 1) % list.size]
        _uiState.update { it.copy(selectedVehicle = next) }
        refresh()
    }

    fun executeAction(action: VehicleActionDescriptor) {
        val vehicle = _uiState.value.selectedVehicle ?: return
        if (!action.available || _uiState.value.executingAction != null) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(executingAction = action.action, feedbackMessage = null, feedbackIsError = false)
            }

            // Prefer proxying through the paired phone so Tailscale-only backends work seamlessly.
            val rpcResult = syncClient.sendRpc(
                WearRpcRequest(
                    method = "execute_action",
                    vehicleId = vehicle.id,
                    action = action.action,
                ),
            )
            if (rpcResult.isSuccess) {
                val response = rpcResult.getOrThrow()
                val payloadJson = response.payloadJson
                if (response.ok && !payloadJson.isNullOrBlank()) {
                    val execution = runCatching {
                        json.decodeFromString<VehicleCommandExecution>(payloadJson)
                    }.getOrNull()
                    val isFailed = execution?.status == "failed"
                    _uiState.update {
                        it.copy(
                            executingAction = null,
                            feedbackMessage = if (isFailed) {
                                execution?.errorMessage ?: "${action.label} failed"
                            } else {
                                "${action.label} sent"
                            },
                            feedbackIsError = isFailed,
                        )
                    }
                    if (action.action == "refresh_state" && !isFailed) {
                        refresh()
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            executingAction = null,
                            feedbackMessage = response.error ?: "${action.label} failed",
                            feedbackIsError = true,
                        )
                    }
                }
                return@launch
            }

            // Fallback to direct HTTP when standalone.
            runCatching {
                apiClient.executeVehicleAction(
                    vehicleId = vehicle.id,
                    request = ExecuteVehicleActionRequest(action = action.action),
                )
            }.onSuccess { execution ->
                val isFailed = execution.status == "failed"
                _uiState.update {
                    it.copy(
                        executingAction = null,
                        feedbackMessage = if (isFailed) {
                            execution.errorMessage ?: "${action.label} failed"
                        } else {
                            "${action.label} sent"
                        },
                        feedbackIsError = isFailed,
                    )
                }
                if (action.action == "refresh_state" && !isFailed) {
                    refresh()
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        executingAction = null,
                        feedbackMessage = error.message ?: "${action.label} failed",
                        feedbackIsError = true,
                    )
                }
            }
        }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null, feedbackIsError = false) }
    }
}
