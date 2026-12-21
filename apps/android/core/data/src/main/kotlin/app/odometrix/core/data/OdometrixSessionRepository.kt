package app.odometrix.core.data

import app.odometrix.core.data.cache.OfflineSnapshotDao
import app.odometrix.core.data.cache.OfflineSnapshotEntity
import app.odometrix.core.data.cache.RiviamigoOfflineDatabase
import app.odometrix.core.model.*
import app.odometrix.core.network.AuthSessionStore
import app.odometrix.core.network.LiveTelemetryClient
import app.odometrix.core.network.OdometrixApiClient
import app.odometrix.core.network.OdometrixHttpClientFactory
import app.odometrix.core.network.SavedAccountSession
import app.odometrix.core.network.StoredAuthState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

enum class AppBannerKind {
    NONE,
    GATEWAY_EXPIRED,
    OFFLINE_READ_ONLY,
    UPDATE_AVAILABLE,
}

data class SessionUiState(
    val hydrated: Boolean = false,
    val activeServer: ServerProfile? = null,
    val servers: List<ServerProfile> = emptyList(),
    val activeAccountId: String? = null,
    val savedAccounts: List<SavedAccountSummary> = emptyList(),
    val isAuthenticated: Boolean = false,
    val isOfflineReadOnly: Boolean = false,
    val bannerKind: AppBannerKind = AppBannerKind.NONE,
    val me: UserMeResponse? = null,
    val preferences: UserPreferencesResponse = UserPreferencesResponse(),
    val themePreferenceV2: ThemePreferenceV2 = ThemePreferenceV2(),
    val themePreferenceEtag: String? = null,
    val themeCatalog: ThemeCatalogResponse = ThemeCatalogResponse(),
    val previewThemeOverride: ThemeDefinition? = null,
    val vehicles: List<VehicleSummary> = emptyList(),
    val vehiclesError: String? = null,
    val selectedVehicleId: String? = null,
    val appVersion: String = "unknown",
    val latestReleaseVersion: String? = null,
    val timezone: String = "UTC",
    val feedHealthNotice: String? = null,
) {
    val selectedVehicle: VehicleSummary?
        get() = vehicles.firstOrNull { it.id == selectedVehicleId }
            ?: vehicles.firstOrNull { it.isDefault }
            ?: vehicles.firstOrNull()
}

class OdometrixSessionRepository(
    private val api: OdometrixApiClient,
    private val sessionStore: AuthSessionStore,
    private val httpFactory: OdometrixHttpClientFactory,
    private val liveClient: LiveTelemetryClient,
    private val snapshotDao: OfflineSnapshotDao,
    private val appPrefs: AppPreferencesRepository,
    val envConfig: AppEnvironmentConfig,
    private val json: Json,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var reconnectJob: Job? = null
    private var feedHealthJob: Job? = null
    @Volatile
    private var onSessionClearedHook: (suspend () -> Unit)? = null

    fun setOnSessionClearedHook(hook: suspend () -> Unit) {
        onSessionClearedHook = hook
    }

    private val _state = MutableStateFlow(SessionUiState())
    val state: StateFlow<SessionUiState> = _state.asStateFlow()

    fun currentAccessToken(): String? = sessionStore.state.value.accessToken

    companion object {
        const val DEFAULT_SERVER_ID = "odometrix-default"

        internal fun reconcileDefaultServerState(
            stored: StoredAuthState,
            envConfig: AppEnvironmentConfig,
            nowEpochMs: Long = System.currentTimeMillis(),
        ): StoredAuthState {
            val normalizedTargetUrl = envConfig.defaultServerUrl.trimEnd('/')
            val active = stored.activeServer
            if (active == null) {
                val defaultProfile = ServerProfile(
                    id = DEFAULT_SERVER_ID,
                    label = envConfig.defaultServerLabel,
                    baseUrl = normalizedTargetUrl,
                    lastUsedEpochMs = nowEpochMs,
                )
                val others = stored.servers.filterNot {
                    it.id == defaultProfile.id || it.baseUrl.trimEnd('/') == normalizedTargetUrl
                }
                return stored.copy(
                    activeServerId = defaultProfile.id,
                    servers = listOf(defaultProfile) + others,
                )
            }

            if (active.id == DEFAULT_SERVER_ID && active.baseUrl.trimEnd('/') != normalizedTargetUrl) {
                val updatedDefault = active.copy(
                    label = envConfig.defaultServerLabel,
                    baseUrl = normalizedTargetUrl,
                )
                val updatedServers = stored.servers.map {
                    if (it.id == DEFAULT_SERVER_ID) updatedDefault else it
                }
                return stored.copy(
                    servers = updatedServers,
                    accessToken = null,
                    accessTokenExpiresAtMs = 0L,
                    refreshToken = null,
                    cookieRefreshToken = null,
                    userId = null,
                    explicitLogout = false,
                    activeAccountId = null,
                    accounts = stored.accounts.filterNot { it.serverId == DEFAULT_SERVER_ID },
                )
            }

            return stored
        }

        internal fun toAccountSummaries(stored: StoredAuthState): List<SavedAccountSummary> {
            val serverId = stored.activeServer?.id ?: return emptyList()
            return stored.accounts
                .filter { it.serverId == serverId }
                .sortedByDescending { it.lastUsedEpochMs }
                .map {
                    SavedAccountSummary(
                        id = it.id,
                        serverId = it.serverId,
                        userId = it.userId,
                        email = it.email,
                        role = it.role,
                        lastUsedEpochMs = it.lastUsedEpochMs,
                    )
                }
        }
    }

    suspend fun hydrateAndBootstrap() {
        sessionStore.hydrate()
        var stored = sessionStore.state.value
        val reconciled = reconcileDefaultServerState(stored, envConfig)
        if (reconciled != stored) {
            sessionStore.update { cur -> reconcileDefaultServerState(cur, envConfig) }
            stored = sessionStore.state.value
        }
        val hasToken = !stored.accessToken.isNullOrBlank() ||
            !stored.refreshToken.isNullOrBlank() ||
            !stored.cookieRefreshToken.isNullOrBlank()
        val shouldResumeSession = stored.activeServer != null && hasToken && !stored.explicitLogout

        if (!shouldResumeSession) {
            _state.update {
                it.copy(
                    hydrated = true,
                    activeServer = stored.activeServer,
                    servers = stored.servers,
                    activeAccountId = stored.activeAccountId,
                    savedAccounts = toAccountSummaries(stored),
                    isAuthenticated = false,
                )
            }
            return
        }

        // Preserve hydrated = false until either cached session is restored or live bootstrap completes,
        // so logged-in users never see a Login screen flash on launch.
        _state.update {
            it.copy(
                activeServer = stored.activeServer,
                servers = stored.servers,
                activeAccountId = stored.activeAccountId,
                savedAccounts = toAccountSummaries(stored),
            )
        }

        val restoredOptimistically = stored.userId?.let { uid ->
            hydrateCachedSession(uid, offlineReadOnly = false)
        } ?: false

        if (restoredOptimistically) {
            // Home screen is already displayed immediately from cached snapshots;
            // revalidate live data and open WebSocket in the background.
            scope.launch {
                loadAuthenticatedBootstrap(stored.userId)
            }
        } else {
            try {
                loadAuthenticatedBootstrap(stored.userId)
            } finally {
                _state.update { it.copy(hydrated = true) }
            }
        }
    }

    suspend fun saveServerProfile(
        baseUrl: String,
        label: String,
        customCaPem: String? = null,
        pinnedSha256: String? = null,
    ): ServerProfile {
        val normalized = baseUrl.trim().trimEnd('/')
        val existing = sessionStore.state.value.servers.firstOrNull { it.baseUrl == normalized }
        val profile = (existing ?: ServerProfile(id = UUID.randomUUID().toString(), baseUrl = normalized)).copy(
            label = label.ifBlank { normalized },
            customCaPem = customCaPem?.takeIf { it.isNotBlank() },
            pinnedCertSha256 = pinnedSha256?.takeIf { it.isNotBlank() },
            lastUsedEpochMs = System.currentTimeMillis(),
        )
        sessionStore.update { cur ->
            val others = cur.servers.filterNot { it.id == profile.id }
            cur.copy(
                activeServerId = profile.id,
                servers = listOf(profile) + others,
            )
        }
        _state.update {
            it.copy(
                activeServer = profile,
                servers = sessionStore.state.value.servers,
            )
        }
        return profile
    }

    suspend fun switchServerEndpoint(rawUrl: String, label: String = ""): Result<ServerProfile> {
        if (!envConfig.isStaging) {
            return Result.failure(IllegalStateException("Endpoint switching is only enabled in staging builds"))
        }
        val cleaned = rawUrl.trim().trimEnd('/').let {
            when {
                it.isBlank() -> return Result.failure(IllegalArgumentException("Backend URL cannot be empty"))
                it.startsWith("http://") || it.startsWith("https://") -> it
                else -> "https://$it"
            }
        }
        val healthy = runCatching { api.health(cleaned) }.getOrElse { e ->
            return Result.failure(e)
        }
        if (!healthy) {
            return Result.failure(IllegalStateException("Health check failed at $cleaned/health"))
        }

        reconnectJob?.cancel()
        reconnectJob = null
        feedHealthJob?.cancel()
        feedHealthJob = null
        runCatching { liveClient.disconnect() }

        val profile = saveServerProfile(cleaned, label.ifBlank { cleaned })
        sessionStore.update { cur ->
            cur.copy(
                activeServerId = profile.id,
                servers = sessionStore.state.value.servers,
                accessToken = null,
                accessTokenExpiresAtMs = 0L,
                refreshToken = null,
                cookieRefreshToken = null,
                userId = null,
                explicitLogout = false,
            )
        }
        _state.update {
            SessionUiState(
                hydrated = true,
                activeServer = profile,
                servers = sessionStore.state.value.servers,
                isAuthenticated = false,
            )
        }
        return Result.success(profile)
    }

    suspend fun resetToDefaultEndpoint(): Result<ServerProfile> {
        if (!envConfig.isStaging) {
            return Result.failure(IllegalStateException("Endpoint switching is only enabled in staging builds"))
        }
        return switchServerEndpoint(envConfig.defaultServerUrl, envConfig.defaultServerLabel)
    }

    suspend fun onAuthenticated(tokens: AccessTokenResponse) {
        sessionStore.update { cur ->
            cur.copy(
                accessToken = tokens.accessToken,
                accessTokenExpiresAtMs = System.currentTimeMillis() + tokens.expiresIn * 1000L,
                refreshToken = tokens.refreshToken ?: cur.refreshToken,
                defaultVehicleId = tokens.defaultVehicleId ?: cur.defaultVehicleId,
                explicitLogout = false,
            )
        }
        loadAuthenticatedBootstrap(sessionStore.state.value.userId)
    }

    suspend fun onOidcExchanged(response: OidcExchangeResponse) {
        onAuthenticated(
            AccessTokenResponse(
                accessToken = response.accessToken,
                expiresIn = response.expiresIn,
                defaultVehicleId = response.defaultVehicleId,
                refreshToken = response.refreshToken,
            ),
        )
    }

    suspend fun loadAuthenticatedBootstrap(fallbackUserId: String? = null) {
        val result = runCatching {
            val me = api.getMe()
            val nowMs = System.currentTimeMillis()
            sessionStore.update { cur ->
                val serverId = cur.activeServer?.id ?: DEFAULT_SERVER_ID
                val accountId = "$serverId:${me.userId}"
                val updatedAccount = SavedAccountSession(
                    id = accountId,
                    serverId = serverId,
                    userId = me.userId,
                    email = me.email,
                    role = me.role,
                    accessToken = cur.accessToken,
                    accessTokenExpiresAtMs = cur.accessTokenExpiresAtMs,
                    refreshToken = cur.refreshToken,
                    cookieRefreshToken = cur.cookieRefreshToken,
                    defaultVehicleId = me.defaultVehicleId,
                    lastUsedEpochMs = nowMs,
                )
                val others = cur.accounts.filterNot { it.id == accountId }
                cur.copy(
                    userId = me.userId,
                    defaultVehicleId = me.defaultVehicleId,
                    activeAccountId = accountId,
                    accounts = listOf(updatedAccount) + others,
                )
            }
            val (prefs, themePair, catalog, vehiclesResult, version, tz) = coroutineScope {
                val prefsD = async { runCatching { api.getPreferences() }.getOrDefault(UserPreferencesResponse()) }
                val themeD = async {
                    runCatching { api.getThemePreferenceV2() }.getOrDefault(ThemePreferenceV2() to null)
                }
                val catalogD = async { runCatching { api.getThemeCatalog() }.getOrDefault(ThemeCatalogResponse()) }
                val vehiclesD = async { runCatching { api.listVehicles().vehicles } }
                val versionD = async { runCatching { api.getAppVersion().version }.getOrDefault("unknown") }
                val tzD = async { runCatching { api.getTimezone().timezone }.getOrDefault("UTC") }
                BootstrapPayload(
                    prefs = prefsD.await(),
                    themePair = themeD.await(),
                    catalog = catalogD.await(),
                    vehiclesResult = vehiclesD.await(),
                    version = versionD.await(),
                    tz = tzD.await(),
                )
            }
            val (themeV2, etag) = themePair
            val vehicles = vehiclesResult.getOrDefault(emptyList())
            val vehiclesErr = vehiclesResult.exceptionOrNull()?.let { e ->
                android.util.Log.e("RiviamigoSession", "Failed to load vehicles", e)
                e.message ?: "Unable to load vehicles"
            }

            cacheSnapshot(me.userId, "me", me)
            cacheSnapshot(me.userId, "preferences", prefs)
            cacheSnapshot(me.userId, "theme_v2", themeV2)
            cacheSnapshot(me.userId, "theme_catalog", catalog)
            runCatching { appPrefs.setSavedThemeMode(themeV2.mode) }
            if (vehiclesResult.isSuccess) {
                cacheSnapshot(me.userId, "vehicles", VehiclesListResponse(vehicles))
            }

            val selectedId = _state.value.selectedVehicleId
                ?.takeIf { id -> vehicles.any { it.id == id } }
                ?: me.defaultVehicleId?.takeIf { id -> vehicles.any { it.id == id } }
                ?: vehicles.firstOrNull { it.isDefault }?.id
                ?: vehicles.firstOrNull()?.id

            val storedAfterMe = sessionStore.state.value
            _state.update {
                it.copy(
                    hydrated = true,
                    activeAccountId = storedAfterMe.activeAccountId,
                    savedAccounts = toAccountSummaries(storedAfterMe),
                    isAuthenticated = true,
                    isOfflineReadOnly = false,
                    bannerKind = AppBannerKind.NONE,
                    me = me,
                    preferences = prefs,
                    themePreferenceV2 = themeV2,
                    themePreferenceEtag = etag,
                    themeCatalog = catalog,
                    vehicles = vehicles,
                    vehiclesError = vehiclesErr,
                    selectedVehicleId = selectedId,
                    appVersion = version,
                    timezone = tz,
                )
            }
            reconnectJob?.cancel()
            selectedId?.let { connectVehicleLive(it) }
            startFeedHealthMonitor()
        }

        if (result.isFailure) {
            val currentStore = sessionStore.state.value
            val stillHasTokens = !currentStore.accessToken.isNullOrBlank() ||
                !currentStore.refreshToken.isNullOrBlank() ||
                !currentStore.cookieRefreshToken.isNullOrBlank()

            if (!stillHasTokens) {
                // Server rejected credentials (401/403) and cleared tokens; return to login screen.
                liveClient.disconnect()
                reconnectJob?.cancel()
                feedHealthJob?.cancel()
                _state.update {
                    SessionUiState(
                        hydrated = true,
                        activeServer = currentStore.activeServer ?: it.activeServer,
                        servers = currentStore.servers.ifEmpty { it.servers },
                        isAuthenticated = false,
                    )
                }
                return
            }

            val cachedUserId = fallbackUserId ?: currentStore.userId
            if (cachedUserId != null && hydrateCachedSession(cachedUserId, offlineReadOnly = true)) {
                startReconnectProbe(cachedUserId)
            } else {
                _state.update { it.copy(hydrated = true) }
            }
        }
    }

    private data class BootstrapPayload(
        val prefs: UserPreferencesResponse,
        val themePair: Pair<ThemePreferenceV2, String?>,
        val catalog: ThemeCatalogResponse,
        val vehiclesResult: Result<List<VehicleSummary>>,
        val version: String,
        val tz: String,
    )

    private suspend fun hydrateCachedSession(userId: String, offlineReadOnly: Boolean): Boolean {
        val me = readCached<UserMeResponse>(userId, "me") ?: return false
        val prefs = readCached<UserPreferencesResponse>(userId, "preferences") ?: UserPreferencesResponse()
        val themeV2 = readCached<ThemePreferenceV2>(userId, "theme_v2") ?: ThemePreferenceV2()
        val catalog = readCached<ThemeCatalogResponse>(userId, "theme_catalog") ?: ThemeCatalogResponse()
        val vehicles = readCached<VehiclesListResponse>(userId, "vehicles")?.vehicles ?: emptyList()
        val selectedId = _state.value.selectedVehicleId
            ?.takeIf { id -> vehicles.any { it.id == id } }
            ?: me.defaultVehicleId?.takeIf { id -> vehicles.any { it.id == id } }
            ?: vehicles.firstOrNull { it.isDefault }?.id
            ?: vehicles.firstOrNull()?.id

        runCatching { appPrefs.setSavedThemeMode(themeV2.mode) }

        _state.update {
            it.copy(
                hydrated = true,
                isAuthenticated = true,
                isOfflineReadOnly = offlineReadOnly,
                bannerKind = if (offlineReadOnly) AppBannerKind.OFFLINE_READ_ONLY else AppBannerKind.NONE,
                me = me,
                preferences = prefs,
                themePreferenceV2 = themeV2,
                themeCatalog = catalog,
                vehicles = vehicles,
                selectedVehicleId = selectedId,
            )
        }
        return true
    }

    fun retryConnectionNow() {
        val uid = _state.value.me?.userId ?: sessionStore.state.value.userId
        scope.launch {
            loadAuthenticatedBootstrap(uid)
            liveClient.reconnectNow()
        }
    }

    private fun startReconnectProbe(userId: String) {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val delays = listOf(5_000L, 10_000L, 20_000L, 30_000L, 60_000L)
            var idx = 0
            while (isActive && _state.value.isOfflineReadOnly) {
                delay(delays[idx.coerceAtMost(delays.lastIndex)])
                if (api.health()) {
                    loadAuthenticatedBootstrap(userId)
                    break
                }
                idx++
            }
        }
    }

    private fun startFeedHealthMonitor() {
        feedHealthJob?.cancel()
        feedHealthJob = scope.launch {
            while (isActive && _state.value.isAuthenticated) {
                delay(60_000L)
                val vehicle = _state.value.selectedVehicle ?: continue
                if (vehicle.collectionPaused) continue
                val status = runCatching { api.getVehicleStatus(vehicle.id) }.getOrNull() ?: continue
                liveClient.seedFromRest(status)
                val reason = when {
                    status.needsReauth == true -> "needs_reauth"
                    status.workerHealth in setOf("error", "stale", "degraded") -> status.workerHealth
                    else -> null
                }
                if (reason != null && appPrefs.shouldEmitFeedHealthAlert(vehicle.id, reason)) {
                    val message = if (reason == "needs_reauth") {
                        "${vehicle.effectiveName} needs Rivian re-authentication in Settings > Vehicles."
                    } else {
                        "${vehicle.effectiveName} telemetry feed is $reason."
                    }
                    _state.update { it.copy(feedHealthNotice = message) }
                }
            }
        }
    }

    fun dismissFeedHealthNotice() {
        _state.update { it.copy(feedHealthNotice = null) }
    }

    fun selectVehicle(vehicleId: String) {
        _state.update { it.copy(selectedVehicleId = vehicleId) }
        connectVehicleLive(vehicleId)
    }

    private fun connectVehicleLive(vehicleId: String) {
        scope.launch {
            runCatching { api.getVehicleStatus(vehicleId) }.getOrNull()?.let {
                liveClient.seedFromRest(it)
            }
            liveClient.connect(vehicleId)
        }
    }

    suspend fun updateThemeMode(mode: String) {
        val current = _state.value.themePreferenceV2
        val updated = current.copy(mode = mode)
        _state.update { it.copy(themePreferenceV2 = updated) }
        runCatching { appPrefs.setSavedThemeMode(mode) }
        runCatching {
            val (saved, etag) = api.updateThemePreferenceV2(updated, _state.value.themePreferenceEtag)
            _state.update { it.copy(themePreferenceV2 = saved, themePreferenceEtag = etag) }
            runCatching { appPrefs.setSavedThemeMode(saved.mode) }
        }
    }

    suspend fun updateThemeSelection(selection: ThemeSelectionV2) {
        val current = _state.value.themePreferenceV2
        val updated = current.copy(selection = selection)
        _state.update { it.copy(themePreferenceV2 = updated) }
        runCatching {
            val (saved, etag) = api.updateThemePreferenceV2(updated, _state.value.themePreferenceEtag)
            _state.update { it.copy(themePreferenceV2 = saved, themePreferenceEtag = etag) }
        }
    }

    fun setFullAppPreviewTheme(theme: ThemeDefinition?) {
        _state.update { it.copy(previewThemeOverride = theme) }
    }

    suspend fun updateUnits(units: UnitPreferences) {
        _state.update { it.copy(preferences = it.preferences.copy(units = units)) }
        runCatching { api.updatePreferences(units = units) }
    }

    suspend fun updateOverviewView(view: String) {
        _state.update { it.copy(preferences = it.preferences.copy(overviewView = view)) }
        runCatching { api.updateOverviewView(view) }
    }

    suspend fun updateOverviewMapExpanded(expanded: Boolean) {
        _state.update { it.copy(preferences = it.preferences.copy(overviewMapExpanded = expanded)) }
        runCatching { api.updateOverviewMapExpanded(expanded) }
    }

    suspend fun updateMapStyle(style: String) {
        _state.update { it.copy(preferences = it.preferences.copy(mapStyle = style)) }
        runCatching { api.updateMapStyle(style) }
    }

    suspend fun updateOwnershipEnabled(enabled: Boolean) {
        _state.update { it.copy(preferences = it.preferences.copy(ownershipEnabled = enabled)) }
        runCatching { api.updateOwnershipEnabled(enabled) }
    }

    suspend fun refreshVehicles(): Boolean =
        runCatching { api.listVehicles().vehicles }.fold(
            onSuccess = { vehicles ->
                _state.update { cur ->
                    val selected = cur.selectedVehicleId?.takeIf { id -> vehicles.any { it.id == id } }
                        ?: vehicles.firstOrNull { it.isDefault }?.id
                        ?: vehicles.firstOrNull()?.id
                    cur.copy(vehicles = vehicles, vehiclesError = null, selectedVehicleId = selected)
                }
                vehicles.isNotEmpty()
            },
            onFailure = { e ->
                android.util.Log.e("RiviamigoSession", "refreshVehicles failed", e)
                _state.update { it.copy(vehiclesError = e.message ?: "Failed to refresh vehicles") }
                false
            },
        )

    suspend fun beginAddAccount() {
        snapshotActiveAccountTokens()
        liveClient.disconnect()
        reconnectJob?.cancel()
        feedHealthJob?.cancel()
        sessionStore.update { cur ->
            cur.copy(
                accessToken = null,
                accessTokenExpiresAtMs = 0L,
                refreshToken = null,
                cookieRefreshToken = null,
                userId = null,
                defaultVehicleId = null,
                activeAccountId = null,
                explicitLogout = true,
            )
        }
        val stored = sessionStore.state.value
        _state.update {
            SessionUiState(
                hydrated = true,
                activeServer = stored.activeServer,
                servers = stored.servers,
                activeAccountId = null,
                savedAccounts = toAccountSummaries(stored),
                isAuthenticated = false,
            )
        }
    }

    suspend fun switchAccount(accountId: String): Boolean {
        val target = sessionStore.state.value.accounts.firstOrNull { it.id == accountId } ?: return false
        snapshotActiveAccountTokens()
        liveClient.disconnect()
        reconnectJob?.cancel()
        feedHealthJob?.cancel()
        val nowMs = System.currentTimeMillis()
        sessionStore.update { cur ->
            val updatedTarget = target.copy(lastUsedEpochMs = nowMs)
            val others = cur.accounts.filterNot { it.id == target.id }
            cur.copy(
                activeServerId = target.serverId,
                activeAccountId = target.id,
                accounts = listOf(updatedTarget) + others,
                accessToken = target.accessToken,
                accessTokenExpiresAtMs = target.accessTokenExpiresAtMs,
                refreshToken = target.refreshToken,
                cookieRefreshToken = target.cookieRefreshToken,
                userId = target.userId,
                defaultVehicleId = target.defaultVehicleId,
                explicitLogout = false,
            )
        }
        val stored = sessionStore.state.value
        _state.update {
            SessionUiState(
                hydrated = false,
                activeServer = stored.activeServer,
                servers = stored.servers,
                activeAccountId = stored.activeAccountId,
                savedAccounts = toAccountSummaries(stored),
            )
        }
        val restored = hydrateCachedSession(target.userId, offlineReadOnly = false)
        if (restored) {
            scope.launch { loadAuthenticatedBootstrap(target.userId) }
        } else {
            try {
                loadAuthenticatedBootstrap(target.userId)
            } finally {
                _state.update { it.copy(hydrated = true) }
            }
        }
        return true
    }

    suspend fun removeSavedAccount(accountId: String) {
        if (accountId == sessionStore.state.value.activeAccountId) {
            signOut()
            return
        }
        sessionStore.update { cur ->
            cur.copy(accounts = cur.accounts.filterNot { it.id == accountId })
        }
        val stored = sessionStore.state.value
        _state.update { it.copy(savedAccounts = toAccountSummaries(stored)) }
    }

    private suspend fun snapshotActiveAccountTokens() {
        val cur = sessionStore.state.value
        val activeId = cur.activeAccountId ?: return
        val existing = cur.accounts.firstOrNull { it.id == activeId } ?: return
        if (cur.accessToken.isNullOrBlank() && cur.refreshToken.isNullOrBlank() && cur.cookieRefreshToken.isNullOrBlank()) {
            return
        }
        val updated = existing.copy(
            accessToken = cur.accessToken,
            accessTokenExpiresAtMs = cur.accessTokenExpiresAtMs,
            refreshToken = cur.refreshToken,
            cookieRefreshToken = cur.cookieRefreshToken,
            defaultVehicleId = cur.defaultVehicleId,
            lastUsedEpochMs = System.currentTimeMillis(),
        )
        sessionStore.update { s ->
            s.copy(accounts = listOf(updated) + s.accounts.filterNot { it.id == activeId })
        }
    }

    suspend fun signOut() {
        val currentUid = _state.value.me?.userId
        val activeAccountId = sessionStore.state.value.activeAccountId
        val refreshTok = sessionStore.state.value.let { it.refreshToken ?: it.cookieRefreshToken }
        runCatching { api.logout(refreshTok) }
        liveClient.disconnect()
        reconnectJob?.cancel()
        feedHealthJob?.cancel()
        currentUid?.let { snapshotDao.clearForUser(it) }
        runCatching { onSessionClearedHook?.invoke() }
        sessionStore.update { cur ->
            cur.copy(
                accessToken = null,
                accessTokenExpiresAtMs = 0L,
                refreshToken = null,
                cookieRefreshToken = null,
                userId = null,
                defaultVehicleId = null,
                activeAccountId = null,
                explicitLogout = true,
                accounts = cur.accounts.filterNot { it.id == activeAccountId },
            )
        }
        val stored = sessionStore.state.value
        _state.update {
            SessionUiState(
                hydrated = true,
                activeServer = stored.activeServer,
                servers = stored.servers,
                activeAccountId = null,
                savedAccounts = toAccountSummaries(stored),
            )
        }
    }

    suspend fun deleteOwnAccount(
        password: String? = null,
        confirmEmail: String? = null,
    ): Result<Unit> = runCatching {
        val currentUid = _state.value.me?.userId
        val activeAccountId = sessionStore.state.value.activeAccountId
        api.deleteOwnAccount(password = password, confirmEmail = confirmEmail)
        liveClient.disconnect()
        reconnectJob?.cancel()
        feedHealthJob?.cancel()
        currentUid?.let { snapshotDao.clearForUser(it) }
        runCatching { onSessionClearedHook?.invoke() }
        sessionStore.update { cur ->
            cur.copy(
                accessToken = null,
                accessTokenExpiresAtMs = 0L,
                refreshToken = null,
                cookieRefreshToken = null,
                userId = null,
                defaultVehicleId = null,
                activeAccountId = null,
                explicitLogout = true,
                accounts = cur.accounts.filterNot { it.id == activeAccountId },
            )
        }
        val stored = sessionStore.state.value
        _state.update {
            SessionUiState(
                hydrated = true,
                activeServer = stored.activeServer,
                servers = stored.servers,
                activeAccountId = null,
                savedAccounts = toAccountSummaries(stored),
            )
        }
    }

    private suspend inline fun <reified T> cacheSnapshot(userId: String, key: String, value: T) {
        runCatching {
            snapshotDao.put(
                OfflineSnapshotEntity(
                    userId = userId,
                    cacheKey = key,
                    payloadJson = json.encodeToString(value),
                    cachedAtEpochMs = System.currentTimeMillis(),
                ),
            )
        }
    }

    private suspend inline fun <reified T> readCached(userId: String, key: String): T? {
        val entity = snapshotDao.get(userId, key) ?: return null
        if (System.currentTimeMillis() - entity.cachedAtEpochMs > RiviamigoOfflineDatabase.OFFLINE_TTL_MS) {
            return null
        }
        return runCatching { json.decodeFromString<T>(entity.payloadJson) }.getOrNull()
    }
}
