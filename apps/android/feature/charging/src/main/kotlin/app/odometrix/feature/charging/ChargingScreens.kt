package app.odometrix.feature.charging

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.odometrix.core.charts.ChargeSessionTraceChart
import app.odometrix.core.data.OdometrixSessionRepository
import app.odometrix.core.data.TelemetryRepository
import app.odometrix.core.data.TimeframeBounds
import app.odometrix.core.designsystem.CompactStatTile
import app.odometrix.core.designsystem.ExpressiveCard
import app.odometrix.core.designsystem.ExpressiveEmptyState
import app.odometrix.core.designsystem.ExpressiveErrorCard
import app.odometrix.core.designsystem.ExpressiveIconBadge
import app.odometrix.core.designsystem.ExpressiveLoadingSkeleton
import app.odometrix.core.designsystem.ExpressivePullToRefreshBox
import app.odometrix.core.designsystem.ExpressiveSectionHeader
import app.odometrix.core.designsystem.FastScrollEntry
import app.odometrix.core.designsystem.InlineMetricItem
import app.odometrix.core.designsystem.InlineMetricStrip
import app.odometrix.core.designsystem.NonShiftingTopProgressBar
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.designsystem.SensorChipCard
import app.odometrix.core.designsystem.TonalFilterPillRow
import app.odometrix.core.designsystem.formatFastScrollDateLabel
import app.odometrix.core.designsystem.rememberAppHaptics
import app.odometrix.core.designsystem.riviamigoSharedBounds
import app.odometrix.core.designsystem.socStatusColor
import app.odometrix.core.maps.GeoPoint
import app.odometrix.core.maps.NavigationIntents
import app.odometrix.core.maps.RiviamigoMapSurface
import app.odometrix.core.model.ChargeCurvePoint
import app.odometrix.core.model.ChargeSessionCorrectionRequest
import app.odometrix.core.model.ChargeSessionSummary
import app.odometrix.core.model.LiveChargeSessionResponse
import app.odometrix.core.model.OwnershipResponse
import app.odometrix.core.model.PaginatedChargingResponse
import app.odometrix.core.model.SavedPlace
import app.odometrix.core.model.UnitConverter
import app.odometrix.core.model.UnitPreferences
import app.odometrix.core.model.humanizeTelemetry
import app.odometrix.feature.dashboards.DashboardPageShell
import app.odometrix.feature.dashboards.DashboardViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import javax.inject.Inject

@Immutable
data class ChargingListUiState(
    val loading: Boolean = false,
    val loadedAtMs: Long = 0L,
    val loadedKey: String? = null,
    val error: String? = null,
    val sessions: List<ChargeSessionSummary> = emptyList(),
    val liveSession: LiveChargeSessionResponse? = null,
    val search: String = "",
    val dayFilter: String? = null,
)

@HiltViewModel
class ChargingViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: OdometrixSessionRepository,
) : ViewModel() {

    private val _listUi = MutableStateFlow(ChargingListUiState())
    val listUi: StateFlow<ChargingListUiState> = _listUi.asStateFlow()

    val sessionState = sessionRepo.state

    fun loadSessions(
        vehicleId: String,
        preset: String = "30d",
        dayLocal: String? = _listUi.value.dayFilter,
        forceRefresh: Boolean = false,
    ) {
        val key = "$vehicleId:$preset:${dayLocal.orEmpty()}"
        var cur = _listUi.value
        if (cur.sessions.isEmpty() && dayLocal.isNullOrBlank()) {
            val cached = telemetryRepo.peekCached<PaginatedChargingResponse>(
                "charging_sessions:$vehicleId:${preset.trim().lowercase()}:1:",
            )
            if (cached != null && cached.resolvedSessions.isNotEmpty()) {
                _listUi.update { it.copy(sessions = cached.resolvedSessions, loading = false, loadedKey = key, loadedAtMs = 1L) }
                cur = _listUi.value
            }
        }
        val sameKey = cur.loadedKey == key && cur.loadedAtMs > 1L
        if (!forceRefresh && sameKey && (System.currentTimeMillis() - cur.loadedAtMs) <= TelemetryRepository.FRESHNESS_MS) {
            return
        }
        viewModelScope.launch {
            _listUi.update {
                it.copy(
                    loading = !sameKey && it.sessions.isEmpty(),
                    error = null,
                    dayFilter = dayLocal,
                )
            }
            val tf = TimeframeBounds.fromPreset(preset)
            val res = telemetryRepo.listChargeSessions(vehicleId, tf, sessionDayLocal = dayLocal, forceRefresh = forceRefresh)
            val resolvedSessions = res.getOrNull()?.resolvedSessions ?: _listUi.value.sessions
            val liveSession = if (resolvedSessions.any { it.isLive }) {
                runCatching { telemetryRepo.api.getLiveChargeSession(vehicleId) }.getOrNull()
            } else {
                null
            }
            _listUi.update {
                it.copy(
                    loading = false,
                    loadedAtMs = System.currentTimeMillis(),
                    loadedKey = key,
                    error = res.exceptionOrNull()?.message,
                    sessions = resolvedSessions,
                    liveSession = liveSession,
                )
            }
        }
    }

    fun updateSearch(q: String) {
        _listUi.update { it.copy(search = q) }
    }

    fun updateSessionCost(
        vehicleId: String,
        sessionId: String,
        newCostUsd: Double,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit,
    ) {
        val previousSessions = _listUi.value.sessions
        val isFree = newCostUsd <= 0.0
        val mode = if (isFree) "free" else "manual"
        _listUi.update { cur ->
            cur.copy(
                sessions = cur.sessions.map { item ->
                    if (item.id == sessionId) {
                        item.copy(
                            costUsd = newCostUsd,
                            costOverrideUsd = newCostUsd,
                            costOverrideMode = mode,
                            isFreeSession = isFree,
                        )
                    } else {
                        item
                    }
                },
            )
        }
        viewModelScope.launch {
            runCatching {
                telemetryRepo.api.patchChargeSession(
                    sessionId = sessionId,
                    vehicleId = vehicleId,
                    request = ChargeSessionCorrectionRequest(
                        costMode = mode,
                        costUsd = if (isFree) null else newCostUsd,
                    ),
                )
            }.fold(
                onSuccess = { updated ->
                    telemetryRepo.invalidate("charging_sessions:$vehicleId")
                    telemetryRepo.invalidate("charging_summary:$vehicleId")
                    _listUi.update { cur ->
                        cur.copy(sessions = cur.sessions.map { if (it.id == sessionId) updated else it })
                    }
                    onSuccess()
                },
                onFailure = { e ->
                    _listUi.update { it.copy(sessions = previousSessions) }
                    onError(e.message ?: "Failed to update session cost")
                },
            )
        }
    }
}

@Immutable
data class ChargeSessionDetailUiState(
    val loading: Boolean = false,
    val isRefreshing: Boolean = false,
    val loadedSessionId: String? = null,
    val session: ChargeSessionSummary? = null,
    val live: LiveChargeSessionResponse? = null,
    val curve: List<ChargeCurvePoint> = emptyList(),
    val places: List<SavedPlace> = emptyList(),
    val error: String? = null,
    val saving: Boolean = false,
)

@HiltViewModel
class ChargeSessionDetailViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: OdometrixSessionRepository,
    val liveClient: app.odometrix.core.network.LiveTelemetryClient,
) : ViewModel() {

    private var loadJob: Job? = null
    private val _ui = MutableStateFlow(ChargeSessionDetailUiState())
    val ui: StateFlow<ChargeSessionDetailUiState> = _ui.asStateFlow()
    val sessionState = sessionRepo.state
    val liveStatus = liveClient.status

    fun load(sessionId: String, vehicleId: String?, isRefresh: Boolean = false) {
        loadJob?.cancel()
        val resolvedVehicleId = vehicleId ?: sessionState.value.selectedVehicle?.id
        if (resolvedVehicleId.isNullOrBlank()) {
            _ui.update { it.copy(loading = false, isRefreshing = false, error = "No vehicle selected.") }
            return
        }
        loadJob = viewModelScope.launch {
            val switchingSession = _ui.value.loadedSessionId != sessionId
            _ui.update { cur ->
                cur.copy(
                    loading = !isRefresh,
                    isRefreshing = isRefresh,
                    session = if (switchingSession) null else cur.session,
                    live = if (switchingSession) null else cur.live,
                    curve = if (switchingSession) emptyList() else cur.curve,
                    error = null,
                )
            }
            val detailRes = runCatching { telemetryRepo.api.getChargeSessionDetail(sessionId, resolvedVehicleId) }
            detailRes.fold(
                onSuccess = { envelope ->
                    val detail = envelope.session
                    val curve = envelope.curve.ifEmpty {
                        runCatching { telemetryRepo.api.getChargeSessionReadings(sessionId, resolvedVehicleId).toCurvePoints() }
                            .getOrElse {
                                telemetryRepo.getChargeCurveCached(
                                    sessionId,
                                    resolvedVehicleId,
                                    forceRefresh = isRefresh
                                )
                                    .getOrDefault(emptyList())
                            }
                    }
                    val places = runCatching { telemetryRepo.api.listPlaces().places }.getOrDefault(emptyList())
                    val live = if (detail.isLive) {
                        runCatching { telemetryRepo.api.getLiveChargeSession(resolvedVehicleId) }.getOrNull()
                    } else null

                    _ui.update {
                        it.copy(
                            loading = false,
                            isRefreshing = false,
                            loadedSessionId = sessionId,
                            session = detail,
                            live = live,
                            curve = curve,
                            places = places,
                            error = null,
                        )
                    }

                    // Poll every 30s only while this exact viewed session is actively live
                    if (detail.isLive && detail.id == sessionId) {
                        while (isActive) {
                            delay(30_000L)
                            val refreshed = runCatching { telemetryRepo.api.getChargeSessionDetail(sessionId, resolvedVehicleId) }.getOrNull()
                            val refreshedLive = runCatching { telemetryRepo.api.getLiveChargeSession(resolvedVehicleId) }.getOrNull()
                            _ui.update { cur ->
                                if (cur.loadedSessionId != sessionId) {
                                    cur
                                } else {
                                    cur.copy(
                                        session = refreshed?.session?.takeIf { it.id == sessionId } ?: cur.session,
                                        live = refreshedLive,
                                        curve = refreshed?.curve?.takeIf { it.isNotEmpty() } ?: cur.curve,
                                    )
                                }
                            }
                            if (refreshed?.session?.isLive == false) break
                        }
                    }
                },
                onFailure = { e ->
                    _ui.update {
                        it.copy(
                            loading = false,
                            isRefreshing = false,
                            error = e.message ?: "Unable to load charging session.",
                        )
                    }
                },
            )
        }
    }

    fun applyCorrections(
        sessionId: String,
        vehicleId: String,
        locationMode: String,
        placeId: String?,
        costMode: String,
        costUsd: Double?,
    ) {
        viewModelScope.launch {
            _ui.update { it.copy(saving = true, error = null) }
            runCatching {
                telemetryRepo.api.patchChargeSession(
                    sessionId = sessionId,
                    vehicleId = vehicleId,
                    request = ChargeSessionCorrectionRequest(
                        placeId = if (locationMode == "saved_place") placeId else null,
                        locationMode = locationMode,
                        costMode = costMode,
                        costUsd = if (costMode == "manual") costUsd else null,
                    ),
                )
            }.fold(
                onSuccess = { updated -> _ui.update { it.copy(saving = false, session = updated) } },
                onFailure = { e -> _ui.update { it.copy(saving = false, error = e.message) } },
            )
        }
    }

    fun updateCostInline(
        sessionId: String,
        vehicleId: String,
        costMode: String,
        costUsd: Double?,
    ) {
        viewModelScope.launch {
            _ui.update { it.copy(saving = true, error = null) }
            runCatching {
                telemetryRepo.api.patchChargeSession(
                    sessionId = sessionId,
                    vehicleId = vehicleId,
                    request = ChargeSessionCorrectionRequest(
                        costMode = costMode,
                        costUsd = if (costMode == "manual") costUsd else null,
                    ),
                )
            }.fold(
                onSuccess = { updated ->
                    telemetryRepo.invalidate("charging_sessions:$vehicleId")
                    telemetryRepo.invalidate("charging_summary:$vehicleId")
                    _ui.update { it.copy(saving = false, session = updated) }
                },
                onFailure = { e -> _ui.update { it.copy(saving = false, error = e.message) } },
            )
        }
    }

    fun updateNetworkInline(
        sessionId: String,
        vehicleId: String,
        networkVendor: String?,
    ) {
        viewModelScope.launch {
            _ui.update { it.copy(saving = true, error = null) }
            runCatching {
                telemetryRepo.api.patchChargeSession(
                    sessionId = sessionId,
                    vehicleId = vehicleId,
                    request = ChargeSessionCorrectionRequest(
                        networkVendor = networkVendor.orEmpty(),
                    ),
                )
            }.fold(
                onSuccess = { updated ->
                    telemetryRepo.invalidate("charging_sessions:$vehicleId")
                    telemetryRepo.invalidate("charging_summary:$vehicleId")
                    _ui.update { it.copy(saving = false, session = updated) }
                },
                onFailure = { e -> _ui.update { it.copy(saving = false, error = e.message) } },
            )
        }
    }
}

@Composable
fun ChargingDashboardScreen(
    dashboardViewModel: DashboardViewModel,
    chargingViewModel: ChargingViewModel,
    onOpenSession: (String) -> Unit,
    ownershipEnabled: Boolean = false,
    ownershipSummary: OwnershipResponse? = null,
    onOpenOwnershipSettings: (() -> Unit)? = null,
    onOpenOwnershipFull: (() -> Unit)? = null,
) {
    val session by chargingViewModel.sessionState.collectAsState()
    val listUi by chargingViewModel.listUi.collectAsState()
    val localPrefs by dashboardViewModel.localPrefs.collectAsState()
    val tokens = OdometrixTheme.tokens
    val haptics = rememberAppHaptics()
    val vehicle = session.selectedVehicle
    val units = session.preferences.units
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(vehicle?.id, localPrefs.selectedTimeframePreset) {
        vehicle?.id?.let {
            chargingViewModel.loadSessions(it, localPrefs.selectedTimeframePreset)
            dashboardViewModel.loadEvInsights(it)
        }
    }

    var chargerTypeFilter by rememberSaveable { mutableStateOf("all") }

    val activeLiveSessionId = remember(listUi.sessions) {
        listUi.sessions
            .filter { it.isLive }
            .maxByOrNull { UnitConverter.parseIsoEpochMillis(it.startedAt ?: it.liveStartedAt) ?: Long.MIN_VALUE }
            ?.id
    }

    val filtered = remember(listUi.sessions, listUi.search, chargerTypeFilter) {
        listUi.sessions.filter { item ->
            val matchesSearch = listUi.search.isBlank() ||
                item.displayLocation.contains(listUi.search, true) ||
                (item.networkVendor ?: "").contains(listUi.search, true) ||
                (item.rivianCity ?: "").contains(listUi.search, true)
            val isDc = item.resolvedChargerType?.contains("dc", ignoreCase = true) == true
            val matchesType = when (chargerTypeFilter) {
                "ac" -> !isDc
                "dc" -> isDc
                else -> true
            }
            matchesSearch && matchesType
        }
    }

    val fastScrollEntries = remember(filtered) {
        filtered.map { sessionItem ->
            FastScrollEntry(
                itemKey = sessionItem.id,
                dateLabel = formatFastScrollDateLabel(sessionItem.startedAt),
            )
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    Box(modifier = Modifier.fillMaxSize()) {
    DashboardPageShell(
        slug = "charging",
        title = "Charging",
        viewModel = dashboardViewModel,
        showTitle = false,
        fastScrollEntries = fastScrollEntries,
        onRefreshExtra = {
            vehicle?.id?.let { chargingViewModel.loadSessions(it, localPrefs.selectedTimeframePreset, forceRefresh = true) }
        },
        extraBottomItems = {
            item(key = "charging-personal-bests", contentType = "charging-personal-bests") {
                val records by dashboardViewModel.vehicleRecords.collectAsState()
                records?.let { rec ->
                    app.odometrix.core.designsystem.PersonalBestsStrip(
                        records = rec,
                        units = units,
                        scope = app.odometrix.core.designsystem.PersonalBestsScope.CHARGING,
                        onOpenTrip = {},
                        onOpenCharge = onOpenSession,
                    )
                }
            }
            item(key = "charging-sessions-header", contentType = "charging-header") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ExpressiveSectionHeader(
                        title = "Charge Sessions",
                        subtitle = "${filtered.size} session${if (filtered.size == 1) "" else "s"}",
                        trailing = if (listUi.dayFilter != null) {
                            {
                                InputChip(
                                    selected = true,
                                    onClick = {
                                        haptics.toggle(false)
                                        vehicle?.id?.let { chargingViewModel.loadSessions(it, localPrefs.selectedTimeframePreset, null, forceRefresh = true) }
                                    },
                                    label = { Text(listUi.dayFilter!!) },
                                    trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = "Clear day filter", modifier = Modifier.size(16.dp)) },
                                )
                            }
                        } else null,
                    )

                    TonalFilterPillRow(
                        options = listOf("all" to "All", "ac" to "AC", "dc" to "DC"),
                        selectedKey = chargerTypeFilter,
                        onSelect = { chargerTypeFilter = it },
                    )

                    OutlinedTextField(
                        value = listUi.search,
                        onValueChange = chargingViewModel::updateSearch,
                        placeholder = { Text("Search location or network…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = if (listUi.search.isNotEmpty()) {
                            {
                                IconButton(onClick = { chargingViewModel.updateSearch("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                }
                            }
                        } else null,
                        singleLine = true,
                        shape = CircleShape,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (listUi.error != null) {
                item(key = "charging-sessions-error", contentType = "charging-error") {
                    ExpressiveErrorCard(
                        title = "Couldn't load charge sessions",
                        message = listUi.error!!,
                        onRetry = vehicle?.let { v -> { chargingViewModel.loadSessions(v.id, localPrefs.selectedTimeframePreset, forceRefresh = true) } },
                    )
                }
            } else if (!listUi.loading && filtered.isEmpty()) {
                item(key = "charging-sessions-empty", contentType = "charging-empty") {
                    ExpressiveEmptyState(
                        icon = Icons.Rounded.EvStation,
                        title = "No charge sessions found",
                        message = "Try expanding the date range or clearing your search.",
                    )
                }
            }

            itemsIndexed(
                items = filtered,
                key = { _, s -> s.id },
                contentType = { _, _ -> "charge-session-card" },
            ) { _, s ->
                val resolvedCharger = s.resolvedChargerType
                val isDc = resolvedCharger?.contains("dc", ignoreCase = true) == true
                val humanDate = remember(s.startedAt, s.liveStartedAt) {
                    UnitConverter.formatHumanDateTime(s.startedAt ?: s.liveStartedAt, fallback = "—")
                }
                val formattedEnergy = remember(s.resolvedEnergyKwh) {
                    UnitConverter.formatEnergy(s.resolvedEnergyKwh, fallback = "—")
                }
                val chargerTypeLabel = remember(resolvedCharger, s.isHome) {
                    resolvedCharger?.humanizeTelemetry() ?: if (s.isHome == true) "Home AC" else null
                }
                val socEnd = s.resolvedSocEnd
                val socDelta = s.resolvedSocDelta
                val startSocFrac = ((s.socStart ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f)
                val endSocFrac = ((socEnd ?: s.socStart ?: 0.0) / 100.0).toFloat().coerceIn(startSocFrac, 1f)
                val costText = remember(s.isFree, s.resolvedCostUsd) {
                    when {
                        s.isFree -> "Free"
                        s.resolvedCostUsd != null -> UnitConverter.formatCurrency(s.resolvedCostUsd, fallback = "")
                        else -> ""
                    }
                }
                val durationLabel = remember(s.durationSeconds) {
                    UnitConverter.formatDurationSeconds(s.durationSeconds, fallback = "")
                }
                val isSessionLive = s.id == activeLiveSessionId
                val liveMatch = if (isSessionLive) listUi.liveSession else null
                val effectiveEnergyKwh = s.resolvedEnergyKwh ?: liveMatch?.resolvedEnergyKwh
                val livePowerKw = liveMatch?.resolvedPowerKw ?: s.maxChargeRateKw?.takeIf { isSessionLive && it > 0.0 }
                val formattedEffectiveEnergy = remember(effectiveEnergyKwh) {
                    UnitConverter.formatEnergy(effectiveEnergyKwh, fallback = "—")
                }
                val metaLine = remember(humanDate, durationLabel, costText, isSessionLive, livePowerKw) {
                    buildList {
                        if (isSessionLive && livePowerKw != null && livePowerKw > 0.0) {
                            add(UnitConverter.formatPower(livePowerKw))
                        }
                        add(humanDate)
                        if (durationLabel.isNotBlank()) add(durationLabel)
                        if (costText.isNotBlank()) add(costText)
                    }.joinToString(" · ")
                }

                // Compact 2-line charge session card; emphasized & bold when actively charging
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = if (isSessionLive) {
                        tokens.statusPositive.copy(alpha = if (tokens.isDark) 0.14f else 0.10f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = if (isSessionLive) BorderStroke(2.dp, tokens.statusPositive) else null,
                    onClick = { onOpenSession(s.id) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem()
                        .riviamigoSharedBounds("charge-session-${s.id}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = if (isSessionLive) 18.dp else 15.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(if (isSessionLive) 5.dp else 3.dp),
                        ) {
                            if (isSessionLive) {
                                Surface(
                                    shape = CircleShape,
                                    color = tokens.statusPositive,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Bolt,
                                            contentDescription = null,
                                            modifier = Modifier.size(12.dp),
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                        )
                                        Text(
                                            text = "LIVE CHARGING",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                        )
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = s.compactLocation,
                                    style = if (isSessionLive) {
                                        MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold)
                                    } else {
                                        MaterialTheme.typography.titleMedium
                                    },
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = if (isDc) {
                                        tokens.statusWarning.copy(alpha = if (tokens.isDark) 0.24f else 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    },
                                ) {
                                    Text(
                                        text = if (isDc) "DC" else "AC",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (isSessionLive) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (isDc) tokens.statusWarning else MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFeatureSettings = "tnum",
                                    fontWeight = if (isSessionLive) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (isSessionLive) tokens.statusPositive else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        val energyText = when {
                            effectiveEnergyKwh != null && effectiveEnergyKwh > 0.0 -> "+$formattedEffectiveEnergy"
                            isSessionLive && livePowerKw != null && livePowerKw > 0.0 -> UnitConverter.formatPower(livePowerKw)
                            isSessionLive -> "Charging"
                            effectiveEnergyKwh != null -> "+$formattedEffectiveEnergy"
                            else -> "—"
                        }
                        Text(
                            text = energyText,
                            style = (if (isSessionLive) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium).copy(
                                fontWeight = if (isSessionLive) FontWeight.ExtraBold else FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (effectiveEnergyKwh != null || isSessionLive) tokens.statusPositive else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        },
    )
    app.odometrix.core.designsystem.ExpressiveSnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier.align(Alignment.BottomCenter),
    )
    }
}

@Composable
private fun InlineEditableCostChip(
    costText: String,
    initialCostUsd: Double?,
    isFree: Boolean,
    canEdit: Boolean,
    onSave: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = OdometrixTheme.tokens
    val haptics = rememberAppHaptics()
    var editing by remember { mutableStateOf(false) }
    var draft by remember(initialCostUsd, isFree) {
        mutableStateOf(
            when {
                isFree -> "0.00"
                initialCostUsd != null -> "%.2f".format(initialCostUsd)
                else -> ""
            },
        )
    }

    if (editing && canEdit) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { input ->
                    val filtered = input.filter { it.isDigit() || it == '.' }
                    if (filtered.count { it == '.' } <= 1) draft = filtered
                },
                prefix = { Text("$") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        val parsed = draft.toDoubleOrNull()
                        if (parsed != null && parsed >= 0.0) {
                            haptics.confirm()
                            editing = false
                            onSave(parsed)
                        }
                    },
                ),
                modifier = Modifier.width(104.dp),
            )
            IconButton(
                onClick = {
                    val parsed = draft.toDoubleOrNull()
                    if (parsed != null && parsed >= 0.0) {
                        haptics.confirm()
                        editing = false
                        onSave(parsed)
                    }
                },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Save cost",
                    tint = tokens.statusPositive,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = {
                    haptics.click()
                    editing = false
                },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Cancel cost edit",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    } else {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = modifier
                .clip(CircleShape)
                .then(
                    if (canEdit) {
                        Modifier.clickable {
                            haptics.click()
                            editing = true
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = costText,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (isFree) tokens.statusPositive else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                if (canEdit) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit cost",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChargeCardMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChargeSessionDetailScreen(
    sessionId: String,
    viewModel: ChargeSessionDetailViewModel,
    onBack: () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    val appSession by viewModel.sessionState.collectAsState()
    val context = LocalContext.current
    val tokens = OdometrixTheme.tokens
    val haptics = rememberAppHaptics()
    val units = appSession.preferences.units
    val vehicle = appSession.selectedVehicle
    val canManage = vehicle?.canManage == true

    LaunchedEffect(sessionId, vehicle?.id) {
        viewModel.load(sessionId, vehicle?.id)
    }

    var showCorrections by remember { mutableStateOf(false) }
    var showSourceInfo by remember { mutableStateOf(false) }
    val detailSnackbarHost = remember { SnackbarHostState() }
    val liveStatus by viewModel.liveStatus.collectAsState()

    LaunchedEffect(ui.error) {
        ui.error?.takeIf { it.isNotBlank() }?.let { msg ->
            detailSnackbarHost.showSnackbar(msg)
        }
    }

    val s = if (ui.loadedSessionId == sessionId) ui.session else null

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { app.odometrix.core.designsystem.ExpressiveSnackbarHost(detailSnackbarHost) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                title = {
                    Column {
                        Text(
                            text = s?.compactLocation ?: "Charge Session",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        UnitConverter.formatHumanDateTime(s?.startedAt)
                            .takeIf { it != UnitConverter.NO_DATA }
                            ?.let { ts ->
                                Text(
                                    text = ts,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        haptics.click()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (s != null && canManage) {
                        IconButton(onClick = {
                            haptics.click()
                            showCorrections = true
                        }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit corrections", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                },
            )
        },
    ) { padding ->
        ExpressivePullToRefreshBox(
            isRefreshing = ui.isRefreshing,
            onRefresh = { viewModel.load(sessionId, vehicle?.id, isRefresh = true) },
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .consumeWindowInsets(padding),
        ) {
        if (ui.loading && s == null) {
            ExpressiveLoadingSkeleton(
                showHeroCard = true,
                cardCount = 2,
                loadingLabel = "Loading charging session…",
                modifier = Modifier.fillMaxSize(),
            )
        } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (ui.error != null) {
                item(key = "error") {
                    ExpressiveErrorCard(
                        title = "Unable to load charging session",
                        message = ui.error!!,
                        onRetry = { viewModel.load(sessionId, vehicle?.id) },
                    )
                }
            }

            if (s != null) {
                val live = ui.live
                val effectiveEnergyKwh = s.resolvedEnergyKwh ?: live?.resolvedEnergyKwh
                val effectiveSocEnd = s.resolvedSocEnd ?: live?.resolvedSocPct
                val effectiveSocDelta = if (s.socStart != null && effectiveSocEnd != null) {
                    (effectiveSocEnd - s.socStart!!).toInt()
                } else null
                val effectiveDurationSeconds = s.durationSeconds ?: live?.resolvedTimeElapsedSeconds
                val curvePowerReadings = ui.curve.mapNotNull { it.resolvedPowerKw?.takeIf { kw -> kw.isFinite() && kw > 0.1 } }
                val avgPowerKw = s.resolvedAveragePowerKw
                    ?: (if (effectiveEnergyKwh != null && effectiveEnergyKwh > 0.0 && effectiveDurationSeconds != null && effectiveDurationSeconds >= 60L) {
                        effectiveEnergyKwh / (effectiveDurationSeconds / 3600.0)
                    } else null)
                    ?: curvePowerReadings.takeIf { it.isNotEmpty() }?.average()
                val peakPowerKw = listOfNotNull(
                    s.resolvedPeakPowerKw,
                    live?.resolvedPowerKw?.takeIf { it > 0.0 },
                    curvePowerReadings.maxOrNull(),
                    avgPowerKw,
                ).maxOrNull()
                val effectiveCostUsd = s.resolvedCostUsd ?: live?.resolvedCurrentPrice
                val chargerTypeLabel = s.resolvedChargerType?.humanizeTelemetry()
                    ?: if (s.isHome == true) "Home AC" else null

                val lat = s.resolvedLat
                val lng = s.resolvedLng
                val isDc = s.resolvedChargerType?.contains("dc", ignoreCase = true) == true
                val canNavigate = (lat != null && lng != null) ||
                    (!s.locationName.isNullOrBlank()) ||
                    (!s.rivianCity.isNullOrBlank())
                val startSocFrac = ((s.socStart ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f)
                val endSocFrac = ((effectiveSocEnd ?: s.socStart ?: 0.0) / 100.0).toFloat().coerceIn(startSocFrac, 1f)
                val rangeAddedText = s.rangeAddedMiles?.let {
                    "+${UnitConverter.formatDistance(it, units, 0, fallback = "—")}"
                } ?: "—"
                val costDisplay = if (s.isFree) "Free" else UnitConverter.formatCurrency(effectiveCostUsd, fallback = "—")

                // 1. Session Metrics Summary Card FIRST (above the map)
                item(key = "session-metrics") {
                    var editingCostInline by remember(s.id) { mutableStateOf(false) }
                    var costDraft by remember(s.id, effectiveCostUsd) {
                        mutableStateOf(effectiveCostUsd?.takeIf { it > 0.0 }?.let { "%.2f".format(it) }.orEmpty())
                    }
                    ExpressiveCard(shape = MaterialTheme.shapes.extraLarge) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Energy", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = effectiveEnergyKwh?.let { "+${UnitConverter.formatEnergy(it, fallback = "—")}" } ?: "—",
                                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                        color = if (effectiveEnergyKwh != null) tokens.statusPositive else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Range", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = rangeAddedText,
                                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            haptics.click()
                                            editingCostInline = !editingCostInline
                                        }
                                        .padding(2.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text("Cost", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = "Edit cost",
                                            modifier = Modifier.size(11.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = costDisplay,
                                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                        color = if (s.isFree) tokens.statusPositive else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                }
                            }

                            if (editingCostInline && vehicle != null) {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        OutlinedTextField(
                                            value = costDraft,
                                            onValueChange = { costDraft = it },
                                            label = { Text("Cost (USD)") },
                                            placeholder = { Text("e.g. 14.50") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Decimal,
                                                imeAction = ImeAction.Done,
                                            ),
                                            keyboardActions = KeyboardActions(
                                                onDone = {
                                                    val parsed = costDraft.trim().toDoubleOrNull()
                                                    if (parsed != null && parsed >= 0.0) {
                                                        viewModel.updateCostInline(s.id, vehicle.id, if (parsed == 0.0) "free" else "manual", parsed)
                                                        editingCostInline = false
                                                    }
                                                },
                                            ),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            FilledTonalButton(
                                                onClick = {
                                                    val parsed = costDraft.trim().toDoubleOrNull()
                                                    if (parsed != null && parsed >= 0.0) {
                                                        viewModel.updateCostInline(s.id, vehicle.id, if (parsed == 0.0) "free" else "manual", parsed)
                                                        editingCostInline = false
                                                    }
                                                },
                                                modifier = Modifier.weight(1f),
                                            ) { Text("Save") }
                                            OutlinedButton(
                                                onClick = {
                                                    viewModel.updateCostInline(s.id, vehicle.id, "free", null)
                                                    editingCostInline = false
                                                },
                                            ) { Text("Free") }
                                            OutlinedButton(
                                                onClick = {
                                                    viewModel.updateCostInline(s.id, vehicle.id, "automatic", null)
                                                    costDraft = ""
                                                    editingCostInline = false
                                                },
                                            ) { Text("Reset") }
                                        }
                                    }
                                }
                            }

                            if (s.socStart != null || effectiveSocEnd != null) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = if (effectiveSocDelta != null && effectiveSocDelta > 0) "+$effectiveSocDelta% battery" else "Battery",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        val socRangeText = when {
                                            s.socStart != null && effectiveSocEnd != null -> "${s.socStart!!.toInt()}% → ${effectiveSocEnd.toInt()}%"
                                            effectiveSocEnd != null -> "${effectiveSocEnd.toInt()}%"
                                            else -> "${s.socStart!!.toInt()}%"
                                        }
                                        Text(
                                            text = socRangeText,
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                            color = if (isDc) tokens.statusWarning else socStatusColor(effectiveSocEnd ?: s.socStart),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(endSocFrac)
                                                .fillMaxHeight()
                                                .clip(CircleShape)
                                                .background(if (isDc) tokens.statusWarning else tokens.statusPositive),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(startSocFrac)
                                                .fillMaxHeight()
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.outlineVariant),
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CompactStatTile(
                                    label = "Peak",
                                    value = UnitConverter.formatPower(peakPowerKw, fallback = "—"),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                )
                                CompactStatTile(
                                    label = "Average",
                                    value = UnitConverter.formatPower(avgPowerKw, fallback = "—"),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                )
                                CompactStatTile(
                                    label = "Duration",
                                    value = UnitConverter.formatDurationSeconds(effectiveDurationSeconds, fallback = "—"),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                )
                            }
                        }
                    }
                }

                // Live Active Session Strip ABOVE the map (with Rate & Left fallbacks)
                if (s.isLive && (live != null || liveStatus?.isCharging == true)) {
                    item(key = "live") {
                        val effectiveLivePower = live?.resolvedPowerKw ?: liveStatus?.chargePowerKw ?: avgPowerKw
                        val effectiveRateMph = live?.resolvedChargeRateMph
                            ?: effectiveLivePower?.takeIf { it > 0.2 }?.times(2.35)
                        val liveRateLabel = effectiveRateMph?.let { mph ->
                            val converted = UnitConverter.convertForDisplay(mph, "mph", units) ?: mph
                            val unitLabel = if (units.speedUnit == "kmh") "km/hr" else "mi/hr"
                            "${converted.toInt()} $unitLabel"
                        } ?: "—"
                        val effectiveLeftMin = live?.resolvedTimeRemainingMin
                            ?: liveStatus?.timeToEndOfChargeMin?.toDouble()
                        val leftLabel = effectiveLeftMin?.takeIf { it > 0 }?.let { mins ->
                            val totalMin = mins.toInt()
                            val h = totalMin / 60
                            val m = totalMin % 60
                            if (h > 0) "${h}hr ${m}m" else "${m} min"
                        } ?: "—"
                        ExpressiveCard(emphasized = true) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = tokens.statusPositive)
                                    Text("Live Charging Session", style = MaterialTheme.typography.titleMedium, color = tokens.statusPositive)
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Power: ${UnitConverter.formatPower(effectiveLivePower, fallback = "—")}", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                                    Text("Rate: $liveRateLabel", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                                    Text("Left: $leftLabel", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                                }
                            }
                        }
                    }
                }

                // 2. Hero Map + Location Card (shared-element target)
                item(key = "meta") {
                    var editingNetworkInline by remember(s.id) { mutableStateOf(false) }
                    var networkDraft by remember(s.id, s.networkVendor) { mutableStateOf(s.networkVendor.orEmpty()) }
                    ExpressiveCard(
                        emphasized = s.isLive,
                        shape = MaterialTheme.shapes.extraLarge,
                        modifier = Modifier.riviamigoSharedBounds("charge-session-$sessionId"),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (lat != null && lng != null) {
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    val chargerPin = remember(lat, lng, s, isDc) {
                                        listOf(
                                            app.odometrix.core.maps.MapLocationPin(
                                                id = "charger",
                                                name = s.displayLocation,
                                                address = s.rivianCity,
                                                badge = if (isDc) "DC Fast" else "AC",
                                                detail = s.networkVendor,
                                                point = GeoPoint(lat, lng),
                                            ),
                                        )
                                    }
                                    RiviamigoMapSurface(
                                        routes = emptyList(),
                                        locations = chargerPin,
                                        height = 180.dp,
                                        vehicleLocation = GeoPoint(lat, lng),
                                        mapStyle = appSession.preferences.mapStyle,
                                        interactive = false,
                                        popupTitle = s.displayLocation,
                                        popupSubtitle = listOfNotNull(s.networkVendor, s.rivianCity).joinToString(" · "),
                                        navigationTarget = GeoPoint(lat, lng),
                                        navigationLabel = s.displayLocation,
                                    )
                                    val badgeLabel = when {
                                        s.isLive -> "Live · ${UnitConverter.formatPower(live?.resolvedPowerKw ?: avgPowerKw, fallback = "Charging")}"
                                        isDc -> "DC Fast"
                                        else -> "AC"
                                    }
                                    val badgeBg = if (s.isLive || isDc) {
                                        tokens.statusWarning.copy(alpha = 0.90f)
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f)
                                    }
                                    val badgeFg = if (s.isLive || isDc) {
                                        MaterialTheme.colorScheme.surface
                                    } else {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = badgeBg,
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(12.dp),
                                    ) {
                                        Text(
                                            text = badgeLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = badgeFg,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = s.displayLocation,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sub = listOfNotNull(
                                        s.networkVendor,
                                        s.rivianCity,
                                        chargerTypeLabel,
                                    ).distinct().joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable {
                                                    haptics.click()
                                                    editingNetworkInline = !editingNetworkInline
                                                },
                                        ) {
                                            Text(
                                                text = sub,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "Edit network",
                                                modifier = Modifier.size(12.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = "Add network",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable {
                                                    haptics.click()
                                                    editingNetworkInline = !editingNetworkInline
                                                },
                                        )
                                    }
                                    if (editingNetworkInline && vehicle != null) {
                                        val suggestedNetworks = remember {
                                            listOf(
                                                "Tesla",
                                                "Rivian",
                                                "Electrify America",
                                                "EVgo",
                                                "ChargePoint",
                                                "IONNA",
                                                "Blink",
                                                "Home",
                                            )
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                        ) {
                                            suggestedNetworks.forEach { preset ->
                                                val isSelected = networkDraft.trim().equals(preset, ignoreCase = true)
                                                FilterChip(
                                                    selected = isSelected,
                                                    onClick = {
                                                        haptics.click()
                                                        networkDraft = preset
                                                    },
                                                    label = { Text(preset, maxLines = 1) },
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        OutlinedTextField(
                                            value = networkDraft,
                                            onValueChange = { networkDraft = it },
                                            label = { Text("Network (or custom)") },
                                            placeholder = { Text("Tesla, Rivian, Electrify America…") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            FilledTonalButton(
                                                onClick = {
                                                    viewModel.updateNetworkInline(s.id, vehicle.id, networkDraft.trim().ifBlank { null })
                                                    editingNetworkInline = false
                                                },
                                                modifier = Modifier.weight(1f),
                                            ) { Text("Save") }
                                            OutlinedButton(
                                                onClick = {
                                                    viewModel.updateNetworkInline(s.id, vehicle.id, null)
                                                    networkDraft = ""
                                                    editingNetworkInline = false
                                                },
                                            ) { Text("Reset") }
                                        }
                                    }
                                }
                                if (canNavigate) {
                                    FilledTonalIconButton(
                                        onClick = {
                                            haptics.click()
                                            NavigationIntents.openLocation(
                                                context = context,
                                                latitude = lat,
                                                longitude = lng,
                                                label = s.displayLocation,
                                                query = s.locationName ?: s.displayLocation,
                                            )
                                        },
                                        modifier = Modifier.size(38.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Directions,
                                            contentDescription = "Open in navigation app",
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ChargeSessionTraceChart
                item(key = "curve") {
                    ExpressiveCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    ExpressiveIconBadge(
                                        icon = Icons.AutoMirrored.Rounded.ShowChart,
                                        containerColor = tokens.accent.copy(alpha = if (tokens.isDark) 0.18f else 0.12f),
                                        contentColor = tokens.accent,
                                        modifier = Modifier.size(36.dp),
                                    )
                                    Text("Charge Curve & Power Trace", style = MaterialTheme.typography.titleMedium)
                                }
                            }
                            if (ui.curve.isEmpty()) {
                                Text(
                                    text = "No charge curve trace samples were recorded for this session.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 12.dp),
                                )
                            } else {
                                ChargeSessionTraceChart(points = ui.curve, showReadings = false)
                            }
                        }
                    }
                }
            }
        }
        }
        NonShiftingTopProgressBar(
            visible = ui.loading && s != null && !ui.isRefreshing,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        }
    }

    if (showSourceInfo && s != null) {
        AlertDialog(
            onDismissRequest = { showSourceInfo = false },
            title = { Text("Session Source Info") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Network: ${s.networkVendor ?: "Unknown"}")
                    Text("City: ${s.rivianCity ?: "Unknown"}")
                }
            },
            confirmButton = { TextButton(onClick = { showSourceInfo = false }) { Text("Close") } },
        )
    }

    if (showCorrections && s != null && vehicle != null) {
        var locMode by remember(s) { mutableStateOf(s.locationOverrideMode ?: "automatic") }
        var selectedPlaceId by remember(s) { mutableStateOf<String?>(null) }
        var costMode by remember(s) { mutableStateOf(s.costOverrideMode ?: "automatic") }
        var manualCostText by remember(s) { mutableStateOf(s.costUsd?.toString().orEmpty()) }

        ModalBottomSheet(onDismissRequest = { showCorrections = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("Edit Session Corrections", style = MaterialTheme.typography.titleLarge)
                Text("Location Mode", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("automatic" to "Auto", "saved_place" to "Saved Place", "none" to "None").forEachIndexed { idx, (k, l) ->
                        SegmentedButton(selected = locMode == k, onClick = { locMode = k }, shape = SegmentedButtonDefaults.itemShape(idx, 3)) { Text(l) }
                    }
                }
                if (locMode == "saved_place") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ui.places.forEach { place ->
                            FilterChip(
                                selected = selectedPlaceId == place.id,
                                onClick = { selectedPlaceId = place.id },
                                label = { Text(place.name) },
                            )
                        }
                    }
                }
                Text("Cost Mode", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("automatic" to "Auto", "free" to "Free", "manual" to "Manual").forEachIndexed { idx, (k, l) ->
                        SegmentedButton(selected = costMode == k, onClick = { costMode = k }, shape = SegmentedButtonDefaults.itemShape(idx, 3)) { Text(l) }
                    }
                }
                if (costMode == "manual") {
                    OutlinedTextField(
                        value = manualCostText,
                        onValueChange = { manualCostText = it },
                        label = { Text("Total Cost (USD)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Button(
                    onClick = {
                        viewModel.applyCorrections(sessionId, vehicle.id, locMode, selectedPlaceId, costMode, manualCostText.toDoubleOrNull())
                        showCorrections = false
                    },
                    enabled = !ui.saving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                ) { Text("Save Corrections") }
            }
        }
    }
}

@Composable
private fun ChargingOwnershipSummaryCard(
    summary: OwnershipResponse?,
    units: UnitPreferences,
    onOpenFull: (() -> Unit)?,
    onOpenSettings: (() -> Unit)?,
) {
    val tokens = OdometrixTheme.tokens
    val months = summary?.usage?.months.orEmpty()
    val totalChargingCost = months.sumOf { it.chargingCostUsd }
    val fastChargingCost = months.sumOf { it.fastCostUsd }
    val totalChargedKwh = months.sumOf { it.chargedKwh }
    val totalMiles = months.sumOf { it.miles }
    val costPerKwh = if (totalChargedKwh > 0.1) totalChargingCost / totalChargedKwh else null
    val costPerDistance = if (totalMiles > 1.0) {
        val dist = if (units.distanceUnit == "kilometers") totalMiles * UnitConverter.MILES_TO_KM else totalMiles
        totalChargingCost / dist
    } else null
    val distLabel = if (units.distanceUnit == "kilometers") "km" else "mi"

    ExpressiveCard(
        onClick = onOpenFull,
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpressiveSectionHeader(
                title = "Ownership & Charging Costs",
                subtitle = if (summary == null) {
                    "Loading cost insights…"
                } else if (!summary.isEffectivelyConfigured) {
                    "Configure vehicle costs for full TCO"
                } else {
                    "${months.size} tracked month${if (months.size == 1) "" else "s"}"
                },
                leading = {
                    ExpressiveIconBadge(
                        icon = Icons.Rounded.AccountBalanceWallet,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(38.dp),
                    )
                },
                trailing = {
                    if (onOpenSettings != null) {
                        TextButton(onClick = onOpenSettings) { Text("Configure") }
                    } else if (onOpenFull != null) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
            )
            if (summary != null && (months.isNotEmpty() || summary.breakdowns.isNotEmpty())) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Total Charging",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = UnitConverter.formatCurrency(totalChargingCost),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "DC Fast: ${UnitConverter.formatCurrency(fastChargingCost)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Avg Rate",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = costPerKwh?.let { "$${"%.2f".format(it)}/kWh" } ?: UnitConverter.NO_DATA,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = if (costPerKwh != null) tokens.statusPositive else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = costPerDistance?.let { "$${"%.2f".format(it)}/$distLabel" } ?: "Energy cost",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
