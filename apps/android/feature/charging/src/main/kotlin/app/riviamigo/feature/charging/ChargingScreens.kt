package app.riviamigo.feature.charging

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
            _listUi.update { it.copy(loading = true, dayFilter = dayLocal) }
            val tf = TimeframeBounds(preset = preset, lifetime = preset == "lifetime")
            val res = telemetryRepo.listChargeSessions(vehicleId, tf, sessionDayLocal = dayLocal).getOrNull()
            _listUi.update { it.copy(loading = false, sessions = res?.data.orEmpty()) }
        }
    }

    fun updateSearch(q: String) {
        _listUi.update { it.copy(search = q) }
    }
}

data class ChargeSessionDetailUiState(
    val loading: Boolean = false,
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

    fun load(sessionId: String) {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            val detail = runCatching { telemetryRepo.api.getChargeSession(sessionId) }.getOrNull()
            val readings = runCatching { telemetryRepo.api.getChargeSessionReadings(sessionId).toCurvePoints() }
                .getOrElse { runCatching { telemetryRepo.api.getChargeSessionCurve(sessionId) }.getOrDefault(emptyList()) }
            val places = runCatching { telemetryRepo.api.listPlaces().places }.getOrDefault(emptyList())
            val live = detail?.takeIf { it.isLive }?.vehicleId?.let { vid ->
                runCatching { telemetryRepo.api.getLiveChargeSession(vid) }.getOrNull()
            }
            _ui.update {
                it.copy(
                    loading = false,
                    session = detail,
                    live = live,
                    curve = readings,
                    places = places,
                )
            }
            // Poll every 30s while active
            if (detail?.isLive == true && detail.vehicleId != null) {
                while (isActive) {
                    delay(30_000L)
                    val refreshed = runCatching { telemetryRepo.api.getChargeSession(sessionId) }.getOrNull()
                    val refreshedLive = runCatching { telemetryRepo.api.getLiveChargeSession(detail.vehicleId!!) }.getOrNull()
                    val refreshedReadings = runCatching { telemetryRepo.api.getChargeSessionReadings(sessionId).toCurvePoints() }.getOrNull()
                    _ui.update { cur ->
                        cur.copy(
                            session = refreshed ?: cur.session,
                            live = refreshedLive,
                            curve = refreshedReadings ?: cur.curve,
                        )
                    }
                    if (refreshed?.isLive == false) break
                }
            }
        }
    }

    fun applyCorrections(
        sessionId: String,
        locationMode: String,
        placeId: String?,
        costMode: String,
        costUsd: Double?,
    ) {
        viewModelScope.launch {
            _ui.update { it.copy(saving = true, error = null) }
            runCatching {
                telemetryRepo.api.patchChargeSession(
                    sessionId,
                    ChargeSessionCorrectionRequest(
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
    val units = session.preferences.units

    LaunchedEffect(vehicle?.id, localPrefs.selectedTimeframePreset) {
        vehicle?.id?.let { chargingViewModel.loadSessions(it, localPrefs.selectedTimeframePreset) }
    }

    val filtered = remember(listUi.sessions, listUi.search) {
        if (listUi.search.isBlank()) listUi.sessions
        else listUi.sessions.filter {
            (it.locationName ?: "").contains(listUi.search, true) ||
                (it.networkVendor ?: "").contains(listUi.search, true)
        }
    }

    DashboardPageShell(
        slug = "charging",
        title = "Charging",
        viewModel = dashboardViewModel,
        extraBottomContent = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Charge Sessions (${filtered.size})", style = MaterialTheme.typography.titleLarge)
                    if (listUi.dayFilter != null) {
                        AssistChip(
                            onClick = { vehicle?.id?.let { chargingViewModel.loadSessions(it, localPrefs.selectedTimeframePreset, null) } },
                            label = { Text("Day: ${listUi.dayFilter} ×") },
                        )
                    }
                }
                OutlinedTextField(
                    value = listUi.search,
                    onValueChange = chargingViewModel::updateSearch,
                    placeholder = { Text("Search location or network…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                filtered.forEach { s ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = tokens.bgSurface,
                        border = BorderStroke(1.dp, if (s.isLive) tokens.borderAccent else tokens.borderDefault),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenSession(s.id) },
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = buildString {
                                        append(s.locationName ?: s.networkVendor ?: "Charge Session")
                                        if (s.isLive) append(" · Live")
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (s.isLive) tokens.accent else tokens.textPrimary,
                                )
                                Text(UnitConverter.formatCurrency(s.costUsd), style = MaterialTheme.typography.labelLarge)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "${UnitConverter.formatEnergy(s.resolvedEnergyKwh)} · ${s.socStart?.toInt() ?: "—"}% → ${s.socEnd?.toInt() ?: "—"}%",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textSecondary,
                                )
                                Text(
                                    "${s.chargerType ?: "AC"} · Peak ${UnitConverter.formatPower(s.peakPowerKw)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textTertiary,
                                )
                            }
                        }
                    }
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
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
    val canManage = appSession.selectedVehicle?.canManage == true

    LaunchedEffect(sessionId) { viewModel.load(sessionId) }

    var showCorrections by remember { mutableStateOf(false) }
    var showSourceInfo by remember { mutableStateOf(false) }
    var showReadings by remember { mutableStateOf(true) }

    val s = ui.session

    Scaffold(
        containerColor = tokens.bgPage,
        topBar = {
            TopAppBar(
                title = { Text(s?.locationName ?: "Charge Session") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = { showSourceInfo = true }) {
                        Icon(Icons.Rounded.Info, contentDescription = "Source info")
                    }
                    if (canManage) {
                        IconButton(onClick = { showCorrections = true }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit corrections")
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (ui.loading) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            }

            if (s != null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SensorChipCard(
                                label = "Energy Added",
                                value = UnitConverter.formatEnergy(s.resolvedEnergyKwh),
                                subtitle = "+${UnitConverter.formatDistance(s.rangeAddedMiles, units, 0)}",
                                iconName = "zap",
                                accentBorder = true,
                                modifier = Modifier.weight(1f),
                            )
                            SensorChipCard(
                                label = "Battery SoC",
                                value = "${s.socStart?.toInt() ?: "—"}% → ${s.socEnd?.toInt() ?: "—"}%",
                                iconName = "battery-charging",
                                seriesSlot = "series-03",
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                iconName = "dollar-sign",
                                seriesSlot = "series-10",
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                // Live Active Session Strip
                if (s.isLive && ui.live != null) {
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = tokens.bgSurface,
                            border = BorderStroke(1.dp, tokens.borderAccent),
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Live Charging Session", style = MaterialTheme.typography.titleMedium, color = tokens.accent)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Power: ${UnitConverter.formatPower(ui.live!!.powerKw)}", style = MaterialTheme.typography.bodySmall)
                                    Text("Rate: ${ui.live!!.chargeRateMph?.let { "${it.toInt()} mi/hr" } ?: "—"}", style = MaterialTheme.typography.bodySmall)
                                    Text("Left: ${ui.live!!.timeRemainingMin?.toInt()?.let { "${it}m" } ?: "—"}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }

                // ChargeSessionTraceChart
                item {
                    Surface(shape = MaterialTheme.shapes.large, color = tokens.bgSurface, border = BorderStroke(1.dp, tokens.borderDefault)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Charge Curve & Power Trace", style = MaterialTheme.typography.titleMedium)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Readings", style = MaterialTheme.typography.labelSmall, color = tokens.textSecondary)
                                    Spacer(Modifier.width(6.dp))
                                    Switch(checked = showReadings, onCheckedChange = { showReadings = it })
                                }
                            }
                            ChargeSessionTraceChart(points = ui.curve, showReadings = showReadings)
                        }
                    }
                }
            }
        }
    }

    if (showSourceInfo && s != null) {
        AlertDialog(
            onDismissRequest = { showSourceInfo = false },
            title = { Text("Session Source Info") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Source: ${s.source ?: "Telemetry"}")
                    Text("Samples: ${s.telemetrySampleCount ?: ui.curve.size}")
                    Text("Network: ${s.networkVendor ?: "Unknown"}")
                    Text("City: ${s.rivianCity ?: "Unknown"}")
                    Text("Cost mode: ${s.costOverrideMode ?: "automatic"}")
                    Text("Location mode: ${s.locationOverrideMode ?: "automatic"}")
                }
            },
            confirmButton = { TextButton(onClick = { showSourceInfo = false }) { Text("Close") } },
        )
    }

    if (showCorrections && s != null) {
        var locMode by remember(s) { mutableStateOf(s.locationOverrideMode ?: "automatic") }
        var selectedPlaceId by remember(s) { mutableStateOf<String?>(null) }
        var costMode by remember(s) { mutableStateOf(s.costOverrideMode ?: "automatic") }
        var manualCostText by remember(s) { mutableStateOf(s.costUsd?.toString().orEmpty()) }

        ModalBottomSheet(onDismissRequest = { showCorrections = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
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
                    ui.places.forEach { place ->
                        FilterChip(
                            selected = selectedPlaceId == place.id,
                            onClick = { selectedPlaceId = place.id },
                            label = { Text(place.name) },
                        )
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
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Button(
                    onClick = {
                        viewModel.applyCorrections(sessionId, locMode, selectedPlaceId, costMode, manualCostText.toDoubleOrNull())
                        showCorrections = false
                    },
                    enabled = !ui.saving,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save Corrections") }
            }
        }
    }
}
