package app.odometrix.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.odometrix.core.data.AppPreferencesRepository
import app.odometrix.core.data.LocalAppPreferences
import app.odometrix.core.data.OdometrixSessionRepository
import app.odometrix.core.data.TelemetryRepository
import app.odometrix.core.data.VehicleActionsRepository
import app.odometrix.core.model.RivianPhoneKeyStatus
import app.odometrix.core.model.ApiKeyRecord
import app.odometrix.core.model.AuthIdentitiesResponse
import app.odometrix.core.model.AuthenticationAdminSettings
import app.odometrix.core.model.BackupStatusResponse
import app.odometrix.core.model.ChangePasswordRequest
import app.odometrix.core.model.ChargingNetworkStat
import app.odometrix.core.model.ChartDefinitionV1
import app.odometrix.core.model.ChartRecord
import app.odometrix.core.model.CostProfile
import app.odometrix.core.model.ExternalConnectionsResponse
import app.odometrix.core.model.IngestionCaptureStatus
import app.odometrix.core.model.MaintenanceJobRecord
import app.odometrix.core.model.PlaceSearchResult
import app.odometrix.core.model.RestorePreflightResponse
import app.odometrix.core.model.SavedPlace
import app.odometrix.core.model.ThemeSelectionV2
import app.odometrix.core.model.UnitPreferences
import app.odometrix.core.model.UpdateCheckSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SettingsSection(
    val id: String,
    val title: String,
    val icon: String,
) {
    ACCOUNT("account", "Account", "users"),
    APPEARANCE("appearance", "Appearance", "palette"),
    CHARGING("charging", "Charging", "zap"),
    OWNERSHIP("ownership", "Ownership", "dollar-sign"),
    PLACES("places", "Places", "route"),
    UNITS("units", "Units & Timezone", "sliders"),
    VEHICLES("vehicles", "Vehicles & Connections", "car"),
}

@Immutable
data class SettingsUiState(
    val selectedSection: SettingsSection = SettingsSection.APPEARANCE,
    val loading: Boolean = false,
    val isRefreshing: Boolean = false,
    val saving: Boolean = false,
    val dirty: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val identities: AuthIdentitiesResponse = AuthIdentitiesResponse(),
    val apiKeys: List<ApiKeyRecord> = emptyList(),
    val newlyCreatedApiKeySecret: String? = null,
    val authAdmin: AuthenticationAdminSettings = AuthenticationAdminSettings(),
    val backupStatus: BackupStatusResponse = BackupStatusResponse(),
    val restorePreflight: RestorePreflightResponse? = null,
    val chargingNetworks: List<ChargingNetworkStat> = emptyList(),
    val charts: List<ChartRecord> = emptyList(),
    val externalConnections: ExternalConnectionsResponse = ExternalConnectionsResponse(),
    val updateCheck: UpdateCheckSettings = UpdateCheckSettings(),
    val jobs: List<MaintenanceJobRecord> = emptyList(),
    val vehicleJobs: List<MaintenanceJobRecord> = emptyList(),
    val places: List<SavedPlace> = emptyList(),
    val placeSearchResults: List<PlaceSearchResult> = emptyList(),
    val costProfiles: List<CostProfile> = emptyList(),
    val captureStatus: IngestionCaptureStatus = IngestionCaptureStatus(),
    val rawTelemetryJson: String = "",
    val stagedUnits: UnitPreferences? = null,
    val stagedTimezone: String? = null,
    val stagedMapStyle: String? = null,
    val stagedOwnershipEnabled: Boolean? = null,
    val stagedAuthAdmin: AuthenticationAdminSettings? = null,
    val phoneKeyStatus: RivianPhoneKeyStatus? = null,
    val phoneKeyBusy: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    private val vehicleActionsRepo: VehicleActionsRepository,
    val sessionRepo: OdometrixSessionRepository,
    val appPrefs: AppPreferencesRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(SettingsUiState())
    val ui: StateFlow<SettingsUiState> = _ui.asStateFlow()

    val sessionState = sessionRepo.state
    val localPrefs = appPrefs.preferences.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalAppPreferences())

    fun selectSection(section: SettingsSection) {
        _ui.update { it.copy(selectedSection = section, error = null, message = null) }
        loadSectionData(section, userRefresh = false)
    }

    fun refreshCurrentSection() {
        loadSectionData(_ui.value.selectedSection, userRefresh = true)
    }

    fun setTripGroupGapMinutes(minutes: Int) {
        viewModelScope.launch { appPrefs.setTripGroupGapMinutes(minutes) }
    }

    fun loadPhoneKeyStatus(vehicleId: String) {
        viewModelScope.launch {
            val status = vehicleActionsRepo.getPhoneKeyStatus(vehicleId).getOrNull()
            _ui.update { it.copy(phoneKeyStatus = status) }
        }
    }

    fun clearFeedback() {
        _ui.update { it.copy(error = null, message = null) }
    }

    fun enrollPhoneKey(vehicleId: String) {
        viewModelScope.launch {
            _ui.update { it.copy(phoneKeyBusy = true, error = null, message = null) }
            vehicleActionsRepo.enrollPhoneKey(vehicleId)
                .onSuccess { status ->
                    _ui.update {
                        it.copy(
                            phoneKeyBusy = false,
                            phoneKeyStatus = status,
                            message = "Phone key enrolled. Finish pairing on your vehicle's touchscreen.",
                        )
                    }
                }
                .onFailure { error ->
                    _ui.update {
                        it.copy(
                            phoneKeyBusy = false,
                            error = formatPhoneKeyError(error, "Phone key enrollment failed"),
                        )
                    }
                }
        }
    }

    fun removePhoneKey(vehicleId: String) {
        viewModelScope.launch {
            _ui.update { it.copy(phoneKeyBusy = true, error = null, message = null) }
            vehicleActionsRepo.deletePhoneKey(vehicleId)
                .onSuccess {
                    _ui.update {
                        it.copy(
                            phoneKeyBusy = false,
                            phoneKeyStatus = RivianPhoneKeyStatus(
                                vehicleId = vehicleId,
                                enrolled = false,
                                paired = false,
                            ),
                            message = "Phone key removed",
                        )
                    }
                }
                .onFailure { error ->
                    _ui.update {
                        it.copy(
                            phoneKeyBusy = false,
                            error = formatPhoneKeyError(error, "Failed to remove phone key"),
                        )
                    }
                }
        }
    }

    private fun formatPhoneKeyError(error: Throwable, fallback: String): String {
        val msg = error.message.orEmpty()
        return if (msg.contains("405") || msg.contains("404") || msg.contains("Method Not Allowed", ignoreCase = true)) {
            "This Odometrix server doesn't have Rivian vehicle actions enabled yet. Update the server to the latest build to enroll a phone key."
        } else {
            msg.ifBlank { fallback }
        }
    }

    fun loadSectionData(section: SettingsSection, userRefresh: Boolean = false) {
        val vehicleId = sessionRepo.state.value.selectedVehicle?.id
        viewModelScope.launch {
            _ui.update {
                it.copy(
                    loading = !userRefresh,
                    isRefreshing = userRefresh,
                    error = null,
                )
            }
            runCatching {
                when (section) {
                    SettingsSection.ACCOUNT -> {
                        val id = telemetryRepo.api.getIdentities()
                        _ui.update { it.copy(identities = id) }
                    }
                    SettingsSection.APPEARANCE -> Unit
                    SettingsSection.CHARGING -> if (vehicleId != null) {
                        val nets = telemetryRepo.api.getChargingNetworks(vehicleId)
                        _ui.update { it.copy(chargingNetworks = nets) }
                    }
                    SettingsSection.OWNERSHIP -> {
                        _ui.update { it.copy(stagedOwnershipEnabled = sessionRepo.state.value.preferences.ownershipEnabled) }
                    }
                    SettingsSection.PLACES -> {
                        val p = telemetryRepo.api.listPlaces().places
                        val c = telemetryRepo.api.listCostProfiles().costProfiles
                        _ui.update { it.copy(places = p, costProfiles = c) }
                    }
                    SettingsSection.UNITS -> {
                        _ui.update {
                            it.copy(
                                stagedUnits = sessionRepo.state.value.preferences.units,
                                stagedTimezone = sessionRepo.state.value.timezone,
                            )
                        }
                    }
                    SettingsSection.VEHICLES -> sessionRepo.refreshVehicles()
                }
            }.onFailure { e ->
                _ui.update { it.copy(error = e.message) }
            }
            _ui.update { it.copy(loading = false, isRefreshing = false) }
        }
    }

    // --- Staged Draft Mutations (saved via shared UnsavedChangesBar) ---

    fun stageUnits(units: UnitPreferences) = _ui.update { it.copy(stagedUnits = units, dirty = true) }
    fun stageTimezone(tz: String) = _ui.update { it.copy(stagedTimezone = tz, dirty = true) }
    fun stageMapStyle(style: String) = _ui.update { it.copy(stagedMapStyle = style, dirty = true) }
    fun stageOwnershipEnabled(enabled: Boolean) = _ui.update { it.copy(stagedOwnershipEnabled = enabled, dirty = true) }
    fun stageAuthAdmin(cfg: AuthenticationAdminSettings) = _ui.update { it.copy(stagedAuthAdmin = cfg, dirty = true) }

    fun discardStagedDraft() {
        val prefs = sessionRepo.state.value.preferences
        _ui.update {
            it.copy(
                dirty = false,
                error = null,
                stagedUnits = prefs.units,
                stagedTimezone = sessionRepo.state.value.timezone,
                stagedMapStyle = prefs.mapStyle,
                stagedOwnershipEnabled = prefs.ownershipEnabled,
                stagedAuthAdmin = it.authAdmin,
            )
        }
    }

    fun saveStagedDraft() {
        val cur = _ui.value
        viewModelScope.launch {
            _ui.update { it.copy(saving = true, error = null) }
            runCatching {
                cur.stagedUnits?.let { sessionRepo.updateUnits(it) }
                cur.stagedTimezone?.takeIf { it != sessionRepo.state.value.timezone }?.let {
                    telemetryRepo.api.updateTimezone(it)
                }
                cur.stagedMapStyle?.let { sessionRepo.updateMapStyle(it) }
                cur.stagedOwnershipEnabled?.let { sessionRepo.updateOwnershipEnabled(it) }
            }.fold(
                onSuccess = { _ui.update { it.copy(saving = false, dirty = false, message = "Settings saved") } },
                onFailure = { e -> _ui.update { it.copy(saving = false, error = e.message ?: "Save failed") } },
            )
        }
    }

    // --- One-Shot Immediate Actions ---

    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { appPrefs.setDynamicColorEnabled(enabled) }
    fun setThemeMode(mode: String) = viewModelScope.launch { sessionRepo.updateThemeMode(mode) }
    fun selectTheme(selection: ThemeSelectionV2) = viewModelScope.launch { sessionRepo.updateThemeSelection(selection) }

    fun changePassword(current: String, next: String) = viewModelScope.launch {
        runCatching { telemetryRepo.api.changePassword(ChangePasswordRequest(current, next)) }
            .onSuccess { sessionRepo.signOut() }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
    }

    fun updateNetworkPolicy(vehicleId: String, vendor: String, mode: String) = viewModelScope.launch {
        runCatching { telemetryRepo.api.updateChargingNetworkCostMode(vehicleId, vendor, mode) }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
        loadSectionData(SettingsSection.CHARGING)
    }

    fun searchPlaces(query: String) = viewModelScope.launch {
        runCatching { telemetryRepo.api.searchPlaces(query) }
            .onSuccess { results -> _ui.update { it.copy(placeSearchResults = results) } }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
    }

    fun createPlace(place: SavedPlace) = viewModelScope.launch {
        runCatching { telemetryRepo.api.createPlace(place) }
            .onSuccess { _ui.update { it.copy(message = "Place saved") } }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
        loadSectionData(SettingsSection.PLACES)
    }

    fun deletePlace(id: String) = viewModelScope.launch {
        runCatching { telemetryRepo.api.deletePlace(id) }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
        loadSectionData(SettingsSection.PLACES)
    }

    fun setDefaultVehicle(vehicleId: String) = viewModelScope.launch {
        runCatching { telemetryRepo.api.setDefaultVehicle(vehicleId) }
        sessionRepo.refreshVehicles()
    }

    fun toggleCollectionPaused(vehicleId: String, paused: Boolean) = viewModelScope.launch {
        runCatching { telemetryRepo.api.updateVehicleCollection(vehicleId, paused) }
        sessionRepo.refreshVehicles()
    }

    fun createDemoVehicle(model: String) = viewModelScope.launch {
        runCatching { telemetryRepo.api.createDemoVehicle(model) }
        sessionRepo.refreshVehicles()
    }

    fun deleteVehicle(vehicleId: String) = viewModelScope.launch {
        runCatching { telemetryRepo.api.deleteVehicle(vehicleId) }
        sessionRepo.refreshVehicles()
    }

    fun createCustomTheme(name: String, base: String, onCreated: (String) -> Unit) = viewModelScope.launch {
        runCatching { telemetryRepo.api.createCustomTheme(name, base) }
            .onSuccess { created -> onCreated(created.id) }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
    }

    val isStagingEnvironment: Boolean
        get() = sessionRepo.envConfig.isStaging

    val defaultStagingUrl: String
        get() = sessionRepo.envConfig.defaultServerUrl

    fun switchBackendEndpoint(rawUrl: String, label: String = "") = viewModelScope.launch {
        _ui.update { it.copy(saving = true, error = null, message = null) }
        sessionRepo.switchServerEndpoint(rawUrl, label)
            .onSuccess { profile ->
                _ui.update { it.copy(saving = false, message = "Switched to ${profile.baseUrl}") }
            }
            .onFailure { e ->
                _ui.update { it.copy(saving = false, error = e.message ?: "Failed to connect to endpoint") }
            }
    }

    fun resetBackendEndpoint() = viewModelScope.launch {
        _ui.update { it.copy(saving = true, error = null, message = null) }
        sessionRepo.resetToDefaultEndpoint()
            .onSuccess { profile ->
                _ui.update { it.copy(saving = false, message = "Reset to ${profile.baseUrl}") }
            }
            .onFailure { e ->
                _ui.update { it.copy(saving = false, error = e.message ?: "Failed to reset endpoint") }
            }
    }

    fun switchAccount(accountId: String) = viewModelScope.launch {
        _ui.update { it.copy(saving = true, error = null, message = null) }
        val ok = sessionRepo.switchAccount(accountId)
        _ui.update {
            it.copy(
                saving = false,
                error = if (ok) null else "Saved account not found",
            )
        }
    }

    fun addAccount() = viewModelScope.launch {
        sessionRepo.beginAddAccount()
    }

    fun removeSavedAccount(accountId: String) = viewModelScope.launch {
        sessionRepo.removeSavedAccount(accountId)
    }

    fun signOut() = viewModelScope.launch { sessionRepo.signOut() }

    fun deleteAccount(password: String?, confirmEmail: String?) = viewModelScope.launch {
        _ui.update { it.copy(saving = true, error = null, message = null) }
        sessionRepo.deleteOwnAccount(password = password, confirmEmail = confirmEmail)
            .onFailure { e ->
                _ui.update {
                    it.copy(
                        saving = false,
                        error = e.message ?: "Failed to delete account",
                    )
                }
            }
            .onSuccess {
                _ui.update { it.copy(saving = false) }
            }
    }
}
