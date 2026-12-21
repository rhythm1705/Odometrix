package app.odometrix.wear.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.odometrix.core.model.ExecuteVehicleActionRequest
import app.odometrix.core.model.VehicleActionCapabilities
import app.odometrix.core.model.VehicleActionDescriptor
import app.odometrix.core.model.VehicleStatus
import app.odometrix.core.model.VehicleSummary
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

    private val _uiState = MutableStateFlow(WearUiState())
    val uiState: StateFlow<WearUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching { sessionStore.hydrate() }
            sessionStore.state.collect { auth ->
                val signedIn = !auth.accessToken.isNullOrBlank() && auth.activeServer != null
                _uiState.update { it.copy(isSignedIn = signedIn) }
                if (signedIn && _uiState.value.vehicles.isEmpty() && !_uiState.value.isLoading) {
                    refresh()
                }
            }
        }
    }

    fun requestPhoneSync() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingAuth = true, feedbackMessage = null, feedbackIsError = false) }
            syncClient.requestSyncFromPhone()
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isSyncingAuth = false,
                            feedbackMessage = "Sync requested from phone",
                            feedbackIsError = false,
                        )
                    }
                }
                .onFailure { error ->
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
            runCatching {
                val list = apiClient.listVehicles().vehicles
                val preferredId = _uiState.value.selectedVehicle?.id
                    ?: sessionStore.state.value.defaultVehicleId
                val selected = list.firstOrNull { it.id == preferredId }
                    ?: list.firstOrNull { it.isDefault }
                    ?: list.firstOrNull()
                if (selected != null) {
                    val status = apiClient.getVehicleStatus(selected.id)
                    val caps = runCatching { apiClient.getVehicleActions(selected.id) }.getOrNull()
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
                    Triple(list, selected, Pair(status, caps))
                } else {
                    Triple(list, null, Pair(null, null))
                }
            }.onSuccess { (list, selected, data) ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        vehicles = list,
                        selectedVehicle = selected,
                        status = data.first,
                        capabilities = data.second,
                    )
                }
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
