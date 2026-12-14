package app.odometrix.feature.charging

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import app.odometrix.core.designsystem.ExpressiveCard
import app.odometrix.core.designsystem.ExpressiveEmptyState
import app.odometrix.core.designsystem.ExpressiveErrorCard
import app.odometrix.core.designsystem.ExpressiveIconBadge
import app.odometrix.core.designsystem.ExpressiveLoadingSkeleton
import app.odometrix.core.designsystem.ExpressivePullToRefreshBox
import app.odometrix.core.designsystem.ExpressiveSectionHeader
import app.odometrix.core.designsystem.FastScrollEntry
import app.odometrix.core.designsystem.NonShiftingTopProgressBar
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.designsystem.SensorChipCard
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
            _listUi.update {
                it.copy(
                    loading = false,
                    loadedAtMs = System.currentTimeMillis(),
                    loadedKey = key,
                    error = res.exceptionOrNull()?.message,
                    sessions = res.getOrNull()?.resolvedSessions ?: it.sessions,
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
) : ViewModel() {

    private val _ui = MutableStateFlow(ChargeSessionDetailUiState())
    val ui: StateFlow<ChargeSessionDetailUiState> = _ui.asStateFlow()
    val sessionState = sessionRepo.state

    fun load(sessionId: String, vehicleId: String?, isRefresh: Boolean = false) {
        val resolvedVehicleId = vehicleId ?: sessionState.value.selectedVehicle?.id
        if (resolvedVehicleId.isNullOrBlank()) {
            _ui.update { it.copy(loading = false, isRefreshing = false, error = "No vehicle selected.") }
            return
        }
        viewModelScope.launch {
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

                    // Poll every 30s while active
                    if (detail.isLive) {
                        while (isActive) {
                            delay(30_000L)
                            val refreshed = runCatching { telemetryRepo.api.getChargeSessionDetail(sessionId, resolvedVehicleId) }.getOrNull()
                            val refreshedLive = runCatching { telemetryRepo.api.getLiveChargeSession(resolvedVehicleId) }.getOrNull()
                            _ui.update { cur ->
                                cur.copy(
                                    session = refreshed?.session ?: cur.session,
                                    live = refreshedLive,
                                    curve = refreshed?.curve?.takeIf { it.isNotEmpty() } ?: cur.curve,
                                )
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
        vehicle?.id?.let { chargingViewModel.loadSessions(it, localPrefs.selectedTimeframePreset) }
    }

    val filtered = remember(listUi.sessions, listUi.search) {
        if (listUi.search.isBlank()) listUi.sessions
        else listUi.sessions.filter {
            it.displayLocation.contains(listUi.search, true) ||
                (it.networkVendor ?: "").contains(listUi.search, true) ||
                (it.rivianCity ?: "").contains(listUi.search, true)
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
                        s.resolvedCostUsd != null -> UnitConverter.formatCurrency(s.resolvedCostUsd, fallback = "—")
                        else -> "—"
                    }
                }

                ExpressiveCard(
                    emphasized = s.isLive,
                    shape = RoundedCornerShape(22.dp),
                    onClick = { onOpenSession(s.id) },
                    modifier = Modifier
                        .animateItem()
                        .riviamigoSharedBounds("charge-session-${s.id}"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Top row: Top-left category icon + compact location & date, Energy & Cost + chevron on right
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ExpressiveIconBadge(
                                icon = if (isDc) Icons.Rounded.Bolt else if (s.isHome == true) Icons.Rounded.Home else Icons.Rounded.EvStation,
                                containerColor = if (isDc) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                                contentColor = if (isDc) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                                modifier = Modifier.size(38.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = s.compactLocation,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (s.isLive) "$humanDate · Live" else humanDate,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = if (s.isLive) tokens.statusPositive else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = formattedEnergy,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = if (s.resolvedEnergyKwh != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                    InlineEditableCostChip(
                                        costText = costText,
                                        initialCostUsd = s.resolvedCostUsd,
                                        isFree = s.isFree,
                                        canEdit = vehicle?.canManage == true,
                                        onSave = { newCost ->
                                            vehicle?.id?.let { vid ->
                                                chargingViewModel.updateSessionCost(
                                                    vehicleId = vid,
                                                    sessionId = s.id,
                                                    newCostUsd = newCost,
                                                    onSuccess = {
                                                        dashboardViewModel.loadDashboard(
                                                            slug = "charging",
                                                            vehicleId = vid,
                                                            timeframe = TimeframeBounds.fromPreset(localPrefs.selectedTimeframePreset),
                                                            isRefresh = true,
                                                        )
                                                    },
                                                    onError = { msg ->
                                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                                    },
                                                )
                                            }
                                        },
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        // Visual SoC Gain Bar + Charger Type pill cleanly aligned
                        if (s.socStart != null || socEnd != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        val socText = when {
                                            s.socStart != null && socEnd != null -> "Battery ${s.socStart!!.toInt()}% → ${socEnd.toInt()}%"
                                            socEnd != null -> "Battery ${socEnd.toInt()}%"
                                            else -> "Started at ${s.socStart!!.toInt()}%"
                                        }
                                        Text(
                                            text = socText,
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        val deltaInt = socDelta?.toInt()
                                        if (deltaInt != null && deltaInt > 0) {
                                            Text(
                                                text = "+$deltaInt%",
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontFeatureSettings = "tnum",
                                                ),
                                                color = tokens.statusPositive,
                                            )
                                        }
                                    }
                                    if (chargerTypeLabel != null) {
                                        Surface(
                                            shape = CircleShape,
                                            color = if (isDc) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHighest
                                            },
                                        ) {
                                            Text(
                                                text = chargerTypeLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isDc) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(endSocFrac)
                                            .fillMaxHeight()
                                            .clip(CircleShape)
                                            .background(if (isDc) tokens.accent else tokens.statusPositive),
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
                        } else if (chargerTypeLabel != null) {
                            Surface(
                                shape = CircleShape,
                                color = if (isDc) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                            ) {
                                Text(
                                    text = chargerTypeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isDc) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                )
                            }
                        }

                        // Symmetrical 3-column readable metric strip with subtle hairlines
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ChargeCardMetric(
                                    label = "Peak",
                                    value = UnitConverter.formatPower(s.resolvedPeakPowerKw, fallback = "—"),
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(24.dp)
                                        .background(
                                            MaterialTheme.colorScheme.outlineVariant.copy(
                                                alpha = 0.5f
                                            )
                                        ),
                                )
                                ChargeCardMetric(
                                    label = "Avg",
                                    value = UnitConverter.formatPower(s.resolvedAveragePowerKw, fallback = "—"),
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(24.dp)
                                        .background(
                                            MaterialTheme.colorScheme.outlineVariant.copy(
                                                alpha = 0.5f
                                            )
                                        ),
                                )
                                ChargeCardMetric(
                                    label = "Duration",
                                    value = UnitConverter.formatDurationSeconds(s.durationSeconds, fallback = "—"),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        },
    )
    SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(16.dp),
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
    var showReadings by remember { mutableStateOf(true) }

    val s = if (ui.loadedSessionId == sessionId) ui.session else null

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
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
                    if (s != null) {
                        IconButton(onClick = {
                            haptics.click()
                            showSourceInfo = true
                        }) {
                            Icon(Icons.Rounded.Info, contentDescription = "Source info", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (canManage) {
                            IconButton(onClick = {
                                haptics.click()
                                showCorrections = true
                            }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit corrections", tint = MaterialTheme.colorScheme.primary)
                            }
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

                // Header metadata card (shared-element morph target from list card)
                item(key = "meta") {
                    val canNavigate = (s.resolvedLat != null && s.resolvedLng != null) ||
                        (!s.locationName.isNullOrBlank()) ||
                        (!s.rivianCity.isNullOrBlank())
                    ExpressiveCard(
                        modifier = Modifier.riviamigoSharedBounds("charge-session-$sessionId"),
                    ) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (canNavigate) {
                                            Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    haptics.click()
                                                    NavigationIntents.openLocation(
                                                        context = context,
                                                        latitude = s.resolvedLat,
                                                        longitude = s.resolvedLng,
                                                        label = s.displayLocation,
                                                        query = s.locationName ?: s.displayLocation,
                                                    )
                                                }
                                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                        } else {
                                            Modifier
                                        },
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = s.displayLocation,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    val sub = listOfNotNull(
                                        s.networkVendor,
                                        s.rivianCity,
                                        chargerTypeLabel,
                                    ).distinct().joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (canNavigate) {
                                        Text(
                                            text = "Tap address for directions",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                if (canNavigate) {
                                    FilledTonalIconButton(
                                        onClick = {
                                            haptics.click()
                                            NavigationIntents.openLocation(
                                                context = context,
                                                latitude = s.resolvedLat,
                                                longitude = s.resolvedLng,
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
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                peakPowerKw?.let { peak ->
                                    AssistChip(
                                        onClick = {},
                                        leadingIcon = { Icon(Icons.Rounded.Bolt, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(16.dp)) },
                                        label = { Text("Peak ${UnitConverter.formatPower(peak, fallback = "—")}") },
                                    )
                                }
                                avgPowerKw?.let { avg ->
                                    AssistChip(
                                        onClick = {},
                                        leadingIcon = { Icon(Icons.Rounded.Speed, contentDescription = null, tint = tokens.statusPositive, modifier = Modifier.size(16.dp)) },
                                        label = { Text("Avg ${UnitConverter.formatPower(avg, fallback = "—")}") },
                                    )
                                }
                                chargerTypeLabel?.let { ct ->
                                    AssistChip(
                                        onClick = {},
                                        leadingIcon = { Icon(Icons.Rounded.Power, contentDescription = null, tint = tokens.statusInfo, modifier = Modifier.size(16.dp)) },
                                        label = { Text(ct) },
                                    )
                                }
                                if (s.isHome == true) {
                                    AssistChip(
                                        onClick = {},
                                        leadingIcon = { Icon(Icons.Rounded.Home, contentDescription = null, tint = tokens.statusPositive, modifier = Modifier.size(16.dp)) },
                                        label = { Text("Home", color = tokens.statusPositive) },
                                    )
                                }
                            }
                        }
                    }
                }

                // 6 KPI cards (Energy, SoC, Peak Power, Avg Power, Duration, Cost)
                item(key = "kpis") {
                    val socRangeValue = when {
                        s.socStart != null && effectiveSocEnd != null -> "${s.socStart!!.toInt()}% → ${effectiveSocEnd.toInt()}%"
                        effectiveSocEnd != null -> "${effectiveSocEnd.toInt()}%"
                        s.socStart != null -> "${s.socStart!!.toInt()}%"
                        else -> "—"
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SensorChipCard(
                                label = "Energy Added",
                                value = UnitConverter.formatEnergy(effectiveEnergyKwh, fallback = "—"),
                                subtitle = s.rangeAddedMiles?.let { "+${UnitConverter.formatDistance(it, units, 0, fallback = "—")}" },
                                iconName = "zap",
                                accentBorder = true,
                                modifier = Modifier.weight(1f),
                            )
                            SensorChipCard(
                                label = "Battery SoC",
                                value = socRangeValue,
                                subtitle = effectiveSocDelta?.takeIf { it > 0 }?.let { "+$it%" },
                                iconName = "battery-charging",
                                seriesSlot = "series-03",
                                valueColorOverride = socStatusColor(effectiveSocEnd),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SensorChipCard(
                                label = "Peak Power",
                                value = UnitConverter.formatPower(peakPowerKw, fallback = "—"),
                                iconName = "zap",
                                seriesSlot = "series-01",
                                modifier = Modifier.weight(1f),
                            )
                            SensorChipCard(
                                label = "Average Power",
                                value = UnitConverter.formatPower(avgPowerKw, fallback = "—"),
                                iconName = "activity",
                                seriesSlot = "series-04",
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SensorChipCard(
                                label = "Duration",
                                value = UnitConverter.formatDurationSeconds(effectiveDurationSeconds, fallback = "—"),
                                iconName = "clock",
                                seriesSlot = "series-02",
                                modifier = Modifier.weight(1f),
                            )
                            SensorChipCard(
                                label = "Cost",
                                value = if (s.isFree) "Free" else UnitConverter.formatCurrency(effectiveCostUsd, fallback = "—"),
                                subtitle = s.costOverrideMode?.takeIf { it != "automatic" }?.humanizeTelemetry(),
                                iconName = "dollar-sign",
                                seriesSlot = "series-10",
                                valueColorOverride = if (s.isFree) tokens.statusPositive else null,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                // Static-to-popup Location Map card when coordinates exist
                val lat = s.resolvedLat
                val lng = s.resolvedLng
                if (lat != null && lng != null) {
                    item(key = "location-map") {
                        ExpressiveCard {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                ExpressiveSectionHeader(
                                    title = "Location",
                                    subtitle = s.rivianCity ?: s.compactLocation,
                                    leading = {
                                        ExpressiveIconBadge(
                                            icon = Icons.Rounded.LocationOn,
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(36.dp),
                                        )
                                    },
                                )
                                RiviamigoMapSurface(
                                    routes = emptyList(),
                                    height = 170.dp,
                                    vehicleLocation = GeoPoint(lat, lng),
                                    mapStyle = appSession.preferences.mapStyle,
                                    interactive = false,
                                    popupTitle = s.displayLocation,
                                    popupSubtitle = listOfNotNull(s.networkVendor, s.rivianCity).joinToString(" · "),
                                    navigationTarget = GeoPoint(lat, lng),
                                    navigationLabel = s.displayLocation,
                                )
                            }
                        }
                    }
                }

                // Live Active Session Strip
                if (s.isLive && live != null) {
                    item(key = "live") {
                        val liveRateLabel = live.resolvedChargeRateMph?.let { mph ->
                            val converted = UnitConverter.convertForDisplay(mph, "mph", units) ?: mph
                            val unitLabel = if (units.speedUnit == "kmh") "km/hr" else "mi/hr"
                            "${converted.toInt()} $unitLabel"
                        } ?: "—"
                        ExpressiveCard(emphasized = true) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = tokens.statusPositive)
                                    Text("Live Charging Session", style = MaterialTheme.typography.titleMedium, color = tokens.statusPositive)
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Power: ${UnitConverter.formatPower(live.resolvedPowerKw, fallback = "—")}", style = MaterialTheme.typography.bodyMedium)
                                    Text("Rate: $liveRateLabel", style = MaterialTheme.typography.bodyMedium)
                                    Text("Left: ${live.resolvedTimeRemainingMin?.toInt()?.let { "${it}m" } ?: "—"}", style = MaterialTheme.typography.bodyMedium)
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
                                if (ui.curve.isNotEmpty()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Readings", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(Modifier.width(8.dp))
                                        Switch(checked = showReadings, onCheckedChange = { showReadings = it })
                                    }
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
                                ChargeSessionTraceChart(points = ui.curve, showReadings = showReadings)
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
                    Text("Source: ${s.source.humanizeTelemetry("Telemetry")}")
                    Text("Telemetry samples: ${s.telemetrySampleCount ?: ui.curve.size}")
                    Text("Network: ${s.networkVendor ?: "Unknown"}")
                    Text("City: ${s.rivianCity ?: "Unknown"}")
                    Text("Cost mode: ${s.costOverrideMode.humanizeTelemetry("Automatic")}")
                    Text("Location mode: ${s.locationOverrideMode.humanizeTelemetry("Automatic")}")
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
