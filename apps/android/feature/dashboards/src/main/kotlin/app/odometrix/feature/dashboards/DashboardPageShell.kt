package app.odometrix.feature.dashboards

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.odometrix.core.charts.AxisManualBounds
import app.odometrix.core.charts.ChartSample
import app.odometrix.core.charts.ChartSeriesData
import app.odometrix.core.charts.ChartSettingsSheet
import app.odometrix.core.charts.FullscreenChartViewer
import app.odometrix.core.charts.RichTimeSeriesChart
import app.odometrix.core.charts.SeriesMark
import app.odometrix.core.charts.SmoothingLevel
import app.odometrix.core.data.AppPreferencesRepository
import app.odometrix.core.data.CachedChartSample
import app.odometrix.core.data.CachedChartSeriesPayload
import app.odometrix.core.data.LocalAppPreferences
import app.odometrix.core.data.OdometrixSessionRepository
import app.odometrix.core.data.TelemetryRepository
import app.odometrix.core.data.TimeframeBounds
import app.odometrix.core.designsystem.BentoHeroCard
import app.odometrix.core.designsystem.BentoHeroStat
import app.odometrix.core.designsystem.BuiltInTokens
import app.odometrix.core.designsystem.CompactHeroAction
import app.odometrix.core.designsystem.CompactHeroCard
import app.odometrix.core.designsystem.CompactHeroStat
import app.odometrix.core.designsystem.CompactStatTile
import app.odometrix.core.designsystem.ExpressiveCard
import app.odometrix.core.designsystem.ExpressiveDateFastScroller
import app.odometrix.core.designsystem.ExpressiveIconBadge
import app.odometrix.core.designsystem.ExpressiveLoadingSkeleton
import app.odometrix.core.designsystem.ExpressivePullToRefreshBox
import app.odometrix.core.designsystem.FastScrollEntry
import app.odometrix.core.designsystem.NonShiftingTopProgressBar
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.designsystem.SearchablePickerSheet
import app.odometrix.core.designsystem.SensorChipCard
import app.odometrix.core.designsystem.TonalFilterPillRow
import app.odometrix.core.designsystem.batteryHealthStatusColor
import app.odometrix.core.designsystem.efficiencyStatusColor
import app.odometrix.core.designsystem.rememberAppHaptics
import app.odometrix.core.designsystem.temperatureStatusColor
import app.odometrix.core.model.BatteryHealthResponse
import app.odometrix.core.model.BundledCatalogs
import app.odometrix.core.model.ChargingSummaryResponse
import app.odometrix.core.model.DashboardOverviewResponse
import app.odometrix.core.model.DashboardRecord
import app.odometrix.core.model.DashboardWidgetConfig
import app.odometrix.core.model.EfficiencyByModePoint
import app.odometrix.core.model.EfficiencySummaryResponse
import app.odometrix.core.model.LiveChargeSessionResponse
import app.odometrix.core.model.MetricBatchItem
import app.odometrix.core.model.MetricsBatchRequest
import app.odometrix.core.model.SensorDefinition
import app.odometrix.core.model.TimeSeriesPoint
import app.odometrix.core.model.UnitConverter
import app.odometrix.core.model.UnitPreferences
import app.odometrix.core.model.humanizeTelemetry
import app.odometrix.core.network.LiveTelemetryClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

@Immutable
data class DashboardUiState(
    val loading: Boolean = false,
    val isRefreshing: Boolean = false,
    val loadedAtMs: Long = 0L,
    val loadedVehicleId: String? = null,
    val loadedSlug: String? = null,
    val error: String? = null,
    val dashboard: DashboardRecord = BundledCatalogs.defaultDashboardForSlug("dashboard"),
    val overview: DashboardOverviewResponse? = null,
    val batteryHealth: BatteryHealthResponse? = null,
    val projectedMaxRangeMiles: Double? = null,
    val chargingSummary: ChargingSummaryResponse? = null,
    val efficiencySummary: EfficiencySummaryResponse? = null,
    val efficiencyByMode: List<EfficiencyByModePoint> = emptyList(),
    val metricValues: Map<String, Double?> = emptyMap(),
    val liveChargeSession: LiveChargeSessionResponse? = null,
    val selectedChartSlug: String = "projected-range-mileage",
    val chartSeries: List<ChartSeriesData> = emptyList(),
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: OdometrixSessionRepository,
    val liveClient: LiveTelemetryClient,
    val appPrefs: AppPreferencesRepository,
) : ViewModel() {

    private val _snapshots = MutableStateFlow<Map<String, DashboardUiState>>(emptyMap())
    val snapshots: StateFlow<Map<String, DashboardUiState>> = _snapshots.asStateFlow()

    private val _evInsights = MutableStateFlow<app.odometrix.core.model.EvInsightsResponse?>(null)
    val evInsights: StateFlow<app.odometrix.core.model.EvInsightsResponse?> = _evInsights.asStateFlow()

    private val _chargeLevelHistory = MutableStateFlow<app.odometrix.core.model.ChargeLevelHistoryResponse?>(null)
    val chargeLevelHistory: StateFlow<app.odometrix.core.model.ChargeLevelHistoryResponse?> = _chargeLevelHistory.asStateFlow()

    private val _vehicleRecords = MutableStateFlow<app.odometrix.core.model.VehicleRecordsResponse?>(null)
    val vehicleRecords: StateFlow<app.odometrix.core.model.VehicleRecordsResponse?> = _vehicleRecords.asStateFlow()

    private val _latestTrip = MutableStateFlow<app.odometrix.core.model.TripSummary?>(null)
    val latestTrip: StateFlow<app.odometrix.core.model.TripSummary?> = _latestTrip.asStateFlow()

    private val _latestCharge = MutableStateFlow<app.odometrix.core.model.ChargeSessionSummary?>(null)
    val latestCharge: StateFlow<app.odometrix.core.model.ChargeSessionSummary?> = _latestCharge.asStateFlow()

    fun loadEvInsights(vehicleId: String) {
        viewModelScope.launch {
            runCatching { telemetryRepo.api.getEvInsights(vehicleId) }
                .onSuccess { _evInsights.value = it }
        }
        viewModelScope.launch {
            runCatching { telemetryRepo.api.listTrips(vehicleId, perPage = 1).data.firstOrNull() }
                .onSuccess { _latestTrip.value = it }
        }
        viewModelScope.launch {
            runCatching {
                telemetryRepo.api.listChargeSessions(vehicleId, perPage = 3).resolvedSessions
                    .let { list -> list.firstOrNull { (it.resolvedEnergyKwh ?: 0.0) > 0.0 } ?: list.firstOrNull() }
            }.onSuccess { _latestCharge.value = it }
        }
    }

    fun loadBatteryExtras(vehicleId: String, bounds: TimeframeBounds) {
        viewModelScope.launch {
            runCatching {
                telemetryRepo.api.getChargeLevelHistory(
                    vehicleId = vehicleId,
                    from = bounds.resolvedFromIso,
                    to = bounds.resolvedToIso,
                    lifetime = bounds.lifetime,
                )
            }.onSuccess { _chargeLevelHistory.value = it }
        }
        viewModelScope.launch {
            runCatching { telemetryRepo.api.getVehicleRecords(vehicleId) }
                .onSuccess { _vehicleRecords.value = it }
        }
    }

    val isBackgroundSyncing: StateFlow<Boolean> = telemetryRepo.isBackgroundSyncing
    val sessionState = sessionRepo.state
    val liveStatus = liveClient.status
    val liveNavigation = liveClient.navigation
    val localPrefs = appPrefs.preferences.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalAppPreferences())

    private val chartMemoryCache = mutableMapOf<String, Pair<Long, List<ChartSeriesData>>>()
    private val scrollStates = mutableMapOf<String, LazyListState>()

    fun listStateFor(slug: String): LazyListState =
        scrollStates.getOrPut(slug) { LazyListState() }

    /**
     * Smoothly scrolls the primary [LazyListState] for [slug] back to index 0 when
     * the user re-taps the currently selected top-level navigation item.
     */
    suspend fun scrollToTop(slug: String) {
        val state = scrollStates[slug] ?: return
        if (state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0) {
            state.animateScrollToItem(0)
        }
    }

    private fun CachedChartSeriesPayload.toChartSeriesList(): List<ChartSeriesData> {
        val mark = if (isBar) SeriesMark.BAR else SeriesMark.LINE
        val label = BundledCatalogs.bundledChartSlugs.firstOrNull { it.first == chartSlug }?.second
            ?: chartSlug
        return listOf(
            ChartSeriesData(
                id = chartSlug,
                label = label,
                unit = unit,
                color = BuiltInTokens.ClassicDark.accent,
                samples = samples.map { s ->
                    ChartSample(
                        x = s.x,
                        y = s.y,
                        label = s.label,
                        estimated = s.estimated
                    )
                },
                mark = mark,
                fill = mark == SeriesMark.LINE,
            ),
        )
    }

    fun snapshotKey(slug: String, vehicleId: String?, preset: String): String =
        "$slug:${vehicleId.orEmpty()}:$preset"

    /**
     * Synchronously builds a snapshot from the disk-hydrated in-memory cache so Frame 1 renders
     * real cached KPIs and charts immediately while SWR silently refreshes in the background.
     */
    fun peekSeededSnapshot(slug: String, vehicleId: String?, preset: String): DashboardUiState? {
        if (vehicleId.isNullOrBlank()) return null
        val p = preset.trim().lowercase().ifBlank { "30d" }
        val dashboard = telemetryRepo.peekCached<DashboardRecord>("dashboard:$slug")
        val overview = if (slug == "dashboard") telemetryRepo.peekCached<DashboardOverviewResponse>("overview:$vehicleId") else null
        val battery = telemetryRepo.peekCached<BatteryHealthResponse>("battery_health:$vehicleId:$p")
        val charging = telemetryRepo.peekCached<ChargingSummaryResponse>("charging_summary:$vehicleId:$p")
        val efficiency = telemetryRepo.peekCached<EfficiencySummaryResponse>("eff_summary:$vehicleId:$p::false")
        val metrics = telemetryRepo.peekCached<Map<String, Double?>>("metrics_batch:$vehicleId:$p").orEmpty()
        val byMode = if (slug == "trips" || slug == "efficiency") {
            telemetryRepo.peekCached<List<EfficiencyByModePoint>>("eff_mode:$vehicleId:$p").orEmpty()
        } else {
            emptyList()
        }
        val resolvedDashboard = dashboard ?: BundledCatalogs.defaultDashboardForSlug(slug)
        val defaultChart = resolvedDashboard.config.widgets
            .firstOrNull { it.componentType == "chart" }
            ?.let { w ->
                val optionChartId = w.options?.get("chartId")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
                optionChartId ?: w.definitionId.takeIf { it != "catalog" }
            }
            ?: if (slug == "trips") "efficiency-trend" else BundledCatalogs.bundledChartSlugs.first().first
        val cachedChart =
            telemetryRepo.peekCachedChart(defaultChart, vehicleId, p)?.toChartSeriesList().orEmpty()

        val hasTelemetry = overview != null || battery != null || charging != null ||
                efficiency != null || metrics.isNotEmpty() || byMode.isNotEmpty() || cachedChart.isNotEmpty()
        if (!hasTelemetry) return null

        return DashboardUiState(
            loading = false,
            loadedAtMs = 1L,
            loadedVehicleId = vehicleId,
            loadedSlug = slug,
            dashboard = resolvedDashboard,
            overview = overview,
            batteryHealth = battery,
            chargingSummary = charging,
            efficiencySummary = efficiency,
            efficiencyByMode = byMode,
            metricValues = metrics,
            selectedChartSlug = defaultChart,
            chartSeries = cachedChart,
        )
    }

    private fun updateSnapshot(key: String, slug: String, transform: (DashboardUiState) -> DashboardUiState) {
        _snapshots.update { map ->
            val current = map[key] ?: DashboardUiState(dashboard = BundledCatalogs.defaultDashboardForSlug(slug))
            map + (key to transform(current))
        }
    }

    fun loadDashboard(slug: String, vehicleId: String, timeframe: TimeframeBounds, isRefresh: Boolean = false) {
        val key = snapshotKey(slug, vehicleId, timeframe.preset)
        var existing = _snapshots.value[key]
        if (existing == null) {
            val seeded = peekSeededSnapshot(slug, vehicleId, timeframe.preset)
            if (seeded != null) {
                _snapshots.update { it + (key to seeded) }
                existing = seeded
            }
        }
        val now = System.currentTimeMillis()
        if (!isRefresh && existing != null && existing.loadedAtMs > 1L && (now - existing.loadedAtMs) <= TelemetryRepository.FRESHNESS_MS) {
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
                        telemetryRepo.getEfficiencyByMode(vehicleId, timeframe, forceRefresh = isRefresh)
                            .getOrDefault(emptyList())
                    } else emptyList()
                }
                val metricsDef = async {
                    telemetryRepo.getMetricsBatch(vehicleId, timeframe, forceRefresh = isRefresh)
                        .getOrDefault(emptyMap())
                }
                val liveSessionDef = async {
                    if (slug == "dashboard" || slug == "charging") {
                        runCatching { telemetryRepo.api.getLiveChargeSession(vehicleId) }.getOrNull()
                    } else null
                }

                val record = recordDef.await()
                val currentSelection = existing?.selectedChartSlug?.takeIf { existing.loadedAtMs > 0L }
                val defaultChart = currentSelection ?: record.config.widgets
                    .firstOrNull { it.componentType == "chart" }
                    ?.let { w ->
                        val optionChartId = w.options?.get("chartId")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
                        optionChartId ?: w.definitionId.takeIf { it != "catalog" }
                    }
                    ?: if (slug == "trips") "efficiency-trend" else BundledCatalogs.bundledChartSlugs.first().first

                LoadedDashboardBundle(
                    record = record,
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
                )
            }
            loadChartData(slug, result.defaultChart, vehicleId, timeframe, forceRefresh = isRefresh)
        }
    }

    private data class LoadedDashboardBundle(
        val record: DashboardRecord,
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
        val diskSeed = cached?.second
            ?: telemetryRepo.peekCachedChart(chartSlug, vehicleId, timeframe.preset)
                ?.toChartSeriesList()
        val now = System.currentTimeMillis()
        val isFreshInMem =
            cached != null && (now - cached.first) <= TelemetryRepository.FRESHNESS_MS
        val isFreshInRepo = telemetryRepo.isChartFresh(chartSlug, vehicleId, timeframe.preset)
        if (!forceRefresh && diskSeed != null && (isFreshInMem || isFreshInRepo)) {
            updateSnapshot(key, slug) {
                it.copy(
                    selectedChartSlug = chartSlug,
                    chartSeries = diskSeed
                )
            }
            return
        }

        viewModelScope.launch {
            updateSnapshot(key, slug) { cur ->
                cur.copy(
                    selectedChartSlug = chartSlug,
                    chartSeries = diskSeed ?: cur.chartSeries,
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
            if (samples.isNotEmpty()) {
                telemetryRepo.putCachedChart(
                    chartSlug = chartSlug,
                    vehicleId = vehicleId,
                    preset = timeframe.preset,
                    payload = CachedChartSeriesPayload(
                        chartSlug = chartSlug,
                        unit = unitLabel,
                        isBar = mark == SeriesMark.BAR,
                        samples = samples.map { s ->
                            CachedChartSample(
                                x = s.x,
                                y = s.y,
                                label = s.label,
                                estimated = s.estimated
                            )
                        },
                    ),
                )
            }
            updateSnapshot(key, slug) { cur ->
                if (cur.selectedChartSlug == chartSlug) cur.copy(chartSeries = built) else cur
            }
        }
    }

    fun setTimeframePreset(preset: String) {
        viewModelScope.launch { appPrefs.setTimeframePreset(preset) }
    }

    fun setEfficiencyDisplay(mode: String) {
        viewModelScope.launch { appPrefs.setEfficiencyDisplayOverride(mode) }
    }

    fun setTripGroupGapMinutes(minutes: Int) {
        viewModelScope.launch { appPrefs.setTripGroupGapMinutes(minutes) }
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

/**
 * Opinionated per-tab sensor exclusions so hero metrics are never duplicated in the 2-column grid
 * below and overlapping charging KPIs live exclusively on the Charging tab.
 */
private fun promotedHeroSensorIds(slug: String): Set<String> = when (slug) {
    "battery" -> setOf(
        "battery_health_pct",
        "usable_capacity",
        "estimated_degradation_pct",
        "max_range",
        // Charging metrics consolidated strictly onto the Charging tab
        "charge_count",
        "charging_sessions_summary",
        "charging_cycles_health",
        "charging_cycles_summary",
        "battery_energy_added",
        "battery_charge_efficiency",
        "energy_charged",
        "charging_total_energy",
    )
    "charging" -> setOf(
        "energy_charged",
        "charging_total_energy",
        "charging_total_cost",
        "charging_sessions_summary",
        "charge_count",
        "charging_home_share",
    )
    "trips" -> setOf("total_miles", "trip_miles", "avg_efficiency", "avg_gross_efficiency")
    "efficiency" -> setOf("avg_efficiency", "avg_gross_efficiency", "total_miles", "trip_miles")
    else -> emptySet()
}

private val OPINIONATED_CHARGING_SENSORS: List<DashboardWidgetConfig> = listOf(
    DashboardWidgetConfig("c-rate", "sensor", "charging_max_rate", "Peak Charge Rate", icon = "bolt"),
    DashboardWidgetConfig("c-avg", "sensor", "charging_avg_session", "Avg Session", icon = "bar-chart"),
    DashboardWidgetConfig("c-dc", "sensor", "charging_dc_share", "DC Fast Share", icon = "zap"),
    DashboardWidgetConfig("c-eff", "sensor", "charging_efficiency_summary", "Charge Efficiency", icon = "percent"),
    DashboardWidgetConfig("c-cycles", "sensor", "charging_cycles_summary", "Charge Cycles", icon = "refresh-cw"),
    DashboardWidgetConfig("c-limit", "sensor", "charging_max_limit", "Max Charge Limit", icon = "sliders"),
)

private fun groupWidgetsForPhone(widgets: List<DashboardWidgetConfig>): List<WidgetRowItem> {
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
    heroExtraStats: List<CompactHeroStat> = emptyList(),
    secondaryDetailsLabel: String? = null,
    secondaryDetailsIcon: ImageVector? = null,
    secondaryDetailsSheetContent: (@Composable ColumnScope.() -> Unit)? = null,
    onRefreshExtra: (() -> Unit)? = null,
    onOpenPhantomDrain: (() -> Unit)? = null,
    onOpenVehicleStatus: (() -> Unit)? = null,
    onOpenTrip: ((String) -> Unit)? = null,
    onOpenCharge: ((String) -> Unit)? = null,
    onOpenDailyTimeline: (() -> Unit)? = null,
) {
    val snapshots by viewModel.snapshots.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val localPrefs by viewModel.localPrefs.collectAsState()
    val tokens = OdometrixTheme.tokens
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
    val seededSnapshot = remember(slug, vehicle?.id, timeframe.preset, exactSnapshot == null) {
        if (exactSnapshot == null) viewModel.peekSeededSnapshot(slug, vehicle?.id, timeframe.preset) else null
    }
    var lastLoadedUi by remember(slug, vehicle?.id) { mutableStateOf<DashboardUiState?>(null) }
    LaunchedEffect(exactSnapshot?.loadedAtMs, exactSnapshot) {
        if (exactSnapshot != null && exactSnapshot.loadedAtMs > 0L) {
            lastLoadedUi = exactSnapshot
        }
    }
    val ui = when {
        exactSnapshot != null && exactSnapshot.loadedAtMs > 0L -> exactSnapshot
        seededSnapshot != null -> seededSnapshot
        lastLoadedUi != null -> lastLoadedUi!!.copy(
            loading = exactSnapshot?.loading ?: true,
            isRefreshing = exactSnapshot?.isRefreshing ?: false,
        )
        exactSnapshot != null -> exactSnapshot
        else -> remember(slug) {
            DashboardUiState(dashboard = BundledCatalogs.defaultDashboardForSlug(slug))
        }
    }
    val showInitialSkeleton = ui.loading && ui.loadedAtMs == 0L && lastLoadedUi == null && seededSnapshot == null

    LaunchedEffect(slug, vehicle?.id, timeframe.preset) {
        if (vehicle != null) {
            viewModel.loadDashboard(slug, vehicle.id, timeframe)
            if (slug == "battery") {
                viewModel.loadBatteryExtras(vehicle.id, timeframe)
            }
        }
    }

    var showVehiclePicker by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showChartPicker by remember { mutableStateOf(false) }
    var showChartSettings by remember { mutableStateOf(false) }
    var showNetworksSheet by remember { mutableStateOf(false) }
    var showPrimaryDetailsSheet by remember { mutableStateOf(false) }
    var showSecondaryDetailsSheet by remember { mutableStateOf(false) }
    var smoothing by remember { mutableStateOf(SmoothingLevel.MIN_15) }
    var showReadings by remember { mutableStateOf(true) }
    var yBounds by remember { mutableStateOf(AxisManualBounds()) }
    val listState = remember(slug, viewModel) { viewModel.listStateFor(slug) }
    val fabExpanded by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 80 }
    }

    // Scope live telemetry subscriptions with distinctUntilChanged so WebSocket ticks do NOT
    // recompose the entire DashboardPageShell or LazyColumn on every update.
    val effectivePlugged by remember(viewModel) {
        viewModel.liveStatus.map { it?.isPluggedIn == true }.distinctUntilChanged()
    }.collectAsState(initial = false)
    val promotedIds = remember(slug) { promotedHeroSensorIds(slug) }

    val visibleWidgets = remember(slug, ui.dashboard.config.widgets, effectivePlugged, promotedIds) {
        val raw = ui.dashboard.config.widgets.filter { w ->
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
        if (slug == "charging") {
            // Always present a balanced 3×2 charging KPI grid with zero hero duplicates
            val nonSensors = raw.filterNot { it.componentType in setOf("sensor", "battery", "charging") }
            val conn = nonSensors.filter { it.definitionId == "charging.connection" }
            val rest = nonSensors.filterNot { it.definitionId == "charging.connection" }
            conn + OPINIONATED_CHARGING_SENSORS + rest
        } else {
            raw
        }
    }
    val groupedRows = remember(visibleWidgets) {
        groupWidgetsForPhone(visibleWidgets)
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
    val showBentoHero = slug in setOf("battery", "charging", "trips", "efficiency")
    val liveProjectedMaxRange by remember(viewModel, slug) {
        if (slug == "battery" || slug == "dashboard") {
            viewModel.liveStatus.map { st ->
                val range = st?.effectiveRangeMiles?.takeIf { it.isFinite() && it > 0.0 }
                val soc = st?.batteryLevel?.takeIf { it.isFinite() && it >= 10.0 }
                if (range != null && soc != null) (range / (soc / 100.0)).roundToInt()
                    .toDouble() else null
            }.distinctUntilChanged()
        } else {
            flowOf<Double?>(null)
        }
    }.collectAsState(initial = null)
    val fastScrollKeySet = remember(fastScrollEntries) {
        fastScrollEntries.map { it.itemKey }.toSet()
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

    val hasAnyFilterControl = timeframeAppliesToVisible ||
        efficiencyAppliesToVisible ||
        extraFilterAppliesToVisible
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
                    bottom = 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val hasTopHeader = showTitle || onOpenPhantomDrain != null || extraHeaderContent != null
                if (hasTopHeader) {
                    item(key = "header", contentType = "dashboard-header") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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

                            extraHeaderContent?.invoke()
                        }
                    }
                }

                if (showBentoHero) {
                    item(key = "bento-hero-$slug", contentType = "bento-hero") {
                        val liveStatusForHero by viewModel.liveStatus.collectAsState()
                        RenderBentoHeroForSlug(
                            slug = slug,
                            ui = ui,
                            units = units,
                            effOverride = localPrefs.efficiencyDisplayOverride,
                            timeframePreset = timeframe.preset.uppercase(),
                            liveProjectedMaxRangeMiles = liveProjectedMaxRange,
                            liveChargingPowerKw = liveStatusForHero?.takeIf { it.isCharging }?.chargePowerKw,
                            liveBatteryLevel = liveStatusForHero?.batteryLevel,
                            liveBatteryLimit = liveStatusForHero?.batteryLimit,
                            heroExtraStats = heroExtraStats,
                            secondaryDetailsLabel = secondaryDetailsLabel,
                            secondaryDetailsIcon = secondaryDetailsIcon,
                            hasSecondarySheet = secondaryDetailsSheetContent != null,
                            onOpenPrimaryDetails = {
                                showPrimaryDetailsSheet = true
                            },
                            onOpenCurveDetails = {
                                showNetworksSheet = true
                            },
                            onOpenSecondaryDetails = {
                                showSecondaryDetailsSheet = true
                            },
                        )
                    }
                }

                // On Vehicle tab: clean Stitch-aligned 2x2 Lifetime Summary grid instead of tall sensor chips + inline chart
                if (slug == "dashboard") {
                    item(key = "dashboard-overview-widget", contentType = "widget-custom") {
                        val liveStatus by viewModel.liveStatus.collectAsState()
                        val liveNav by viewModel.liveNavigation.collectAsState()
                        OverviewVehicleWidget(
                            vehicle = vehicle,
                            status = liveStatus ?: ui.overview?.live?.toVehicleStatus(vehicle?.id.orEmpty()),
                            navigation = liveNav,
                            serverBaseUrl = session.activeServer?.baseUrl,
                            units = units,
                            overviewView = session.preferences.overviewView,
                            mapExpanded = session.preferences.overviewMapExpanded,
                            mapStyle = session.preferences.mapStyle,
                            onToggleView = { v ->
                                viewModel.viewModelScope.launch { viewModel.sessionRepo.updateOverviewView(v) }
                            },
                            onToggleMapExpanded = { exp ->
                                viewModel.viewModelScope.launch { viewModel.sessionRepo.updateOverviewMapExpanded(exp) }
                            },
                            onOpenSpatialStatus = onOpenVehicleStatus,
                        )
                    }
                    item(key = "dashboard-lifetime-summary", contentType = "dashboard-summary-grid") {
                        val effSummary = ui.efficiencySummary
                        val avgWhMi = ui.metricValues["avg_efficiency"] ?: effSummary?.avgEfficiencyWhMi
                        val totalMi = ui.metricValues["total_miles"] ?: effSummary?.totalMiles
                        val totalTrips = ui.metricValues["total_trips"]?.roundToInt()?.toString()
                        val energyCharged = ui.chargingSummary?.totalEnergyKwh
                        val summaryHeading = if (timeframe.preset.equals("lifetime", ignoreCase = true)) {
                            "Lifetime Recorded Summary"
                        } else {
                            "Recorded Summary"
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = summaryHeading,
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = timeframe.preset.uppercase(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CompactStatTile(
                                    label = "Total Distance Recorded",
                                    value = UnitConverter.formatDistance(totalMi, units, fallback = "—"),
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.weight(1f),
                                )
                                CompactStatTile(
                                    label = "Total Trips",
                                    value = totalTrips ?: "—",
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CompactStatTile(
                                    label = "Energy Charged",
                                    value = UnitConverter.formatEnergy(energyCharged, fallback = "—"),
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.weight(1f),
                                )
                                CompactStatTile(
                                    label = "Avg Efficiency",
                                    value = UnitConverter.formatEfficiencyFromWhPerMi(avgWhMi, units, localPrefs.efficiencyDisplayOverride, fallback = "—"),
                                    valueColor = efficiencyStatusColor(avgWhMi),
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                } else {
                items(
                    items = groupedRows.filter { row ->
                        if (slug in setOf("battery", "charging", "trips")) {
                            false // Charts & secondary panels open cleanly in modal sheets from CompactHeroCard
                        } else {
                            true
                        }
                    },
                    key = { it.key },
                    contentType = { row ->
                        when (row) {
                            is WidgetRowItem.SensorPair -> "sensor-pair"
                            is WidgetRowItem.Single -> "widget-${row.widget.componentType}"
                        }
                    },
                ) { row ->
                    when (row) {
                        is WidgetRowItem.SensorPair -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .animateItem(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                RenderSensorWidget(
                                    widget = row.left,
                                    ui = ui,
                                    units = units,
                                    effOverride = localPrefs.efficiencyDisplayOverride,
                                    liveProjectedMaxRangeMiles = liveProjectedMaxRange,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                )
                                if (row.right != null) {
                                    RenderSensorWidget(
                                        widget = row.right,
                                        ui = ui,
                                        units = units,
                                        effOverride = localPrefs.efficiencyDisplayOverride,
                                        liveProjectedMaxRangeMiles = liveProjectedMaxRange,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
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
                                when (widget.componentType) {
                                    "custom" -> when (widget.definitionId) {
                                        "overview.vehicle" -> {
                                            val liveStatus by viewModel.liveStatus.collectAsState()
                                            val liveNav by viewModel.liveNavigation.collectAsState()
                                            OverviewVehicleWidget(
                                                vehicle = vehicle,
                                                status = liveStatus
                                                    ?: ui.overview?.live?.toVehicleStatus(vehicle?.id.orEmpty()),
                                                navigation = liveNav,
                                                serverBaseUrl = session.activeServer?.baseUrl,
                                                units = units,
                                                overviewView = session.preferences.overviewView,
                                                mapExpanded = session.preferences.overviewMapExpanded,
                                                mapStyle = session.preferences.mapStyle,
                                                onToggleView = { v ->
                                                    viewModel.viewModelScope.launch {
                                                        viewModel.sessionRepo.updateOverviewView(
                                                            v
                                                        )
                                                    }
                                                },
                                                onToggleMapExpanded = { exp ->
                                                    viewModel.viewModelScope.launch {
                                                        viewModel.sessionRepo.updateOverviewMapExpanded(
                                                            exp
                                                        )
                                                    }
                                                },
                                                onOpenSpatialStatus = onOpenVehicleStatus,
                                            )
                                        }

                                        "charging.connection" -> {
                                            val liveStatus by viewModel.liveStatus.collectAsState()
                                            ChargingConnectionWidget(
                                                vehicle = vehicle,
                                                status = liveStatus,
                                                liveSession = ui.liveChargeSession,
                                                serverBaseUrl = session.activeServer?.baseUrl,
                                                units = units,
                                            )
                                        }

                                        "vehicle.warnings" -> {
                                            val liveStatus by viewModel.liveStatus.collectAsState()
                                            ActiveWarningsWidget(status = liveStatus)
                                        }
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
                                        val curatedCharts = remember(slug) {
                                            when (slug) {
                                                "battery" -> listOf(
                                                    "soc-history" to "SOC",
                                                    "projected-range-mileage" to "Range",
                                                    "battery-degradation" to "Health",
                                                    "phantom-drain" to "Drain",
                                                )
                                                "charging" -> listOf(
                                                    "charging-sessions-energy" to "Daily",
                                                    "charging-weekly-energy" to "Weekly",
                                                    "charging-curve-analysis" to "Curve",
                                                )
                                                "trips", "efficiency" -> listOf(
                                                    "efficiency-trend" to "Trend",
                                                    "efficiency-temperature" to "Temp",
                                                    "efficiency-mode" to "Mode",
                                                )
                                                else -> BundledCatalogs.bundledChartSlugs
                                            }
                                        }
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
                                                            .padding(horizontal = 4.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    ) {
                                                        ExpressiveIconBadge(
                                                            icon = Icons.AutoMirrored.Rounded.ShowChart,
                                                            containerColor = tokens.accent.copy(alpha = if (tokens.isDark) 0.18f else 0.12f),
                                                            contentColor = tokens.accent,
                                                            modifier = Modifier.size(34.dp),
                                                        )
                                                        Text(
                                                            text = chartTitle,
                                                            style = MaterialTheme.typography.titleMedium,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false),
                                                        )
                                                    }
                                                }
                                                if (curatedCharts.size > 1) {
                                                    androidx.compose.foundation.lazy.LazyRow(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    ) {
                                                        items(curatedCharts.size) { idx ->
                                                            val (chartSlug, chipLabel) = curatedCharts[idx]
                                                            val selected = activeSlug == chartSlug
                                                            FilterChip(
                                                                selected = selected,
                                                                onClick = {
                                                                    haptics.toggle(!selected)
                                                                    vehicle?.id?.let { vid ->
                                                                        viewModel.loadChartData(slug, chartSlug, vid, timeframe)
                                                                    }
                                                                },
                                                                label = { Text(chipLabel, maxLines = 1) },
                                                            )
                                                        }
                                                    }
                                                }
                                                val hasRenderableChartData = themedChartSeries.sumOf { s ->
                                                    s.samples.count { it.y?.isFinite() == true }
                                                } >= 2
                                                if (hasRenderableChartData) {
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
                }
                }

                if (slug == "battery") {
                    item(key = "battery-charge-level-history") {
                        val chargeHistory by viewModel.chargeLevelHistory.collectAsState()
                        chargeHistory?.let { history ->
                            app.odometrix.core.designsystem.ChargeLevelHistoryChart(history = history)
                        }
                    }
                    item(key = "battery-personal-bests") {
                        val records by viewModel.vehicleRecords.collectAsState()
                        records?.let { rec ->
                            app.odometrix.core.designsystem.PersonalBestsStrip(
                                records = rec,
                                units = units,
                                onOpenTrip = { id -> onOpenTrip?.invoke(id) },
                                onOpenCharge = { id -> onOpenCharge?.invoke(id) },
                            )
                        }
                    }
                    if (onOpenDailyTimeline != null) {
                        item(key = "battery-daily-timeline-cta") {
                            FilledTonalButton(
                                onClick = {
                                    haptics.click()
                                    onOpenDailyTimeline()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Open 10-State Daily Timeline")
                            }
                        }
                    }
                }

                if (extraBottomItems != null) {
                    extraBottomItems()
                } else if (extraBottomContent != null) {
                    item(key = "extra-bottom", contentType = "extra-bottom") { extraBottomContent() }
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
            bottomClearanceDp = if (showFab) 96 else 24,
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
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = "Filters & view options",
                )
            },
            text = { Text(fabLabel) },
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
    }

    if (showPrimaryDetailsSheet) {
        val curatedCharts = remember(slug) {
            when (slug) {
                "battery" -> listOf(
                    "soc-history" to "SOC",
                    "projected-range-mileage" to "Range",
                    "battery-degradation" to "Health",
                    "phantom-drain" to "Drain",
                )
                "charging" -> listOf(
                    "charging-sessions-energy" to "Daily",
                    "charging-weekly-energy" to "Weekly",
                    "charging-curve-analysis" to "Curve",
                )
                "trips", "efficiency" -> listOf(
                    "efficiency-trend" to "Trend",
                    "efficiency-temperature" to "Temp",
                    "efficiency-mode" to "Mode",
                )
                else -> BundledCatalogs.bundledChartSlugs.take(4)
            }
        }
        val activeSlug = ui.selectedChartSlug
        val chartTitle = BundledCatalogs.bundledChartSlugs.firstOrNull { it.first == activeSlug }?.second ?: activeSlug
        val sheetHeading = when (slug) {
            "battery" -> "Battery Details"
            "charging" -> "Charging Details"
            "trips" -> "Efficiency Details"
            else -> "$title Details"
        }
        ModalBottomSheet(
            onDismissRequest = { showPrimaryDetailsSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = sheetHeading,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "$chartTitle · ${timeframe.preset.uppercase()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (curatedCharts.size > 1) {
                    TonalFilterPillRow(
                        options = curatedCharts,
                        selectedKey = activeSlug,
                        onSelect = { chartSlug ->
                            vehicle?.id?.let { vid ->
                                viewModel.loadChartData(slug, chartSlug, vid, timeframe)
                            }
                        },
                    )
                }
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(modifier = Modifier.padding(12.dp)) {
                        RichTimeSeriesChart(
                            series = themedChartSeries,
                            smoothing = smoothing,
                            showReadings = showReadings,
                            yBounds = yBounds,
                            height = 220.dp,
                        )
                    }
                }
            }
        }
    }

    if (showNetworksSheet) {
        ModalBottomSheet(
            onDismissRequest = { showNetworksSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Networks",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                val networks = ui.chargingSummary?.networks.orEmpty()
                if (networks.isNotEmpty()) {
                    NetworkBreakdownWidget(networks = networks)
                } else {
                    Text(
                        text = "No charging network breakdown is available for this timeframe yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showSecondaryDetailsSheet && secondaryDetailsSheetContent != null) {
        ModalBottomSheet(
            onDismissRequest = { showSecondaryDetailsSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = secondaryDetailsLabel ?: "Details",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                secondaryDetailsSheetContent()
            }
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
                Text(
                    text = "Filters & Display",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )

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
}

@Composable
private fun RenderBentoHeroForSlug(
    slug: String,
    ui: DashboardUiState,
    units: UnitPreferences,
    effOverride: String?,
    timeframePreset: String,
    liveProjectedMaxRangeMiles: Double? = null,
    liveChargingPowerKw: Double? = null,
    liveBatteryLevel: Double? = null,
    liveBatteryLimit: Double? = null,
    heroExtraStats: List<CompactHeroStat> = emptyList(),
    secondaryDetailsLabel: String? = null,
    secondaryDetailsIcon: ImageVector? = null,
    hasSecondarySheet: Boolean = false,
    onOpenPrimaryDetails: () -> Unit = {},
    onOpenCurveDetails: () -> Unit = {},
    onOpenSecondaryDetails: () -> Unit = {},
) {
    val tokens = OdometrixTheme.tokens
    when (slug) {
        "battery" -> {
            val b = ui.batteryHealth
            val resolvedMaxRange = b?.maxRangeMiles ?: ui.projectedMaxRangeMiles ?: liveProjectedMaxRangeMiles
            val actions = listOf(
                CompactHeroAction(
                    label = "Battery Details",
                    icon = Icons.AutoMirrored.Rounded.ShowChart,
                    primary = true,
                    onClick = onOpenPrimaryDetails,
                ),
            )
            val resolvedStats = buildList {
                add(CompactHeroStat("Usable", UnitConverter.formatEnergy(b?.usableCapacityKwh, fallback = "—")))
                add(CompactHeroStat("Max", UnitConverter.formatDistance(resolvedMaxRange, units, decimals = 0, fallback = "—")))
                if (hasSecondarySheet) {
                    add(
                        CompactHeroStat(
                            label = "Drain",
                            value = heroExtraStats.firstOrNull { it.label.contains("Drain", ignoreCase = true) }?.value ?: "View",
                            onClick = onOpenSecondaryDetails,
                        ),
                    )
                    addAll(heroExtraStats.filterNot { it.label.contains("Drain", ignoreCase = true) })
                } else {
                    addAll(heroExtraStats)
                }
            }
            CompactHeroCard(
                label = "Battery Health",
                value = b?.healthPct?.let { "${"%.1f".format(it)}%" } ?: "—",
                valueColor = batteryHealthStatusColor(b?.healthPct),
                stats = resolvedStats,
                actions = actions,
            )
        }
        "charging" -> {
            val c = ui.chargingSummary
            val liveBanner: (@Composable () -> Unit)? = if (liveChargingPowerKw != null && liveChargingPowerKw > 0.1) {
                {
                    Surface(
                        shape = CircleShape,
                        color = tokens.statusWarning.copy(alpha = if (tokens.isDark) 0.24f else 0.18f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    tint = tokens.statusWarning,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Charging · ${UnitConverter.formatPower(liveChargingPowerKw)}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    color = tokens.statusWarning,
                                )
                            }
                            val socText = listOfNotNull(
                                liveBatteryLevel?.let { "${it.roundToInt()}%" },
                                liveBatteryLimit?.let { "${it.roundToInt()}%" },
                            ).joinToString(" → ")
                            if (socText.isNotBlank()) {
                                Text(
                                    text = socText,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = tokens.statusWarning,
                                )
                            }
                        }
                    }
                }
            } else null

            CompactHeroCard(
                label = "Energy Charged",
                value = UnitConverter.formatEnergy(c?.totalEnergyKwh, fallback = "—"),
                stats = listOf(
                    CompactHeroStat("Cost", UnitConverter.formatCurrency(c?.totalCostUsd, fallback = "—")),
                    CompactHeroStat(
                        "Home",
                        c?.homeSharePct?.let { "${"%.0f".format(it)}%" } ?: "—",
                        valueColor = tokens.statusPositive,
                    ),
                ),
                actions = listOf(
                    CompactHeroAction(
                        label = "Charging Details",
                        icon = Icons.Rounded.BarChart,
                        primary = true,
                        onClick = onOpenPrimaryDetails,
                    ),
                    CompactHeroAction(
                        label = "Networks",
                        icon = Icons.Rounded.EvStation,
                        primary = false,
                        onClick = onOpenCurveDetails,
                    ),
                ),
                topBanner = liveBanner,
            )
        }
        "trips" -> {
            val e = ui.efficiencySummary
            val avgWhMi = ui.metricValues["avg_efficiency"] ?: e?.avgEfficiencyWhMi
            val totalMi = ui.metricValues["total_miles"] ?: e?.totalMiles
            val tripCount = ui.metricValues["total_trips"]?.roundToInt()?.toString()
            val actions = buildList {
                add(
                    CompactHeroAction(
                        label = "Efficiency Details",
                        icon = Icons.AutoMirrored.Rounded.ShowChart,
                        primary = true,
                        onClick = onOpenPrimaryDetails,
                    ),
                )
                if (hasSecondarySheet) {
                    add(
                        CompactHeroAction(
                            label = secondaryDetailsLabel ?: "Drive Modes",
                            icon = secondaryDetailsIcon ?: Icons.Rounded.Tune,
                            primary = false,
                            onClick = onOpenSecondaryDetails,
                        ),
                    )
                }
            }
            CompactHeroCard(
                label = if (timeframePreset == "LIFETIME") "Lifetime" else "Period · $timeframePreset",
                value = UnitConverter.formatDistance(totalMi, units, fallback = "—"),
                stats = buildList {
                    add(
                        CompactHeroStat(
                            "Avg Eff.",
                            UnitConverter.formatEfficiencyFromWhPerMi(avgWhMi, units, effOverride, fallback = "—"),
                            valueColor = efficiencyStatusColor(avgWhMi),
                        ),
                    )
                    if (tripCount != null) {
                        add(CompactHeroStat("Drives", tripCount))
                    }
                },
                actions = actions,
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
    val tokens = OdometrixTheme.tokens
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
