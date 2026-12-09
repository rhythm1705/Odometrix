package app.riviamigo.feature.ownership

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
    val isRefreshing: Boolean = false,
    val loadedVehicleId: String? = null,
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

    fun load(vehicleId: String, isRefresh: Boolean = false) {
        viewModelScope.launch {
            val vehicleChanged = _ui.value.loadedVehicleId != null && _ui.value.loadedVehicleId != vehicleId
            _ui.update { cur ->
                cur.copy(
                    loading = !isRefresh,
                    isRefreshing = isRefresh,
                    data = if (vehicleChanged) null else cur.data,
                    error = null,
                )
            }
            telemetryRepo.getOwnership(vehicleId).fold(
                onSuccess = { res ->
                    _ui.update {
                        it.copy(
                            loading = false,
                            isRefreshing = false,
                            loadedVehicleId = vehicleId,
                            data = res,
                            error = null,
                        )
                    }
                },
                onFailure = { e ->
                    _ui.update {
                        it.copy(
                            loading = false,
                            isRefreshing = false,
                            error = e.message ?: "Unable to load ownership data.",
                        )
                    }
                },
            )
        }
    }

    fun setHorizon(horizon: String) = _ui.update { it.copy(horizon = horizon) }
    fun setShowNetOfResale(net: Boolean) = _ui.update { it.copy(showNetOfResale = net) }
}

/**
 * Native Material 3 Expressive Ownership / TCO screen.
 * Supports both precomputed breakdown/timeline payloads and live backend `settings` + `usage` payloads.
 */
@Composable
fun OwnershipScreen(
    viewModel: OwnershipViewModel,
    onOpenOwnershipSettings: () -> Unit,
    showTitle: Boolean = false,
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
    val months = data?.usage?.months.orEmpty()
    val totalTrackedMiles = remember(months) { months.sumOf { it.miles } }
    val totalChargedKwh = remember(months) { months.sumOf { it.chargedKwh } }
    val totalChargingCost = remember(months) { months.sumOf { it.chargingCostUsd } }
    val purchasePrice = data?.resolvedPurchasePrice
    val resaleValue = data?.resolvedResaleValue
    val insuranceMonthly = data?.settings?.insuranceMonthlyUsd ?: ((data?.annualInsuranceUsd ?: 2400.0) / 12.0)
    val trackedMonthsCount = months.size.coerceAtLeast(1)
    val estimatedInsurance = insuranceMonthly * trackedMonthsCount
    val estimatedDepreciation = if (purchasePrice != null && resaleValue != null) {
        (purchasePrice - resaleValue).coerceAtLeast(0.0)
    } else {
        0.0
    }
    val computedTotalSpent = (purchasePrice ?: 0.0) + totalChargingCost + estimatedInsurance
    val computedNetCost = estimatedDepreciation + totalChargingCost + estimatedInsurance
    val computedNetPerMile = if (totalTrackedMiles > 1.0) computedNetCost / totalTrackedMiles else null

    val primaryBreakdown = data?.breakdowns?.firstOrNull()
    val sortedBreakdowns = remember(data?.breakdowns) {
        data?.breakdowns.orEmpty().sortedBy { it.netCostUsd }
    }
    val rankIndex = remember(sortedBreakdowns, primaryBreakdown) {
        if (primaryBreakdown == null) null else sortedBreakdowns.indexOfFirst { it.vehicleId == primaryBreakdown.vehicleId } + 1
    }

    ExpressivePullToRefreshBox(
        isRefreshing = ui.isRefreshing,
        onRefresh = { vehicle?.id?.let { viewModel.load(it, isRefresh = true) } },
        modifier = Modifier.fillMaxSize(),
    ) {
    if (ui.loading && ui.data == null) {
        ExpressiveLoadingSkeleton(
            showHeroCard = false,
            cardCount = 3,
            loadingLabel = "Loading ownership data…",
            modifier = Modifier.fillMaxSize(),
        )
    } else {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showTitle) {
                    Text("Ownership (TCO)", style = MaterialTheme.typography.headlineMedium)
                } else {
                    Text("Total Cost of Ownership", style = MaterialTheme.typography.titleMedium)
                }
                FilledTonalButton(onClick = onOpenOwnershipSettings) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Configure")
                }
            }
        }

        if (ui.error != null) {
            item(key = "error") {
                ExpressiveErrorCard(
                    title = "Couldn't load ownership summary",
                    message = ui.error ?: "Check your server connection and try again.",
                    onRetry = { vehicle?.id?.let { viewModel.load(it) } },
                )
            }
        }

        if (data != null && !data.isEffectivelyConfigured) {
            item(key = "unconfigured") {
                ExpressiveEmptyState(
                    icon = Icons.Rounded.AccountBalanceWallet,
                    title = "Configure Purchase Price",
                    message = "Enter your vehicle purchase price, insurance, and resale estimate in Ownership settings to unlock TCO projections and monthly cost tracking.",
                    actionLabel = "Open Ownership Settings",
                    onAction = onOpenOwnershipSettings,
                )
            }
        } else if (data != null) {
            // Horizon toggle
            item(key = "horizon") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("to_date" to "To Date", "project" to "Project (${data.resolvedProjectionYears}y)").forEachIndexed { idx, (k, l) ->
                        SegmentedButton(
                            selected = ui.horizon == k,
                            onClick = { viewModel.setHorizon(k) },
                            shape = SegmentedButtonDefaults.itemShape(idx, 2),
                        ) { Text(l) }
                    }
                }
            }

            // KPI grid (uses precomputed breakdowns if present, else live settings + usage)
            item(key = "kpis") {
                val totalSpent = primaryBreakdown?.totalSpentUsd ?: computedTotalSpent
                val netCost = primaryBreakdown?.netCostUsd ?: computedNetCost
                val netPerMi = primaryBreakdown?.netPerMileUsd ?: computedNetPerMile
                val displayOdo = if (ui.horizon == "project" && data.projectedOdometer > 0.0) {
                    data.projectedOdometer
                } else {
                    data.resolvedOdometer
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SensorChipCard(
                            label = if (purchasePrice != null) "Total Spent" else "Charging Spend",
                            value = UnitConverter.formatCurrency(if (purchasePrice != null || primaryBreakdown != null) totalSpent else totalChargingCost),
                            subtitle = if (purchasePrice == null && primaryBreakdown == null) "${UnitConverter.formatEnergy(totalChargedKwh)} charged" else null,
                            iconName = "dollar-sign",
                            accentBorder = true,
                            modifier = Modifier.weight(1f),
                        )
                        SensorChipCard(
                            label = "Net Cost",
                            value = UnitConverter.formatCurrency(netCost),
                            subtitle = if (estimatedDepreciation > 0.0) "Dep ${UnitConverter.formatCurrency(estimatedDepreciation)}" else null,
                            iconName = "wallet",
                            seriesSlot = "series-03",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SensorChipCard(
                            label = if (units.distanceUnit == "kilometers") "Net / km" else "Net / mi",
                            value = netPerMi?.let {
                                val v = if (units.distanceUnit == "kilometers") it / UnitConverter.MILES_TO_KM else it
                                UnitConverter.formatCurrency(v)
                            } ?: "—",
                            subtitle = if (totalTrackedMiles > 0.0) "${UnitConverter.formatDistance(totalTrackedMiles, units, 0)} tracked" else null,
                            iconName = "route",
                            modifier = Modifier.weight(1f),
                        )
                        val rankColor = when {
                            rankIndex == null || sortedBreakdowns.isEmpty() -> null
                            rankIndex == 1 -> tokens.statusPositive
                            rankIndex == sortedBreakdowns.size -> tokens.statusWarning
                            else -> tokens.statusInfo
                        }
                        SensorChipCard(
                            label = if (rankIndex != null && sortedBreakdowns.isNotEmpty()) "Rank" else "Odometer",
                            value = if (rankIndex != null && sortedBreakdowns.isNotEmpty()) {
                                "#$rankIndex of ${sortedBreakdowns.size}"
                            } else {
                                UnitConverter.formatDistance(displayOdo.takeIf { it > 0.0 }, units, 0)
                            },
                            subtitle = if (rankIndex != null) UnitConverter.formatDistance(displayOdo.takeIf { it > 0.0 }, units, 0) else "${months.size} mo history",
                            iconName = "bar-chart",
                            seriesSlot = "series-04",
                            valueColorOverride = rankColor,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Cost Timeline Chart Card (when timeline points exist)
            if (data.timeline.isNotEmpty()) {
                item(key = "timeline") {
                    ExpressiveCard {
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
            }

            // Precomputed Comparison Breakdown OR Live Monthly Usage Breakdown
            if (sortedBreakdowns.isNotEmpty()) {
                item(key = "breakdowns") {
                    ExpressiveCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Cost Breakdown (Cheapest First)", style = MaterialTheme.typography.titleMedium)
                            val maxNet = (sortedBreakdowns.maxOfOrNull { it.netCostUsd } ?: 1.0).coerceAtLeast(1.0)
                            sortedBreakdowns.forEach { row ->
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
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (months.isNotEmpty()) {
                item(key = "monthly-usage") {
                    ExpressiveCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ExpressiveSectionHeader(
                                title = "Monthly Energy & Driving",
                                subtitle = listOfNotNull(
                                    data.usage?.trackedFrom?.take(10),
                                    data.usage?.trackedTo?.take(10),
                                ).joinToString(" → ").ifBlank { null },
                            )
                            months.takeLast(12).reversed().forEachIndexed { idx, month ->
                                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(month.month, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${UnitConverter.formatDistance(month.miles, units, 0)} · ${UnitConverter.formatEnergy(month.chargedKwh)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        UnitConverter.formatCurrency(month.chargingCostUsd),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (month.chargingCostUsd <= 0.0) tokens.statusPositive else tokens.accent,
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
    NonShiftingTopProgressBar(
        visible = ui.loading && ui.data != null && !ui.isRefreshing,
        modifier = Modifier.align(Alignment.TopCenter),
    )
    }
}
