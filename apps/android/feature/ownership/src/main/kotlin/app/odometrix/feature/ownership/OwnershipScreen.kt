package app.odometrix.feature.ownership

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.odometrix.core.charts.CostTimelineChart
import app.odometrix.core.data.OdometrixSessionRepository
import app.odometrix.core.data.TelemetryRepository
import app.odometrix.core.designsystem.ExpressiveCard
import app.odometrix.core.designsystem.ExpressiveEmptyState
import app.odometrix.core.designsystem.ExpressiveErrorCard
import app.odometrix.core.designsystem.ExpressiveIconBadge
import app.odometrix.core.designsystem.ExpressiveLoadingIndicator
import app.odometrix.core.designsystem.ExpressiveLoadingSkeleton
import app.odometrix.core.designsystem.ExpressivePullToRefreshBox
import app.odometrix.core.designsystem.ExpressiveSectionHeader
import app.odometrix.core.designsystem.NonShiftingTopProgressBar
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.designsystem.SensorChipCard
import app.odometrix.core.designsystem.rememberAppHaptics
import app.odometrix.core.model.OwnershipResponse
import app.odometrix.core.model.UnitConverter
import app.odometrix.core.model.UnitPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class OwnershipUiState(
    val loading: Boolean = false,
    val isRefreshing: Boolean = false,
    val loadedAtMs: Long = 0L,
    val loadedVehicleId: String? = null,
    val data: OwnershipResponse? = null,
    val horizon: String = "to_date", // to_date | project
    val showNetOfResale: Boolean = true,
    val error: String? = null,
)

@HiltViewModel
class OwnershipViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: OdometrixSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(OwnershipUiState())
    val ui: StateFlow<OwnershipUiState> = _ui.asStateFlow()
    val sessionState = sessionRepo.state

    fun load(vehicleId: String, isRefresh: Boolean = false) {
        val cur = _ui.value
        val sameVehicle = cur.loadedVehicleId == vehicleId && cur.data != null
        if (!isRefresh && sameVehicle && (System.currentTimeMillis() - cur.loadedAtMs) <= TelemetryRepository.FRESHNESS_MS) {
            return
        }
        viewModelScope.launch {
            val vehicleChanged = cur.loadedVehicleId != null && cur.loadedVehicleId != vehicleId
            _ui.update { state ->
                state.copy(
                    loading = !sameVehicle && !isRefresh,
                    isRefreshing = isRefresh,
                    data = if (vehicleChanged) null else state.data,
                    error = null,
                )
            }
            telemetryRepo.getOwnership(vehicleId, forceRefresh = isRefresh).fold(
                onSuccess = { res ->
                    _ui.update {
                        it.copy(
                            loading = false,
                            isRefreshing = false,
                            loadedAtMs = System.currentTimeMillis(),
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
 * Reusable [LazyListScope] section for Total Cost of Ownership (TCO).
 * When [embedded] is `true`, the horizon toggle can be controlled from the page's Filter FAB
 * sheet ([showInlineHorizonToggle] = `false`) and the header uses a clean section rhythm.
 */
fun LazyListScope.ownershipSectionItems(
    ui: OwnershipUiState,
    units: UnitPreferences,
    onOpenOwnershipSettings: () -> Unit,
    onSelectHorizon: (String) -> Unit,
    onToggleNetOfResale: () -> Unit,
    onRetry: () -> Unit,
    showTitle: Boolean = false,
    embedded: Boolean = false,
    showInlineHorizonToggle: Boolean = !embedded,
) {
    val data = ui.data
    val months = data?.usage?.months.orEmpty()
    val totalTrackedMiles = months.sumOf { it.miles }
    val totalChargedKwh = months.sumOf { it.chargedKwh }
    val totalChargingCost = months.sumOf { it.chargingCostUsd }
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
    val sortedBreakdowns = data?.breakdowns.orEmpty().sortedBy { it.netCostUsd }
    val rankIndex = if (primaryBreakdown == null) null else sortedBreakdowns.indexOfFirst { it.vehicleId == primaryBreakdown.vehicleId } + 1

    item(key = "ownership-header") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (embedded) 6.dp else 0.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showTitle) {
                Text("Ownership (TCO)", style = MaterialTheme.typography.headlineMedium)
            } else {
                ExpressiveSectionHeader(
                    title = "Total Cost of Ownership",
                    subtitle = if (ui.horizon == "project" && data != null) {
                        "Projected (${data.resolvedProjectionYears}y)"
                    } else {
                        "To date"
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            FilledTonalButton(onClick = onOpenOwnershipSettings) {
                Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Configure")
            }
        }
    }

    if (ui.error != null) {
        item(key = "ownership-error") {
            ExpressiveErrorCard(
                title = "Couldn't load ownership summary",
                message = ui.error,
                onRetry = onRetry,
            )
        }
    }

    if (ui.loading && data == null && embedded) {
        item(key = "ownership-loading") {
            ExpressiveCard {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ExpressiveLoadingIndicator(compact = true, delayed = false)
                }
            }
        }
        return
    }

    if (data != null && !data.isEffectivelyConfigured) {
        item(key = "ownership-unconfigured") {
            ExpressiveEmptyState(
                icon = Icons.Rounded.AccountBalanceWallet,
                title = "Configure Purchase Price",
                message = "Enter your vehicle purchase price, insurance, and resale estimate in Ownership settings to unlock TCO projections and monthly cost tracking.",
                actionLabel = "Open Ownership Settings",
                onAction = onOpenOwnershipSettings,
            )
        }
    } else if (data != null) {
        if (showInlineHorizonToggle) {
            item(key = "ownership-horizon") {
                val haptics = rememberAppHaptics()
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("to_date" to "To Date", "project" to "Project (${data.resolvedProjectionYears}y)").forEachIndexed { idx, (k, l) ->
                        SegmentedButton(
                            selected = ui.horizon == k,
                            onClick = {
                                haptics.toggle(true)
                                onSelectHorizon(k)
                            },
                            shape = SegmentedButtonDefaults.itemShape(idx, 2),
                        ) { Text(l) }
                    }
                }
            }
        }

        // KPI grid (uses precomputed breakdowns if present, else live settings + usage)
        item(key = "ownership-kpis") {
            val tokens = OdometrixTheme.tokens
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
                        } ?: UnitConverter.NO_DATA,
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
                        label = if (rankIndex != null && sortedBreakdowns.isNotEmpty()) "Rank" else if (ui.horizon == "project") "Projected Odo" else "Tracked Months",
                        value = when {
                            rankIndex != null && sortedBreakdowns.isNotEmpty() -> "#$rankIndex of ${sortedBreakdowns.size}"
                            ui.horizon == "project" -> UnitConverter.formatDistance(displayOdo.takeIf { it > 0.0 }, units, 0)
                            else -> "${months.size} mo"
                        },
                        subtitle = when {
                            rankIndex != null -> UnitConverter.formatDistance(displayOdo.takeIf { it > 0.0 }, units, 0)
                            ui.horizon == "project" -> "${data.resolvedProjectionYears}y estimate"
                            else -> UnitConverter.formatEnergy(totalChargedKwh) + " charged"
                        },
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
            item(key = "ownership-timeline") {
                val haptics = rememberAppHaptics()
                ExpressiveCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ExpressiveSectionHeader(
                            title = "Cost Timeline",
                            leading = {
                                ExpressiveIconBadge(
                                    icon = Icons.AutoMirrored.Rounded.ShowChart,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            },
                            trailing = {
                                FilterChip(
                                    selected = ui.showNetOfResale,
                                    onClick = {
                                        haptics.toggle(!ui.showNetOfResale)
                                        onToggleNetOfResale()
                                    },
                                    label = { Text(if (ui.showNetOfResale) "Net of resale" else "Money spent") },
                                )
                            },
                        )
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
            item(key = "ownership-breakdowns") {
                val tokens = OdometrixTheme.tokens
                ExpressiveCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ExpressiveSectionHeader(
                            title = "Cost Breakdown (Cheapest First)",
                            leading = {
                                ExpressiveIconBadge(
                                    icon = Icons.Rounded.AccountBalanceWallet,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            },
                        )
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
                                        .fillMaxWidth(
                                            (row.netCostUsd / maxNet).toFloat().coerceIn(0.15f, 1f)
                                        )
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
                                        if (w > 0.01f) Box(Modifier
                                            .weight(w)
                                            .fillMaxHeight()
                                            .background(col))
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
            item(key = "ownership-monthly-usage") {
                val tokens = OdometrixTheme.tokens
                ExpressiveCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ExpressiveSectionHeader(
                            title = "Monthly Energy & Driving",
                            subtitle = listOfNotNull(
                                UnitConverter.formatHumanDate(data.usage?.trackedFrom, includeYear = true).takeIf { it != UnitConverter.NO_DATA },
                                UnitConverter.formatHumanDate(data.usage?.trackedTo, includeYear = true).takeIf { it != UnitConverter.NO_DATA },
                            ).joinToString(" → ").ifBlank { null },
                            leading = {
                                ExpressiveIconBadge(
                                    icon = Icons.Rounded.CalendarMonth,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            },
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

/**
 * Native Material 3 Expressive Ownership / TCO screen (standalone route).
 */
@Composable
fun OwnershipScreen(
    viewModel: OwnershipViewModel,
    onOpenOwnershipSettings: () -> Unit,
    showTitle: Boolean = false,
) {
    val ui by viewModel.ui.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val vehicle = session.selectedVehicle
    val units = session.preferences.units

    LaunchedEffect(vehicle?.id) {
        vehicle?.id?.let { viewModel.load(it) }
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
                ownershipSectionItems(
                    ui = ui,
                    units = units,
                    onOpenOwnershipSettings = onOpenOwnershipSettings,
                    onSelectHorizon = viewModel::setHorizon,
                    onToggleNetOfResale = { viewModel.setShowNetOfResale(!ui.showNetOfResale) },
                    onRetry = { vehicle?.id?.let { viewModel.load(it) } },
                    showTitle = showTitle,
                    embedded = false,
                )
            }
        }
        NonShiftingTopProgressBar(
            visible = ui.loading && ui.data != null && !ui.isRefreshing,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}
