package app.riviamigo.feature.battery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.clip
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
import javax.inject.Inject

data class PhantomDrainUiState(
    val loading: Boolean = false,
    val periods: List<IdleDrainPeriod> = emptyList(),
    val parkedEnergy: ParkedEnergyResponse? = null,
    val selectedParkedWindow: String = "since_parked",
    val searchQuery: String = "",
    val includeExcluded: Boolean = false,
)

@HiltViewModel
class PhantomDrainViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: RiviamigoSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(PhantomDrainUiState())
    val ui: StateFlow<PhantomDrainUiState> = _ui.asStateFlow()
    val sessionState = sessionRepo.state

    fun load(vehicleId: String, includeExcluded: Boolean = _ui.value.includeExcluded) {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, includeExcluded = includeExcluded) }
            val tf = TimeframeBounds(preset = "30d")
            val drain = telemetryRepo.getIdleDrain(vehicleId, tf, includeExcluded).getOrNull()
            val parked = telemetryRepo.getParkedEnergy(vehicleId, tf).getOrNull()
            _ui.update {
                it.copy(
                    loading = false,
                    periods = drain?.periods.orEmpty(),
                    parkedEnergy = parked,
                )
            }
        }
    }

    fun selectParkedWindow(window: String) {
        _ui.update { it.copy(selectedParkedWindow = window) }
    }

    fun updateSearch(q: String) {
        _ui.update { it.copy(searchQuery = q) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhantomDrainScreen(
    viewModel: PhantomDrainViewModel,
    onBack: () -> Unit,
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

    Scaffold(
        containerColor = tokens.bgPage,
        topBar = {
            TopAppBar(
                title = { Text("Phantom Drain & Parked Energy") },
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
            // Rivian-Reported Parked Energy (Parallax)
            val parkedSamples = ui.parkedEnergy?.samples.orEmpty()
            if (parkedSamples.isNotEmpty()) {
                item(key = "parked-energy") {
                    val sample = parkedSamples.firstOrNull { it.window == ui.selectedParkedWindow }
                        ?: parkedSamples.first()
                    val total = (sample.systemsKwh + sample.safeClimateKwh + sample.safeGearGuardKwh + sample.safeOutletsKwh)
                        .coerceAtLeast(0.001)
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = tokens.bgSurface,
                        border = BorderStroke(1.dp, tokens.borderDefault),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Rivian-Reported Parked Energy", style = MaterialTheme.typography.titleMedium)
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                listOf("since_parked" to "Since parked", "8h" to "8 hours", "24h" to "24 hours").forEachIndexed { idx, (key, label) ->
                                    SegmentedButton(
                                        selected = ui.selectedParkedWindow == key,
                                        onClick = { viewModel.selectParkedWindow(key) },
                                        shape = SegmentedButtonDefaults.itemShape(idx, 3),
                                    ) { Text(label) }
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Total: ${UnitConverter.formatEnergy(sample.totalKwh)}", style = MaterialTheme.typography.labelLarge)
                                Text("Range impact: ${UnitConverter.formatDistance(sample.rangeImpactMiles, units)}", style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
                            }
                            // Stacked category breakdown bar
                            Row(
                                modifier = Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)),
                            ) {
                                listOf(
                                    sample.systemsKwh to tokens.chartSeries[0],
                                    sample.safeClimateKwh to tokens.chartSeries[1],
                                    sample.safeGearGuardKwh to tokens.chartSeries[2],
                                    sample.safeOutletsKwh to tokens.chartSeries[3],
                                ).forEach { (kwh, col) ->
                                    val w = (kwh / total).toFloat()
                                    if (w > 0.01f) {
                                        Box(Modifier.weight(w).fillMaxHeight().background(col))
                                    }
                                }
                            }
                            Text(
                                "Systems ${UnitConverter.formatEnergy(sample.systemsKwh)} · Climate ${UnitConverter.formatEnergy(sample.safeClimateKwh)} · Gear Guard ${UnitConverter.formatEnergy(sample.safeGearGuardKwh)} · Outlets ${UnitConverter.formatEnergy(sample.safeOutletsKwh)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                            )
                        }
                    }
                }
            }

            // 4 Estimate KPI chips
            item(key = "kpis") {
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
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SensorChipCard(
                            label = "Total Energy Lost",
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
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Phantom drain trend chart
            item(key = "chart") {
                Surface(shape = MaterialTheme.shapes.large, color = tokens.bgSurface, border = BorderStroke(1.dp, tokens.borderDefault)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Idle Drain Rate Trend", style = MaterialTheme.typography.titleMedium)
                        RichTimeSeriesChart(
                            series = listOf(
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
                            ),
                            height = 180.dp,
                        )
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
                        placeholder = { Text("Search sessions…") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = ui.includeExcluded,
                        onClick = { vehicle?.id?.let { viewModel.load(it, !ui.includeExcluded) } },
                        label = { Text("Excluded") },
                    )
                }
            }

            // Idle drain sessions list
            items(filtered, key = { it.id ?: it.startedAt }) { p ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = tokens.bgSurface,
                    border = BorderStroke(1.dp, tokens.borderDefault),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(p.startedAt.take(16).replace("T", " "), style = MaterialTheme.typography.labelLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (p.reducedRange) {
                                    Icon(Icons.Rounded.AcUnit, contentDescription = "Reduced range", tint = tokens.statusInfo, modifier = Modifier.size(16.dp))
                                }
                                Text("${"%.1f".format(p.durationHours ?: 0.0)}h", style = MaterialTheme.typography.labelSmall, color = tokens.textSecondary)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "SoC ${p.socStart?.let { "%.0f%%".format(it) } ?: "—"} → ${p.socEnd?.let { "%.0f%%".format(it) } ?: "—"} (${p.socLostPct?.let { "%.1f%%".format(it) } ?: "—"})",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                "${p.drainPctPerHour?.let { "%.2f%%/h".format(it) } ?: "—"} · ${p.avgPowerW?.let { "%.0f W".format(it) } ?: "—"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.accent,
                            )
                        }
                        Text(
                            "Sleep ${p.sleepSharePct?.let { "%.0f%%".format(it) } ?: "—"} · Lost ${UnitConverter.formatEnergy(p.energyDrainedKwh)} · Range ${UnitConverter.formatDistance(p.rangeLostMi, units)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textTertiary,
                        )
                    }
                }
            }
        }
    }
}
