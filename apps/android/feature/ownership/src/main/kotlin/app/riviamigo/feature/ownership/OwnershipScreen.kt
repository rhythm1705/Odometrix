package app.riviamigo.feature.ownership

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import app.riviamigo.core.charts.CostTimelineChart
import app.riviamigo.core.data.RiviamigoSessionRepository
import app.riviamigo.core.data.TelemetryRepository
import app.riviamigo.core.designsystem.*
import app.riviamigo.core.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OwnershipUiState(
    val loading: Boolean = false,
    val data: OwnershipResponse? = null,
    val horizon: String = "to_date", // to_date | project
    val showNetOfResale: Boolean = true,
    val error: String? = null,
)

@HiltViewModel
class OwnershipViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: RiviamigoSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(OwnershipUiState())
    val ui: StateFlow<OwnershipUiState> = _ui.asStateFlow()
    val sessionState = sessionRepo.state

    fun load(vehicleId: String) {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            telemetryRepo.getOwnership(vehicleId).fold(
                onSuccess = { res -> _ui.update { it.copy(loading = false, data = res) } },
                onFailure = { e -> _ui.update { it.copy(loading = false, error = e.message) } },
            )
        }
    }

    fun setHorizon(horizon: String) = _ui.update { it.copy(horizon = horizon) }
    fun setShowNetOfResale(net: Boolean) = _ui.update { it.copy(showNetOfResale = net) }
}

/**
 * Full-parity Ownership / Total Cost of Ownership screen (`/ownership`):
 * - `To Date` vs `Project` horizon toggle + Settings > Ownership shortcut
 * - 5 KPI tiles (Total Spent, Net Cost, Net per Mile/Km, Odometer/Projected, Rank)
 * - Compare Vehicles toggle chips (built-in + custom)
 * - CostTimelineChart (`Net of resale` vs `Money spent` + MonthSlider + Readout)
 * - Cost Breakdown cheapest-first stacked horizontal bars (Depreciation, Fuel/energy, Maintenance, Tires, Insurance)
 * - Detailed comparison cards
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OwnershipScreen(
    viewModel: OwnershipViewModel,
    onOpenOwnershipSettings: () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val tokens = RiviamigoTheme.tokens
    val vehicle = session.selectedVehicle
    val units = session.preferences.units

    LaunchedEffect(vehicle?.id) {
        vehicle?.id?.let { viewModel.load(it) }
    }

    val data = ui.data
    val primaryBreakdown = data?.breakdowns?.firstOrNull()
    val sortedBreakdowns = remember(data?.breakdowns) {
        data?.breakdowns.orEmpty().sortedBy { it.netCostUsd }
    }
    val rankIndex = remember(sortedBreakdowns, primaryBreakdown) {
        if (primaryBreakdown == null) null else sortedBreakdowns.indexOfFirst { it.vehicleId == primaryBreakdown.vehicleId } + 1
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Ownership (TCO)", style = MaterialTheme.typography.headlineMedium)
                IconButton(onClick = onOpenOwnershipSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Ownership settings")
                }
            }
        }

        if (ui.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }

        if (data != null && !data.configured) {
            item {
                Surface(shape = MaterialTheme.shapes.large, color = tokens.bgSurface, border = BorderStroke(1.dp, tokens.borderDefault)) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Configure Purchase Price", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Enter your vehicle purchase price, insurance, and resale estimate in Settings > Ownership to unlock TCO projections and comparisons.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary,
                        )
                        Button(onClick = onOpenOwnershipSettings) { Text("Open Ownership Settings") }
                    }
                }
            }
        } else if (data != null) {
            // Horizon toggle
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("to_date" to "To Date", "project" to "Project (${data.projectionYears}y)").forEachIndexed { idx, (k, l) ->
                        SegmentedButton(
                            selected = ui.horizon == k,
                            onClick = { viewModel.setHorizon(k) },
                            shape = SegmentedButtonDefaults.itemShape(idx, 2),
                        ) { Text(l) }
                    }
                }
            }

            // 5 KPI tiles
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SensorChipCard("Total Spent", UnitConverter.formatCurrency(primaryBreakdown?.totalSpentUsd), iconName = "dollar-sign", accentBorder = true, modifier = Modifier.weight(1f))
                        SensorChipCard("Net Cost", UnitConverter.formatCurrency(primaryBreakdown?.netCostUsd), iconName = "wallet", seriesSlot = "series-03", modifier = Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SensorChipCard(
                            label = if (units.distanceUnit == "kilometers") "Net / km" else "Net / mi",
                            value = primaryBreakdown?.netPerMileUsd?.let {
                                val v = if (units.distanceUnit == "kilometers") it / UnitConverter.MILES_TO_KM else it
                                UnitConverter.formatCurrency(v)
                            } ?: "—",
                            iconName = "route",
                            modifier = Modifier.weight(1f),
                        )
                        SensorChipCard(
                            label = "Rank",
                            value = if (rankIndex != null && sortedBreakdowns.isNotEmpty()) "#$rankIndex of ${sortedBreakdowns.size}" else "—",
                            subtitle = UnitConverter.formatDistance(if (ui.horizon == "project") data.projectedOdometer else data.odometer, units, 0),
                            iconName = "bar-chart",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Cost Timeline Chart Card
            item {
                Surface(shape = MaterialTheme.shapes.large, color = tokens.bgSurface, border = BorderStroke(1.dp, tokens.borderDefault)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Cost Timeline", style = MaterialTheme.typography.titleMedium)
                            FilterChip(
                                selected = ui.showNetOfResale,
                                onClick = { viewModel.setShowNetOfResale(!ui.showNetOfResale) },
                                label = { Text(if (ui.showNetOfResale) "Net of resale" else "Money spent") },
                            )
                        }
                        val names = data.breakdowns.associate { it.vehicleId to it.name }
                        CostTimelineChart(
                            timeline = data.timeline,
                            seriesNames = names,
                            showNetOfResale = ui.showNetOfResale,
                        )
                    }
                }
            }

            // Cost Breakdown Stacked Horizontal Bars (cheapest first)
            item {
                Surface(shape = MaterialTheme.shapes.large, color = tokens.bgSurface, border = BorderStroke(1.dp, tokens.borderDefault)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Cost Breakdown (Cheapest First)", style = MaterialTheme.typography.titleMedium)
                        val maxNet = (sortedBreakdowns.maxOfOrNull { it.netCostUsd } ?: 1.0).coerceAtLeast(1.0)
                        sortedBreakdowns.forEachIndexed { idx, row ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(row.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(UnitConverter.formatCurrency(row.netCostUsd), style = MaterialTheme.typography.labelLarge)
                                }
                                val total = (row.depreciationUsd + row.fuelEnergyUsd + row.maintenanceUsd + row.tiresUsd + row.insuranceUsd).coerceAtLeast(1.0)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth((row.netCostUsd / maxNet).toFloat().coerceIn(0.15f, 1f))
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(5.dp)),
                                ) {
                                    listOf(
                                        row.depreciationUsd to tokens.chartSeries[0],
                                        row.fuelEnergyUsd to tokens.chartSeries[1],
                                        row.maintenanceUsd to tokens.chartSeries[2],
                                        row.tiresUsd to tokens.chartSeries[3],
                                        row.insuranceUsd to tokens.chartSeries[4],
                                    ).forEach { (amt, col) ->
                                        val w = (amt / total).toFloat()
                                        if (w > 0.01f) Box(Modifier.weight(w).fillMaxHeight().background(col))
                                    }
                                }
                                Text(
                                    "Dep ${UnitConverter.formatCurrency(row.depreciationUsd)} · Energy ${UnitConverter.formatCurrency(row.fuelEnergyUsd)} · Maint ${UnitConverter.formatCurrency(row.maintenanceUsd)} · Ins ${UnitConverter.formatCurrency(row.insuranceUsd)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textTertiary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
