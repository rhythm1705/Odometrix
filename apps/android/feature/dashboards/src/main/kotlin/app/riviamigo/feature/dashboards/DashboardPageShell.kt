package app.riviamigo.feature.dashboards

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.riviamigo.core.charts.*
import app.riviamigo.core.data.*
import app.riviamigo.core.designsystem.*
import app.riviamigo.core.model.*
import app.riviamigo.core.network.LiveTelemetryClient
import com.charleskorn.kaml.Yaml
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DashboardUiState(
    val loading: Boolean = false,
    val isRefreshing: Boolean = false,
    val loadedVehicleId: String? = null,
    val loadedSlug: String? = null,
    val error: String? = null,
    val dashboard: DashboardRecord = BundledCatalogs.defaultDashboardForSlug("dashboard"),
    val editMode: Boolean = false,
    val scenarioPreview: String = "live", // live | plugged | unplugged
    val overview: DashboardOverviewResponse? = null,
    val batteryHealth: BatteryHealthResponse? = null,
    val chargingSummary: ChargingSummaryResponse? = null,
    val efficiencySummary: EfficiencySummaryResponse? = null,
    val liveChargeSession: LiveChargeSessionResponse? = null,
    val selectedChartSlug: String = "projected-range-mileage",
    val chartFavorites: Map<String, String> = emptyMap(),
    val chartSeries: List<ChartSeriesData> = emptyList(),
    val exportedYaml: String? = null,
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: RiviamigoSessionRepository,
    val liveClient: LiveTelemetryClient,
    val appPrefs: AppPreferencesRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(DashboardUiState())
    val ui: StateFlow<DashboardUiState> = _ui.asStateFlow()

    val sessionState = sessionRepo.state
    val liveStatus = liveClient.status
    val liveNavigation = liveClient.navigation
    val localPrefs = appPrefs.preferences.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalAppPreferences())

    fun loadDashboard(slug: String, vehicleId: String, timeframe: TimeframeBounds, isRefresh: Boolean = false) {
        viewModelScope.launch {
            val vehicleChanged = _ui.value.loadedVehicleId != null && _ui.value.loadedVehicleId != vehicleId
            _ui.update { cur ->
                cur.copy(
                    loading = !isRefresh,
                    isRefreshing = isRefresh,
                    error = null,
                    overview = if (vehicleChanged) null else cur.overview,
                    batteryHealth = if (vehicleChanged) null else cur.batteryHealth,
                    chargingSummary = if (vehicleChanged) null else cur.chargingSummary,
                    efficiencySummary = if (vehicleChanged) null else cur.efficiencySummary,
                    liveChargeSession = if (vehicleChanged) null else cur.liveChargeSession,
                    chartSeries = if (vehicleChanged) emptyList() else cur.chartSeries,
                )
            }
            val record = telemetryRepo.getDashboardBySlug(slug)
            val favorites = runCatching { telemetryRepo.api.getChartFavorites().chartFavorites }.getOrDefault(emptyMap())
            val defaultChart = record.config.widgets
                .firstOrNull { it.componentType == "chart" }
                ?.let { w ->
                    val optionChartId = w.options?.get("chartId")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
                    favorites[w.managedKey ?: w.id]
                        ?: optionChartId
                        ?: w.definitionId.takeIf { it != "catalog" }
                }
                ?: BundledCatalogs.bundledChartSlugs.first().first

            val overview = if (slug == "dashboard") telemetryRepo.getOverview(vehicleId).getOrNull() else null
            val battery = telemetryRepo.getBatteryHealth(vehicleId, timeframe).getOrNull()
            val charging = telemetryRepo.getChargingSummary(vehicleId, timeframe).getOrNull()
            val efficiency = telemetryRepo.getEfficiencySummary(vehicleId, timeframe).getOrNull()
            val liveSession = runCatching { telemetryRepo.api.getLiveChargeSession(vehicleId) }.getOrNull()

            _ui.update {
                it.copy(
                    loading = false,
                    isRefreshing = false,
                    loadedVehicleId = vehicleId,
                    loadedSlug = slug,
                    dashboard = record,
                    overview = overview,
                    batteryHealth = battery,
                    chargingSummary = charging,
                    efficiencySummary = efficiency,
                    liveChargeSession = liveSession,
                    selectedChartSlug = defaultChart,
                    chartFavorites = favorites,
                )
            }
            loadChartData(defaultChart, vehicleId, timeframe)
        }
    }

    fun loadChartData(chartSlug: String, vehicleId: String, timeframe: TimeframeBounds) {
        viewModelScope.launch {
            _ui.update { it.copy(selectedChartSlug = chartSlug) }
            val points = runCatching {
                when (chartSlug) {
                    "soc-history", "charge-level" -> telemetryRepo.api.getBatterySeries("soc", vehicleId, timeframe.fromIso, timeframe.toIso, timeframe.lifetime.takeIf { it })
                    "battery-degradation" -> telemetryRepo.api.getBatterySeries("degradation", vehicleId, timeframe.fromIso, timeframe.toIso, timeframe.lifetime.takeIf { it })
                    "battery-capacity-mileage" -> telemetryRepo.api.getBatterySeries("capacity", vehicleId, timeframe.fromIso, timeframe.toIso, timeframe.lifetime.takeIf { it })
                    "projected-range-mileage" -> telemetryRepo.api.getBatterySeries("range", vehicleId, timeframe.fromIso, timeframe.toIso, timeframe.lifetime.takeIf { it })
                    "phantom-drain" -> telemetryRepo.api.getBatterySeries("phantom-drain", vehicleId, timeframe.fromIso, timeframe.toIso, timeframe.lifetime.takeIf { it })
                    "efficiency-trend" -> telemetryRepo.api.getEfficiencyTrend(vehicleId, timeframe.fromIso, timeframe.toIso, timeframe.lifetime.takeIf { it })
                    "efficiency-temperature" -> telemetryRepo.api.getEfficiencyVsTemp(vehicleId, timeframe.fromIso, timeframe.toIso, timeframe.lifetime.takeIf { it })
                    "efficiency-mode" -> telemetryRepo.api.getEfficiencyByMode(vehicleId, timeframe.fromIso, timeframe.toIso, timeframe.lifetime.takeIf { it }).mapIndexed { idx, cat ->
                        TimeSeriesPoint(x = idx.toDouble(), y = cat.avgEfficiency, label = cat.driveMode)
                    }
                    "efficiency-tags" -> telemetryRepo.api.getEfficiencyByTag(vehicleId, timeframe.fromIso, timeframe.toIso, timeframe.lifetime.takeIf { it }).mapIndexed { idx, cat ->
                        TimeSeriesPoint(x = idx.toDouble(), y = cat.avgEfficiencyWhMi, label = cat.tagName)
                    }
                    else -> telemetryRepo.api.fetchMetricsBatch(
                        MetricsBatchRequest(
                            vehicleId = vehicleId,
                            metrics = listOf(MetricBatchItem(metric = "battery_level", includeLatest = true, includeSeries = true)),
                            from = timeframe.fromIso,
                            to = timeframe.toIso,
                            lifetime = timeframe.lifetime.takeIf { it },
                        ),
                    ).series.firstOrNull()?.points.orEmpty()
                }
            }.getOrDefault(emptyList())

            val mark = if (chartSlug in setOf("charging-sessions-energy", "charging-weekly-energy", "efficiency-mode", "efficiency-tags")) {
                SeriesMark.BAR
            } else {
                SeriesMark.LINE
            }
            val samples = points.mapIndexed { idx, pt ->
                ChartSample(x = pt.x ?: idx.toDouble(), y = pt.resolvedValue, label = pt.label ?: pt.resolvedTimestamp)
            }
            val label = BundledCatalogs.bundledChartSlugs.firstOrNull { it.first == chartSlug }?.second ?: chartSlug
            _ui.update {
                it.copy(
                    chartSeries = listOf(
                        ChartSeriesData(
                            id = chartSlug,
                            label = label,
                            color = BuiltInTokens.ClassicDark.accent,
                            samples = samples,
                            mark = mark,
                            fill = mark == SeriesMark.LINE,
                        ),
                    ),
                )
            }
        }
    }

    fun toggleEditMode(enabled: Boolean) {
        _ui.update { it.copy(editMode = enabled, scenarioPreview = "live") }
    }

    fun setScenarioPreview(scenario: String) {
        _ui.update { it.copy(scenarioPreview = scenario) }
    }

    fun addWidget(widget: DashboardWidgetConfig) {
        _ui.update { state ->
            val nextWidgets = state.dashboard.config.widgets + widget
            state.copy(dashboard = state.dashboard.copy(config = state.dashboard.config.copy(widgets = nextWidgets)))
        }
    }

    fun removeWidget(widgetId: String) {
        _ui.update { state ->
            val nextWidgets = state.dashboard.config.widgets.filterNot { it.id == widgetId }
            state.copy(dashboard = state.dashboard.copy(config = state.dashboard.config.copy(widgets = nextWidgets)))
        }
    }

    fun moveWidgetUp(widgetId: String) {
        _ui.update { state ->
            val list = state.dashboard.config.widgets.toMutableList()
            val idx = list.indexOfFirst { it.id == widgetId }
            if (idx > 0) {
                val item = list.removeAt(idx)
                list.add(idx - 1, item)
            }
            state.copy(dashboard = state.dashboard.copy(config = state.dashboard.config.copy(widgets = list)))
        }
    }

    fun saveDashboardEdits() {
        viewModelScope.launch {
            val current = _ui.value.dashboard
            runCatching { telemetryRepo.api.saveDashboard(current) }
                .onSuccess { saved -> _ui.update { it.copy(dashboard = saved, editMode = false) } }
                .onFailure { e -> _ui.update { it.copy(error = e.message) } }
        }
    }

    fun exportDashboardYaml(): String {
        val yaml = Yaml.default.encodeToString(DashboardConfig.serializer(), _ui.value.dashboard.config)
        _ui.update { it.copy(exportedYaml = yaml) }
        return yaml
    }

    fun importDashboardYaml(rawYaml: String) {
        runCatching {
            val parsed = Yaml.default.decodeFromString(DashboardConfig.serializer(), rawYaml)
            _ui.update { it.copy(dashboard = it.dashboard.copy(config = parsed)) }
        }.onFailure { e ->
            _ui.update { it.copy(error = "Invalid YAML: ${e.message}") }
        }
    }

    fun toggleFavoriteChart(managedKey: String, chartSlug: String) {
        viewModelScope.launch {
            runCatching { telemetryRepo.api.updateChartFavorite(managedKey, chartSlug) }
            _ui.update { it.copy(chartFavorites = it.chartFavorites + (managedKey to chartSlug)) }
        }
    }

    fun setTimeframePreset(preset: String) {
        viewModelScope.launch { appPrefs.setTimeframePreset(preset) }
    }

    fun toggleEfficiencyDisplay() {
        viewModelScope.launch {
            val cur = localPrefs.value.efficiencyDisplayOverride
            val next = if (cur == "energy_per_distance") "distance_per_energy" else "energy_per_distance"
            appPrefs.setEfficiencyDisplayOverride(next)
        }
    }
}

private sealed interface WidgetRowItem {
    val key: String
    data class Single(val widget: DashboardWidgetConfig) : WidgetRowItem {
        override val key: String get() = widget.id
    }
    data class SensorPair(val left: DashboardWidgetConfig, val right: DashboardWidgetConfig?) : WidgetRowItem {
        override val key: String get() = "${left.id}_${right?.id ?: "end"}"
    }
}

private fun groupWidgetsForPhone(widgets: List<DashboardWidgetConfig>, editMode: Boolean): List<WidgetRowItem> {
    if (editMode) return widgets.map { WidgetRowItem.Single(it) }
    val out = mutableListOf<WidgetRowItem>()
    var i = 0
    while (i < widgets.size) {
        val cur = widgets[i]
        val isSensor = cur.componentType in setOf("sensor", "battery", "charging")
        if (isSensor) {
            val next = widgets.getOrNull(i + 1)
            if (next != null && next.componentType in setOf("sensor", "battery", "charging")) {
                out += WidgetRowItem.SensorPair(cur, next)
                i += 2
            } else {
                out += WidgetRowItem.SensorPair(cur, null)
                i += 1
            }
        } else {
            out += WidgetRowItem.Single(cur)
            i += 1
        }
    }
    return out
}

/**
 * Shared native Material 3 Expressive dashboard page shell:
 * - Compact native filter/control chips (Vehicle, Efficiency unit toggle, Date range, Edit)
 * - Groups adjacent sensor chips into 2-column rows on phones
 * - Supports interactive Grid Editor mode with Scenario Preview and Widget Palette
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DashboardPageShell(
    slug: String,
    title: String,
    viewModel: DashboardViewModel,
    showTitle: Boolean = true,
    showEfficiencyToggle: Boolean = false,
    extraHeaderContent: (@Composable () -> Unit)? = null,
    extraBottomContent: (@Composable () -> Unit)? = null,
    onRefreshExtra: (() -> Unit)? = null,
    onOpenPhantomDrain: (() -> Unit)? = null,
    onOpenChartEditor: ((String?) -> Unit)? = null,
) {
    val ui by viewModel.ui.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val liveStatus by viewModel.liveStatus.collectAsState()
    val liveNav by viewModel.liveNavigation.collectAsState()
    val localPrefs by viewModel.localPrefs.collectAsState()
    val tokens = RiviamigoTheme.tokens

    val vehicle = session.selectedVehicle
    val units = session.preferences.units
    val timeframe = remember(localPrefs.selectedTimeframePreset) {
        TimeframeBounds(
            preset = localPrefs.selectedTimeframePreset,
            lifetime = localPrefs.selectedTimeframePreset == "lifetime",
        )
    }

    LaunchedEffect(slug, vehicle?.id, timeframe.preset) {
        if (vehicle != null) {
            viewModel.loadDashboard(slug, vehicle.id, timeframe)
        }
    }

    var showVehiclePicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showChartPicker by remember { mutableStateOf(false) }
    var showChartSettings by remember { mutableStateOf(false) }
    var showFullscreenChart by remember { mutableStateOf(false) }
    var showWidgetPalette by remember { mutableStateOf(false) }
    var smoothing by remember { mutableStateOf(SmoothingLevel.MIN_15) }
    var showReadings by remember { mutableStateOf(true) }
    var yBounds by remember { mutableStateOf(AxisManualBounds()) }

    val effectivePlugged = when (ui.scenarioPreview) {
        "plugged" -> true
        "unplugged" -> false
        else -> liveStatus?.isPluggedIn == true
    }

    val visibleWidgets = remember(ui.dashboard.config.widgets, effectivePlugged) {
        ui.dashboard.config.widgets.filter { w ->
            w.visibility.all { rule ->
                when (rule.type) {
                    "vehicle-connection" -> when (rule.value) {
                        "plugged" -> effectivePlugged
                        "unplugged" -> !effectivePlugged
                        else -> true
                    }
                    else -> true
                }
            }
        }
    }
    val groupedRows = remember(visibleWidgets, ui.editMode) {
        groupWidgetsForPhone(visibleWidgets, ui.editMode)
    }

    val themedChartSeries = remember(ui.chartSeries, tokens.accent) {
        ui.chartSeries.map { it.copy(color = tokens.accent) }
    }
    val hasLoadedCurrentSlug = ui.loadedSlug == slug && ui.loadedVehicleId == vehicle?.id

    ExpressivePullToRefreshBox(
        isRefreshing = ui.isRefreshing,
        onRefresh = {
            vehicle?.id?.let { viewModel.loadDashboard(slug, it, timeframe, isRefresh = true) }
            onRefreshExtra?.invoke()
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        if (ui.loading && !hasLoadedCurrentSlug && ui.loadedVehicleId != vehicle?.id) {
            ExpressiveLoadingSkeleton(
                showHeroCard = slug == "dashboard",
                cardCount = 2,
                loadingLabel = "Loading $title…",
                modifier = Modifier.fillMaxSize(),
            )
        } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (showTitle || onOpenPhantomDrain != null || localPrefs.showDashboardEditButton) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (showTitle) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            } else {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    if (session.vehicles.size > 1) {
                                        AssistChip(
                                            onClick = { showVehiclePicker = true },
                                            label = { Text(vehicle?.effectiveName ?: "Vehicle") },
                                            leadingIcon = { Icon(Icons.Rounded.DirectionsCar, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                        )
                                    }
                                    if (showEfficiencyToggle && units.mode != "custom") {
                                        AssistChip(
                                            onClick = { viewModel.toggleEfficiencyDisplay() },
                                            label = {
                                                Text(
                                                    if (localPrefs.efficiencyDisplayOverride == "energy_per_distance") "Wh/mi" else "mi/kWh",
                                                )
                                            },
                                            leadingIcon = { Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                        )
                                    }
                                    if (ui.dashboard.config.controls.dateRange) {
                                        AssistChip(
                                            onClick = { showDatePicker = true },
                                            label = { Text(timeframe.preset.uppercase()) },
                                            leadingIcon = { Icon(Icons.Rounded.DateRange, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                        )
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (onOpenPhantomDrain != null) {
                                    FilledTonalButton(
                                        onClick = onOpenPhantomDrain,
                                        shape = RoundedCornerShape(999.dp),
                                    ) {
                                        Text("Phantom Drain")
                                    }
                                }
                                if (localPrefs.showDashboardEditButton) {
                                    IconButton(onClick = { viewModel.toggleEditMode(!ui.editMode) }) {
                                        Icon(
                                            imageVector = if (ui.editMode) Icons.Rounded.Check else Icons.Rounded.Edit,
                                            contentDescription = if (ui.editMode) "Done editing" else "Edit dashboard",
                                            tint = if (ui.editMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (showTitle) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (session.vehicles.size > 1) {
                                AssistChip(
                                    onClick = { showVehiclePicker = true },
                                    label = { Text(vehicle?.effectiveName ?: "Vehicle") },
                                    leadingIcon = { Icon(Icons.Rounded.DirectionsCar, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                )
                            }
                            if (showEfficiencyToggle && units.mode != "custom") {
                                AssistChip(
                                    onClick = { viewModel.toggleEfficiencyDisplay() },
                                    label = {
                                        Text(
                                            if (localPrefs.efficiencyDisplayOverride == "energy_per_distance") "Wh/mi" else "mi/kWh",
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                )
                            }
                            if (ui.dashboard.config.controls.dateRange) {
                                AssistChip(
                                    onClick = { showDatePicker = true },
                                    label = { Text(timeframe.preset.uppercase()) },
                                    leadingIcon = { Icon(Icons.Rounded.DateRange, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = ui.editMode,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        ExpressiveCard(emphasized = true) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Dashboard Edit Mode", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = { showWidgetPalette = true }, shape = RoundedCornerShape(999.dp)) { Text("+ Widget") }
                                        Button(onClick = { viewModel.saveDashboardEdits() }, shape = RoundedCornerShape(999.dp)) { Text("Save") }
                                    }
                                }
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    listOf("live" to "Live", "plugged" to "Plugged", "unplugged" to "Unplugged").forEachIndexed { idx, (key, lbl) ->
                                        SegmentedButton(
                                            selected = ui.scenarioPreview == key,
                                            onClick = { viewModel.setScenarioPreview(key) },
                                            shape = SegmentedButtonDefaults.itemShape(idx, 3),
                                        ) { Text(lbl) }
                                    }
                                }
                            }
                        }
                    }

                    extraHeaderContent?.invoke()
                }
            }

            items(groupedRows, key = { it.key }) { row ->
                when (row) {
                    is WidgetRowItem.SensorPair -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            RenderSensorWidget(
                                widget = row.left,
                                ui = ui,
                                units = units,
                                effOverride = localPrefs.efficiencyDisplayOverride,
                                modifier = Modifier.weight(1f),
                            )
                            if (row.right != null) {
                                RenderSensorWidget(
                                    widget = row.right,
                                    ui = ui,
                                    units = units,
                                    effOverride = localPrefs.efficiencyDisplayOverride,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    is WidgetRowItem.Single -> {
                        val widget = row.widget
                        Column(
                            modifier = Modifier.animateItem(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (ui.editMode) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (widget.fixedSize) {
                                        Icon(Icons.Rounded.Lock, contentDescription = "Fixed size", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { viewModel.moveWidgetUp(widget.id) }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { viewModel.removeWidget(widget.id) }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete widget", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }

                            when (widget.componentType) {
                                "custom" -> when (widget.definitionId) {
                                    "overview.vehicle" -> OverviewVehicleWidget(
                                        vehicle = vehicle,
                                        status = liveStatus ?: ui.overview?.live?.toVehicleStatus(vehicle?.id.orEmpty()),
                                        navigation = liveNav,
                                        serverBaseUrl = session.activeServer?.baseUrl,
                                        units = units,
                                        overviewView = session.preferences.overviewView,
                                        mapExpanded = session.preferences.overviewMapExpanded,
                                        mapStyle = session.preferences.mapStyle,
                                        onToggleView = { v -> viewModel.viewModelScope.launch { viewModel.sessionRepo.updateOverviewView(v) } },
                                        onToggleMapExpanded = { exp -> viewModel.viewModelScope.launch { viewModel.sessionRepo.updateOverviewMapExpanded(exp) } },
                                    )
                                    "charging.connection" -> ChargingConnectionWidget(
                                        vehicle = vehicle,
                                        status = liveStatus,
                                        liveSession = ui.liveChargeSession,
                                        serverBaseUrl = session.activeServer?.baseUrl,
                                        units = units,
                                    )
                                    "vehicle.warnings" -> ActiveWarningsWidget(status = liveStatus)
                                    "charging.networks" -> NetworkBreakdownWidget(networks = ui.chargingSummary?.networks.orEmpty())
                                    else -> Unit
                                }
                                "sensor", "battery", "charging" -> {
                                    RenderSensorWidget(
                                        widget = widget,
                                        ui = ui,
                                        units = units,
                                        effOverride = localPrefs.efficiencyDisplayOverride,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                "chart" -> {
                                    val activeSlug = ui.selectedChartSlug
                                    val chartTitle = BundledCatalogs.bundledChartSlugs.firstOrNull { it.first == activeSlug }?.second ?: activeSlug
                                    val isFav = ui.chartFavorites[widget.managedKey ?: widget.id] == activeSlug
                                    ExpressiveCard {
                                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                TextButton(
                                                    onClick = { showChartPicker = true },
                                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                                ) {
                                                    Text(chartTitle, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                                                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                                                }
                                                Row {
                                                    IconButton(onClick = { viewModel.toggleFavoriteChart(widget.managedKey ?: widget.id, activeSlug) }) {
                                                        Icon(
                                                            imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                                            contentDescription = "Favorite chart",
                                                            tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                    IconButton(onClick = { showChartSettings = true }) {
                                                        Icon(Icons.Rounded.Tune, contentDescription = "Chart settings")
                                                    }
                                                    IconButton(onClick = { showFullscreenChart = true }) {
                                                        Icon(Icons.Rounded.OpenInFull, contentDescription = "Fullscreen chart")
                                                    }
                                                }
                                            }
                                            RichTimeSeriesChart(
                                                series = themedChartSeries,
                                                smoothing = smoothing,
                                                showReadings = showReadings,
                                                yBounds = yBounds,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (extraBottomContent != null) {
                item(key = "extra-bottom") { extraBottomContent() }
            }
        }
        }
        NonShiftingTopProgressBar(
            visible = ui.loading && !ui.isRefreshing,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }

    if (showVehiclePicker) {
        SearchablePickerSheet(
            title = "Select Vehicle",
            items = session.vehicles,
            selectedItem = vehicle,
            itemLabel = { it.effectiveName },
            itemSubtitle = { listOfNotNull(it.model, it.trim, if (it.isDemo) "Demo" else null).joinToString(" · ") },
            onSelect = { viewModel.sessionRepo.selectVehicle(it.id) },
            onDismiss = { showVehiclePicker = false },
        )
    }

    if (showDatePicker) {
        DateRangePickerSheet(
            currentPreset = timeframe.preset,
            onSelectPreset = { viewModel.setTimeframePreset(it) },
            onDismiss = { showDatePicker = false },
        )
    }

    if (showChartPicker && vehicle != null) {
        SearchablePickerSheet(
            title = "Select Chart",
            items = BundledCatalogs.bundledChartSlugs,
            selectedItem = BundledCatalogs.bundledChartSlugs.firstOrNull { it.first == ui.selectedChartSlug },
            itemLabel = { it.second },
            itemSubtitle = { it.first },
            onSelect = { (slugPick, _) -> viewModel.loadChartData(slugPick, vehicle.id, timeframe) },
            onDismiss = { showChartPicker = false },
        )
    }

    if (showChartSettings) {
        ChartSettingsSheet(
            smoothing = smoothing,
            showReadings = showReadings,
            supportsReadingsToggle = true,
            yBounds = yBounds,
            onSmoothingChange = { smoothing = it },
            onShowReadingsChange = { showReadings = it },
            onYBoundsChange = { yBounds = it },
            onDismiss = { showChartSettings = false },
        )
    }

    if (showFullscreenChart) {
        val chartTitle = BundledCatalogs.bundledChartSlugs.firstOrNull { it.first == ui.selectedChartSlug }?.second ?: ui.selectedChartSlug
        FullscreenChartViewer(
            title = chartTitle,
            onDismiss = { showFullscreenChart = false },
        ) { mod ->
            RichTimeSeriesChart(
                series = themedChartSeries,
                height = 380.dp,
                smoothing = smoothing,
                showReadings = showReadings,
                yBounds = yBounds,
                modifier = mod,
            )
        }
    }

    if (showWidgetPalette) {
        SearchablePickerSheet(
            title = "Add Widget",
            items = BundledCatalogs.sensorDefinitions,
            selectedItem = null,
            itemLabel = { it.label },
            itemSubtitle = { "${it.source} · ${it.id}" },
            onSelect = { def ->
                viewModel.addWidget(
                    DashboardWidgetConfig(
                        id = "w-${System.currentTimeMillis()}",
                        componentType = "sensor",
                        definitionId = def.id,
                        title = def.label,
                        icon = def.icon,
                    ),
                )
            },
            onDismiss = { showWidgetPalette = false },
        )
    }
}

@Composable
private fun RenderSensorWidget(
    widget: DashboardWidgetConfig,
    ui: DashboardUiState,
    units: UnitPreferences,
    effOverride: String?,
    modifier: Modifier = Modifier,
) {
    val tokens = RiviamigoTheme.tokens
    val def = BundledCatalogs.sensorDefinitions.firstOrNull { it.id == widget.definitionId }
    val formatted = formatSensorValue(
        defId = widget.definitionId,
        battery = ui.batteryHealth,
        charging = ui.chargingSummary,
        efficiency = ui.efficiencySummary,
        units = units,
        effOverride = effOverride,
    )
    val semanticColor = when (widget.definitionId) {
        "battery_health_pct" -> batteryHealthStatusColor(ui.batteryHealth?.healthPct)
        "estimated_degradation_pct" -> ui.batteryHealth?.estimatedDegradationPct?.let { deg ->
            when {
                deg <= 5.0 -> tokens.statusPositive
                deg <= 12.0 -> tokens.statusWarning
                else -> tokens.statusDanger
            }
        }
        "avg_efficiency" -> efficiencyStatusColor(ui.efficiencySummary?.avgEfficiencyWhMi)
        "battery_charge_efficiency", "charging_efficiency_summary" ->
            (ui.batteryHealth?.chargeEfficiencyPct ?: ui.chargingSummary?.chargingEfficiencyPct)?.let { eff ->
                when {
                    eff >= 88.0 -> tokens.statusPositive
                    eff >= 78.0 -> tokens.statusWarning
                    else -> tokens.statusDanger
                }
            }
        else -> null
    }
    SensorChipCard(
        label = widget.title ?: def?.label ?: widget.definitionId,
        value = formatted,
        iconName = widget.icon ?: def?.icon,
        seriesSlot = def?.seriesSlot ?: "series-01",
        valueColorOverride = semanticColor,
        modifier = modifier,
    )
}

private fun formatSensorValue(
    defId: String,
    battery: BatteryHealthResponse?,
    charging: ChargingSummaryResponse?,
    efficiency: EfficiencySummaryResponse?,
    units: UnitPreferences,
    effOverride: String?,
): String = when (defId) {
    "total_miles", "trip_miles" -> UnitConverter.formatDistance(efficiency?.totalMiles, units)
    "total_trips" -> efficiency?.coveragePercent?.let { "${"%.0f".format(it)}%" } ?: "—"
    "energy_charged", "charging_total_energy" -> UnitConverter.formatEnergy(charging?.totalEnergyKwh)
    "avg_efficiency" -> UnitConverter.formatEfficiencyFromWhPerMi(efficiency?.avgEfficiencyWhMi, units, effOverride)
    "avg_gross_efficiency" -> UnitConverter.formatEfficiencyFromWhPerMi(efficiency?.p90, units, effOverride)
    "avg_outside_temp_c" -> "—"
    "battery_health_pct" -> battery?.healthPct?.let { "${"%.1f".format(it)}%" } ?: "—"
    "estimated_degradation_pct" -> battery?.estimatedDegradationPct?.let { "${"%.1f".format(it)}%" } ?: "—"
    "usable_capacity" -> UnitConverter.formatEnergy(battery?.usableCapacityKwh)
    "max_range" -> UnitConverter.formatDistance(battery?.maxRangeMiles, units, decimals = 0)
    "charge_count", "charging_sessions_summary" -> charging?.sessionCount?.toString() ?: battery?.chargeCount?.toString() ?: "—"
    "charging_cycles_health", "charging_cycles_summary" -> (charging?.chargingCycles ?: battery?.chargingCycles)?.let { "%.1f".format(it) } ?: "—"
    "battery_energy_added" -> UnitConverter.formatEnergy(battery?.energyAddedKwh)
    "battery_charge_efficiency", "charging_efficiency_summary" ->
        (battery?.chargeEfficiencyPct ?: charging?.chargingEfficiencyPct)?.let { "${"%.1f".format(it)}%" } ?: "—"
    "charging_total_cost" -> UnitConverter.formatCurrency(charging?.totalCostUsd)
    "charging_home_share" -> charging?.homeSharePct?.let { "${"%.0f".format(it)}%" } ?: "—"
    "charging_dc_share" -> charging?.dcSharePct?.let { "${"%.0f".format(it)}%" } ?: "—"
    "charging_max_limit" -> charging?.maxChargeLimitPct?.let { "${"%.0f".format(it)}%" } ?: "—"
    "charging_max_rate" -> UnitConverter.formatPower(charging?.maxChargeRateKw)
    "charging_avg_session" -> UnitConverter.formatEnergy(charging?.avgSessionKwh)
    else -> "—"
}
