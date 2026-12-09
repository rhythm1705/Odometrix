package app.riviamigo.feature.trips

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.style.TextOverflow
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
import kotlin.math.roundToInt

data class TripsUiState(
    val loading: Boolean = false,
    val error: String? = null,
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
            _ui.update { it.copy(loading = true, error = null) }
            val s = _ui.value
            val tf = TimeframeBounds(preset = preset, lifetime = preset == "lifetime")
            val tripsRes = telemetryRepo.listTrips(
                vehicleId = vehicleId,
                tf = tf,
                search = s.search.takeIf { it.isNotBlank() },
                tagIds = s.selectedTagIds.toList(),
                tagMatch = s.tagMatch,
                untagged = s.untaggedOnly,
            )
            val routes = runCatching {
                telemetryRepo.api.getTripsMap(vehicleId, tf.fromIso, tf.toIso, tf.lifetime.takeIf { it }).routes
            }.getOrDefault(emptyList())
            val tags = runCatching { telemetryRepo.api.listTripTags(vehicleId).tags }.getOrDefault(emptyList())
            _ui.update {
                it.copy(
                    loading = false,
                    error = tripsRes.exceptionOrNull()?.message,
                    trips = tripsRes.getOrNull()?.data.orEmpty(),
                    mapRoutes = routes,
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
    val sessionRepo: RiviamigoSessionRepository,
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
        viewModelScope.launch {
            val switchingTrip = _ui.value.loadedTripId != tripId
            _ui.update { cur ->
                cur.copy(
                    loading = !isRefresh,
                    isRefreshing = isRefresh,
                    detail = if (switchingTrip) null else cur.detail,
                    error = null,
                )
            }
            runCatching { telemetryRepo.api.getTripDetail(tripId, resolvedVehicleId) }.fold(
                onSuccess = { detail ->
                    val tags = runCatching { telemetryRepo.api.listTripTags(resolvedVehicleId).tags }
                        .getOrDefault(emptyList())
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
) {
    val session by tripsViewModel.sessionState.collectAsState()
    val ui by tripsViewModel.ui.collectAsState()
    val localPrefs by dashboardViewModel.localPrefs.collectAsState()
    val tokens = RiviamigoTheme.tokens
    val vehicle = session.selectedVehicle
    val units = session.preferences.units
    val keyboard = LocalSoftwareKeyboardController.current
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
        showTitle = false,
        showEfficiencyToggle = true,
        onRefreshExtra = {
            vehicle?.id?.let { tripsViewModel.load(it, localPrefs.selectedTimeframePreset) }
        },
        extraHeaderContent = {
            if (ui.tags.isNotEmpty() && vehicle != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                ExpressiveSectionHeader(
                    title = "Route Map",
                    subtitle = "${routeOverlays.size} route${if (routeOverlays.size == 1) "" else "s"} in timeframe",
                )

                ExpressiveCard {
                    RiviamigoMapSurface(
                        routes = routeOverlays,
                        height = 220.dp,
                        mapStyle = session.preferences.mapStyle,
                        loading = ui.loading,
                    )
                }

                // Batch tagging toolbar when trips are selected
                if (ui.selectedTripIds.isNotEmpty() && vehicle?.canManage == true) {
                    ExpressiveCard(emphasized = true) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${ui.selectedTripIds.size} selected", style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (ui.selectedTripIds.size == 1) {
                                    TextButton(onClick = { onOpenTrip(ui.selectedTripIds.first()) }) { Text("Open") }
                                }
                                FilledTonalButton(onClick = { showBatchTagDialog = true }) { Text("Tag") }
                                TextButton(onClick = { tripsViewModel.clearTripSelection() }) { Text("Clear") }
                            }
                        }
                    }
                }

                ExpressiveSectionHeader(
                    title = "Recorded Trips",
                    subtitle = "${ui.trips.size} trip${if (ui.trips.size == 1) "" else "s"}",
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

                if (ui.error != null) {
                    ExpressiveErrorCard(
                        title = "Couldn't load trips",
                        message = ui.error!!,
                        onRetry = vehicle?.let { v -> { tripsViewModel.load(v.id, localPrefs.selectedTimeframePreset) } },
                    )
                } else if (!ui.loading && ui.trips.isEmpty()) {
                    ExpressiveEmptyState(
                        icon = Icons.Rounded.Route,
                        title = "No trips in this timeframe",
                        message = "Try expanding the date range or clearing your search filter.",
                    )
                }

                ui.trips.forEach { trip ->
                    val checked = trip.id in ui.selectedTripIds
                    ExpressiveCard(
                        emphasized = checked,
                        onClick = { onOpenTrip(trip.id) },
                    ) {
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            leadingContent = {
                                if (vehicle?.canManage == true) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { tripsViewModel.toggleTripSelection(trip.id) },
                                    )
                                } else {
                                    ExpressiveIconBadge(
                                        icon = Icons.Rounded.Route,
                                        containerColor = tokens.seriesColor("series-05").copy(alpha = if (tokens.isDark) 0.22f else 0.14f),
                                        contentColor = tokens.seriesColor("series-05"),
                                    )
                                }
                            },
                            overlineContent = trip.startedAt?.take(16)?.replace("T", " ")?.let { ts ->
                                { Text(ts) }
                            },
                            headlineContent = {
                                Text(
                                    text = "${trip.startLabel} → ${trip.endLabel}",
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            supportingContent = {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = listOfNotNull(
                                                UnitConverter.formatDistance(trip.distanceMiles, units),
                                                UnitConverter.formatDurationSeconds(trip.durationSeconds),
                                            ).joinToString(" · "),
                                        )
                                        trip.resolvedEfficiencyWhMi?.let { eff ->
                                            Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(
                                                text = UnitConverter.formatEfficiencyFromWhPerMi(eff, units, localPrefs.efficiencyDisplayOverride),
                                                color = efficiencyStatusColor(eff),
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                        }
                                    }
                                    if (trip.tags.isNotEmpty()) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            trip.tags.forEach { tag ->
                                                SuggestionChip(
                                                    onClick = { onOpenTrip(trip.id) },
                                                    label = { Text(tag.name, style = MaterialTheme.typography.labelSmall) },
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            trailingContent = {
                                Icon(
                                    Icons.Rounded.ChevronRight,
                                    contentDescription = "Open trip details",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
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
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth(),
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
    val tokens = RiviamigoTheme.tokens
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

    // Pre-remember chart series so scrubbing never reallocates series lists or triggers flicker
    val powerSpeedSeries = remember(samples, units, tokens) {
        listOf(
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
        )
    }
    val displaySpeeds = remember(samples, units) {
        samples.mapNotNull { UnitConverter.convertForDisplay(it.speedMph, "mph", units) }
    }
    val tempSeries = remember(samples, units, tokens) {
        val tempUnit = if (units.temperatureUnit == "celsius") "°C" else "°F"
        listOf(
            ChartSeriesData("out", "Outside", tempUnit, tokens.chartSeries[2], samples.mapIndexed { i, p -> ChartSample(i.toDouble(), UnitConverter.convertForDisplay(p.outsideTempC, "°C", units)) }),
            ChartSeriesData("cab", "Cabin", tempUnit, tokens.chartSeries[0], samples.mapIndexed { i, p -> ChartSample(i.toDouble(), UnitConverter.convertForDisplay(p.cabinTempC, "°C", units)) }),
            ChartSeriesData("set", "Setpoint", tempUnit, tokens.chartSeries[3], samples.mapIndexed { i, p -> ChartSample(i.toDouble(), UnitConverter.convertForDisplay(p.driverTempC, "°C", units)) }),
        )
    }
    val elevationSeries = remember(samples, units, tokens) {
        val altUnit = if (units.altitudeUnit == "meters") "m" else "ft"
        listOf(
            ChartSeriesData(
                "elev", "Elevation", altUnit, tokens.statusPositive,
                samples.mapIndexed { i, p -> ChartSample(i.toDouble(), UnitConverter.convertForDisplay(p.elevationM, "m", units)) },
                fill = true,
            ),
        )
    }
    val tireSeries = remember(samples, units, tokens) {
        val pUnit = if (units.pressureUnit == "kpa") "kPa" else "psi"
        listOf(
            ChartSeriesData("fl", "FL", pUnit, tokens.chartSeries[0], samples.mapIndexed { i, p -> ChartSample(i.toDouble(), UnitConverter.convertForDisplay(p.tirePressureFl, "psi", units)) }),
            ChartSeriesData("fr", "FR", pUnit, tokens.chartSeries[1], samples.mapIndexed { i, p -> ChartSample(i.toDouble(), UnitConverter.convertForDisplay(p.tirePressureFr, "psi", units)) }),
            ChartSeriesData("rl", "RL", pUnit, tokens.chartSeries[2], samples.mapIndexed { i, p -> ChartSample(i.toDouble(), UnitConverter.convertForDisplay(p.tirePressureRl, "psi", units)) }),
            ChartSeriesData("rr", "RR", pUnit, tokens.chartSeries[3], samples.mapIndexed { i, p -> ChartSample(i.toDouble(), UnitConverter.convertForDisplay(p.tirePressureRr, "psi", units)) }),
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
                            text = trip?.startedAt?.take(16)?.replace("T", " ") ?: "Trip Details",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (trip != null) {
                            Text(
                                text = "${trip.startLabel} → ${trip.endLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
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
                    if (trip != null && vehicle?.canManage == true && ui.availableTags.isNotEmpty()) {
                        IconButton(onClick = { showEditTagsSheet = true }) {
                            Icon(Icons.Rounded.Label, contentDescription = "Edit trip tags", tint = tokens.accent)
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
                loadingLabel = "Loading trip telemetry…",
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
                // Route summary header card
                item(key = "summary") {
                    ExpressiveCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                ExpressiveIconBadge(
                                    icon = Icons.Rounded.Route,
                                    containerColor = tokens.seriesColor("series-05").copy(alpha = if (tokens.isDark) 0.22f else 0.14f),
                                    contentColor = tokens.seriesColor("series-05"),
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(trip.startLabel, style = MaterialTheme.typography.titleSmall)
                                    Text("to ${trip.endLabel}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (trip.socStart != null || trip.socEnd != null) {
                                    val socTone = socStatusColor(trip.socEnd ?: trip.socStart)
                                    AssistChip(
                                        onClick = {},
                                        leadingIcon = { Icon(Icons.Rounded.BatteryStd, contentDescription = null, tint = socTone, modifier = Modifier.size(16.dp)) },
                                        label = { Text("${trip.socStart?.roundToInt() ?: "—"}% → ${trip.socEnd?.roundToInt() ?: "—"}%", color = socTone) },
                                    )
                                }
                                trip.driveMode?.takeIf { it.isNotBlank() }?.let { mode ->
                                    AssistChip(
                                        onClick = {},
                                        leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null, tint = tokens.statusInfo, modifier = Modifier.size(16.dp)) },
                                        label = { Text(mode) },
                                    )
                                }
                                trip.outsideTempC?.let { tempC ->
                                    val tempTone = temperatureStatusColor(tempC)
                                    AssistChip(
                                        onClick = {},
                                        leadingIcon = { Icon(Icons.Rounded.Thermostat, contentDescription = null, tint = tempTone, modifier = Modifier.size(16.dp)) },
                                        label = { Text(UnitConverter.formatTemperature(tempC, units), color = tempTone) },
                                    )
                                }
                                trip.tags.forEach { tag ->
                                    AssistChip(
                                        onClick = { if (vehicle?.canManage == true) showEditTagsSheet = true },
                                        leadingIcon = { Icon(Icons.Rounded.Label, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(16.dp)) },
                                        label = { Text(tag.name) },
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
                                label = "Distance",
                                value = UnitConverter.formatDistance(trip.distanceMiles, units),
                                iconName = "route",
                                accentBorder = true,
                                modifier = Modifier.weight(1f),
                            )
                            SensorChipCard(
                                label = "Efficiency",
                                value = UnitConverter.formatEfficiencyFromWhPerMi(trip.resolvedEfficiencyWhMi, units),
                                iconName = "gauge",
                                seriesSlot = "series-04",
                                valueColorOverride = efficiencyStatusColor(trip.resolvedEfficiencyWhMi),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            val sp = UnitConverter.formatSpeedParts(trip.resolvedAvgSpeedMph, units)
                            SensorChipCard(
                                label = "Avg Speed",
                                value = "${sp.value} ${sp.unit}",
                                subtitle = trip.maxSpeedMph?.let { maxMph ->
                                    val mx = UnitConverter.formatSpeedParts(maxMph, units)
                                    "Max ${mx.value} ${mx.unit}"
                                },
                                iconName = "speed",
                                seriesSlot = "series-03",
                                modifier = Modifier.weight(1f),
                            )
                            SensorChipCard(
                                label = "Duration",
                                value = UnitConverter.formatDurationSeconds(trip.durationSeconds),
                                subtitle = trip.energyUsedKwh?.let { UnitConverter.formatEnergy(it) },
                                iconName = "clock",
                                seriesSlot = "series-02",
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                // 1. Synchronized Route Map
                if (validRoutePoints.size >= 2) {
                    item(key = "map") {
                        ExpressiveCard {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Route Trace", style = MaterialTheme.typography.titleMedium)
                                RiviamigoMapSurface(
                                    routes = listOf(
                                        MapRouteOverlay(
                                            id = trip.id,
                                            points = validRoutePoints,
                                            color = tokens.accent,
                                            selected = true,
                                        ),
                                    ),
                                    height = 220.dp,
                                    mapStyle = session.preferences.mapStyle,
                                    activeHoverPoint = activePoint?.takeIf { it.lat != 0.0 || it.lng != 0.0 }
                                        ?.let { GeoPoint(it.lat, it.lng) },
                                )
                            }
                        }
                    }
                }

                if (samples.isEmpty()) {
                    item(key = "no-samples") {
                        ExpressiveEmptyState(
                            icon = Icons.Rounded.ShowChart,
                            title = "No high-resolution samples",
                            message = "Summary statistics are available above, but per-second telemetry trace points were not recorded for this trip.",
                        )
                    }
                } else {
                    // 2. Drive Chart (Power kW + Speed)
                    item(key = "power-speed") {
                        ChartCard("Power & Speed") {
                            RichTimeSeriesChart(
                                series = powerSpeedSeries,
                                syncState = syncState,
                                height = 200.dp,
                            )
                        }
                    }

                    // 3. Speed Histogram
                    val isKmh = units.speedUnit == "kmh"
                    if (displaySpeeds.isNotEmpty()) {
                        item(key = "histogram") {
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
                    }

                    // 4. Temperatures (Outside, Cabin, Setpoint)
                    val hasTemps = samples.any { it.outsideTempC != null || it.cabinTempC != null || it.driverTempC != null }
                    if (hasTemps) {
                        item(key = "temps") {
                            ChartCard("Temperature (Outside · Cabin · Setpoint)") {
                                RichTimeSeriesChart(
                                    series = tempSeries,
                                    syncState = syncState,
                                    height = 190.dp,
                                )
                            }
                        }
                    }

                    // 5. Elevation Profile
                    val hasElevation = samples.any { it.elevationM != null }
                    if (hasElevation) {
                        item(key = "elevation") {
                            ChartCard("Elevation Profile") {
                                RichTimeSeriesChart(
                                    series = elevationSeries,
                                    syncState = syncState,
                                    height = 170.dp,
                                )
                            }
                        }
                    }

                    // 6. 4-Wheel Tire Pressure
                    val hasTires = samples.any { it.tirePressureFl != null || it.tirePressureFr != null || it.tirePressureRl != null || it.tirePressureRr != null }
                    if (hasTires) {
                        item(key = "tires") {
                            ChartCard("Tire Pressure (4 Wheels)") {
                                RichTimeSeriesChart(
                                    series = tireSeries,
                                    syncState = syncState,
                                    height = 190.dp,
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
