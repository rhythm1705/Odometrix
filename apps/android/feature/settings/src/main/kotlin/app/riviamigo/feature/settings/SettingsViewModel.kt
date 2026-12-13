package app.riviamigo.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.riviamigo.core.data.AppPreferencesRepository
import app.riviamigo.core.data.LocalAppPreferences
import app.riviamigo.core.data.RiviamigoSessionRepository
import app.riviamigo.core.data.TelemetryRepository
import app.riviamigo.core.model.ApiKeyRecord
import app.riviamigo.core.model.AuthIdentitiesResponse
import app.riviamigo.core.model.AuthenticationAdminSettings
import app.riviamigo.core.model.BackupStatusResponse
import app.riviamigo.core.model.ChangePasswordRequest
import app.riviamigo.core.model.ChargingNetworkStat
import app.riviamigo.core.model.ChartDefinitionV1
import app.riviamigo.core.model.ChartRecord
import app.riviamigo.core.model.CostProfile
import app.riviamigo.core.model.ExternalConnectionsResponse
import app.riviamigo.core.model.IngestionCaptureStatus
import app.riviamigo.core.model.MaintenanceJobRecord
import app.riviamigo.core.model.PlaceSearchResult
import app.riviamigo.core.model.RestorePreflightResponse
import app.riviamigo.core.model.SavedPlace
import app.riviamigo.core.model.ThemeSelectionV2
import app.riviamigo.core.model.UnitPreferences
import app.riviamigo.core.model.UpdateCheckSettings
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
    val adminOnly: Boolean = false,
    val superUserOnly: Boolean = false,
) {
    ACCOUNT("account", "Account", "users"),
    API("api", "API Access", "key"),
    APPEARANCE("appearance", "Appearance", "palette"),
    AUTHENTICATION("authentication", "Authentication", "shield", superUserOnly = true),
    BACKUP("backup", "Backup & Restore", "database", adminOnly = true),
    CHARGING("charging", "Charging", "zap"),
    CHARTS("charts", "Charts", "bar-chart"),
    EXTERNAL("external", "External Connections", "globe", adminOnly = true),
    JOBS("jobs", "Jobs", "jobs"),
    OWNERSHIP("ownership", "Ownership", "dollar-sign"),
    PLACES("places", "Places", "route"),
    RAW("raw", "Raw Telemetry", "raw"),
    UNITS("units", "Units & Timezone", "sliders"),
    VEHICLES("vehicles", "Vehicles", "car"),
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
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: RiviamigoSessionRepository,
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
                    SettingsSection.API -> {
                        val keys = telemetryRepo.api.listApiKeys()
                        _ui.update { it.copy(apiKeys = keys) }
                    }
                    SettingsSection.APPEARANCE -> Unit
                    SettingsSection.AUTHENTICATION -> {
                        val cfg = telemetryRepo.api.getAuthAdminSettings()
                        _ui.update { it.copy(authAdmin = cfg, stagedAuthAdmin = cfg) }
                    }
                    SettingsSection.BACKUP -> {
                        val b = telemetryRepo.api.getBackupsStatus()
                        _ui.update { it.copy(backupStatus = b) }
                    }
                    SettingsSection.CHARGING -> if (vehicleId != null) {
                        val nets = telemetryRepo.api.getChargingNetworks(vehicleId)
                        _ui.update { it.copy(chargingNetworks = nets) }
                    }
                    SettingsSection.CHARTS -> {
                        val charts = telemetryRepo.api.listCharts()
                        _ui.update { it.copy(charts = charts) }
                    }
                    SettingsSection.EXTERNAL -> {
                        val ext = telemetryRepo.api.getExternalConnections()
                        val upd = runCatching { telemetryRepo.api.getUpdateCheckSettings() }.getOrDefault(UpdateCheckSettings())
                        _ui.update { it.copy(externalConnections = ext, updateCheck = upd) }
                    }
                    SettingsSection.JOBS -> {
                        val siteJobs = runCatching { telemetryRepo.api.listMaintenanceJobs() }.getOrDefault(emptyList())
                        val vJobs = vehicleId?.let { runCatching { telemetryRepo.api.listVehicleMaintenanceJobs(it) }.getOrDefault(emptyList()) }.orEmpty()
                        _ui.update { it.copy(jobs = siteJobs, vehicleJobs = vJobs) }
                    }
                    SettingsSection.OWNERSHIP -> {
                        _ui.update { it.copy(stagedOwnershipEnabled = sessionRepo.state.value.preferences.ownershipEnabled) }
                    }
                    SettingsSection.PLACES -> {
                        val p = telemetryRepo.api.listPlaces().places
                        val c = telemetryRepo.api.listCostProfiles().costProfiles
                        _ui.update { it.copy(places = p, costProfiles = c) }
                    }
                    SettingsSection.RAW -> if (vehicleId != null) {
                        val cap = runCatching { telemetryRepo.api.getIngestionDiagnostics(vehicleId) }.getOrDefault(IngestionCaptureStatus())
                        val raw = runCatching { telemetryRepo.api.getRawTelemetry(vehicleId).toString() }.getOrDefault("{}")
                        _ui.update { it.copy(captureStatus = cap, rawTelemetryJson = raw) }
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
                cur.stagedAuthAdmin?.takeIf { cur.selectedSection == SettingsSection.AUTHENTICATION }?.let {
                    telemetryRepo.api.updateAuthAdminSettings(it)
                }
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

    fun createApiKey(name: String, vehicleId: String) = viewModelScope.launch {
        runCatching { telemetryRepo.api.createApiKey(name, vehicleId) }
            .onSuccess { created ->
                _ui.update { it.copy(newlyCreatedApiKeySecret = created.secret) }
                loadSectionData(SettingsSection.API)
            }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
    }

    fun deleteApiKey(id: String) = viewModelScope.launch {
        runCatching { telemetryRepo.api.deleteApiKey(id) }
            .onSuccess { _ui.update { it.copy(message = "API key revoked") } }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
        loadSectionData(SettingsSection.API)
    }

    fun runBackupNow() = viewModelScope.launch {
        runCatching { telemetryRepo.api.runBackupNow() }
            .onSuccess { _ui.update { it.copy(message = "Backup started") } }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
        loadSectionData(SettingsSection.BACKUP)
    }

    fun testS3() = viewModelScope.launch {
        runCatching { telemetryRepo.api.testBackupS3() }
            .onSuccess { _ui.update { it.copy(message = "S3 connection verified") } }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
    }

    fun preflightRestore(artifactId: String) = viewModelScope.launch {
        _ui.update { it.copy(restorePreflight = null) }
        runCatching { telemetryRepo.api.preflightRestore(artifactId) }
            .onSuccess { pf -> _ui.update { it.copy(restorePreflight = pf) } }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
    }

    fun executeRestore(artifactId: String) = viewModelScope.launch {
        val pf = _ui.value.restorePreflight
        runCatching {
            telemetryRepo.api.startRestore(
                artifactId = artifactId,
                planId = pf?.resolvedPlanId.orEmpty(),
                packageChecksumSha256 = pf?.resolvedChecksum.orEmpty(),
            )
        }
            .onSuccess { _ui.update { it.copy(message = "Restore started — API will restart shortly") } }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
    }

    fun updateNetworkPolicy(vehicleId: String, vendor: String, mode: String) = viewModelScope.launch {
        runCatching { telemetryRepo.api.updateChargingNetworkCostMode(vehicleId, vendor, mode) }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
        loadSectionData(SettingsSection.CHARGING)
    }

    fun disableOptionalConnections() = viewModelScope.launch {
        runCatching { telemetryRepo.api.disableOptionalConnections() }
            .onSuccess { _ui.update { it.copy(message = "Optional external connections disabled") } }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
        loadSectionData(SettingsSection.EXTERNAL)
    }

    fun runJob(kind: String) = viewModelScope.launch {
        runCatching { telemetryRepo.api.runMaintenanceJob(kind) }
            .onSuccess { _ui.update { it.copy(message = "Maintenance job started") } }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
        loadSectionData(SettingsSection.JOBS)
    }

    fun runVehicleJob(vehicleId: String, kind: String) = viewModelScope.launch {
        runCatching { telemetryRepo.api.runVehicleMaintenanceJob(vehicleId, kind) }
            .onSuccess { _ui.update { it.copy(message = "Vehicle job started") } }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
        loadSectionData(SettingsSection.JOBS)
    }

    fun triggerBackfill(vehicleId: String) = viewModelScope.launch {
        runCatching { telemetryRepo.api.triggerChargingBackfill(vehicleId) }
            .onSuccess { _ui.update { it.copy(message = "Charging backfill requested") } }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
        loadSectionData(SettingsSection.JOBS)
    }

    fun saveChart(chartId: String?, definition: ChartDefinitionV1) = viewModelScope.launch {
        runCatching {
            if (chartId == null) telemetryRepo.api.createChart(definition)
            else telemetryRepo.api.updateChart(chartId, definition)
        }
            .onSuccess {
                _ui.update { it.copy(message = "Chart saved") }
                loadSectionData(SettingsSection.CHARTS)
            }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
    }

    fun deleteChart(chartId: String) = viewModelScope.launch {
        runCatching { telemetryRepo.api.deleteChart(chartId) }
            .onSuccess {
                _ui.update { it.copy(message = "Chart deleted") }
                loadSectionData(SettingsSection.CHARTS)
            }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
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

    fun toggleIngestionCapture(vehicleId: String, active: Boolean) = viewModelScope.launch {
        runCatching {
            if (active) telemetryRepo.api.stopIngestionCapture(vehicleId)
            else telemetryRepo.api.startIngestionCapture(vehicleId)
        }
            .onFailure { e -> _ui.update { it.copy(error = e.message) } }
        loadSectionData(SettingsSection.RAW)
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

    fun signOut() = viewModelScope.launch { sessionRepo.signOut() }
}
