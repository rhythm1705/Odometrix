package app.odometrix.feature.dashboards

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.odometrix.core.data.VehicleActionsRepository
import app.odometrix.core.model.PlaceSearchResult
import app.odometrix.core.model.RivianPhoneKeyStatus
import app.odometrix.core.model.SavedPlace
import app.odometrix.core.model.VehicleActionCapabilities
import app.odometrix.core.model.VehicleActionDescriptor
import app.odometrix.core.model.VehicleCommandExecution
import app.odometrix.core.network.OdometrixApiClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject

data class VehicleControlsUiState(
    val vehicleId: String? = null,
    val capabilities: VehicleActionCapabilities? = null,
    val history: List<VehicleCommandExecution> = emptyList(),
    val phoneKeyStatus: RivianPhoneKeyStatus? = null,
    val savedPlaces: List<SavedPlace> = emptyList(),
    val searchResults: List<PlaceSearchResult> = emptyList(),
    val isSearchingPlaces: Boolean = false,
    val isLoading: Boolean = false,
    val executingAction: String? = null,
    val feedbackMessage: String? = null,
    val feedbackIsError: Boolean = false,
)

@HiltViewModel
class VehicleControlsViewModel @Inject constructor(
    private val actionsRepository: VehicleActionsRepository,
    private val apiClient: OdometrixApiClient,
) : ViewModel() {

    private val _uiState = MutableStateFlow(VehicleControlsUiState())
    val uiState: StateFlow<VehicleControlsUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    fun loadForVehicle(vehicleId: String, forceRefresh: Boolean = false) {
        if (!forceRefresh && _uiState.value.vehicleId == vehicleId && _uiState.value.capabilities != null) {
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(vehicleId = vehicleId, isLoading = true) }
            val caps = actionsRepository.getCapabilities(vehicleId).getOrNull()
            val history = actionsRepository.getHistory(vehicleId).getOrDefault(emptyList())
            val keyStatus = actionsRepository.getPhoneKeyStatus(vehicleId).getOrNull()
            val places = runCatching { apiClient.listPlaces().places }.getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    isLoading = false,
                    capabilities = caps,
                    history = history,
                    phoneKeyStatus = keyStatus,
                    savedPlaces = places,
                )
            }
        }
    }

    fun executeAction(
        vehicleId: String,
        action: String,
        label: String,
        params: JsonObject = buildJsonObject {},
        onComplete: (() -> Unit)? = null,
    ) {
        if (_uiState.value.executingAction != null) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(executingAction = action, feedbackMessage = null, feedbackIsError = false)
            }
            actionsRepository.executeAction(vehicleId, action, params)
                .onSuccess { execution ->
                    val failed = execution.status == "failed"
                    val updatedHistory = actionsRepository.getHistory(vehicleId)
                        .getOrDefault(_uiState.value.history)
                    _uiState.update {
                        it.copy(
                            executingAction = null,
                            history = updatedHistory,
                            feedbackMessage = if (failed) {
                                execution.errorMessage ?: "$label failed"
                            } else {
                                "$label sent"
                            },
                            feedbackIsError = failed,
                        )
                    }
                    onComplete?.invoke()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            executingAction = null,
                            feedbackMessage = error.message ?: "$label failed",
                            feedbackIsError = true,
                        )
                    }
                }
        }
    }

    fun preconditionNow(vehicleId: String, targetTempC: Double, defrost: Boolean) {
        val params = buildJsonObject {
            put("target_temp_c", targetTempC)
            put("defrost", defrost)
        }
        executeAction(vehicleId, "precondition_now", "Precondition now", params)
    }

    fun sendLocation(
        vehicleId: String,
        latitude: Double,
        longitude: Double,
        name: String? = null,
        address: String? = null,
        onSent: () -> Unit = {},
    ) {
        val params = buildJsonObject {
            put("latitude", latitude)
            put("longitude", longitude)
            if (!name.isNullOrBlank()) put("name", name)
            if (!address.isNullOrBlank()) put("address", address)
        }
        executeAction(vehicleId, "send_location", "Send location", params, onComplete = onSent)
    }

    fun searchPlaces(query: String) {
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _uiState.update { it.copy(searchResults = emptyList(), isSearchingPlaces = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            _uiState.update { it.copy(isSearchingPlaces = true) }
            val results = runCatching { apiClient.searchPlaces(trimmed) }.getOrDefault(emptyList())
            _uiState.update { it.copy(searchResults = results, isSearchingPlaces = false) }
        }
    }

    fun descriptorFor(action: String): VehicleActionDescriptor? =
        _uiState.value.capabilities?.actions?.firstOrNull { it.action == action }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null, feedbackIsError = false) }
    }
}
