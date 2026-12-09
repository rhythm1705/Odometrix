package app.riviamigo.feature.battery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.riviamigo.core.charts.*
import app.riviamigo.core.data.*
import app.riviamigo.core.designsystem.*
import app.riviamigo.core.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.Duration
import javax.inject.Inject

private fun chooseDefaultParkedWindow(samples: List<ParkedEnergySample>): String {
    val sinceParked = samples.firstOrNull { it.window == "since_parked" }
    if (sinceParked != null) {
        val recent = runCatching {
            val received = Instant.parse(sinceParked.receivedAt ?: sinceParked.sourceAt ?: return@runCatching true)
            Duration.between(received, Instant.now()).toHours() <= 6L
        }.getOrDefault(true)
        if (recent) return "since_parked"
    }
    if (samples.any { it.window == "24h" }) return "24h"
    if (samples.any { it.window == "8h" }) return "8h"
    return samples.firstOrNull()?.window ?: "since_parked"
}

private fun formatDurationMinutes(minutes: Double?): String {
    if (minutes == null || !minutes.isFinite()) return "—"
    val total = minutes.toInt().coerceAtLeast(0)
    val h = total / 60
    val m = total % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        else -> "${m}m"
    }
}

data class PhantomDrainUiState(
    val loading: Boolean = false,
    val isRefreshing: Boolean = false,
    val loadedVehicleId: String? = null,
    val periods: List<IdleDrainPeriod> = emptyList(),
    val parkedEnergy: ParkedEnergyResponse? = null,
    val selectedParkedWindow: String = "since_parked",
    val userPickedWindow: Boolean = false,
    val searchQuery: String = "",
    val includeExcluded: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class PhantomDrainViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: RiviamigoSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(PhantomDrainUiState())
    val ui: StateFlow<PhantomDrainUiState> = _ui.asStateFlow()
    val sessionState = sessionRepo.state

    fun load(vehicleId: String, includeExcluded: Boolean = _ui.value.includeExcluded, userRefresh: Boolean = false) {
        viewModelScope.launch {
            val switchingVehicle = _ui.value.loadedVehicleId != null && _ui.value.loadedVehicleId != vehicleId
            _ui.update {
                it.copy(
                    loading = !userRefresh,
                    isRefreshing = userRefresh,
                    includeExcluded = includeExcluded,
                    periods = if (switchingVehicle) emptyList() else it.periods,
                    parkedEnergy = if (switchingVehicle) null else it.parkedEnergy,
                    userPickedWindow = if (switchingVehicle) false else it.userPickedWindow,
                    error = null,
                )
            }
            val tf = TimeframeBounds(preset = "30d")
            val drainRes = telemetryRepo.getIdleDrain(vehicleId, tf, includeExcluded)
            val parkedRes = telemetryRepo.getParkedEnergy(vehicleId, tf)
            val parked = parkedRes.getOrNull()
            val samples = parked?.samples.orEmpty()
            _ui.update { cur ->
                val resolvedWindow = when {
                    cur.userPickedWindow -> cur.selectedParkedWindow
                    samples.isNotEmpty() -> chooseDefaultParkedWindow(samples)
                    else -> cur.selectedParkedWindow
                }
                cur.copy(
                    loading = false,
                    isRefreshing = false,
                    loadedVehicleId = vehicleId,
                    periods = drainRes.getOrNull()?.periods.orEmpty(),
                    parkedEnergy = parked,
                    selectedParkedWindow = resolvedWindow,
                    error = if (drainRes.isFailure && parkedRes.isFailure) {
                        drainRes.exceptionOrNull()?.message ?: "Unable to load phantom drain telemetry."
                    } else {
                        null
                    },
                )
            }
        }
    }

    fun selectParkedWindow(window: String) {
        _ui.update { it.copy(selectedParkedWindow = window, userPickedWindow = true) }
    }

    fun updateSearch(q: String) {
        _ui.update { it.copy(searchQuery = q) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhantomDrainScreen(
    viewModel: PhantomDrainViewModel,
    onBack: () -> Unit = {},
    embedded: Boolean = false,
) {
    val ui by viewModel.ui.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val tokens = RiviamigoTheme.tokens
    val vehicle = session.selectedVehicle
    val units = session.preferences.units

    LaunchedEffect(vehicle?.id) {
        vehicle?.id?.let { viewModel.load(it) }
    }

    val filtered = remember(ui.periods, ui.searchQuery) {
        if (ui.searchQuery.isBlank()) ui.periods
        else ui.periods.filter {
            it.startedAt.contains(ui.searchQuery, true) ||
                it.validationReason?.contains(ui.searchQuery, true) == true
        }
    }

    val avgDrainPerHr = remember(ui.periods) {
        ui.periods.mapNotNull { it.drainPctPerHour }.takeIf { it.isNotEmpty() }?.average()
    }
    val totalLostKwh = remember(ui.periods) { ui.periods.sumOf { it.energyDrainedKwh ?: 0.0 } }
    val avgSleepPct = remember(ui.periods) {
        ui.periods.mapNotNull { it.sleepSharePct }.takeIf { it.isNotEmpty() }?.average()
    }
    val drainTrendSeries = remember(ui.periods, tokens.statusWarning) {
        listOf(
            ChartSeriesData(
                id = "drain",
                label = "Drain %/h",
                unit = "%/h",
                color = tokens.statusWarning,
                samples = ui.periods.mapIndexed { idx, p ->
                    ChartSample(idx.toDouble(), p.drainPctPerHour)
                },
                mark = SeriesMark.BAR,
            ),
        )
    }

    val body: @Composable (PaddingValues) -> Unit = { outerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(outerPadding)
                .consumeWindowInsets(outerPadding)
                .imePadding(),
        ) {
            ExpressivePullToRefreshBox(
                isRefreshing = ui.isRefreshing,
                onRefresh = { vehicle?.id?.let { viewModel.load(it, userRefresh = true) } },
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (ui.error != null) {
                        item(key = "error") {
                            ExpressiveErrorCard(
                                title = "Couldn't load phantom drain data",
                                message = ui.error ?: "Check your server connection and try again.",
                                onRetry = { vehicle?.id?.let { viewModel.load(it) } },
                            )
                        }
                    }

                    // Rivian-Reported Parked Energy (Parallax)
                    val parkedSamples = ui.parkedEnergy?.samples.orEmpty()
                    if (parkedSamples.isNotEmpty()) {
                        item(key = "parked-energy") {
                            val windows = listOf("since_parked" to "Since parked", "8h" to "8 hours", "24h" to "24 hours")
                            val sample = parkedSamples.firstOrNull { it.window == ui.selectedParkedWindow }
                            ExpressiveCard(emphasized = true) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    ExpressiveSectionHeader(
                                        title = "Rivian-Reported Parked Energy",
                                        subtitle = sample?.let {
                                            "Updated ${(it.sourceAt ?: it.receivedAt).orEmpty().take(16).replace("T", " ")}"
                                        } ?: "Vehicle-reported energy use by system",
                                    )
                                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                        windows.forEachIndexed { idx, (key, label) ->
                                            val hasSample = parkedSamples.any { it.window == key }
                                            SegmentedButton(
                                                selected = ui.selectedParkedWindow == key,
                                                enabled = hasSample,
                                                onClick = { viewModel.selectParkedWindow(key) },
                                                shape = SegmentedButtonDefaults.itemShape(idx, 3),
                                            ) { Text(label, maxLines = 1) }
                                        }
                                    }

                                    if (sample == null) {
                                        Text(
                                            text = "No Rivian-reported sample recorded for this window yet.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        val total = (sample.systemsKwh + sample.safeClimateKwh + sample.safeGearGuardKwh + sample.safeOutletsKwh)
                                            .coerceAtLeast(0.001)
                                        val energyColor = when {
                                            (sample.totalKwh ?: 0.0) <= 1.0 -> tokens.statusPositive
                                            (sample.totalKwh ?: 0.0) <= 3.0 -> tokens.statusWarning
                                            else -> tokens.statusDanger
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Energy used", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(
                                                    text = UnitConverter.formatEnergy(sample.totalKwh),
                                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = energyColor,
                                                )
                                            }
                                            Column(Modifier.weight(1f)) {
                                                Text("Duration", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(
                                                    text = formatDurationMinutes(sample.durationMinutes),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                )
                                            }
                                            Column(Modifier.weight(1f)) {
                                                Text("Range impact", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(
                                                    text = UnitConverter.formatDistance(sample.rangeImpactMiles, units),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = energyColor,
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(12.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                        ) {
                                            listOf(
                                                sample.systemsKwh to tokens.accent,
                                                sample.safeClimateKwh to tokens.statusWarning,
                                                sample.safeGearGuardKwh to tokens.statusPositive,
                                                sample.safeOutletsKwh to tokens.statusInfo,
                                            ).forEach { (kwh, col) ->
                                                val w = (kwh / total).toFloat()
                                                if (w > 0.01f) {
                                                    Box(Modifier.weight(w).fillMaxHeight().background(col))
                                                }
                                            }
                                        }
                                        Text(
                                            text = "Systems ${UnitConverter.formatEnergy(sample.systemsKwh)} · Climate ${UnitConverter.formatEnergy(sample.safeClimateKwh)} · Gear Guard ${UnitConverter.formatEnergy(sample.safeGearGuardKwh)} · Outlets ${UnitConverter.formatEnergy(sample.safeOutletsKwh)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 4 Estimate KPI chips with semantic colors
                    item(key = "kpis") {
                        val drainToneColor = when {
                            avgDrainPerHr == null -> null
                            avgDrainPerHr <= 0.15 -> tokens.statusPositive
                            avgDrainPerHr <= 0.40 -> tokens.statusWarning
                            else -> tokens.statusDanger
                        }
                        val sleepToneColor = when {
                            avgSleepPct == null -> null
                            avgSleepPct >= 80.0 -> tokens.statusPositive
                            avgSleepPct >= 50.0 -> tokens.statusWarning
                            else -> tokens.statusDanger
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SensorChipCard(
                                    label = "Idle Periods",
                                    value = ui.periods.size.toString(),
                                    iconName = "clock",
                                    seriesSlot = "series-02",
                                    modifier = Modifier.weight(1f),
                                )
                                SensorChipCard(
                                    label = "Avg Drain/hr",
                                    value = avgDrainPerHr?.let { "${"%.2f".format(it)}%/h" } ?: "—",
                                    iconName = "trending-down",
                                    seriesSlot = "series-06",
                                    valueColorOverride = drainToneColor,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SensorChipCard(
                                    label = "Energy Lost",
                                    value = UnitConverter.formatEnergy(totalLostKwh),
                                    iconName = "zap",
                                    seriesSlot = "series-01",
                                    modifier = Modifier.weight(1f),
                                )
                                SensorChipCard(
                                    label = "Avg Sleep %",
                                    value = avgSleepPct?.let { "${"%.0f".format(it)}%" } ?: "—",
                                    iconName = "moon",
                                    seriesSlot = "series-03",
                                    valueColorOverride = sleepToneColor,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    // Phantom drain trend chart
                    if (ui.periods.isNotEmpty()) {
                        item(key = "chart") {
                            ExpressiveCard {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ExpressiveSectionHeader(title = "Idle Drain Rate Trend", subtitle = "Last 30 days")
                                    RichTimeSeriesChart(
                                        series = drainTrendSeries,
                                        height = 180.dp,
                                    )
                                }
                            }
                        }
                    }

                    // Filter row
                    item(key = "filter") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = ui.searchQuery,
                                onValueChange = viewModel::updateSearch,
                                placeholder = { Text("Search idle periods") },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                trailingIcon = if (ui.searchQuery.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { viewModel.updateSearch("") }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                                        }
                                    }
                                } else null,
                                singleLine = true,
                                shape = RoundedCornerShape(999.dp),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                modifier = Modifier.weight(1f),
                            )
                            FilterChip(
                                selected = ui.includeExcluded,
                                onClick = { vehicle?.id?.let { viewModel.load(it, !ui.includeExcluded) } },
                                label = { Text("Excluded") },
                            )
                        }
                    }

                    if (!ui.loading && ui.error == null && filtered.isEmpty()) {
                        item(key = "empty") {
                            ExpressiveEmptyState(
                                icon = Icons.Rounded.Bedtime,
                                title = "No idle drain periods",
                                message = if (ui.searchQuery.isBlank()) {
                                    "Idle drain sessions appear once your Rivian has been parked for an extended period."
                                } else {
                                    "No idle periods match \"${ui.searchQuery}\"."
                                },
                            )
                        }
                    }

                    // Idle drain sessions list with semantic status colors
                    items(filtered, key = { it.id ?: it.startedAt }) { p ->
                        val rate = p.drainPctPerHour
                        val rateColor = when {
                            rate == null -> MaterialTheme.colorScheme.onSurfaceVariant
                            rate <= 0.15 -> tokens.statusPositive
                            rate <= 0.40 -> tokens.statusWarning
                            else -> tokens.statusDanger
                        }
                        val sleepColor = when {
                            p.sleepSharePct == null -> MaterialTheme.colorScheme.onSurfaceVariant
                            p.sleepSharePct!! >= 80.0 -> tokens.statusPositive
                            p.sleepSharePct!! >= 50.0 -> tokens.statusWarning
                            else -> tokens.statusDanger
                        }
                        ExpressiveCard {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = p.startedAt.take(16).replace("T", " "),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (p.reducedRange) {
                                            Icon(Icons.Rounded.AcUnit, contentDescription = "Reduced range", tint = tokens.statusInfo, modifier = Modifier.size(16.dp))
                                        }
                                        Text(
                                            text = "${"%.1f".format(p.durationHours ?: 0.0)}h",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        text = "SoC ${p.socStart?.let { "%.0f%%".format(it) } ?: "—"} → ${p.socEnd?.let { "%.0f%%".format(it) } ?: "—"} (${p.socLostPct?.let { "%.1f%%".format(it) } ?: "—"})",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Text(
                                        text = "${rate?.let { "%.2f%%/h".format(it) } ?: "—"} · ${p.avgPowerW?.let { "%.0f W".format(it) } ?: "—"}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = rateColor,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "Sleep ${p.sleepSharePct?.let { "%.0f%%".format(it) } ?: "—"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = sleepColor,
                                    )
                                    Text(
                                        text = "· Lost ${UnitConverter.formatEnergy(p.energyDrainedKwh)} · Range ${UnitConverter.formatDistance(p.rangeLostMi, units)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Non-layout-shifting top progress bar
            if (ui.loading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                )
            }
        }
    }

    if (embedded) {
        body(PaddingValues(0.dp))
    } else {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    title = { Text("Phantom Drain") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                )
            },
        ) { padding ->
            body(padding)
        }
    }
}
