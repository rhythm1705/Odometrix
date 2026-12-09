package app.riviamigo.feature.charging

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.riviamigo.core.charts.ChargeSessionTraceChart
import app.riviamigo.core.data.*
import app.riviamigo.core.designsystem.*
import app.riviamigo.core.model.*
import app.riviamigo.feature.dashboards.DashboardPageShell
import app.riviamigo.feature.dashboards.DashboardViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ChargingListUiState(
    val loading: Boolean = false,
    val error: String? = null,
    val sessions: List<ChargeSessionSummary> = emptyList(),
    val search: String = "",
    val dayFilter: String? = null,
)

@HiltViewModel
class ChargingViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: RiviamigoSessionRepository,
) : ViewModel() {

    private val _listUi = MutableStateFlow(ChargingListUiState())
    val listUi: StateFlow<ChargingListUiState> = _listUi.asStateFlow()

    val sessionState = sessionRepo.state

    fun loadSessions(vehicleId: String, preset: String = "30d", dayLocal: String? = _listUi.value.dayFilter) {
        viewModelScope.launch {
            _listUi.update { it.copy(loading = true, error = null, dayFilter = dayLocal) }
            val tf = TimeframeBounds(preset = preset, lifetime = preset == "lifetime")
            val res = telemetryRepo.listChargeSessions(vehicleId, tf, sessionDayLocal = dayLocal)
            _listUi.update {
                it.copy(
                    loading = false,
                    error = res.exceptionOrNull()?.message,
                    sessions = res.getOrNull()?.data.orEmpty(),
                )
            }
        }
    }

    fun updateSearch(q: String) {
        _listUi.update { it.copy(search = q) }
    }
}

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
    val sessionRepo: RiviamigoSessionRepository,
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
                                runCatching { telemetryRepo.api.getChargeSessionCurve(sessionId, resolvedVehicleId) }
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
) {
    val session by chargingViewModel.sessionState.collectAsState()
    val listUi by chargingViewModel.listUi.collectAsState()
    val localPrefs by dashboardViewModel.localPrefs.collectAsState()
    val tokens = RiviamigoTheme.tokens
    val vehicle = session.selectedVehicle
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

    DashboardPageShell(
        slug = "charging",
        title = "Charging",
        viewModel = dashboardViewModel,
        onRefreshExtra = {
            vehicle?.id?.let { chargingViewModel.loadSessions(it, localPrefs.selectedTimeframePreset) }
        },
        extraBottomContent = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ExpressiveSectionHeader(
                    title = "Charge Sessions",
                    subtitle = "${filtered.size} session${if (filtered.size == 1) "" else "s"}",
                    trailing = if (listUi.dayFilter != null) {
                        {
                            InputChip(
                                selected = true,
                                onClick = { vehicle?.id?.let { chargingViewModel.loadSessions(it, localPrefs.selectedTimeframePreset, null) } },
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

                if (listUi.error != null) {
                    ExpressiveErrorCard(
                        title = "Couldn't load charge sessions",
                        message = listUi.error!!,
                        onRetry = vehicle?.let { v -> { chargingViewModel.loadSessions(v.id, localPrefs.selectedTimeframePreset) } },
                    )
                } else if (!listUi.loading && filtered.isEmpty()) {
                    ExpressiveEmptyState(
                        icon = Icons.Rounded.EvStation,
                        title = "No charge sessions found",
                        message = "Try expanding the date range or clearing your search.",
                    )
                }

                filtered.forEach { s ->
                    val isDc = s.chargerType?.contains("dc", ignoreCase = true) == true
                    val badgeTone = when {
                        s.isLive -> tokens.statusPositive
                        isDc -> tokens.accent
                        s.isHome == true -> tokens.statusInfo
                        else -> tokens.seriesColor("series-02")
                    }
                    ExpressiveCard(
                        emphasized = s.isLive,
                        onClick = { onOpenSession(s.id) },
                    ) {
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            leadingContent = {
                                ExpressiveIconBadge(
                                    icon = if (s.isLive || isDc) Icons.Rounded.Bolt else if (s.isHome == true) Icons.Rounded.Home else Icons.Rounded.EvStation,
                                    containerColor = badgeTone.copy(alpha = if (tokens.isDark) 0.22f else 0.14f),
                                    contentColor = badgeTone,
                                )
                            },
                            overlineContent = s.startedAt?.take(16)?.replace("T", " ")?.let { ts ->
                                { Text(if (s.isLive) "$ts · Live" else ts, color = if (s.isLive) tokens.statusPositive else MaterialTheme.colorScheme.onSurfaceVariant) }
                            },
                            headlineContent = {
                                Text(
                                    text = s.displayLocation,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            supportingContent = {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        "${UnitConverter.formatEnergy(s.resolvedEnergyKwh)} · ${s.socStart?.toInt() ?: "—"}% → ${s.socEnd?.toInt() ?: "—"}%",
                                    )
                                    Text(
                                        listOfNotNull(
                                            s.chargerType?.uppercase(),
                                            s.resolvedPeakPowerKw?.let { "Peak ${UnitConverter.formatPower(it)}" },
                                            UnitConverter.formatDurationSeconds(s.durationSeconds).takeIf { it != "—" },
                                        ).joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                            trailingContent = {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = if (s.isFree) "Free" else UnitConverter.formatCurrency(s.costUsd),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (s.isFree) tokens.statusPositive else MaterialTheme.colorScheme.onSurface,
                                    )
                                    Icon(
                                        Icons.Rounded.ChevronRight,
                                        contentDescription = "Open session details",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        },
    )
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
    val tokens = RiviamigoTheme.tokens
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
                            text = s?.displayLocation ?: "Charge Session",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        s?.startedAt?.take(16)?.replace("T", " ")?.let { ts ->
                            Text(
                                text = ts,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (s != null) {
                        IconButton(onClick = { showSourceInfo = true }) {
                            Icon(Icons.Rounded.Info, contentDescription = "Source info", tint = tokens.statusInfo)
                        }
                        if (canManage) {
                            IconButton(onClick = { showCorrections = true }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit corrections", tint = tokens.accent)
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
                // Header metadata card
                item(key = "meta") {
                    val isDc = s.chargerType?.contains("dc", ignoreCase = true) == true
                    val badgeTone = if (s.isLive) tokens.statusPositive else if (isDc) tokens.accent else tokens.statusInfo
                    ExpressiveCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                ExpressiveIconBadge(
                                    icon = if (s.isLive || isDc) Icons.Rounded.Bolt else Icons.Rounded.EvStation,
                                    containerColor = badgeTone.copy(alpha = if (tokens.isDark) 0.22f else 0.14f),
                                    contentColor = badgeTone,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(s.displayLocation, style = MaterialTheme.typography.titleMedium)
                                    val sub = listOfNotNull(
                                        s.networkVendor,
                                        s.rivianCity,
                                        s.chargerType?.uppercase(),
                                    ).distinct().joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                s.resolvedPeakPowerKw?.let { peak ->
                                    AssistChip(
                                        onClick = {},
                                        leadingIcon = { Icon(Icons.Rounded.Bolt, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(16.dp)) },
                                        label = { Text("Peak ${UnitConverter.formatPower(peak)}") },
                                    )
                                }
                                s.chargerType?.let { ct ->
                                    AssistChip(
                                        onClick = {},
                                        leadingIcon = { Icon(Icons.Rounded.Power, contentDescription = null, tint = tokens.statusInfo, modifier = Modifier.size(16.dp)) },
                                        label = { Text(ct.uppercase()) },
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

                // 4 KPI cards
                item(key = "kpis") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SensorChipCard(
                                label = "Energy Added",
                                value = UnitConverter.formatEnergy(s.resolvedEnergyKwh),
                                subtitle = s.rangeAddedMiles?.let { "+${UnitConverter.formatDistance(it, units, 0)}" },
                                iconName = "zap",
                                accentBorder = true,
                                modifier = Modifier.weight(1f),
                            )
                            SensorChipCard(
                                label = "Battery SoC",
                                value = "${s.socStart?.toInt() ?: "—"}% → ${s.socEnd?.toInt() ?: "—"}%",
                                iconName = "battery-charging",
                                seriesSlot = "series-03",
                                valueColorOverride = socStatusColor(s.socEnd),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SensorChipCard(
                                label = "Duration",
                                value = UnitConverter.formatDurationSeconds(s.durationSeconds),
                                iconName = "clock",
                                seriesSlot = "series-02",
                                modifier = Modifier.weight(1f),
                            )
                            SensorChipCard(
                                label = "Cost",
                                value = if (s.isFree) "Free" else UnitConverter.formatCurrency(s.costUsd),
                                subtitle = s.costOverrideMode?.takeIf { it != "automatic" }?.replaceFirstChar { it.uppercase() },
                                iconName = "dollar-sign",
                                seriesSlot = "series-10",
                                valueColorOverride = if (s.isFree) tokens.statusPositive else null,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                // Live Active Session Strip
                if (s.isLive && ui.live != null) {
                    item(key = "live") {
                        ExpressiveCard(emphasized = true) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = tokens.statusPositive)
                                    Text("Live Charging Session", style = MaterialTheme.typography.titleMedium, color = tokens.statusPositive)
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Power: ${UnitConverter.formatPower(ui.live!!.powerKw)}", style = MaterialTheme.typography.bodyMedium)
                                    Text("Rate: ${ui.live!!.chargeRateMph?.let { "${it.toInt()} mi/hr" } ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                                    Text("Left: ${ui.live!!.timeRemainingMin?.toInt()?.let { "${it}m" } ?: "—"}", style = MaterialTheme.typography.bodyMedium)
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
                                Text("Charge Curve & Power Trace", style = MaterialTheme.typography.titleMedium)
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
                    Text("Source: ${s.source ?: "Telemetry"}")
                    Text("Telemetry samples: ${s.telemetrySampleCount ?: ui.curve.size}")
                    Text("Network: ${s.networkVendor ?: "Unknown"}")
                    Text("City: ${s.rivianCity ?: "Unknown"}")
                    Text("Cost mode: ${s.costOverrideMode ?: "automatic"}")
                    Text("Location mode: ${s.locationOverrideMode ?: "automatic"}")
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
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                ) { Text("Save Corrections") }
            }
        }
    }
}
