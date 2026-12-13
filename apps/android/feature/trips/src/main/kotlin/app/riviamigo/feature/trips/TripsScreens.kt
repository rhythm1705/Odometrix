package app.riviamigo.feature.trips

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import app.riviamigo.core.maps.*
import app.riviamigo.core.model.*
import app.riviamigo.feature.dashboards.DashboardPageShell
import app.riviamigo.feature.dashboards.DashboardViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TripsUiState(
    val loading: Boolean = false,
    val trips: List<TripSummary> = emptyList(),
    val mapRoutes: List<TripMapRoute> = emptyList(),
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
    val sessionRepo: RiviamigoSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(TripsUiState())
    val ui: StateFlow<TripsUiState> = _ui.asStateFlow()
    val sessionState = sessionRepo.state

    fun load(vehicleId: String, preset: String) {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true) }
            val s = _ui.value
            val tf = TimeframeBounds(preset = preset, lifetime = preset == "lifetime")
            val trips = telemetryRepo.listTrips(
                vehicleId = vehicleId,
                tf = tf,
                search = s.search.takeIf { it.isNotBlank() },
                tagIds = s.selectedTagIds.toList(),
                tagMatch = s.tagMatch,
                untagged = s.untaggedOnly,
            ).getOrNull()?.data.orEmpty()
            val routes = runCatching {
                telemetryRepo.api.getTripsMap(vehicleId, tf.fromIso, tf.toIso, tf.lifetime.takeIf { it }).routes
            }.getOrDefault(emptyList())
            val tags = runCatching { telemetryRepo.api.listTripTags(vehicleId).tags }.getOrDefault(emptyList())
            _ui.update { it.copy(loading = false, trips = trips, mapRoutes = routes, tags = tags) }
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

data class TripDetailUiState(
    val loading: Boolean = false,
    val detail: TripDetailResponse? = null,
    val availableTags: List<TripTag> = emptyList(),
    val error: String? = null,
)

@HiltViewModel
class TripDetailViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: RiviamigoSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(TripDetailUiState())
    val ui: StateFlow<TripDetailUiState> = _ui.asStateFlow()
    val sessionState = sessionRepo.state

    fun load(tripId: String) {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            runCatching { telemetryRepo.api.getTripDetail(tripId) }.fold(
                onSuccess = { detail ->
                    val tags = detail.trip.vehicleId?.let { vid ->
                        runCatching { telemetryRepo.api.listTripTags(vid).tags }.getOrDefault(emptyList())
                    }.orEmpty()
                    _ui.update { it.copy(loading = false, detail = detail, availableTags = tags) }
                },
                onFailure = { e -> _ui.update { it.copy(loading = false, error = e.message) } },
            )
        }
    }

    fun replaceTripTags(tripId: String, vehicleId: String, tagIds: List<String>) {
        viewModelScope.launch {
            runCatching {
                telemetryRepo.api.assignTripTags(vehicleId, TripTagBatchAssignRequest(listOf(tripId), tagIds, "replace"))
            }
            load(tripId)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TripsDashboardScreen(
    dashboardViewModel: DashboardViewModel,
    tripsViewModel: TripsViewModel,
    onOpenTrip: (String) -> Unit,
) {
    val session by tripsViewModel.sessionState.collectAsState()
    val ui by tripsViewModel.ui.collectAsState()
    val localPrefs by dashboardViewModel.localPrefs.collectAsState()
    val tokens = RiviamigoTheme.tokens
    val vehicle = session.selectedVehicle
    val units = session.preferences.units
    var showBatchTagDialog by remember { mutableStateOf(false) }

    LaunchedEffect(vehicle?.id, localPrefs.selectedTimeframePreset) {
        vehicle?.id?.let { tripsViewModel.load(it, localPrefs.selectedTimeframePreset) }
    }

    val routeOverlays = remember(ui.mapRoutes, ui.selectedTripIds, tokens) {
        ui.mapRoutes.mapIndexed { idx, r ->
            val geo = r.coordinates.mapNotNull { pair ->
                if (pair.size >= 2) GeoPoint(latitude = pair[1], longitude = pair[0]) else null
            }
            MapRouteOverlay(
                id = r.tripId,
                points = geo,
                color = tokens.mapRoutes[idx % tokens.mapRoutes.size],
                selected = r.tripId in ui.selectedTripIds,
                alpha = if (ui.selectedTripIds.isEmpty() || r.tripId in ui.selectedTripIds) 1f else 0.25f,
            )
        }
    }

    DashboardPageShell(
        slug = "trips",
        title = "Trips",
        viewModel = dashboardViewModel,
        showEfficiencyToggle = true,
        extraHeaderContent = {
            if (ui.tags.isNotEmpty() && vehicle != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = ui.untaggedOnly,
                        onClick = { tripsViewModel.toggleUntagged(vehicle.id, localPrefs.selectedTimeframePreset) },
                        label = { Text("Untagged") },
                    )
                    ui.tags.forEach { tag ->
                        FilterChip(
                            selected = tag.id in ui.selectedTagIds,
                            onClick = { tripsViewModel.toggleTagFilter(tag.id, vehicle.id, localPrefs.selectedTimeframePreset) },
                            label = { Text(tag.name) },
                        )
                    }
                }
            }
        },
        extraBottomContent = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RiviamigoMapSurface(
                    routes = routeOverlays,
                    height = 240.dp,
                    loading = ui.loading,
                )

                // Batch tagging floating toolbar when trips are checked
                if (ui.selectedTripIds.isNotEmpty() && vehicle?.canManage == true) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = tokens.bgElevated,
                        border = BorderStroke(1.dp, tokens.borderAccent),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${ui.selectedTripIds.size} selected", style = MaterialTheme.typography.labelLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (ui.selectedTripIds.size == 1) {
                                    TextButton(onClick = { onOpenTrip(ui.selectedTripIds.first()) }) { Text("Open") }
                                }
                                FilledTonalButton(onClick = { showBatchTagDialog = true }) { Text("Tag") }
                                TextButton(onClick = { tripsViewModel.clearTripSelection() }) { Text("Clear") }
                            }
                        }
                    }
                }

                if (vehicle != null) {
                    OutlinedTextField(
                        value = ui.search,
                        onValueChange = { tripsViewModel.updateSearch(it, vehicle.id, localPrefs.selectedTimeframePreset) },
                        placeholder = { Text("Search trips by start, destination, or tag…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                ui.trips.forEach { trip ->
                    val checked = trip.id in ui.selectedTripIds
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = tokens.bgSurface,
                        border = BorderStroke(1.dp, if (checked) tokens.borderAccent else tokens.borderDefault),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenTrip(trip.id) },
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { tripsViewModel.toggleTripSelection(trip.id) })
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("${trip.startLabel} → ${trip.endLabel}", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${UnitConverter.formatDistance(trip.distanceMiles, units)} · ${UnitConverter.formatDurationSeconds(trip.durationSeconds)} · ${UnitConverter.formatEfficiencyFromWhPerMi(trip.efficiencyWhMi, units, localPrefs.efficiencyDisplayOverride)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textSecondary,
                                )
                                if (trip.tags.isNotEmpty()) {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        trip.tags.forEach { tag ->
                                            AssistChip(onClick = {}, label = { Text(tag.name) })
                                        }
                                    }
                                }
                            }
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = tokens.textTertiary)
                        }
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
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ui.tags.forEach { tag ->
                            FilterChip(
                                selected = tag.id in pickedIds,
                                onClick = { pickedIds = if (tag.id in pickedIds) pickedIds - tag.id else pickedIds + tag.id },
                                label = { Text(tag.name) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = newTagName,
                        onValueChange = { newTagName = it },
                        label = { Text("Or create new tag") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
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

/**
 * Single Trip Detail screen with 6 synchronized interactive charts sharing one `ChartCursorSyncState`:
 * 1. Route Map (+ live hover pin)
 * 2. Drive Power & Speed (dual Y)
 * 3. Speed Histogram (highlighted bin synced to active cursor speed)
 * 4. Temperatures (Outside, Cabin, Driver Setpoint)
 * 5. Elevation Profile
 * 6. 4-Wheel Tire Pressure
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
    val tokens = RiviamigoTheme.tokens
    val units = session.preferences.units
    val syncState = rememberChartCursorSyncState()

    LaunchedEffect(tripId) { viewModel.load(tripId) }

    val detail = ui.detail
    val trip = detail?.trip
    val samples = remember(detail) { detail?.toTrackPoints().orEmpty() }
    val activePoint = syncState.activeIndex?.let { samples.getOrNull(it) }

    Scaffold(
        containerColor = tokens.bgPage,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(trip?.startedAt?.take(10) ?: "Trip Detail", style = MaterialTheme.typography.titleMedium)
                        if (trip != null) {
                            Text("${trip.startLabel} → ${trip.endLabel}", style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (ui.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }

            if (trip != null) {
                // 4 KPI chips
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SensorChipCard("Distance", UnitConverter.formatDistance(trip.distanceMiles, units), iconName = "route", accentBorder = true, modifier = Modifier.weight(1f))
                            SensorChipCard("Efficiency", UnitConverter.formatEfficiencyFromWhPerMi(trip.resolvedEfficiencyWhMi, units), iconName = "gauge", seriesSlot = "series-04", modifier = Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val sp = UnitConverter.formatSpeedParts(trip.resolvedAvgSpeedMph, units)
                            SensorChipCard("Avg Speed", "${sp.value} ${sp.unit}", iconName = "speed", seriesSlot = "series-03", modifier = Modifier.weight(1f))
                            SensorChipCard("Duration", UnitConverter.formatDurationSeconds(trip.durationSeconds), iconName = "clock", seriesSlot = "series-02", modifier = Modifier.weight(1f))
                        }
                    }
                }

                // 1. Synchronized Route Map
                item {
                    RiviamigoMapSurface(
                        routes = listOf(
                            MapRouteOverlay(
                                id = trip.id,
                                points = samples.map { GeoPoint(it.lat, it.lng) },
                                color = tokens.accent,
                                selected = true,
                            ),
                        ),
                        height = 220.dp,
                        activeHoverPoint = activePoint?.let { GeoPoint(it.lat, it.lng) },
                    )
                }

                // 2. Drive Chart (Power kW + Speed)
                item {
                    ChartCard("Power & Speed") {
                        RichTimeSeriesChart(
                            series = listOf(
                                ChartSeriesData(
                                    id = "power",
                                    label = "Power",
                                    unit = "kW",
                                    color = tokens.accent,
                                    samples = samples.mapIndexed { idx, p -> ChartSample(idx.toDouble(), p.powerKw) },
                                ),
                                ChartSeriesData(
                                    id = "speed",
                                    label = "Speed",
                                    unit = if (units.speedUnit == "kmh") "km/h" else "mph",
                                    color = tokens.statusInfo,
                                    samples = samples.mapIndexed { idx, p ->
                                        ChartSample(idx.toDouble(), UnitConverter.convertForDisplay(p.speedMph, "mph", units))
                                    },
                                    rightAxis = true,
                                ),
                            ),
                            syncState = syncState,
                            height = 200.dp,
                        )
                    }
                }

                // 3. Speed Histogram
                item {
                    val isKmh = units.speedUnit == "kmh"
                    val displaySpeeds = samples.mapNotNull { UnitConverter.convertForDisplay(it.speedMph, "mph", units) }
                    val activeSpeed = UnitConverter.convertForDisplay(activePoint?.speedMph, "mph", units)
                    ChartCard("Speed Distribution") {
                        SpeedHistogramChart(
                            speeds = displaySpeeds,
                            binSize = if (isKmh) 10.0 else 5.0,
                            unitLabel = if (isKmh) "km/h" else "mph",
                            highlightedSpeed = activeSpeed,
                        )
                    }
                }

                // 4. Temperatures (Outside, Cabin, Setpoint)
                item {
                    val tempUnit = if (units.temperatureUnit == "celsius") "°C" else "°F"
                    ChartCard("Temperature (Outside · Cabin · Setpoint)") {
                        RichTimeSeriesChart(
                            series = listOf(
                                ChartSeriesData("out", "Outside", tempUnit, tokens.chartSeries[2], samples.mapIndexed { i, p -> ChartSample(i.toDouble(), UnitConverter.convertForDisplay(p.outsideTempC, "°C", units)) }),
                                ChartSeriesData("cab", "Cabin", tempUnit, tokens.chartSeries[0], samples.mapIndexed { i, p -> ChartSample(i.toDouble(), UnitConverter.convertForDisplay(p.cabinTempC, "°C", units)) }),
                                ChartSeriesData("set", "Setpoint", tempUnit, tokens.chartSeries[3], samples.mapIndexed { i, p -> ChartSample(i.toDouble(), UnitConverter.convertForDisplay(p.driverTempC, "°C", units)) }),
                            ),
                            syncState = syncState,
                            height = 190.dp,
                        )
                    }
                }

                // 5. Elevation Profile
                item {
                    val altUnit = if (units.altitudeUnit == "meters") "m" else "ft"
                    ChartCard("Elevation Profile") {
                        RichTimeSeriesChart(
                            series = listOf(
                                ChartSeriesData(
                                    "elev", "Elevation", altUnit, tokens.statusPositive,
                                    samples.mapIndexed { i, p -> ChartSample(i.toDouble(), UnitConverter.convertForDisplay(p.elevationM, "m", units)) },
                                    fill = true,
                                ),
                            ),
                            syncState = syncState,
                            height = 170.dp,
                        )
                    }
                }

                // 6. 4-Wheel Tire Pressure
                item {
                    val pUnit = if (units.pressureUnit == "kpa") "kPa" else "psi"
                    ChartCard("Tire Pressure (4 Wheels)") {
                        RichTimeSeriesChart(
                            series = listOf(
                                ChartSeriesData("fl", "FL", pUnit, tokens.chartSeries[0], samples.mapIndexed { i, p -> ChartSample(i.toDouble(), UnitConverter.convertForDisplay(p.tirePressureFl, "psi", units)) }),
                                ChartSeriesData("fr", "FR", pUnit, tokens.chartSeries[1], samples.mapIndexed { i, p -> ChartSample(i.toDouble(), UnitConverter.convertForDisplay(p.tirePressureFr, "psi", units)) }),
                                ChartSeriesData("rl", "RL", pUnit, tokens.chartSeries[2], samples.mapIndexed { i, p -> ChartSample(i.toDouble(), UnitConverter.convertForDisplay(p.tirePressureRl, "psi", units)) }),
                                ChartSeriesData("rr", "RR", pUnit, tokens.chartSeries[3], samples.mapIndexed { i, p -> ChartSample(i.toDouble(), UnitConverter.convertForDisplay(p.tirePressureRr, "psi", units)) }),
                            ),
                            syncState = syncState,
                            height = 190.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartCard(title: String, content: @Composable () -> Unit) {
    val tokens = RiviamigoTheme.tokens
    Surface(
        shape = MaterialTheme.shapes.large,
        color = tokens.bgSurface,
        border = BorderStroke(1.dp, tokens.borderDefault),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
            content()
        }
    }
}
