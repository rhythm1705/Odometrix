package app.riviamigo.feature.dashboards

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.riviamigo.core.charts.*
import app.riviamigo.core.data.*
import app.riviamigo.core.designsystem.*
import app.riviamigo.core.model.*
import app.riviamigo.core.network.LiveTelemetryClient
import com.charleskorn.kaml.Yaml
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DashboardUiState(
    val loading: Boolean = false,
    val isRefreshing: Boolean = false,
    val loadedAtMs: Long = 0L,
    val loadedVehicleId: String? = null,
    val loadedSlug: String? = null,
    val error: String? = null,
    val dashboard: DashboardRecord = BundledCatalogs.defaultDashboardForSlug("dashboard"),
    val editMode: Boolean = false,
    val scenarioPreview: String = "live", // live | plugged | unplugged
    val overview: DashboardOverviewResponse? = null,
    val batteryHealth: BatteryHealthResponse? = null,
    val projectedMaxRangeMiles: Double? = null,
    val chargingSummary: ChargingSummaryResponse? = null,
    val efficiencySummary: EfficiencySummaryResponse? = null,
    val efficiencyByMode: List<EfficiencyByModePoint> = emptyList(),
    val metricValues: Map<String, Double?> = emptyMap(),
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

    private val _snapshots = MutableStateFlow<Map<String, DashboardUiState>>(emptyMap())
    val snapshots: StateFlow<Map<String, DashboardUiState>> = _snapshots.asStateFlow()

    val isBackgroundSyncing: StateFlow<Boolean> = telemetryRepo.isBackgroundSyncing
    val sessionState = sessionRepo.state
    val liveStatus = liveClient.status
    val liveNavigation = liveClient.navigation
    val localPrefs = appPrefs.preferences.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalAppPreferences())

    private val chartMemoryCache = mutableMapOf<String, Pair<Long, List<ChartSeriesData>>>()

    fun snapshotKey(slug: String, vehicleId: String?, preset: String): String =
        "$slug:${vehicleId.orEmpty()}:$preset"

    private fun updateSnapshot(key: String, slug: String, transform: (DashboardUiState) -> DashboardUiState) {
        _snapshots.update { map ->
            val current = map[key] ?: DashboardUiState(dashboard = BundledCatalogs.defaultDashboardForSlug(slug))
            map + (key to transform(current))
        }
    }

    fun loadDashboard(slug: String, vehicleId: String, timeframe: TimeframeBounds, isRefresh: Boolean = false) {
        val key = snapshotKey(slug, vehicleId, timeframe.preset)
        val existing = _snapshots.value[key]
        val now = System.currentTimeMillis()
        if (!isRefresh && existing != null && existing.loadedAtMs > 0L && (now - existing.loadedAtMs) <= TelemetryRepository.FRESHNESS_MS) {
            // Fresh in-memory SWR snapshot: instant zero-latency render, no network call.
            return
        }

        viewModelScope.launch {
            val hasData = existing != null && existing.loadedAtMs > 0L
            updateSnapshot(key, slug) { cur ->
                cur.copy(
                    loading = !hasData && !isRefresh,
                    isRefreshing = isRefresh,
                    error = null,
                )
            }

            val result = coroutineScope {
                val recordDef = async { telemetryRepo.getDashboardBySlug(slug, forceRefresh = isRefresh) }
                val favoritesDef = async { runCatching { telemetryRepo.api.getChartFavorites().chartFavorites }.getOrDefault(emptyMap()) }
                val overviewDef = async { if (slug == "dashboard") telemetryRepo.getOverview(vehicleId, forceRefresh = isRefresh).getOrNull() else null }
                val batteryDef = async { telemetryRepo.getBatteryHealth(vehicleId, timeframe, forceRefresh = isRefresh).getOrNull() }
                val projectedMaxRangeDef = async {
                    if (slug == "battery" || slug == "dashboard") {
                        runCatching {
                            telemetryRepo.api.getBatterySeries(
                                "mileage",
                                vehicleId,
                                timeframe.resolvedFromIso,
                                timeframe.resolvedToIso,
                                timeframe.lifetime.takeIf { it },
                            ).lastOrNull { it.projectedMaxRangeMi != null }?.projectedMaxRangeMi
                        }.getOrNull()
                    } else null
                }
                val chargingDef = async { telemetryRepo.getChargingSummary(vehicleId, timeframe, forceRefresh = isRefresh).getOrNull() }
                val efficiencyDef = async { telemetryRepo.getEfficiencySummary(vehicleId, timeframe, forceRefresh = isRefresh).getOrNull() }
                val byModeDef = async {
                    if (slug == "trips" || slug == "efficiency") {
                        runCatching {
                            telemetryRepo.api.getEfficiencyByMode(
                                vehicleId,
                                timeframe.resolvedFromIso,
                                timeframe.resolvedToIso,
                                timeframe.lifetime.takeIf { it },
                            )
                        }.getOrDefault(emptyList())
                    } else emptyList()
                }
                val metricsDef = async {
                    runCatching {
                        telemetryRepo.api.fetchMetricsBatch(
                            MetricsBatchRequest(
                                vehicleId = vehicleId,
                                metrics = listOf(
                                    MetricBatchItem("total_miles", includeLatest = true, includeSeries = false),
                                    MetricBatchItem("trip_miles", includeLatest = true, includeSeries = false),
                                    MetricBatchItem("total_trips", includeLatest = true, includeSeries = false),
                                    MetricBatchItem("avg_efficiency", includeLatest = true, includeSeries = false),
                                    MetricBatchItem("avg_gross_efficiency", includeLatest = true, includeSeries = false),
                                    MetricBatchItem("avg_outside_temp_c", includeLatest = true, includeSeries = false),
                                    MetricBatchItem("avg_trip_duration", includeLatest = true, includeSeries = false),
                                ),
                                from = timeframe.resolvedFromIso,
                                to = timeframe.resolvedToIso,
                                lifetime = timeframe.lifetime.takeIf { it },
                            ),
                        ).values.associate { it.metric to it.value }
                    }.getOrDefault(emptyMap())
                }
                val liveSessionDef = async {
                    if (slug == "dashboard" || slug == "charging") {
                        runCatching { telemetryRepo.api.getLiveChargeSession(vehicleId) }.getOrNull()
                    } else null
                }

                val record = recordDef.await()
                val favorites = favoritesDef.await()
                val currentSelection = existing?.selectedChartSlug?.takeIf { existing.loadedAtMs > 0L }
                val defaultChart = currentSelection ?: record.config.widgets
                    .firstOrNull { it.componentType == "chart" }
                    ?.let { w ->
                        val optionChartId = w.options?.get("chartId")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
                        favorites[w.managedKey ?: w.id]
                            ?: optionChartId
                            ?: w.definitionId.takeIf { it != "catalog" }
                    }
                    ?: if (slug == "trips") "efficiency-trend" else BundledCatalogs.bundledChartSlugs.first().first

                LoadedDashboardBundle(
                    record = record,
                    favorites = favorites,
                    defaultChart = defaultChart,
                    overview = overviewDef.await(),
                    battery = batteryDef.await(),
                    projectedMaxRangeMiles = projectedMaxRangeDef.await(),
                    charging = chargingDef.await(),
                    efficiency = efficiencyDef.await(),
                    efficiencyByMode = byModeDef.await(),
                    metricValues = metricsDef.await(),
                    liveSession = liveSessionDef.await(),
                )
            }

            updateSnapshot(key, slug) { cur ->
                cur.copy(
                    loading = false,
                    isRefreshing = false,
                    loadedAtMs = System.currentTimeMillis(),
                    loadedVehicleId = vehicleId,
                    loadedSlug = slug,
                    dashboard = result.record,
                    overview = result.overview ?: cur.overview,
                    batteryHealth = result.battery ?: cur.batteryHealth,
                    projectedMaxRangeMiles = result.projectedMaxRangeMiles ?: cur.projectedMaxRangeMiles,
                    chargingSummary = result.charging ?: cur.chargingSummary,
                    efficiencySummary = result.efficiency ?: cur.efficiencySummary,
                    efficiencyByMode = result.efficiencyByMode.ifEmpty { cur.efficiencyByMode },
                    metricValues = result.metricValues.ifEmpty { cur.metricValues },
                    liveChargeSession = result.liveSession ?: cur.liveChargeSession,
                    selectedChartSlug = result.defaultChart,
                    chartFavorites = result.favorites,
                )
            }
            loadChartData(slug, result.defaultChart, vehicleId, timeframe, forceRefresh = isRefresh)
        }
    }

    private data class LoadedDashboardBundle(
        val record: DashboardRecord,
        val favorites: Map<String, String>,
        val defaultChart: String,
        val overview: DashboardOverviewResponse?,
        val battery: BatteryHealthResponse?,
        val projectedMaxRangeMiles: Double?,
        val charging: ChargingSummaryResponse?,
        val efficiency: EfficiencySummaryResponse?,
        val efficiencyByMode: List<EfficiencyByModePoint>,
        val metricValues: Map<String, Double?>,
        val liveSession: LiveChargeSessionResponse?,
    )

    fun loadChartData(
        slug: String,
        chartSlug: String,
        vehicleId: String,
        timeframe: TimeframeBounds,
        forceRefresh: Boolean = false,
    ) {
        val key = snapshotKey(slug, vehicleId, timeframe.preset)
        val chartKey = "$chartSlug:$vehicleId:${timeframe.preset}"
        val cached = chartMemoryCache[chartKey]
        val now = System.currentTimeMillis()
        if (!forceRefresh && cached != null && (now - cached.first) <= TelemetryRepository.FRESHNESS_MS) {
            updateSnapshot(key, slug) { it.copy(selectedChartSlug = chartSlug, chartSeries = cached.second) }
            return
        }

        viewModelScope.launch {
            updateSnapshot(key, slug) { cur ->
                cur.copy(
                    selectedChartSlug = chartSlug,
                    chartSeries = cached?.second ?: cur.chartSeries,
                )
            }
            val units = sessionRepo.state.value.preferences.units
            val fromIso = timeframe.resolvedFromIso
            val toIso = timeframe.resolvedToIso
            val lifetimeFlag = timeframe.lifetime.takeIf { it }
            val points = runCatching {
                when (chartSlug) {
                    "soc-history", "charge-level" ->
                        telemetryRepo.api.getBatterySeries("soc", vehicleId, fromIso, toIso, lifetimeFlag)
                    "battery-degradation" ->
                        telemetryRepo.api.getBatterySeries("degradation", vehicleId, fromIso, toIso, lifetimeFlag)
                            .map { pt -> pt.copy(y = pt.capacityPct ?: pt.usableKwh ?: pt.resolvedValue) }
                    "battery-capacity-mileage" -> {
                        val mileage = runCatching {
                            telemetryRepo.api.getBatterySeries("mileage", vehicleId, fromIso, toIso, lifetimeFlag)
                        }.getOrDefault(emptyList())
                        if (mileage.any { it.usableKwh != null }) {
                            mileage.mapNotNull { pt ->
                                val kwh = pt.usableKwh ?: return@mapNotNull null
                                pt.copy(y = kwh, label = pt.odometerMi?.let { UnitConverter.formatDistance(it, units, 0) } ?: pt.resolvedTimestamp)
                            }
                        } else {
                            telemetryRepo.api.getBatterySeries("capacity", vehicleId, fromIso, toIso, lifetimeFlag)
                                .map { pt ->
                                    val v = pt.resolvedValue
                                    pt.copy(y = if (v != null && v > 1000.0) v / 1000.0 else v)
                                }
                        }
                    }
                    "projected-range-mileage" -> {
                        val mileage = runCatching {
                            telemetryRepo.api.getBatterySeries("mileage", vehicleId, fromIso, toIso, lifetimeFlag)
                        }.getOrDefault(emptyList())
                        if (mileage.any { it.projectedMaxRangeMi != null }) {
                            mileage.mapNotNull { pt ->
                                val maxMi = pt.projectedMaxRangeMi ?: return@mapNotNull null
                                val display = UnitConverter.convertForDisplay(maxMi, "mi", units)
                                pt.copy(y = display, label = pt.odometerMi?.let { UnitConverter.formatDistance(it, units, 0) } ?: pt.resolvedTimestamp)
                            }
                        } else {
                            telemetryRepo.api.getBatterySeries("range", vehicleId, fromIso, toIso, lifetimeFlag)
                                .map { pt -> pt.copy(y = UnitConverter.convertForDisplay(pt.resolvedValue, "mi", units)) }
                        }
                    }
                    "phantom-drain" ->
                        telemetryRepo.api.getBatterySeries("phantom-drain", vehicleId, fromIso, toIso, lifetimeFlag)
                            .mapIndexed { idx, pt ->
                                TimeSeriesPoint(
                                    x = idx.toDouble(),
                                    y = pt.totalSocLost ?: pt.avgDrainRate ?: pt.drainPct ?: pt.resolvedValue,
                                    label = pt.day?.let { UnitConverter.formatHumanDate(it) } ?: pt.resolvedTimestamp,
                                )
                            }
                    "charging-sessions-energy" ->
                        telemetryRepo.api.getChargingChartSeries(vehicleId, fromIso, toIso, lifetimeFlag)
                            .daily
                            .mapIndexed { idx, day ->
                                TimeSeriesPoint(
                                    x = idx.toDouble(),
                                    y = day.totalEnergyKwh,
                                    label = day.dayLocal?.let { UnitConverter.formatHumanDate(it) } ?: day.dayStart,
                                )
                            }
                    "charging-weekly-energy" -> {
                        val summary = _snapshots.value[key]?.chargingSummary
                            ?: telemetryRepo.api.getChargingSummary(vehicleId, fromIso, toIso, lifetimeFlag)
                        summary.weekly.mapIndexed { idx, w ->
                            TimeSeriesPoint(
                                x = idx.toDouble(),
                                y = w.resolvedEnergyKwh,
                                label = w.weekStart?.let { UnitConverter.formatHumanDate(it) },
                            )
                        }
                    }
                    "charging-curve-analysis" ->
                        telemetryRepo.api.getChargingCurveAnalysis(vehicleId, fromIso, toIso, lifetimeFlag)
                            .mapNotNull { pt ->
                                val soc = pt.resolvedSoc ?: return@mapNotNull null
                                val kw = pt.resolvedPowerKw ?: return@mapNotNull null
                                TimeSeriesPoint(x = soc, y = kw, label = "${soc.roundToInt()}%")
                            }
                            .sortedBy { it.x }
                    "efficiency-trend" -> telemetryRepo.api.getEfficiencyTrend(vehicleId, fromIso, toIso, lifetimeFlag)
                    "efficiency-temperature" -> telemetryRepo.api.getEfficiencyVsTemp(vehicleId, fromIso, toIso, lifetimeFlag).mapIndexed { idx, pt ->
                        val low = pt.tempCLow
                        val high = pt.tempCHigh
                        val binLabel = if (low != null && high != null) {
                            "${UnitConverter.formatTemperature(low, units)}–${UnitConverter.formatTemperature(high, units)}"
                        } else {
                            pt.label
                        }
                        pt.copy(x = idx.toDouble(), y = pt.avgEfficiencyWhMi ?: pt.resolvedValue, label = binLabel)
                    }
                    "efficiency-mode" -> telemetryRepo.api.getEfficiencyByMode(vehicleId, fromIso, toIso, lifetimeFlag).mapIndexed { idx, cat ->
                        TimeSeriesPoint(x = idx.toDouble(), y = cat.resolvedEfficiencyWhMi, label = cat.driveMode.humanizeTelemetry())
                    }
                    "efficiency-tags" -> telemetryRepo.api.getEfficiencyByTag(vehicleId, fromIso, toIso, lifetimeFlag).mapIndexed { idx, cat ->
                        TimeSeriesPoint(x = idx.toDouble(), y = cat.avgEfficiencyWhMi, label = cat.tagName)
                    }
                    else -> telemetryRepo.api.fetchMetricsBatch(
                        MetricsBatchRequest(
                            vehicleId = vehicleId,
                            metrics = listOf(MetricBatchItem(metric = "battery_level", includeLatest = true, includeSeries = true)),
                            from = fromIso,
                            to = toIso,
                            lifetime = lifetimeFlag,
                        ),
                    ).series.firstOrNull()?.points.orEmpty()
                }
            }.getOrDefault(emptyList())

            val mark = if (chartSlug in setOf("charging-sessions-energy", "charging-weekly-energy", "phantom-drain", "efficiency-mode", "efficiency-tags", "efficiency-temperature")) {
                SeriesMark.BAR
            } else {
                SeriesMark.LINE
            }
            val unitLabel = when (chartSlug) {
                "efficiency-trend", "efficiency-temperature", "efficiency-mode", "efficiency-tags" -> "Wh/mi"
                "soc-history", "charge-level", "battery-degradation", "phantom-drain" -> "%"
                "battery-capacity-mileage", "charging-sessions-energy", "charging-weekly-energy" -> "kWh"
                "charging-curve-analysis" -> "kW"
                "projected-range-mileage" -> if (units.distanceUnit == "kilometers") "km" else "mi"
                else -> ""
            }
            val samples = points.mapIndexed { idx, pt ->
                ChartSample(x = pt.x ?: idx.toDouble(), y = pt.resolvedValue, label = pt.label ?: pt.resolvedTimestamp)
            }
            val label = BundledCatalogs.bundledChartSlugs.firstOrNull { it.first == chartSlug }?.second ?: chartSlug
            val built = listOf(
                ChartSeriesData(
                    id = chartSlug,
                    label = label,
                    unit = unitLabel,
                    color = BuiltInTokens.ClassicDark.accent,
                    samples = samples,
                    mark = mark,
                    fill = mark == SeriesMark.LINE,
                ),
            )
            chartMemoryCache[chartKey] = System.currentTimeMillis() to built
            updateSnapshot(key, slug) { cur ->
                if (cur.selectedChartSlug == chartSlug) cur.copy(chartSeries = built) else cur
            }
        }
    }

    fun toggleEditMode(key: String, slug: String, enabled: Boolean) {
        updateSnapshot(key, slug) { it.copy(editMode = enabled, scenarioPreview = "live") }
    }

    fun setScenarioPreview(key: String, slug: String, scenario: String) {
        updateSnapshot(key, slug) { it.copy(scenarioPreview = scenario) }
    }

    fun addWidget(key: String, slug: String, widget: DashboardWidgetConfig) {
        updateSnapshot(key, slug) { state ->
            val nextWidgets = state.dashboard.config.widgets + widget
            state.copy(dashboard = state.dashboard.copy(config = state.dashboard.config.copy(widgets = nextWidgets)))
        }
    }

    fun removeWidget(key: String, slug: String, widgetId: String) {
        updateSnapshot(key, slug) { state ->
            val nextWidgets = state.dashboard.config.widgets.filterNot { it.id == widgetId }
            state.copy(dashboard = state.dashboard.copy(config = state.dashboard.config.copy(widgets = nextWidgets)))
        }
    }

    fun moveWidgetUp(key: String, slug: String, widgetId: String) {
        updateSnapshot(key, slug) { state ->
            val list = state.dashboard.config.widgets.toMutableList()
            val idx = list.indexOfFirst { it.id == widgetId }
            if (idx > 0) {
                val item = list.removeAt(idx)
                list.add(idx - 1, item)
            }
            state.copy(dashboard = state.dashboard.copy(config = state.dashboard.config.copy(widgets = list)))
        }
    }

    fun saveDashboardEdits(key: String, slug: String) {
        viewModelScope.launch {
            val current = _snapshots.value[key]?.dashboard ?: return@launch
            runCatching { telemetryRepo.api.saveDashboard(current) }
                .onSuccess { saved ->
                    telemetryRepo.invalidate("dashboard:$slug")
                    updateSnapshot(key, slug) { it.copy(dashboard = saved, editMode = false) }
                }
                .onFailure { e ->
                    updateSnapshot(key, slug) { it.copy(error = e.message) }
                }
        }
    }

    fun exportDashboardYaml(key: String, slug: String): String {
        val current = _snapshots.value[key]?.dashboard ?: BundledCatalogs.defaultDashboardForSlug(slug)
        val yaml = Yaml.default.encodeToString(DashboardConfig.serializer(), current.config)
        updateSnapshot(key, slug) { it.copy(exportedYaml = yaml) }
        return yaml
    }

    fun importDashboardYaml(key: String, slug: String, rawYaml: String) {
        runCatching {
            val parsed = Yaml.default.decodeFromString(DashboardConfig.serializer(), rawYaml)
            updateSnapshot(key, slug) { it.copy(dashboard = it.dashboard.copy(config = parsed)) }
        }.onFailure { e ->
            updateSnapshot(key, slug) { it.copy(error = "Invalid YAML: ${e.message}") }
        }
    }

    fun toggleFavoriteChart(key: String, slug: String, managedKey: String, chartSlug: String) {
        viewModelScope.launch {
            runCatching { telemetryRepo.api.updateChartFavorite(managedKey, chartSlug) }
            updateSnapshot(key, slug) { it.copy(chartFavorites = it.chartFavorites + (managedKey to chartSlug)) }
        }
    }

    fun setTimeframePreset(preset: String) {
        viewModelScope.launch { appPrefs.setTimeframePreset(preset) }
    }

    fun setEfficiencyDisplay(mode: String) {
        viewModelScope.launch { appPrefs.setEfficiencyDisplayOverride(mode) }
    }

    fun toggleEfficiencyDisplay() {
        viewModelScope.launch {
            val cur = localPrefs.value.efficiencyDisplayOverride
                ?: sessionRepo.state.value.preferences.units.efficiencyDisplay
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

private fun promotedHeroSensorIds(slug: String): Set<String> = when (slug) {
    "battery" -> setOf("battery_health_pct", "usable_capacity", "estimated_degradation_pct")
    "charging" -> setOf("energy_charged", "charging_total_energy", "charging_total_cost", "charging_sessions_summary", "charge_count")
    "trips" -> setOf("total_miles", "trip_miles", "avg_efficiency")
    "efficiency" -> setOf("avg_efficiency", "avg_gross_efficiency", "total_miles", "trip_miles")
    else -> emptySet()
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
 * - Instant per-tab SWR rendering (zero tab-switch reload flash)
 * - Bento hero card promotion above 2-column secondary KPI grids
 * - Cohesive M3 tonal filter chips + distinct DashboardCustomize action + tactile haptics
 * - Supports keyed `extraBottomItems` for smooth LazyColumn diffing of Charge Sessions & Trips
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
    extraBottomItems: (LazyListScope.() -> Unit)? = null,
    extraFilterSheetContent: (@Composable ColumnScope.() -> Unit)? = null,
    extraFilterSummary: String? = null,
    extraFilterVisibleForKeys: ((Set<Any>) -> Boolean)? = null,
    fastScrollEntries: List<FastScrollEntry> = emptyList(),
    onRefreshExtra: (() -> Unit)? = null,
    onOpenPhantomDrain: (() -> Unit)? = null,
    onOpenChartEditor: ((String?) -> Unit)? = null,
) {
    val snapshots by viewModel.snapshots.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val liveStatus by viewModel.liveStatus.collectAsState()
    val liveNav by viewModel.liveNavigation.collectAsState()
    val localPrefs by viewModel.localPrefs.collectAsState()
    val tokens = RiviamigoTheme.tokens
    val haptics = rememberAppHaptics()

    val vehicle = session.selectedVehicle
    val units = session.preferences.units
    val timeframe = remember(localPrefs.selectedTimeframePreset) {
        TimeframeBounds.fromPreset(localPrefs.selectedTimeframePreset)
    }
    val tabKey = remember(slug, vehicle?.id, timeframe.preset) {
        viewModel.snapshotKey(slug, vehicle?.id, timeframe.preset)
    }
    val exactSnapshot = snapshots[tabKey]
    var lastLoadedUi by remember(slug, vehicle?.id) { mutableStateOf<DashboardUiState?>(null) }
    LaunchedEffect(exactSnapshot?.loadedAtMs, exactSnapshot) {
        if (exactSnapshot != null && exactSnapshot.loadedAtMs > 0L) {
            lastLoadedUi = exactSnapshot
        }
    }
    val ui = when {
        exactSnapshot != null && exactSnapshot.loadedAtMs > 0L -> exactSnapshot
        lastLoadedUi != null -> lastLoadedUi!!.copy(
            loading = exactSnapshot?.loading ?: true,
            isRefreshing = exactSnapshot?.isRefreshing ?: false,
        )
        exactSnapshot != null -> exactSnapshot
        else -> remember(slug) {
            DashboardUiState(dashboard = BundledCatalogs.defaultDashboardForSlug(slug))
        }
    }
    val showInitialSkeleton = ui.loading && ui.loadedAtMs == 0L && lastLoadedUi == null

    LaunchedEffect(slug, vehicle?.id, timeframe.preset) {
        if (vehicle != null) {
            viewModel.loadDashboard(slug, vehicle.id, timeframe)
        }
    }

    var showVehiclePicker by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showChartPicker by remember { mutableStateOf(false) }
    var showChartSettings by remember { mutableStateOf(false) }
    var showFullscreenChart by remember { mutableStateOf(false) }
    var showWidgetPalette by remember { mutableStateOf(false) }
    var smoothing by remember { mutableStateOf(SmoothingLevel.MIN_15) }
    var showReadings by remember { mutableStateOf(true) }
    var yBounds by remember { mutableStateOf(AxisManualBounds()) }
    val listState = rememberLazyListState()
    val fabExpanded by remember {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 80 }
    }

    val effectivePlugged = when (ui.scenarioPreview) {
        "plugged" -> true
        "unplugged" -> false
        else -> liveStatus?.isPluggedIn == true
    }

    val promotedIds = remember(slug, ui.editMode) {
        if (ui.editMode) emptySet() else promotedHeroSensorIds(slug)
    }

    val visibleWidgets = remember(ui.dashboard.config.widgets, effectivePlugged, promotedIds) {
        ui.dashboard.config.widgets.filter { w ->
            val notPromoted = w.definitionId !in promotedIds || w.componentType !in setOf("sensor", "battery", "charging")
            notPromoted && w.visibility.all { rule ->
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

    val effUnitLabel = remember(units, localPrefs.efficiencyDisplayOverride) {
        UnitConverter.efficiencyUnitLabel(units, localPrefs.efficiencyDisplayOverride)
    }
    val themedChartSeries = remember(ui.chartSeries, tokens.accent, units, localPrefs.efficiencyDisplayOverride) {
        ui.chartSeries.map { series ->
            if (series.unit == "Wh/mi") {
                series.copy(
                    color = tokens.accent,
                    unit = effUnitLabel,
                    samples = series.samples.map { sample ->
                        sample.copy(
                            y = UnitConverter.convertEfficiencyFromWhPerMi(
                                sample.y,
                                units,
                                localPrefs.efficiencyDisplayOverride,
                            ),
                        )
                    },
                )
            } else {
                series.copy(color = tokens.accent)
            }
        }
    }
    val showBentoHero = !ui.editMode && slug in setOf("battery", "charging", "trips", "efficiency")
    val liveProjectedMaxRange = remember(liveStatus?.effectiveRangeMiles, liveStatus?.batteryLevel) {
        val range = liveStatus?.effectiveRangeMiles?.takeIf { it.isFinite() && it > 0.0 }
        val soc = liveStatus?.batteryLevel?.takeIf { it.isFinite() && it >= 10.0 }
        if (range != null && soc != null) range / (soc / 100.0) else null
    }
    val fastScrollKeySet = remember(fastScrollEntries) {
        fastScrollEntries.map { it.itemKey }.toSet()
    }

    val dashboardWidgetRowKeys = remember(groupedRows, showBentoHero, slug) {
        buildSet<Any> {
            if (showBentoHero) add("bento-hero-$slug")
            groupedRows.forEach { add(it.key) }
        }
    }
    val timeframeWidgetRowKeys = remember(groupedRows, showBentoHero, slug) {
        fun isTimeframeWidget(w: DashboardWidgetConfig): Boolean =
            w.componentType in setOf("sensor", "battery", "charging", "chart") ||
                (w.componentType == "custom" && w.definitionId == "charging.networks")

        buildSet<Any> {
            if (showBentoHero) add("bento-hero-$slug")
            groupedRows.forEach { row ->
                val matches = when (row) {
                    is WidgetRowItem.SensorPair -> isTimeframeWidget(row.left) || (row.right?.let(::isTimeframeWidget) == true)
                    is WidgetRowItem.Single -> isTimeframeWidget(row.widget)
                }
                if (matches) add(row.key)
            }
        }
    }
    val efficiencyWidgetRowKeys = remember(groupedRows, showBentoHero, slug, ui.selectedChartSlug) {
        fun isEfficiencyWidget(w: DashboardWidgetConfig): Boolean =
            (w.componentType in setOf("sensor", "battery", "charging") && w.definitionId.contains("efficiency", ignoreCase = true)) ||
                (w.componentType == "chart" && ui.selectedChartSlug.startsWith("efficiency-"))

        buildSet<Any> {
            if (showBentoHero && slug in setOf("trips", "efficiency")) add("bento-hero-$slug")
            groupedRows.forEach { row ->
                val matches = when (row) {
                    is WidgetRowItem.SensorPair -> isEfficiencyWidget(row.left) || (row.right?.let(::isEfficiencyWidget) == true)
                    is WidgetRowItem.Single -> isEfficiencyWidget(row.widget)
                }
                if (matches) add(row.key)
            }
        }
    }

    val visibleKeys by remember(listState) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.map { it.key }.toSet()
        }
    }

    val timeframeAppliesToVisible = ui.dashboard.config.controls.dateRange && visibleKeys.any { key ->
        key in timeframeWidgetRowKeys ||
            key in fastScrollKeySet ||
            (key as? String)?.let { k ->
                k.startsWith("phantom-") ||
                    k.startsWith("charging-sessions-") ||
                    k.startsWith("trips-")
            } == true
    }
    val efficiencyAppliesToVisible = showEfficiencyToggle && units.mode != "custom" && visibleKeys.any { key ->
        key in efficiencyWidgetRowKeys ||
            (slug == "trips" && (key == "trips-efficiency-analytics" || key in fastScrollKeySet))
    }
    val extraFilterAppliesToVisible = extraFilterSheetContent != null &&
        (extraFilterVisibleForKeys?.invoke(visibleKeys) ?: true)
    val editAppliesToVisible = ui.editMode ||
        (localPrefs.showDashboardEditButton && visibleKeys.any { it in dashboardWidgetRowKeys })

    val hasAnyFilterControl = timeframeAppliesToVisible ||
        efficiencyAppliesToVisible ||
        extraFilterAppliesToVisible ||
        editAppliesToVisible
    val showFab = hasAnyFilterControl && !showInitialSkeleton

    val fabLabel = remember(
        timeframe.preset,
        timeframeAppliesToVisible,
        efficiencyAppliesToVisible,
        effUnitLabel,
        extraFilterAppliesToVisible,
        extraFilterSummary,
    ) {
        buildList {
            if (timeframeAppliesToVisible) add(timeframe.preset.uppercase())
            if (efficiencyAppliesToVisible) add(effUnitLabel)
            if (extraFilterAppliesToVisible && !extraFilterSummary.isNullOrBlank()) add(extraFilterSummary)
        }.joinToString(" · ").ifBlank { "Filters" }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    ExpressivePullToRefreshBox(
        isRefreshing = ui.isRefreshing,
        onRefresh = {
            haptics.click()
            vehicle?.id?.let { viewModel.loadDashboard(slug, it, timeframe, isRefresh = true) }
            onRefreshExtra?.invoke()
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        if (showInitialSkeleton) {
            ExpressiveLoadingSkeleton(
                showHeroCard = slug == "dashboard" || showBentoHero,
                cardCount = 2,
                loadingLabel = "Loading $title…",
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = 920.dp)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = if (hasAnyFilterControl) 92.dp else 20.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val hasTopHeader = showTitle || onOpenPhantomDrain != null || ui.editMode || extraHeaderContent != null
                if (hasTopHeader) {
                    item(key = "header") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (showTitle || onOpenPhantomDrain != null) {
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
                                        Spacer(Modifier.width(1.dp))
                                    }
                                    if (onOpenPhantomDrain != null) {
                                        FilledTonalButton(
                                            onClick = {
                                                haptics.click()
                                                onOpenPhantomDrain()
                                            },
                                            shape = RoundedCornerShape(999.dp),
                                        ) {
                                            Text("Phantom Drain")
                                        }
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = ui.editMode,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                ExpressiveCard(emphasized = true) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text("Customize Layout", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedButton(
                                                    onClick = {
                                                        haptics.click()
                                                        showWidgetPalette = true
                                                    },
                                                    shape = RoundedCornerShape(999.dp),
                                                ) { Text("+ Widget") }
                                                Button(
                                                    onClick = {
                                                        haptics.confirm()
                                                        viewModel.saveDashboardEdits(tabKey, slug)
                                                    },
                                                    shape = RoundedCornerShape(999.dp),
                                                ) { Text("Save") }
                                            }
                                        }
                                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                            listOf("live" to "Live", "plugged" to "Plugged", "unplugged" to "Unplugged").forEachIndexed { idx, (key, lbl) ->
                                                SegmentedButton(
                                                    selected = ui.scenarioPreview == key,
                                                    onClick = {
                                                        haptics.toggle(true)
                                                        viewModel.setScenarioPreview(tabKey, slug, key)
                                                    },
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
                }

                if (showBentoHero) {
                    item(key = "bento-hero-$slug") {
                        RenderBentoHeroForSlug(
                            slug = slug,
                            ui = ui,
                            units = units,
                            effOverride = localPrefs.efficiencyDisplayOverride,
                            timeframePreset = timeframe.preset.uppercase(),
                            liveProjectedMaxRangeMiles = liveProjectedMaxRange,
                        )
                    }
                }

                items(groupedRows, key = { it.key }) { row ->
                    when (row) {
                        is WidgetRowItem.SensorPair -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .animateItem(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                RenderSensorWidget(
                                    widget = row.left,
                                    ui = ui,
                                    units = units,
                                    effOverride = localPrefs.efficiencyDisplayOverride,
                                    liveProjectedMaxRangeMiles = liveProjectedMaxRange,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                                if (row.right != null) {
                                    RenderSensorWidget(
                                        widget = row.right,
                                        ui = ui,
                                        units = units,
                                        effOverride = localPrefs.efficiencyDisplayOverride,
                                        liveProjectedMaxRangeMiles = liveProjectedMaxRange,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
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
                                        IconButton(
                                            onClick = {
                                                haptics.click()
                                                viewModel.moveWidgetUp(tabKey, slug, widget.id)
                                            },
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(
                                            onClick = {
                                                haptics.click()
                                                viewModel.removeWidget(tabKey, slug, widget.id)
                                            },
                                            modifier = Modifier.size(32.dp),
                                        ) {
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
                                            liveProjectedMaxRangeMiles = liveProjectedMaxRange,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    "chart" -> {
                                        val activeSlug = ui.selectedChartSlug
                                        val chartTitle = BundledCatalogs.bundledChartSlugs.firstOrNull { it.first == activeSlug }?.second ?: activeSlug
                                        val isFav = ui.chartFavorites[widget.managedKey ?: widget.id] == activeSlug
                                        ExpressiveCard {
                                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .clickable {
                                                                haptics.click()
                                                                showChartPicker = true
                                                            }
                                                            .padding(horizontal = 4.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    ) {
                                                        Text(
                                                            text = chartTitle,
                                                            style = MaterialTheme.typography.titleMedium,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false),
                                                        )
                                                        Icon(
                                                            imageVector = Icons.Rounded.ArrowDropDown,
                                                            contentDescription = "Change chart",
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(20.dp),
                                                        )
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                    ) {
                                                        IconButton(
                                                            onClick = {
                                                                haptics.toggle(!isFav)
                                                                viewModel.toggleFavoriteChart(tabKey, slug, widget.managedKey ?: widget.id, activeSlug)
                                                            },
                                                            modifier = Modifier.size(36.dp),
                                                        ) {
                                                            Icon(
                                                                imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                                                contentDescription = "Favorite chart",
                                                                tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                                modifier = Modifier.size(20.dp),
                                                            )
                                                        }
                                                        IconButton(
                                                            onClick = {
                                                                haptics.click()
                                                                showChartSettings = true
                                                            },
                                                            modifier = Modifier.size(36.dp),
                                                        ) {
                                                            Icon(
                                                                Icons.Rounded.Tune,
                                                                contentDescription = "Chart settings",
                                                                modifier = Modifier.size(20.dp),
                                                            )
                                                        }
                                                        IconButton(
                                                            onClick = {
                                                                haptics.click()
                                                                showFullscreenChart = true
                                                            },
                                                            modifier = Modifier.size(36.dp),
                                                        ) {
                                                            Icon(
                                                                Icons.Rounded.OpenInFull,
                                                                contentDescription = "Fullscreen chart",
                                                                modifier = Modifier.size(20.dp),
                                                            )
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

                if (extraBottomItems != null) {
                    extraBottomItems()
                } else if (extraBottomContent != null) {
                    item(key = "extra-bottom") { extraBottomContent() }
                }
            }
            }
        }
        NonShiftingTopProgressBar(
            visible = ui.loading && !ui.isRefreshing,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }

    // Gallery-style date fast-scroller — only appears when dated list items are visible on screen
    if (fastScrollEntries.isNotEmpty() && !showInitialSkeleton) {
        ExpressiveDateFastScroller(
            listState = listState,
            entries = fastScrollEntries,
            bottomClearanceDp = if (showFab) 92 else 20,
        )
    }

    // Context-aware Floating Filter FAB — only visible when its controls modify currently on-screen data
    AnimatedVisibility(
        visible = showFab,
        enter = fadeIn(tween(180)) + scaleIn(
            initialScale = 0.85f,
            transformOrigin = TransformOrigin(1f, 1f),
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium,
            ),
        ),
        exit = fadeOut(tween(150)) + scaleOut(
            targetScale = 0.85f,
            transformOrigin = TransformOrigin(1f, 1f),
            animationSpec = tween(150),
        ),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 16.dp, bottom = 16.dp),
    ) {
        ExtendedFloatingActionButton(
            expanded = fabExpanded,
            onClick = {
                haptics.click()
                showFilterSheet = true
            },
            icon = {
                Icon(
                    imageVector = if (ui.editMode) Icons.Rounded.Check else Icons.Rounded.Tune,
                    contentDescription = "Filters & view options",
                )
            },
            text = { Text(if (ui.editMode) "Editing" else fabLabel) },
            containerColor = if (ui.editMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
            contentColor = if (ui.editMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
    }

    if (showFilterSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Filters & Display",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    TextButton(onClick = { showFilterSheet = false }) {
                        Text("Done")
                    }
                }

                if (timeframeAppliesToVisible) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Timeframe",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val presets = listOf(
                            "24h" to "24H",
                            "7d" to "7D",
                            "30d" to "30D",
                            "90d" to "90D",
                            "1y" to "1Y",
                            "lifetime" to "Lifetime",
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            presets.forEach { (presetKey, presetLabel) ->
                                val selected = timeframe.preset == presetKey
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        haptics.toggle(!selected)
                                        viewModel.setTimeframePreset(presetKey)
                                    },
                                    label = { Text(presetLabel) },
                                )
                            }
                        }
                    }
                }

                if (efficiencyAppliesToVisible) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Efficiency Unit",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val metric = units.distanceUnit == "kilometers"
                        val effectiveMode = localPrefs.efficiencyDisplayOverride ?: units.efficiencyDisplay
                        val isEnergyPerDist = effectiveMode == "energy_per_distance"
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SegmentedButton(
                                selected = !isEnergyPerDist,
                                onClick = {
                                    if (isEnergyPerDist) {
                                        haptics.toggle(true)
                                        viewModel.setEfficiencyDisplay("distance_per_energy")
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(0, 2),
                            ) { Text(if (metric) "km/kWh" else "mi/kWh") }
                            SegmentedButton(
                                selected = isEnergyPerDist,
                                onClick = {
                                    if (!isEnergyPerDist) {
                                        haptics.toggle(true)
                                        viewModel.setEfficiencyDisplay("energy_per_distance")
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(1, 2),
                            ) { Text(if (metric) "Wh/km" else "Wh/mi") }
                        }
                    }
                }

                if (extraFilterAppliesToVisible) {
                    extraFilterSheetContent?.invoke(this)
                }

                if (editAppliesToVisible) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    FilledTonalButton(
                        onClick = {
                            haptics.toggle(!ui.editMode)
                            viewModel.toggleEditMode(tabKey, slug, !ui.editMode)
                            showFilterSheet = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = if (ui.editMode) Icons.Rounded.Check else Icons.Rounded.DashboardCustomize,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(if (ui.editMode) "Done Customizing Layout" else "Customize Dashboard Layout")
                    }
                }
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
            onSelect = {
                haptics.confirm()
                viewModel.sessionRepo.selectVehicle(it.id)
            },
            onDismiss = { showVehiclePicker = false },
        )
    }

    if (showChartPicker && vehicle != null) {
        SearchablePickerSheet(
            title = "Select Chart",
            items = BundledCatalogs.bundledChartSlugs,
            selectedItem = BundledCatalogs.bundledChartSlugs.firstOrNull { it.first == ui.selectedChartSlug },
            itemLabel = { it.second },
            itemSubtitle = { it.first },
            onSelect = { (slugPick, _) ->
                haptics.click()
                viewModel.loadChartData(slug, slugPick, vehicle.id, timeframe)
            },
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
                haptics.confirm()
                viewModel.addWidget(
                    tabKey,
                    slug,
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
private fun RenderBentoHeroForSlug(
    slug: String,
    ui: DashboardUiState,
    units: UnitPreferences,
    effOverride: String?,
    timeframePreset: String,
    liveProjectedMaxRangeMiles: Double? = null,
) {
    val tokens = RiviamigoTheme.tokens
    when (slug) {
        "battery" -> {
            val b = ui.batteryHealth
            val resolvedMaxRange = b?.maxRangeMiles ?: ui.projectedMaxRangeMiles ?: liveProjectedMaxRangeMiles
            val degColor: Color? = b?.estimatedDegradationPct?.let { deg ->
                when {
                    deg <= 5.0 -> tokens.statusPositive
                    deg <= 12.0 -> tokens.statusWarning
                    else -> tokens.statusDanger
                }
            }
            BentoHeroCard(
                title = "Battery Health",
                subtitle = "Estimated pack health · $timeframePreset",
                value = b?.healthPct?.let { "${"%.1f".format(it)}%" } ?: UnitConverter.NO_DATA,
                iconName = "battery",
                valueColorOverride = batteryHealthStatusColor(b?.healthPct),
                secondaryStats = listOf(
                    BentoHeroStat("Usable Capacity", UnitConverter.formatEnergy(b?.usableCapacityKwh)),
                    BentoHeroStat(
                        "Est. Degradation",
                        b?.estimatedDegradationPct?.let { "${"%.1f".format(it)}%" } ?: UnitConverter.NO_DATA,
                        valueColor = degColor,
                    ),
                    BentoHeroStat("Max Est. Range", UnitConverter.formatDistance(resolvedMaxRange, units, decimals = 0)),
                ),
            )
        }
        "charging" -> {
            val c = ui.chargingSummary
            BentoHeroCard(
                title = "Energy Charged",
                subtitle = "Total added · $timeframePreset",
                value = UnitConverter.formatEnergy(c?.totalEnergyKwh),
                iconName = "zap",
                secondaryStats = listOf(
                    BentoHeroStat("Total Cost", UnitConverter.formatCurrency(c?.totalCostUsd)),
                    BentoHeroStat("Sessions", c?.sessionCount?.toString() ?: UnitConverter.NO_DATA),
                    BentoHeroStat("Home Share", c?.homeSharePct?.let { "${"%.0f".format(it)}%" } ?: UnitConverter.NO_DATA),
                ),
            )
        }
        "trips" -> {
            val e = ui.efficiencySummary
            val avgWhMi = ui.metricValues["avg_efficiency"] ?: e?.avgEfficiencyWhMi
            val grossWhMi = ui.metricValues["avg_gross_efficiency"] ?: e?.resolvedP90WhMi
            val totalMi = ui.metricValues["total_miles"] ?: e?.totalMiles
            BentoHeroCard(
                title = "Distance Driven",
                subtitle = "Recorded driving · $timeframePreset",
                value = UnitConverter.formatDistance(totalMi, units),
                iconName = "route",
                secondaryStats = listOf(
                    BentoHeroStat(
                        "Avg Efficiency",
                        UnitConverter.formatEfficiencyFromWhPerMi(avgWhMi, units, effOverride),
                        valueColor = efficiencyStatusColor(avgWhMi),
                    ),
                    BentoHeroStat(
                        "Gross Efficiency",
                        UnitConverter.formatEfficiencyFromWhPerMi(grossWhMi, units, effOverride),
                    ),
                ),
            )
        }
        "efficiency" -> {
            val e = ui.efficiencySummary
            val avgWhMi = ui.metricValues["avg_efficiency"] ?: e?.avgEfficiencyWhMi
            val grossWhMi = ui.metricValues["avg_gross_efficiency"] ?: e?.resolvedP90WhMi
            val totalMi = ui.metricValues["total_miles"] ?: e?.totalMiles
            BentoHeroCard(
                title = "Average Efficiency",
                subtitle = "Net driving consumption · $timeframePreset",
                value = UnitConverter.formatEfficiencyFromWhPerMi(avgWhMi, units, effOverride),
                iconName = "gauge",
                valueColorOverride = efficiencyStatusColor(avgWhMi),
                secondaryStats = listOf(
                    BentoHeroStat(
                        "Gross Efficiency",
                        UnitConverter.formatEfficiencyFromWhPerMi(grossWhMi, units, effOverride),
                    ),
                    BentoHeroStat("Distance", UnitConverter.formatDistance(totalMi, units)),
                ),
            )
        }
    }
}

private fun resolveSensorLabel(widget: DashboardWidgetConfig, def: SensorDefinition?): String {
    val conciseOverride = when (widget.definitionId) {
        "estimated_degradation_pct" -> "Est. Degradation"
        "avg_efficiency" -> "Avg Efficiency"
        "avg_gross_efficiency" -> "Gross Efficiency"
        "avg_outside_temp_c" -> "Outside Temp"
        "avg_trip_duration" -> "Avg Duration"
        "battery_charge_efficiency", "charging_efficiency_summary" -> "Charge Efficiency"
        "battery_energy_added" -> "Energy Added"
        "charging_cycles_health", "charging_cycles_summary" -> "Charge Cycles"
        else -> null
    }
    if (conciseOverride != null) return conciseOverride
    val raw = widget.title ?: def?.label ?: widget.definitionId
    return raw
        .replace("Estimated Degradation", "Est. Degradation")
        .replace("Average Consumption", "Avg Consumption")
        .replace("Average Efficiency", "Avg Efficiency")
}

@Composable
private fun RenderSensorWidget(
    widget: DashboardWidgetConfig,
    ui: DashboardUiState,
    units: UnitPreferences,
    effOverride: String?,
    liveProjectedMaxRangeMiles: Double? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = RiviamigoTheme.tokens
    val def = BundledCatalogs.sensorDefinitions.firstOrNull { it.id == widget.definitionId }
    val resolvedAvgEff = ui.metricValues["avg_efficiency"] ?: ui.efficiencySummary?.avgEfficiencyWhMi
    val resolvedMaxRange = ui.batteryHealth?.maxRangeMiles ?: ui.projectedMaxRangeMiles ?: liveProjectedMaxRangeMiles
    val formatted = formatSensorValue(
        defId = widget.definitionId,
        battery = ui.batteryHealth,
        charging = ui.chargingSummary,
        efficiency = ui.efficiencySummary,
        metricValues = ui.metricValues,
        resolvedMaxRangeMiles = resolvedMaxRange,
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
        "avg_efficiency" -> efficiencyStatusColor(resolvedAvgEff)
        "avg_outside_temp_c" -> temperatureStatusColor(ui.metricValues["avg_outside_temp_c"])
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
        label = resolveSensorLabel(widget, def),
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
    metricValues: Map<String, Double?>,
    resolvedMaxRangeMiles: Double?,
    units: UnitPreferences,
    effOverride: String?,
): String = when (defId) {
    "total_miles", "trip_miles" -> UnitConverter.formatDistance(metricValues[defId] ?: metricValues["total_miles"] ?: efficiency?.totalMiles, units)
    "total_trips" -> metricValues["total_trips"]?.roundToInt()?.toString() ?: UnitConverter.NO_DATA
    "energy_charged", "charging_total_energy" -> UnitConverter.formatEnergy(charging?.totalEnergyKwh)
    "avg_efficiency" -> UnitConverter.formatEfficiencyFromWhPerMi(metricValues["avg_efficiency"] ?: efficiency?.avgEfficiencyWhMi, units, effOverride)
    "avg_gross_efficiency" -> UnitConverter.formatEfficiencyFromWhPerMi(metricValues["avg_gross_efficiency"] ?: efficiency?.resolvedP90WhMi, units, effOverride)
    "avg_outside_temp_c" -> UnitConverter.formatTemperature(metricValues["avg_outside_temp_c"], units, decimals = 0)
    "avg_trip_duration" -> metricValues["avg_trip_duration"]?.let { UnitConverter.formatDurationSeconds((it * 60.0).toLong()) } ?: UnitConverter.NO_DATA
    "battery_health_pct" -> battery?.healthPct?.let { "${"%.1f".format(it)}%" } ?: UnitConverter.NO_DATA
    "estimated_degradation_pct" -> battery?.estimatedDegradationPct?.let { "${"%.1f".format(it)}%" } ?: UnitConverter.NO_DATA
    "usable_capacity" -> UnitConverter.formatEnergy(battery?.usableCapacityKwh)
    "max_range" -> UnitConverter.formatDistance(resolvedMaxRangeMiles, units, decimals = 0)
    "charge_count", "charging_sessions_summary" -> charging?.sessionCount?.toString() ?: battery?.chargeCount?.toString() ?: UnitConverter.NO_DATA
    "charging_cycles_health", "charging_cycles_summary" -> (charging?.chargingCycles ?: battery?.chargingCycles)?.let { "%.1f".format(it) } ?: UnitConverter.NO_DATA
    "battery_energy_added" -> UnitConverter.formatEnergy(battery?.energyAddedKwh)
    "battery_charge_efficiency", "charging_efficiency_summary" ->
        (battery?.chargeEfficiencyPct ?: charging?.chargingEfficiencyPct)?.let { "${"%.1f".format(it)}%" } ?: UnitConverter.NO_DATA
    "charging_total_cost" -> UnitConverter.formatCurrency(charging?.totalCostUsd)
    "charging_home_share" -> charging?.homeSharePct?.let { "${"%.0f".format(it)}%" } ?: UnitConverter.NO_DATA
    "charging_dc_share" -> charging?.dcSharePct?.let { "${"%.0f".format(it)}%" } ?: UnitConverter.NO_DATA
    "charging_max_limit" -> charging?.maxChargeLimitPct?.let { "${"%.0f".format(it)}%" } ?: UnitConverter.NO_DATA
    "charging_max_rate" -> UnitConverter.formatPower(charging?.maxChargeRateKw)
    "charging_avg_session" -> UnitConverter.formatEnergy(charging?.avgSessionKwh)
    else -> UnitConverter.NO_DATA
}
