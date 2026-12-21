package app.odometrix.feature.trips

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.odometrix.core.charts.ChartSample
import app.odometrix.core.charts.ChartSeriesData
import app.odometrix.core.charts.ChartTabItem
import app.odometrix.core.charts.MultiChartSelectorCard
import app.odometrix.core.charts.RichTimeSeriesChart
import app.odometrix.core.charts.rememberChartCursorSyncState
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
import app.odometrix.core.designsystem.efficiencyStatusColor
import app.odometrix.core.designsystem.formatFastScrollDateLabel
import app.odometrix.core.designsystem.rememberAppHaptics
import app.odometrix.core.designsystem.riviamigoSharedBounds
import app.odometrix.core.designsystem.socStatusColor
import app.odometrix.core.designsystem.temperatureStatusColor
import app.odometrix.core.maps.GeoPoint
import app.odometrix.core.maps.MapLocationPin
import app.odometrix.core.maps.MapRouteOverlay
import app.odometrix.core.maps.NavigationIntents
import app.odometrix.core.maps.RiviamigoMapSurface
import app.odometrix.core.model.ChargeSessionSummary
import app.odometrix.core.model.PaginatedTripsResponse
import app.odometrix.core.model.SavedPlace
import app.odometrix.core.model.TripDetailResponse
import app.odometrix.core.model.TripGroup
import app.odometrix.core.model.TripGrouper
import app.odometrix.core.model.TripMetricsResolver
import app.odometrix.core.model.TripSummary
import app.odometrix.core.model.TripTag
import app.odometrix.core.model.TripTagBatchAssignRequest
import app.odometrix.core.model.TripTagCreateRequest
import app.odometrix.core.model.TripsTimelineItem
import app.odometrix.core.model.UnitConverter
import app.odometrix.core.model.UnitPreferences
import app.odometrix.core.model.humanizeTelemetry
import app.odometrix.feature.dashboards.DashboardPageShell
import app.odometrix.feature.dashboards.DashboardViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

@Immutable
data class TripsUiState(
    val loading: Boolean = false,
    val loadedAtMs: Long = 0L,
    val loadedKey: String? = null,
    val error: String? = null,
    val trips: List<TripSummary> = emptyList(),
    val chargeSessions: List<ChargeSessionSummary> = emptyList(),
    val places: List<SavedPlace> = emptyList(),
    val tags: List<TripTag> = emptyList(),
    val selectedTagIds: Set<String> = emptySet(),
    val tagMatch: String = "all",
    val untaggedOnly: Boolean = false,
    val selectedTripIds: Set<String> = emptySet(),
    val search: String = "",
)

@HiltViewModel
class TripsViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: OdometrixSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(TripsUiState())
    val ui: StateFlow<TripsUiState> = _ui.asStateFlow()
    val sessionState = sessionRepo.state

    fun load(vehicleId: String, preset: String, forceRefresh: Boolean = false) {
        var s = _ui.value
        val key = "$vehicleId:$preset:${s.search}:${s.selectedTagIds.sorted().joinToString(",")}:${s.untaggedOnly}"
        if (s.trips.isEmpty() && s.search.isBlank() && s.selectedTagIds.isEmpty() && !s.untaggedOnly) {
            val p = preset.trim().lowercase()
            val cachedTrips = telemetryRepo.peekCached<PaginatedTripsResponse>("trips:$vehicleId:$p:1:::false")
            val cachedCharges = telemetryRepo.peekCached<app.odometrix.core.model.PaginatedChargingResponse>("charging_sessions:$vehicleId:$p:1:")
            if (cachedTrips != null || cachedCharges != null) {
                _ui.update { cur ->
                    cur.copy(
                        trips = cachedTrips?.data ?: cur.trips,
                        chargeSessions = cachedCharges?.resolvedSessions ?: cur.chargeSessions,
                        loading = false,
                        loadedKey = key,
                        loadedAtMs = 1L,
                    )
                }
                s = _ui.value
            }
        }
        val sameKey = s.loadedKey == key && s.loadedAtMs > 1L
        if (!forceRefresh && sameKey && (System.currentTimeMillis() - s.loadedAtMs) <= TelemetryRepository.FRESHNESS_MS) {
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(loading = !sameKey && it.trips.isEmpty(), error = null) }
            val tf = TimeframeBounds.fromPreset(preset)
            val tripsRes = telemetryRepo.listTrips(
                vehicleId = vehicleId,
                tf = tf,
                search = s.search.takeIf { it.isNotBlank() },
                tagIds = s.selectedTagIds.toList(),
                tagMatch = s.tagMatch,
                untagged = s.untaggedOnly,
                forceRefresh = forceRefresh,
            )
            val chargesRes = telemetryRepo.listChargeSessions(
                vehicleId = vehicleId,
                tf = tf,
                perPage = 100,
                forceRefresh = forceRefresh,
            )
            val tags = runCatching { telemetryRepo.api.listTripTags(vehicleId).tags }.getOrDefault(s.tags)
            val places = runCatching { telemetryRepo.api.listPlaces().places }.getOrDefault(s.places)
            _ui.update {
                it.copy(
                    loading = false,
                    loadedAtMs = System.currentTimeMillis(),
                    loadedKey = key,
                    error = tripsRes.exceptionOrNull()?.message,
                    trips = tripsRes.getOrNull()?.data ?: it.trips,
                    chargeSessions = chargesRes.getOrNull()?.resolvedSessions ?: it.chargeSessions,
                    places = places,
                    tags = tags,
                )
            }
        }
    }

    fun toggleTripSelection(tripId: String) {
        _ui.update { cur ->
            val next = if (tripId in cur.selectedTripIds) cur.selectedTripIds - tripId else cur.selectedTripIds + tripId
            cur.copy(selectedTripIds = next)
        }
    }

    fun clearTripSelection() {
        _ui.update { it.copy(selectedTripIds = emptySet()) }
    }

    fun toggleTagFilter(tagId: String, vehicleId: String, preset: String) {
        _ui.update { cur ->
            val next = if (tagId in cur.selectedTagIds) cur.selectedTagIds - tagId else cur.selectedTagIds + tagId
            cur.copy(selectedTagIds = next, untaggedOnly = false)
        }
        load(vehicleId, preset)
    }

    fun toggleUntagged(vehicleId: String, preset: String) {
        _ui.update { cur -> cur.copy(untaggedOnly = !cur.untaggedOnly, selectedTagIds = emptySet()) }
        load(vehicleId, preset)
    }

    fun updateSearch(q: String, vehicleId: String, preset: String) {
        _ui.update { it.copy(search = q) }
        load(vehicleId, preset)
    }

    fun createAndAssignTag(vehicleId: String, name: String, tripIds: List<String>, preset: String) {
        viewModelScope.launch {
            runCatching {
                val created = telemetryRepo.api.createTripTag(vehicleId, TripTagCreateRequest(name.trim()))
                if (tripIds.isNotEmpty()) {
                    telemetryRepo.api.assignTripTags(vehicleId, TripTagBatchAssignRequest(tripIds, listOf(created.id), "add"))
                }
            }
            load(vehicleId, preset)
        }
    }

    fun batchAssignTags(vehicleId: String, tagIds: List<String>, mode: String, preset: String) {
        val ids = _ui.value.selectedTripIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                telemetryRepo.api.assignTripTags(vehicleId, TripTagBatchAssignRequest(ids, tagIds, mode))
            }
            _ui.update { it.copy(selectedTripIds = emptySet()) }
            load(vehicleId, preset)
        }
    }
}

@Immutable
data class TripDetailUiState(
    val loading: Boolean = false,
    val isRefreshing: Boolean = false,
    val loadedTripId: String? = null,
    val detail: TripDetailResponse? = null,
    val availableTags: List<TripTag> = emptyList(),
    val error: String? = null,
)

@HiltViewModel
class TripDetailViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: OdometrixSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(TripDetailUiState())
    val ui: StateFlow<TripDetailUiState> = _ui.asStateFlow()
    val sessionState = sessionRepo.state

    fun load(tripId: String, vehicleId: String?, isRefresh: Boolean = false) {
        val resolvedVehicleId = vehicleId ?: sessionState.value.selectedVehicle?.id
        if (resolvedVehicleId.isNullOrBlank()) {
            _ui.update { it.copy(loading = false, isRefreshing = false, error = "No vehicle selected.") }
            return
        }
        val cached =
            telemetryRepo.peekCached<TripDetailResponse>("trip_detail:$resolvedVehicleId:$tripId")
        viewModelScope.launch {
            val switchingTrip = _ui.value.loadedTripId != tripId
            _ui.update { cur ->
                val seededDetail = cached ?: if (switchingTrip) null else cur.detail
                cur.copy(
                    loading = !isRefresh && seededDetail == null,
                    isRefreshing = isRefresh,
                    loadedTripId = if (cached != null) tripId else cur.loadedTripId,
                    detail = seededDetail,
                    error = null,
                )
            }
            telemetryRepo.getTripDetailCached(tripId, resolvedVehicleId, forceRefresh = isRefresh)
                .fold(
                onSuccess = { detail ->
                    val tags = runCatching { telemetryRepo.api.listTripTags(resolvedVehicleId).tags }
                        .getOrDefault(_ui.value.availableTags)
                    _ui.update {
                        it.copy(
                            loading = false,
                            isRefreshing = false,
                            loadedTripId = tripId,
                            detail = detail,
                            availableTags = tags,
                            error = null,
                        )
                    }
                },
                onFailure = { e ->
                    _ui.update {
                        it.copy(
                            loading = false,
                            isRefreshing = false,
                            error = e.message ?: "Unable to load trip details.",
                        )
                    }
                },
            )
        }
    }

    fun replaceTripTags(tripId: String, vehicleId: String, tagIds: List<String>) {
        viewModelScope.launch {
            runCatching {
                telemetryRepo.api.assignTripTags(vehicleId, TripTagBatchAssignRequest(listOf(tripId), tagIds, "replace"))
            }
            load(tripId, vehicleId)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TripsDashboardScreen(
    dashboardViewModel: DashboardViewModel,
    tripsViewModel: TripsViewModel,
    onOpenTrip: (String) -> Unit,
    onOpenChargeSession: (String) -> Unit = {},
) {
    val session by tripsViewModel.sessionState.collectAsState()
    val ui by tripsViewModel.ui.collectAsState()
    val localPrefs by dashboardViewModel.localPrefs.collectAsState()
    val tokens = OdometrixTheme.tokens
    val haptics = rememberAppHaptics()
    val vehicle = session.selectedVehicle
    val units = session.preferences.units
    val keyboard = LocalSoftwareKeyboardController.current
    var showBatchTagDialog by remember { mutableStateOf(false) }

    LaunchedEffect(vehicle?.id, localPrefs.selectedTimeframePreset) {
        vehicle?.id?.let {
            tripsViewModel.load(it, localPrefs.selectedTimeframePreset)
            dashboardViewModel.loadEvInsights(it)
        }
    }

    val snapshots by dashboardViewModel.snapshots.collectAsState()
    val liveStatus by dashboardViewModel.liveStatus.collectAsState()
    val liveNavigation by dashboardViewModel.liveNavigation.collectAsState()
    val evInsights by dashboardViewModel.evInsights.collectAsState()
    val vehicleRecords by dashboardViewModel.vehicleRecords.collectAsState()
    val effectiveUnits = remember(units, localPrefs.efficiencyDisplayOverride) {
        localPrefs.efficiencyDisplayOverride?.let { units.copy(efficiencyDisplay = it) } ?: units
    }
    val timeframe = remember(localPrefs.selectedTimeframePreset) {
        TimeframeBounds.fromPreset(localPrefs.selectedTimeframePreset)
    }
    val tripsTabKey = remember(vehicle?.id, timeframe.preset) {
        dashboardViewModel.snapshotKey("trips", vehicle?.id, timeframe.preset)
    }
    val dashUi = snapshots[tripsTabKey]
    val existingSensorIds = remember(dashUi?.dashboard?.config?.widgets) {
        dashUi?.dashboard?.config?.widgets.orEmpty()
            .filter { it.componentType == "sensor" }
            .map { it.definitionId }
            .toSet()
    }
    val hasDashboardChart = remember(dashUi?.dashboard?.config?.widgets) {
        dashUi?.dashboard?.config?.widgets.orEmpty().any { it.componentType == "chart" }
    }
    val efficiencyCharts = remember {
        listOf(
            "efficiency-trend" to "Trend",
            "efficiency-temperature" to "Temp",
            "efficiency-mode" to "Mode",
            "efficiency-tags" to "Tags",
        )
    }
    val efficiencyChartSeries = remember(dashUi?.chartSeries, tokens, effectiveUnits) {
        val effUnitLabel = UnitConverter.efficiencyUnitLabel(effectiveUnits)
        dashUi?.chartSeries.orEmpty().mapIndexed { idx, s ->
            val convertedSamples = if (s.unit == "Wh/mi") {
                s.samples.map { sample ->
                    sample.copy(y = UnitConverter.convertEfficiencyFromWhPerMi(sample.y, effectiveUnits))
                }
            } else {
                s.samples
            }
            s.copy(
                color = tokens.chartSeries[idx % tokens.chartSeries.size],
                unit = if (s.unit == "Wh/mi") effUnitLabel else s.unit,
                samples = convertedSamples,
            )
        }
    }
    var expandedGroupIds by remember { mutableStateOf(emptySet<String>()) }
    val tripGroups = remember(ui.trips, ui.places, localPrefs.tripGroupGapMinutes, vehicle?.batteryCapacityKwh) {
        TripGrouper.group(
            drives = ui.trips,
            maxGapMinutes = localPrefs.tripGroupGapMinutes,
            vehicleCapacityKwh = vehicle?.batteryCapacityKwh,
            homePlaces = ui.places,
            groupUntilHome = true,
        )
    }
    val timelineItems = remember(tripGroups) {
        tripGroups.map { g ->
            TripsTimelineItem.TripItem(
                group = g,
                sortEpochMs = UnitConverter.parseIsoEpochMillis(g.startTime) ?: Long.MIN_VALUE,
            )
        }
    }

    val activeTagSummary = remember(ui.untaggedOnly, ui.selectedTagIds) {
        buildList {
            when {
                ui.untaggedOnly -> add("Untagged")
                ui.selectedTagIds.isNotEmpty() -> add("${ui.selectedTagIds.size} tag${if (ui.selectedTagIds.size == 1) "" else "s"}")
            }
        }.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    val fastScrollEntries = remember(timelineItems) {
        timelineItems.map { item ->
            val dateIso = when (item) {
                is TripsTimelineItem.TripItem -> item.group.startTime
                is TripsTimelineItem.ChargeStopItem -> item.session.startedAt
            }
            FastScrollEntry(
                itemKey = item.itemKey,
                dateLabel = formatFastScrollDateLabel(dateIso),
            )
        }
    }

    val visibleListKeySet = remember(timelineItems) {
        timelineItems.mapTo(mutableSetOf<Any>()) { it.itemKey }
    }

    DashboardPageShell(
        slug = "trips",
        title = "Trips",
        viewModel = dashboardViewModel,
        showTitle = false,
        showEfficiencyToggle = true,
        extraFilterSummary = activeTagSummary,
        extraFilterVisibleForKeys = { keys ->
            keys.any { key ->
                key in visibleListKeySet ||
                    key == "trips-route-map" ||
                    key == "trips-list-header" ||
                    key == "trips-batch-toolbar" ||
                    key == "trips-empty"
            }
        },
        fastScrollEntries = fastScrollEntries,
        secondaryDetailsLabel = "Drive Modes",
        secondaryDetailsIcon = Icons.Rounded.Tune,
        secondaryDetailsSheetContent = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                evInsights?.modeRangesKm?.let { modeRanges ->
                    app.odometrix.core.designsystem.DriveModeRangesCard(
                        modeRangesJson = modeRanges,
                        units = effectiveUnits,
                    )
                }
                val modes = dashUi?.efficiencyByMode.orEmpty()
                if (modes.isEmpty() && evInsights?.modeRangesKm == null) {
                    Text(
                        text = "No drive mode breakdown recorded for this timeframe.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (modes.isNotEmpty()) {
                    Text(
                        text = "Recorded Efficiency",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        modes.forEach { mode ->
                            val label = app.odometrix.core.designsystem.resolveDriveModeName(mode.driveMode)
                            val effText = UnitConverter.formatEfficiencyFromWhPerMi(mode.resolvedEfficiencyWhMi, effectiveUnits)
                            val tone = efficiencyStatusColor(mode.resolvedEfficiencyWhMi)
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = effText,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = tone,
                                    )
                                    Text(
                                        text = "(${mode.tripCount})",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        extraFilterSheetContent = if (vehicle != null && ui.tags.isNotEmpty()) {
            {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (ui.tags.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Trip Tags",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FilterChip(
                                    selected = ui.untaggedOnly,
                                    onClick = {
                                        haptics.toggle(!ui.untaggedOnly)
                                        tripsViewModel.toggleUntagged(vehicle.id, localPrefs.selectedTimeframePreset)
                                    },
                                    label = { Text("Untagged") },
                                )
                                ui.tags.forEach { tag ->
                                    val isSelected = tag.id in ui.selectedTagIds
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            haptics.toggle(!isSelected)
                                            tripsViewModel.toggleTagFilter(tag.id, vehicle.id, localPrefs.selectedTimeframePreset)
                                        },
                                        label = { Text(tag.name) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else null,
        onRefreshExtra = {
            vehicle?.id?.let { tripsViewModel.load(it, localPrefs.selectedTimeframePreset, forceRefresh = true) }
        },
        extraBottomItems = {
            // Batch tagging toolbar when trips are selected
            if (ui.selectedTripIds.isNotEmpty() && vehicle?.canManage == true) {
                item(key = "trips-batch-toolbar", contentType = "trips-batch-toolbar") {
                    ExpressiveCard(emphasized = true) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${ui.selectedTripIds.size} selected", style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (ui.selectedTripIds.size == 1) {
                                    TextButton(onClick = {
                                        haptics.click()
                                        onOpenTrip(ui.selectedTripIds.first())
                                    }) { Text("Open") }
                                }
                                FilledTonalButton(onClick = {
                                    haptics.click()
                                    showBatchTagDialog = true
                                }) { Text("Tag") }
                                TextButton(onClick = {
                                    haptics.click()
                                    tripsViewModel.clearTripSelection()
                                }) { Text("Clear") }
                            }
                        }
                    }
                }
            }

            item(key = "trips-personal-bests", contentType = "trips-personal-bests") {
                vehicleRecords?.let { rec ->
                    app.odometrix.core.designsystem.PersonalBestsStrip(
                        records = rec,
                        units = effectiveUnits,
                        scope = app.odometrix.core.designsystem.PersonalBestsScope.TRIPS,
                        onOpenTrip = onOpenTrip,
                        onOpenCharge = onOpenChargeSession,
                    )
                }
            }

            item(key = "trips-list-header", contentType = "trips-list-header") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val activeDrive = liveStatus?.takeIf { it.isDriving }
                    if (activeDrive != null) {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = tokens.statusInfo.copy(alpha = if (tokens.isDark) 0.16f else 0.10f),
                            border = BorderStroke(2.dp, tokens.statusInfo),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = tokens.accent,
                                    ) {
                                        Text(
                                            text = "LIVE DRIVE",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                    Text(
                                        text = liveNavigation?.route?.stops?.lastOrNull()?.name?.takeIf { it.isNotBlank() } ?: "Active Drive",
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sub = listOfNotNull(
                                        activeDrive.driveMode?.humanizeTelemetry(),
                                        activeDrive.batteryLevel?.let { "${it.roundToInt()}%" },
                                        activeDrive.rangeMiles?.let { UnitConverter.formatDistance(it, effectiveUnits, decimals = 0) },
                                    ).joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontWeight = FontWeight.SemiBold,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = tokens.accent,
                                        )
                                    }
                                }
                                Text(
                                    text = UnitConverter.formatSpeed(activeDrive.speedMph, effectiveUnits, fallback = "—"),
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = tokens.accent,
                                )
                            }
                        }
                    }
                    val headerSubtitle = "${tripGroups.size} trip${if (tripGroups.size == 1) "" else "s"} · ${ui.trips.size} drive${if (ui.trips.size == 1) "" else "s"}"
                    ExpressiveSectionHeader(
                        title = "Trips",
                        subtitle = headerSubtitle,
                        leading = {
                            ExpressiveIconBadge(
                                icon = Icons.Rounded.Route,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(34.dp),
                            )
                        },
                    )

                    if (vehicle != null) {
                        OutlinedTextField(
                            value = ui.search,
                            onValueChange = { tripsViewModel.updateSearch(it, vehicle.id, localPrefs.selectedTimeframePreset) },
                            placeholder = { Text("Search trips by start, destination, or tag…") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = if (ui.search.isNotEmpty()) {
                                {
                                    IconButton(onClick = { tripsViewModel.updateSearch("", vehicle.id, localPrefs.selectedTimeframePreset) }) {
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
            }

            if (ui.error != null) {
                item(key = "trips-error", contentType = "trips-error") {
                    ExpressiveErrorCard(
                        title = "Couldn't load trips",
                        message = ui.error!!,
                        onRetry = vehicle?.let { v -> { tripsViewModel.load(v.id, localPrefs.selectedTimeframePreset, forceRefresh = true) } },
                    )
                }
            } else if (!ui.loading && ui.trips.isEmpty()) {
                item(key = "trips-empty", contentType = "trips-empty") {
                    ExpressiveEmptyState(
                        icon = Icons.Rounded.Route,
                        title = "No trips in this timeframe",
                        message = "Try expanding the date range or clearing your search filter.",
                    )
                }
            }

            itemsIndexed(
                items = timelineItems,
                key = { _, item -> item.itemKey },
                contentType = { _, item ->
                    when (item) {
                        is TripsTimelineItem.TripItem -> "trip-group-card"
                        is TripsTimelineItem.ChargeStopItem -> "inline-charge-stop-card"
                    }
                },
            ) { _, item ->
                when (item) {
                    is TripsTimelineItem.TripItem -> {
                        val group = item.group
                        val expanded = group.tripId in expandedGroupIds
                        val singleDrive = group.drives.singleOrNull()
                        val isMultiSelectActive = ui.selectedTripIds.isNotEmpty()
                        val checked = singleDrive != null && singleDrive.id in ui.selectedTripIds

                        TripGroupSummaryCard(
                            group = group,
                            units = units,
                            efficiencyDisplayOverride = localPrefs.efficiencyDisplayOverride,
                            expanded = expanded,
                            checked = checked,
                            isMultiSelectActive = isMultiSelectActive && vehicle?.canManage == true,
                            onClick = {
                                if (!group.isMultiLeg && singleDrive != null) {
                                    if (isMultiSelectActive && vehicle?.canManage == true) {
                                        haptics.toggle(!checked)
                                        tripsViewModel.toggleTripSelection(singleDrive.id)
                                    } else {
                                        onOpenTrip(singleDrive.id)
                                    }
                                } else {
                                    haptics.toggle(!expanded)
                                    expandedGroupIds = if (expanded) {
                                        expandedGroupIds - group.tripId
                                    } else {
                                        expandedGroupIds + group.tripId
                                    }
                                }
                            },
                            onLongClick = if (!group.isMultiLeg && singleDrive != null && vehicle?.canManage == true) {
                                { tripsViewModel.toggleTripSelection(singleDrive.id) }
                            } else null,
                            onOpenLeg = onOpenTrip,
                            onOpenChargeSession = onOpenChargeSession,
                            modifier = Modifier
                                .animateItem()
                                .then(
                                    if (singleDrive != null) {
                                        Modifier.riviamigoSharedBounds("trip-${singleDrive.id}")
                                    } else {
                                        Modifier
                                    },
                                ),
                        )
                    }
                    is TripsTimelineItem.ChargeStopItem -> {
                        InlineChargeStopCard(
                            session = item.session,
                            onClick = { onOpenChargeSession(item.session.id) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        },
    )

    if (showBatchTagDialog && vehicle != null) {
        var newTagName by remember { mutableStateOf("") }
        var pickedIds by remember { mutableStateOf(emptySet<String>()) }
        AlertDialog(
            onDismissRequest = { showBatchTagDialog = false },
            title = { Text("Tag ${ui.selectedTripIds.size} Trip(s)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ui.tags.forEach { tag ->
                            val selected = tag.id in pickedIds
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    haptics.toggle(!selected)
                                    pickedIds = if (selected) pickedIds - tag.id else pickedIds + tag.id
                                },
                                label = { Text(tag.name) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = newTagName,
                        onValueChange = { newTagName = it },
                        label = { Text("Or create new tag") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    haptics.confirm()
                    if (newTagName.isNotBlank()) {
                        tripsViewModel.createAndAssignTag(vehicle.id, newTagName, ui.selectedTripIds.toList(), localPrefs.selectedTimeframePreset)
                    } else if (pickedIds.isNotEmpty()) {
                        tripsViewModel.batchAssignTags(vehicle.id, pickedIds.toList(), "add", localPrefs.selectedTimeframePreset)
                    }
                    showBatchTagDialog = false
                }) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { showBatchTagDialog = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InlineChargeStopCard(
    session: ChargeSessionSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = OdometrixTheme.tokens
    val isDc = session.resolvedChargerType?.contains("dc", ignoreCase = true) == true
    val typeLabel = if (isDc) "DC Fast" else "AC"
    val energyText = UnitConverter.formatEnergy(session.resolvedEnergyKwh, fallback = "—")
    val durationText = UnitConverter.formatDurationSeconds(session.durationSeconds, fallback = "—")
    val costText = when {
        session.isFree -> "Free"
        session.resolvedCostUsd != null -> UnitConverter.formatCurrency(session.resolvedCostUsd, fallback = "—")
        else -> "—"
    }

    ExpressiveCard(
        shape = RoundedCornerShape(18.dp),
        onClick = onClick,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExpressiveIconBadge(
                icon = if (isDc) Icons.Rounded.Bolt else Icons.Rounded.EvStation,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(36.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = session.displayLocation,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Surface(
                        shape = CircleShape,
                        color = if (isDc) tokens.statusWarning.copy(alpha = 0.16f) else MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = typeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isDc) tokens.statusWarning else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = "${UnitConverter.formatHumanDateTime(session.startedAt)} · +$energyText · $durationText · $costText",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "View charge session",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TripGroupSummaryCard(
    group: TripGroup,
    units: UnitPreferences,
    efficiencyDisplayOverride: String?,
    expanded: Boolean,
    checked: Boolean,
    isMultiSelectActive: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onOpenLeg: (String) -> Unit,
    onOpenChargeSession: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val timeRange = remember(group.startTime, group.endTime, group.isMultiLeg) {
        formatTripGroupTimeRange(group.startTime, group.endTime, group.isMultiLeg)
    }
    val formattedDistance = remember(group.totalDistanceMiles, units) {
        UnitConverter.formatDistance(group.totalDistanceMiles, units)
    }
    val formattedDuration = remember(group.totalDurationSeconds) {
        UnitConverter.formatDurationSeconds(group.totalDurationSeconds)
    }
    val formattedEnergy = remember(group.totalEnergyUsedKwh) {
        UnitConverter.formatEnergy(group.totalEnergyUsedKwh)
    }
    val formattedEff = remember(group.averageEfficiencyWhMi, units, efficiencyDisplayOverride) {
        UnitConverter.formatEfficiencyFromWhPerMi(group.averageEfficiencyWhMi, units, efficiencyDisplayOverride)
    }
    val socSummary = remember(group.socStart, group.socEnd) {
        if (group.socStart != null && group.socEnd != null) {
            "${group.socStart!!.toInt()}% → ${group.socEnd!!.toInt()}%"
        } else {
            null
        }
    }
    val legBadgeText = remember(group.legCount, group.stopCount) {
        if (group.isMultiLeg) {
            "${group.legCount} legs · ${group.stopCount} stop${if (group.stopCount == 1) "" else "s"}"
        } else {
            "1 leg"
        }
    }

    ExpressiveCard(
        emphasized = checked || (group.isMultiLeg && expanded),
        shape = MaterialTheme.shapes.large,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Stitch Trips.html Top row: leg badge + SoC/energy on left, "Route ›" or expand chevron on right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (group.isMultiLeg) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    ) {
                        Text(
                            text = legBadgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (group.isMultiLeg) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    val metaText = listOfNotNull(socSummary, formattedEnergy.takeIf { it != UnitConverter.NO_DATA })
                        .joinToString(" · ")
                    if (metaText.isNotBlank()) {
                        Text(
                            text = metaText,
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (!group.isMultiLeg && isMultiSelectActive) {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { onClick() },
                            modifier = Modifier.size(22.dp),
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = when {
                                group.isMultiLeg && expanded -> "Hide"
                                group.isMultiLeg -> "Legs"
                                else -> "Route"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Icon(
                            imageVector = when {
                                group.isMultiLeg && expanded -> Icons.Rounded.ExpandLess
                                group.isMultiLeg -> Icons.Rounded.ExpandMore
                                else -> Icons.Rounded.ChevronRight
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            // Middle row: Large bold distance + time range on left, colored efficiency on right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = formattedDistance,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        text = timeRange,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                Text(
                    text = formattedEff,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = group.averageEfficiencyWhMi?.let { efficiencyStatusColor(it) }
                        ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            // Bottom row: Compact tag pills + Start → End route pill
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                group.tags.forEach { tag ->
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = tag.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = "${group.startLabel} → ${group.endLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
            }

            // Expandable per-leg breakdown & stop durations (inline Column — never a nested LazyColumn)
            AnimatedVisibility(visible = group.isMultiLeg && expanded) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Text(
                        text = "Drive Legs",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    group.drives.forEachIndexed { idx, leg ->
                        if (idx > 0) {
                            val stopSec = group.stopDurationsSeconds.getOrNull(idx - 1)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "Stop · ${UnitConverter.formatDurationSeconds(stopSec)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            group.midTripCharges[idx - 1].orEmpty().forEach { charge ->
                                InlineChargeStopCard(
                                    session = charge,
                                    onClick = { onOpenChargeSession(charge.id) },
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenLeg(leg.id) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier.size(26.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "${idx + 1}",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = "${leg.compactStartLabel} → ${leg.compactEndLabel}",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val legTime = UnitConverter.formatHumanTime(leg.startedAt)
                                    val legDist = UnitConverter.formatDistance(leg.distanceMiles, units)
                                    val legDur = UnitConverter.formatDurationSeconds(leg.durationSeconds)
                                    val legEff = UnitConverter.formatEfficiencyFromWhPerMi(
                                        leg.resolvedEfficiencyWhMi,
                                        units,
                                        efficiencyDisplayOverride,
                                    )
                                    Text(
                                        text = "$legTime · $legDist · $legDur · $legEff",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "Open leg details",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatTripGroupTimeRange(startIso: String?, endIso: String?, isMultiLeg: Boolean): String {
    val startDateTime = UnitConverter.formatHumanDateTime(startIso)
    if (!isMultiLeg || endIso.isNullOrBlank()) return startDateTime
    val startDate = UnitConverter.formatHumanDate(startIso)
    val endDate = UnitConverter.formatHumanDate(endIso)
    val endTime = UnitConverter.formatHumanTime(endIso)
    if (startDate == UnitConverter.NO_DATA || endTime == UnitConverter.NO_DATA) return startDateTime
    return if (startDate == endDate) {
        "$startDateTime – $endTime"
    } else {
        "$startDateTime – ${UnitConverter.formatHumanDateTime(endIso)}"
    }
}

@Composable
private fun TripRouteEndpoints(
    startLabel: String,
    endLabel: String,
    maxLinesPerAddress: Int = 2,
    onStartClick: (() -> Unit)? = null,
    onEndClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = OdometrixTheme.tokens
    Column(modifier = modifier.fillMaxWidth()) {
        // From row: origin dot + vertical rail stretching seamlessly into the gap
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier
                    .width(16.dp)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = CircleShape,
                    color = tokens.statusPositive.copy(alpha = 0.22f),
                    border = BorderStroke(2.dp, tokens.statusPositive),
                    modifier = Modifier.size(10.dp),
                ) {}
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(bottom = 10.dp)
                    .then(
                        if (onStartClick != null) {
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onStartClick)
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        } else {
                            Modifier
                        },
                    ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "From",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = startLabel,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = maxLinesPerAddress,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onStartClick != null) {
                    Icon(
                        imageVector = Icons.Rounded.Directions,
                        contentDescription = "Open start in navigation app",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // To row: rail meets destination dot at exact matching offset
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier
                    .width(16.dp)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(14.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(10.dp),
                ) {}
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (onEndClick != null) {
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onEndClick)
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        } else {
                            Modifier
                        },
                    ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "To",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = endLabel,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = maxLinesPerAddress,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onEndClick != null) {
                    Icon(
                        imageVector = Icons.Rounded.Directions,
                        contentDescription = "Open destination in navigation app",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TripCardMetric(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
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
            color = valueColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Single Trip Detail screen with route summary, tags, and 6 synchronized interactive charts.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TripDetailScreen(
    tripId: String,
    viewModel: TripDetailViewModel,
    onBack: () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val context = LocalContext.current
    val haptics = rememberAppHaptics()
    val tokens = OdometrixTheme.tokens
    val units = session.preferences.units
    val vehicle = session.selectedVehicle
    val syncState = rememberChartCursorSyncState()
    var showEditTagsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(tripId, vehicle?.id) {
        viewModel.load(tripId, vehicle?.id)
    }

    val detail = if (ui.loadedTripId == tripId) ui.detail else null
    val trip = detail?.trip
    val samples = remember(detail) { detail?.toTrackPoints().orEmpty() }
    val validRoutePoints = remember(samples) {
        samples.filter { it.lat != 0.0 || it.lng != 0.0 }.map { GeoPoint(it.lat, it.lng) }
    }
    val activePoint = syncState.activeIndex?.let { samples.getOrNull(it) }

    // Pre-remember chart series with human time labels so scrubbing shows exact timestamps
    val sampleTimeLabels = remember(samples) {
        samples.mapIndexed { idx, p ->
            UnitConverter.formatHumanTime(p.ts).takeIf { it != UnitConverter.NO_DATA }
                ?: "#${idx + 1}"
        }
    }
    val powerSpeedSeries = remember(samples, sampleTimeLabels, units, tokens) {
        listOf(
            ChartSeriesData(
                id = "power",
                label = "Power",
                unit = "kW",
                color = tokens.accent,
                samples = samples.mapIndexed { idx, p ->
                    ChartSample(
                        idx.toDouble(),
                        p.powerKw,
                        label = sampleTimeLabels[idx]
                    )
                },
            ),
            ChartSeriesData(
                id = "speed",
                label = "Speed",
                unit = if (units.speedUnit == "kmh") "km/h" else "mph",
                color = tokens.statusInfo,
                samples = samples.mapIndexed { idx, p ->
                    ChartSample(
                        idx.toDouble(),
                        UnitConverter.convertForDisplay(p.speedMph, "mph", units),
                        label = sampleTimeLabels[idx]
                    )
                },
                rightAxis = true,
            ),
        )
    }
    val displaySpeeds = remember(samples, units) {
        samples.mapNotNull { UnitConverter.convertForDisplay(it.speedMph, "mph", units) }
    }
    val tempSeries = remember(samples, sampleTimeLabels, units, tokens) {
        val tempUnit = if (units.temperatureUnit == "celsius") "°C" else "°F"
        listOf(
            ChartSeriesData(
                "out",
                "Outside",
                tempUnit,
                tokens.chartSeries[2],
                samples.mapIndexed { i, p ->
                    ChartSample(
                        i.toDouble(),
                        UnitConverter.convertForDisplay(p.outsideTempC, "°C", units),
                        label = sampleTimeLabels[i]
                    )
                }),
            ChartSeriesData(
                "cab",
                "Cabin",
                tempUnit,
                tokens.chartSeries[0],
                samples.mapIndexed { i, p ->
                    ChartSample(
                        i.toDouble(),
                        UnitConverter.convertForDisplay(p.cabinTempC, "°C", units),
                        label = sampleTimeLabels[i]
                    )
                }),
            ChartSeriesData(
                "set",
                "Setpoint",
                tempUnit,
                tokens.chartSeries[3],
                samples.mapIndexed { i, p ->
                    ChartSample(
                        i.toDouble(),
                        UnitConverter.convertForDisplay(p.driverTempC, "°C", units),
                        label = sampleTimeLabels[i]
                    )
                }),
        )
    }
    val elevationSeries = remember(samples, sampleTimeLabels, units, tokens) {
        val altUnit = if (units.altitudeUnit == "meters") "m" else "ft"
        listOf(
            ChartSeriesData(
                "elev", "Elevation", altUnit, tokens.statusPositive,
                samples.mapIndexed { i, p ->
                    ChartSample(
                        i.toDouble(),
                        UnitConverter.convertForDisplay(p.elevationM, "m", units),
                        label = sampleTimeLabels[i]
                    )
                },
                fill = true,
            ),
        )
    }
    val tireSeries = remember(samples, sampleTimeLabels, units, tokens) {
        val pUnit = if (units.pressureUnit == "kpa") "kPa" else "psi"
        listOf(
            ChartSeriesData(
                "fl",
                "FL",
                pUnit,
                tokens.chartSeries[0],
                samples.mapIndexed { i, p ->
                    ChartSample(
                        i.toDouble(),
                        UnitConverter.convertForDisplay(p.tirePressureFl, "psi", units),
                        label = sampleTimeLabels[i]
                    )
                }),
            ChartSeriesData(
                "fr",
                "FR",
                pUnit,
                tokens.chartSeries[1],
                samples.mapIndexed { i, p ->
                    ChartSample(
                        i.toDouble(),
                        UnitConverter.convertForDisplay(p.tirePressureFr, "psi", units),
                        label = sampleTimeLabels[i]
                    )
                }),
            ChartSeriesData(
                "rl",
                "RL",
                pUnit,
                tokens.chartSeries[2],
                samples.mapIndexed { i, p ->
                    ChartSample(
                        i.toDouble(),
                        UnitConverter.convertForDisplay(p.tirePressureRl, "psi", units),
                        label = sampleTimeLabels[i]
                    )
                }),
            ChartSeriesData(
                "rr",
                "RR",
                pUnit,
                tokens.chartSeries[3],
                samples.mapIndexed { i, p ->
                    ChartSample(
                        i.toDouble(),
                        UnitConverter.convertForDisplay(p.tirePressureRr, "psi", units),
                        label = sampleTimeLabels[i]
                    )
                }),
        )
    }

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
                            text = UnitConverter.formatHumanDateTime(trip?.startedAt)
                                .takeIf { it != UnitConverter.NO_DATA }
                                ?: "Trip Details",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (trip != null) {
                            Text(
                                text = "${trip.compactStartLabel} → ${trip.compactEndLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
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
                    if (trip != null && vehicle?.canManage == true && ui.availableTags.isNotEmpty()) {
                        IconButton(onClick = {
                            haptics.click()
                            showEditTagsSheet = true
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.Label, contentDescription = "Edit trip tags", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                },
            )
        },
    ) { padding ->
        ExpressivePullToRefreshBox(
            isRefreshing = ui.isRefreshing,
            onRefresh = { viewModel.load(tripId, vehicle?.id, isRefresh = true) },
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .consumeWindowInsets(padding),
        ) {
        if (ui.loading && trip == null) {
            ExpressiveLoadingSkeleton(
                showHeroCard = true,
                cardCount = 2,
                loadingLabel = "Loading trip details…",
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
                        title = "Unable to load trip",
                        message = ui.error!!,
                        onRetry = { viewModel.load(tripId, vehicle?.id) },
                    )
                }
            }

            if (trip != null) {
                val startGeo = if (trip.startLat != null && trip.startLng != null) {
                    GeoPoint(trip.startLat!!, trip.startLng!!)
                } else {
                    validRoutePoints.firstOrNull()
                }
                val endGeo = if (trip.endLat != null && trip.endLng != null) {
                    GeoPoint(trip.endLat!!, trip.endLng!!)
                } else {
                    validRoutePoints.lastOrNull()
                }
                val canOpenStart = startGeo != null || !trip.startAddress.isNullOrBlank() || !trip.startPlace.isNullOrBlank()
                val canOpenEnd = endGeo != null || !trip.endAddress.isNullOrBlank() || !trip.endPlace.isNullOrBlank()

                // 1. Summary Metrics Card FIRST (above the route map), with resolved Energy & Efficiency
                item(key = "drive-metrics") {
                    val resolvedEnergyKwh = remember(trip, ui.detail?.samples?.batteryLevel, vehicle?.batteryCapacityKwh) {
                        TripMetricsResolver.resolveEnergyUsedKwh(
                            trip = trip,
                            batterySamples = ui.detail?.samples?.batteryLevel.orEmpty(),
                            vehicleCapacityKwh = vehicle?.batteryCapacityKwh,
                        )
                    }
                    val resolvedEffWhMi = remember(trip, ui.detail?.samples?.batteryLevel, vehicle?.batteryCapacityKwh) {
                        TripMetricsResolver.resolveEfficiencyWhMi(
                            trip = trip,
                            batterySamples = ui.detail?.samples?.batteryLevel.orEmpty(),
                            vehicleCapacityKwh = vehicle?.batteryCapacityKwh,
                        )
                    }
                    ExpressiveCard(shape = MaterialTheme.shapes.extraLarge) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CompactStatTile(
                                    label = "Distance",
                                    value = UnitConverter.formatDistance(trip.distanceMiles, units, fallback = "—"),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                )
                                CompactStatTile(
                                    label = "Efficiency",
                                    value = UnitConverter.formatEfficiencyFromWhPerMi(resolvedEffWhMi, units, fallback = "—"),
                                    valueColor = efficiencyStatusColor(resolvedEffWhMi),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                )
                                CompactStatTile(
                                    label = "Duration",
                                    value = UnitConverter.formatDurationSeconds(trip.durationSeconds, fallback = "—"),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CompactStatTile(
                                    label = "Energy",
                                    value = UnitConverter.formatEnergy(resolvedEnergyKwh, fallback = "—"),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                )
                                val speedUnitLabel = if (units.speedUnit == "kmh") "km/h" else "mph"
                                CompactStatTile(
                                    label = "Avg / Max ($speedUnitLabel)",
                                    value = trip.resolvedAvgSpeedMph?.let { avg ->
                                        val avgStr = "${UnitConverter.convertForDisplay(avg, "mph", units)?.roundToInt() ?: avg.roundToInt()}"
                                        val maxStr = trip.maxSpeedMph?.let { m -> "${UnitConverter.convertForDisplay(m, "mph", units)?.roundToInt() ?: m.roundToInt()}" }
                                        if (maxStr != null) "$avgStr / $maxStr" else avgStr
                                    } ?: "—",
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                )
                                CompactStatTile(
                                    label = "Ambient",
                                    value = UnitConverter.formatTemperature(trip.outsideTempC, units, fallback = "—"),
                                    valueColor = trip.outsideTempC?.let { temperatureStatusColor(it) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                )
                            }
                        }
                    }
                }

                // 2. Hero Map + Waypoints Card (shared-element morph target)
                item(key = "summary") {
                    val resolvedEndSoc = remember(trip, ui.detail?.samples?.batteryLevel, vehicle?.batteryCapacityKwh) {
                        TripMetricsResolver.resolveEndSoc(
                            trip = trip,
                            batterySamples = ui.detail?.samples?.batteryLevel.orEmpty(),
                            vehicleCapacityKwh = vehicle?.batteryCapacityKwh,
                        )
                    }
                    val overlayPillText = buildList {
                        trip.driveMode?.takeIf { it.isNotBlank() }?.let { add(it.humanizeTelemetry()) }
                        trip.tags.firstOrNull()?.let { add(it.name) }
                    }.joinToString(" · ")
                    ExpressiveCard(
                        shape = MaterialTheme.shapes.extraLarge,
                        modifier = Modifier.riviamigoSharedBounds("trip-$tripId"),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (validRoutePoints.size >= 2) {
                                val tripPins = remember(startGeo, endGeo, trip) {
                                    buildList {
                                        if (startGeo != null) {
                                            add(
                                                MapLocationPin(
                                                    id = "start",
                                                    name = trip.compactStartLabel,
                                                    address = trip.startAddress,
                                                    badge = "Start",
                                                    detail = UnitConverter.formatHumanDateTime(trip.startedAt),
                                                    point = startGeo,
                                                ),
                                            )
                                        }
                                        if (endGeo != null) {
                                            add(
                                                MapLocationPin(
                                                    id = "end",
                                                    name = trip.compactEndLabel,
                                                    address = trip.endAddress,
                                                    badge = "Destination",
                                                    detail = UnitConverter.formatHumanDateTime(trip.endedAt),
                                                    point = endGeo,
                                                ),
                                            )
                                        }
                                    }
                                }
                                var selectedPinId by remember { mutableStateOf<String?>(null) }
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    RiviamigoMapSurface(
                                        routes = listOf(
                                            MapRouteOverlay(
                                                id = trip.id,
                                                points = validRoutePoints,
                                                color = tokens.statusPositive,
                                                selected = true,
                                            ),
                                        ),
                                        locations = tripPins,
                                        selectedLocationId = selectedPinId,
                                        onLocationSelected = { pin -> selectedPinId = pin.id },
                                        height = 200.dp,
                                        mapStyle = session.preferences.mapStyle,
                                        interactive = false,
                                        popupTitle = "${trip.compactStartLabel} → ${trip.compactEndLabel}",
                                        popupSubtitle = trip.endLabel,
                                        navigationTarget = endGeo,
                                        navigationLabel = trip.endLabel,
                                        activeHoverPoint = activePoint?.takeIf { it.lat != 0.0 || it.lng != 0.0 }
                                            ?.let { GeoPoint(it.lat, it.lng) },
                                    )
                                    if (overlayPillText.isNotBlank()) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.90f),
                                            onClick = { if (vehicle?.canManage == true) showEditTagsSheet = true },
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(12.dp),
                                        ) {
                                            Text(
                                                text = overlayPillText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            // Horizontal Start → End waypoint strip
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .then(
                                            if (canOpenStart) {
                                                Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable {
                                                        haptics.click()
                                                        NavigationIntents.openLocation(
                                                            context = context,
                                                            latitude = startGeo?.latitude,
                                                            longitude = startGeo?.longitude,
                                                            label = trip.startLabel,
                                                            query = trip.startAddress ?: trip.startLabel,
                                                        )
                                                    }
                                            } else Modifier,
                                        ),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    val startMeta = listOfNotNull(
                                        "Start",
                                        UnitConverter.formatHumanTime(trip.startedAt).takeIf { it != UnitConverter.NO_DATA },
                                        trip.socStart?.let { "${it.roundToInt()}%" },
                                    ).joinToString(" · ")
                                    Text(
                                        text = startMeta,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = tokens.statusPositive,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = trip.compactStartLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    modifier = Modifier
                                        .weight(1f)
                                        .then(
                                            if (canOpenEnd) {
                                                Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable {
                                                        haptics.click()
                                                        NavigationIntents.openLocation(
                                                            context = context,
                                                            latitude = endGeo?.latitude,
                                                            longitude = endGeo?.longitude,
                                                            label = trip.endLabel,
                                                            query = trip.endAddress ?: trip.endLabel,
                                                        )
                                                    }
                                            } else Modifier,
                                        ),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    val endMeta = listOfNotNull(
                                        "End",
                                        UnitConverter.formatHumanTime(trip.endedAt).takeIf { it != UnitConverter.NO_DATA },
                                        resolvedEndSoc?.let { "${it.roundToInt()}%" },
                                    ).joinToString(" · ")
                                    Text(
                                        text = endMeta,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = tokens.statusWarning,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = trip.compactEndLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                if (samples.isEmpty()) {
                    item(key = "no-samples") {
                        ExpressiveEmptyState(
                            icon = Icons.AutoMirrored.Rounded.ShowChart,
                            title = "No high-resolution samples",
                            message = "Summary statistics are available above, but detailed route points weren't recorded for this trip.",
                        )
                    }
                } else {
                    item(key = "trip-detail-charts") {
                        val hasTemps = samples.any { it.outsideTempC != null || it.cabinTempC != null || it.driverTempC != null }
                        val hasElevation = samples.any { it.elevationM != null }
                        val hasTires = samples.any { it.tirePressureFl != null || it.tirePressureFr != null || it.tirePressureRl != null || it.tirePressureRr != null }
                        val speedUnitLabel = if (units.speedUnit == "kmh") "km/h" else "mph"
                        val tempUnitLabel = if (units.temperatureUnit == "celsius" || units.temperatureUnit == "c") "°C" else "°F"
                        val pressureUnitLabel = if (units.pressureUnit == "bar") "bar" else "psi"
                        val elevUnitLabel = if (units.distanceUnit == "km") "m" else "ft"

                        val detailTabs = remember(hasTemps, hasElevation, hasTires, speedUnitLabel, tempUnitLabel, pressureUnitLabel, elevUnitLabel) {
                            buildList {
                                add(ChartTabItem("power-speed", "Power & Speed", "Power & Speed", "kW · $speedUnitLabel"))
                                if (hasTemps) add(ChartTabItem("temps", "Temperature", "Cabin & Outside Temp", tempUnitLabel))
                                if (hasElevation) add(ChartTabItem("elevation", "Elevation", "Elevation Profile", elevUnitLabel))
                                if (hasTires) add(ChartTabItem("tires", "Tire Pressure", "4-Wheel Tire Pressure", pressureUnitLabel))
                            }
                        }
                        var selectedDetailChartId by rememberSaveable { mutableStateOf("power-speed") }

                        MultiChartSelectorCard(
                            tabs = detailTabs,
                            selectedId = selectedDetailChartId,
                            onSelect = { selectedDetailChartId = it },
                        ) { activeTab ->
                            when (activeTab.id) {
                                "power-speed" -> RichTimeSeriesChart(
                                    series = powerSpeedSeries,
                                    syncState = syncState,
                                    height = 210.dp,
                                )
                                "temps" -> RichTimeSeriesChart(
                                    series = tempSeries,
                                    syncState = syncState,
                                    height = 210.dp,
                                )
                                "elevation" -> RichTimeSeriesChart(
                                    series = elevationSeries,
                                    syncState = syncState,
                                    height = 200.dp,
                                )
                                "tires" -> RichTimeSeriesChart(
                                    series = tireSeries,
                                    syncState = syncState,
                                    height = 210.dp,
                                )
                            }
                        }
                    }
                }
            }
        }
        }
        NonShiftingTopProgressBar(
            visible = ui.loading && trip != null && !ui.isRefreshing,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        }
    }

    if (showEditTagsSheet && trip != null && vehicle != null) {
        var picked by remember(trip.tags) { mutableStateOf(trip.tags.map { it.id }.toSet()) }
        ModalBottomSheet(onDismissRequest = { showEditTagsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("Edit Trip Tags", style = MaterialTheme.typography.titleLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ui.availableTags.forEach { tag ->
                        FilterChip(
                            selected = tag.id in picked,
                            onClick = { picked = if (tag.id in picked) picked - tag.id else picked + tag.id },
                            label = { Text(tag.name) },
                        )
                    }
                }
                Button(
                    onClick = {
                        viewModel.replaceTripTags(trip.id, vehicle.id, picked.toList())
                        showEditTagsSheet = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Save Tags")
                }
            }
        }
    }
}

@Composable
private fun ChartCard(title: String, content: @Composable () -> Unit) {
    ExpressiveCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            content()
        }
    }
}
