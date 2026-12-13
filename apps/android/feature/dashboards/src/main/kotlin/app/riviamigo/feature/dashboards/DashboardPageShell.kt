package app.riviamigo.feature.dashboards

import androidx.compose.foundation.BorderStroke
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

    fun loadDashboard(slug: String, vehicleId: String, timeframe: TimeframeBounds) {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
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

/**
 * Shared dashboard page shell (`DashboardPageShell`):
 * - Vehicle switcher, Efficiency display toggle, Date range picker, Edit dashboard action
 * - Renders Dashboard Schema v2 widgets responsively, honoring conditional visibility rules
 * - Includes interactive Grid Editor mode with Scenario Preview, Widget Palette, and YAML Export/Import
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardPageShell(
    slug: String,
    title: String,
    viewModel: DashboardViewModel,
    showEfficiencyToggle: Boolean = false,
    extraHeaderContent: (@Composable () -> Unit)? = null,
    extraBottomContent: (@Composable () -> Unit)? = null,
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

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Toolbar header row
            item(key = "header") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(title, style = MaterialTheme.typography.headlineMedium, color = tokens.textPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (onOpenPhantomDrain != null) {
                                FilledTonalButton(onClick = onOpenPhantomDrain) {
                                    Text("Phantom Drain")
                                }
                            }
                            if (localPrefs.showDashboardEditButton) {
                                IconButton(onClick = { viewModel.toggleEditMode(!ui.editMode) }) {
                                    Icon(
                                        imageVector = if (ui.editMode) Icons.Rounded.Check else Icons.Rounded.Edit,
                                        contentDescription = if (ui.editMode) "Done editing" else "Edit dashboard",
                                        tint = if (ui.editMode) tokens.accent else tokens.textSecondary,
                                    )
                                }
                            }
                        }
                    }

                    // Controls bar: Vehicle switcher, Efficiency toggle, Date range picker
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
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

                    if (ui.editMode) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = tokens.bgElevated,
                            border = BorderStroke(1.dp, tokens.borderAccent),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Dashboard Edit Mode", style = MaterialTheme.typography.labelLarge, color = tokens.accent)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(onClick = { showWidgetPalette = true }) { Text("+ Widget") }
                                        Button(onClick = { viewModel.saveDashboardEdits() }) { Text("Save") }
                                    }
                                }
                                // Conditional scenario preview segmented toggle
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

            if (ui.loading) {
                item(key = "loading") {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = tokens.accent)
                }
            }

            // Render visible widgets (grouping adjacent sensor chips into 2-column rows on phones)
            val visibleWidgets = ui.dashboard.config.widgets.filter { w ->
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

            items(visibleWidgets, key = { it.id }) { widget ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (ui.editMode) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (widget.fixedSize) {
                                Icon(Icons.Rounded.Lock, contentDescription = "Fixed size", tint = tokens.textTertiary, modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { viewModel.moveWidgetUp(widget.id) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { viewModel.removeWidget(widget.id) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete widget", tint = tokens.statusDanger, modifier = Modifier.size(16.dp))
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
                            val def = BundledCatalogs.sensorDefinitions.firstOrNull { it.id == widget.definitionId }
                            val formatted = formatSensorValue(
                                defId = widget.definitionId,
                                battery = ui.batteryHealth,
                                charging = ui.chargingSummary,
                                efficiency = ui.efficiencySummary,
                                units = units,
                                effOverride = localPrefs.efficiencyDisplayOverride,
                            )
                            SensorChipCard(
                                label = widget.title ?: def?.label ?: widget.definitionId,
                                value = formatted,
                                iconName = widget.icon ?: def?.icon,
                                seriesSlot = def?.seriesSlot ?: "series-01",
                            )
                        }
                        "chart" -> {
                            val activeSlug = ui.selectedChartSlug
                            val chartTitle = BundledCatalogs.bundledChartSlugs.firstOrNull { it.first == activeSlug }?.second ?: activeSlug
                            val isFav = ui.chartFavorites[widget.managedKey ?: widget.id] == activeSlug
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                color = tokens.bgSurface,
                                border = BorderStroke(1.dp, tokens.borderDefault),
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        TextButton(onClick = { showChartPicker = true }) {
                                            Text(chartTitle, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
                                            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                                        }
                                        Row {
                                            IconButton(onClick = { viewModel.toggleFavoriteChart(widget.managedKey ?: widget.id, activeSlug) }) {
                                                Icon(
                                                    imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                                    contentDescription = "Favorite chart",
                                                    tint = if (isFav) tokens.accent else tokens.textTertiary,
                                                )
                                            }
                                            IconButton(onClick = { showChartSettings = true }) {
                                                Icon(Icons.Rounded.Tune, contentDescription = "Chart settings", tint = tokens.textSecondary)
                                            }
                                            IconButton(onClick = { showFullscreenChart = true }) {
                                                Icon(Icons.Rounded.OpenInFull, contentDescription = "Fullscreen chart", tint = tokens.textSecondary)
                                            }
                                        }
                                    }
                                    RichTimeSeriesChart(
                                        series = ui.chartSeries.map { it.copy(color = tokens.accent) },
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

            if (extraBottomContent != null) {
                item(key = "extra-bottom") { extraBottomContent() }
            }
        }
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
                series = ui.chartSeries.map { it.copy(color = tokens.accent) },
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
