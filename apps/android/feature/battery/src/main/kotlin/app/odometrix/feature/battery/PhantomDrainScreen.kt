package app.odometrix.feature.battery

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.odometrix.core.charts.ChartSample
import app.odometrix.core.charts.ChartSeriesData
import app.odometrix.core.charts.RichTimeSeriesChart
import app.odometrix.core.charts.SeriesMark
import app.odometrix.core.data.OdometrixSessionRepository
import app.odometrix.core.data.TelemetryRepository
import app.odometrix.core.data.TimeframeBounds
import app.odometrix.core.designsystem.ExpressiveCard
import app.odometrix.core.designsystem.ExpressiveIconBadge
import app.odometrix.core.designsystem.ExpressiveDateFastScroller
import app.odometrix.core.designsystem.ExpressiveEmptyState
import app.odometrix.core.designsystem.ExpressiveErrorCard
import app.odometrix.core.designsystem.ExpressiveLoadingIndicator
import app.odometrix.core.designsystem.ExpressivePullToRefreshBox
import app.odometrix.core.designsystem.ExpressiveSectionHeader
import app.odometrix.core.designsystem.FastScrollEntry
import app.odometrix.core.designsystem.NonShiftingTopProgressBar
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.designsystem.SensorChipCard
import app.odometrix.core.designsystem.formatFastScrollDateLabel
import app.odometrix.core.designsystem.rememberAppHaptics
import app.odometrix.core.model.IdleDrainPeriod
import app.odometrix.core.model.IdleDrainResponse
import app.odometrix.core.model.ParkedEnergyResponse
import app.odometrix.core.model.ParkedEnergySample
import app.odometrix.core.model.UnitConverter
import app.odometrix.core.model.UnitPreferences
import app.odometrix.core.model.humanizeTelemetry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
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
    if (minutes == null || !minutes.isFinite()) return UnitConverter.NO_DATA
    val total = minutes.toInt().coerceAtLeast(0)
    val h = total / 60
    val m = total % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        else -> "${m}m"
    }
}

private fun formatDurationHours(hours: Double?): String {
    if (hours == null || !hours.isFinite()) return UnitConverter.NO_DATA
    return formatDurationMinutes(hours * 60.0)
}

fun filterIdleDrainPeriods(
    periods: List<IdleDrainPeriod>,
    searchQuery: String,
): List<IdleDrainPeriod> {
    if (searchQuery.isBlank()) return periods
    return periods.filter { p ->
        p.startedAt.contains(searchQuery, true) ||
            UnitConverter.formatHumanDateTime(p.startedAt).contains(searchQuery, true) ||
            p.validationReason?.humanizeTelemetry("").orEmpty().contains(searchQuery, true) ||
            p.validationStatus?.humanizeTelemetry("").orEmpty().contains(searchQuery, true)
    }
}

fun buildIdleDrainFastScrollEntries(
    periods: List<IdleDrainPeriod>,
    searchQuery: String = "",
): List<FastScrollEntry> = filterIdleDrainPeriods(periods, searchQuery).map { p ->
    FastScrollEntry(
        itemKey = "phantom-${p.id ?: p.startedAt}",
        dateLabel = formatFastScrollDateLabel(p.startedAt),
    )
}

@Immutable
data class PhantomDrainUiState(
    val loading: Boolean = false,
    val isRefreshing: Boolean = false,
    val loadedAtMs: Long = 0L,
    val loadedVehicleId: String? = null,
    val loadedIncludeExcluded: Boolean = false,
    val loadedPreset: String? = null,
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
    val sessionRepo: OdometrixSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(PhantomDrainUiState())
    val ui: StateFlow<PhantomDrainUiState> = _ui.asStateFlow()
    val sessionState = sessionRepo.state

    fun load(
        vehicleId: String,
        includeExcluded: Boolean = _ui.value.includeExcluded,
        preset: String = "30d",
        userRefresh: Boolean = false,
    ) {
        var cur = _ui.value
        if (cur.periods.isEmpty() && cur.parkedEnergy == null && !includeExcluded) {
            val p = preset.trim().lowercase()
            val cachedDrain = telemetryRepo.peekCached<IdleDrainResponse>("idle_drain:$vehicleId:$p:false")
            val cachedParked = telemetryRepo.peekCached<ParkedEnergyResponse>("parked_energy:$vehicleId:$p")
            if (cachedDrain != null || cachedParked != null) {
                val samples = cachedParked?.samples.orEmpty()
                _ui.update { state ->
                    state.copy(
                        loading = false,
                        loadedAtMs = 1L,
                        loadedVehicleId = vehicleId,
                        loadedIncludeExcluded = false,
                        loadedPreset = preset,
                        periods = cachedDrain?.periods ?: state.periods,
                        parkedEnergy = cachedParked ?: state.parkedEnergy,
                        selectedParkedWindow = if (!state.userPickedWindow && samples.isNotEmpty()) {
                            chooseDefaultParkedWindow(samples)
                        } else {
                            state.selectedParkedWindow
                        },
                    )
                }
                cur = _ui.value
            }
        }
        val sameKey = cur.loadedVehicleId == vehicleId &&
            cur.loadedIncludeExcluded == includeExcluded &&
            cur.loadedPreset == preset &&
            cur.loadedAtMs > 1L
        if (!userRefresh && sameKey && (System.currentTimeMillis() - cur.loadedAtMs) <= TelemetryRepository.FRESHNESS_MS) {
            return
        }
        viewModelScope.launch {
            val switchingVehicle = cur.loadedVehicleId != null && cur.loadedVehicleId != vehicleId
            _ui.update {
                it.copy(
                    loading = !sameKey && !userRefresh && it.periods.isEmpty() && it.parkedEnergy == null,
                    isRefreshing = userRefresh,
                    includeExcluded = includeExcluded,
                    periods = if (switchingVehicle) emptyList() else it.periods,
                    parkedEnergy = if (switchingVehicle) null else it.parkedEnergy,
                    userPickedWindow = if (switchingVehicle) false else it.userPickedWindow,
                    error = null,
                )
            }
            val tf = TimeframeBounds.fromPreset(preset)
            val drainRes = telemetryRepo.getIdleDrain(vehicleId, tf, includeExcluded, forceRefresh = userRefresh)
            val parkedRes = telemetryRepo.getParkedEnergy(vehicleId, tf, forceRefresh = userRefresh)
            val parked = parkedRes.getOrNull()
            val samples = parked?.samples.orEmpty()
            _ui.update { state ->
                val resolvedWindow = when {
                    state.userPickedWindow -> state.selectedParkedWindow
                    samples.isNotEmpty() -> chooseDefaultParkedWindow(samples)
                    else -> state.selectedParkedWindow
                }
                state.copy(
                    loading = false,
                    isRefreshing = false,
                    loadedAtMs = System.currentTimeMillis(),
                    loadedVehicleId = vehicleId,
                    loadedIncludeExcluded = includeExcluded,
                    loadedPreset = preset,
                    periods = drainRes.getOrNull()?.periods ?: state.periods,
                    parkedEnergy = parked ?: state.parkedEnergy,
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

/**
 * Reusable [LazyListScope] section for Phantom Drain & Rivian-Reported Parked Energy.
 *
 * When embedded inside the unified Battery hub, pass `onToggleExcluded = null` so the
 * "Include excluded" toggle lives in the page's Filter FAB bottom sheet instead of inline.
 */
@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.phantomDrainSectionItems(
    ui: PhantomDrainUiState,
    units: UnitPreferences,
    onSelectWindow: (String) -> Unit,
    onUpdateSearch: (String) -> Unit,
    onToggleExcluded: (() -> Unit)? = null,
    onRetry: () -> Unit,
    showSectionHeader: Boolean = false,
) {
    val filtered = filterIdleDrainPeriods(ui.periods, ui.searchQuery)

    val avgDrainPerHr = ui.periods.mapNotNull { it.drainPctPerHour }.takeIf { it.isNotEmpty() }?.average()
    val totalLostKwh = if (ui.periods.any { it.energyDrainedKwh != null }) {
        ui.periods.sumOf { it.energyDrainedKwh ?: 0.0 }
    } else null
    val avgSleepPct = ui.periods.mapNotNull { it.sleepSharePct }.takeIf { it.isNotEmpty() }?.average()

    if (showSectionHeader) {
        item(key = "phantom-section-header") {
            ExpressiveSectionHeader(
                title = "Phantom Drain & Parked Energy",
                subtitle = "${ui.periods.size} idle period${if (ui.periods.size == 1) "" else "s"}",
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }

    if (ui.error != null) {
        item(key = "phantom-error") {
            ExpressiveErrorCard(
                title = "Couldn't load phantom drain data",
                message = ui.error,
                onRetry = onRetry,
            )
        }
    }

    if (ui.loading && ui.periods.isEmpty() && ui.parkedEnergy == null && showSectionHeader) {
        item(key = "phantom-loading") {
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

    // Rivian-Reported Parked Energy (Parallax)
    val parkedSamples = ui.parkedEnergy?.samples.orEmpty()
    if (parkedSamples.isNotEmpty()) {
        item(key = "phantom-parked-energy", contentType = "phantom-parked-energy") {
            val tokens = OdometrixTheme.tokens
            val haptics = rememberAppHaptics()
            val windows = listOf("since_parked" to "Since parked", "8h" to "8 hours", "24h" to "24 hours")
            val sample = parkedSamples.firstOrNull { it.window == ui.selectedParkedWindow }
            ExpressiveCard(emphasized = true) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ExpressiveSectionHeader(
                        title = "Rivian-Reported Parked Energy",
                        subtitle = sample?.let {
                            "Updated ${UnitConverter.formatHumanDateTime(it.sourceAt ?: it.receivedAt)}"
                        } ?: "Vehicle-reported energy use by system",
                        leading = {
                            ExpressiveIconBadge(
                                icon = Icons.Rounded.Bedtime,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        },
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        windows.forEachIndexed { idx, (key, label) ->
                            val hasSample = parkedSamples.any { it.window == key }
                            SegmentedButton(
                                selected = ui.selectedParkedWindow == key,
                                enabled = hasSample,
                                onClick = {
                                    haptics.toggle(true)
                                    onSelectWindow(key)
                                },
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
                        val breakdown = listOf(
                            Triple("Systems", sample.systemsKwh, tokens.accent),
                            Triple("Climate", sample.safeClimateKwh, tokens.statusWarning),
                            Triple("Gear Guard", sample.safeGearGuardKwh, tokens.statusPositive),
                            Triple("Outlets", sample.safeOutletsKwh, tokens.statusInfo),
                        )
                        val total = breakdown.sumOf { it.second }.coerceAtLeast(0.001)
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
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = energyColor,
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text("Duration", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = formatDurationMinutes(sample.durationMinutes),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text("Range impact", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = UnitConverter.formatDistance(sample.rangeImpactMiles, units),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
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
                            breakdown.forEach { (_, kwh, col) ->
                                val w = (kwh / total).toFloat()
                                if (w > 0.01f) {
                                    Box(Modifier
                                        .weight(w)
                                        .fillMaxHeight()
                                        .background(col))
                                }
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            breakdown.forEach { (label, kwh, col) ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(col),
                                    )
                                    Text(
                                        text = "$label ${UnitConverter.formatEnergy(kwh)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 4 Estimate KPI chips with semantic colors
    item(key = "phantom-kpis", contentType = "phantom-kpis") {
        val tokens = OdometrixTheme.tokens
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
                    value = avgDrainPerHr?.let { "${"%.2f".format(it)}%/h" } ?: UnitConverter.NO_DATA,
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
                    value = avgSleepPct?.let { "${"%.0f".format(it)}%" } ?: UnitConverter.NO_DATA,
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
        item(key = "phantom-chart", contentType = "phantom-chart") {
            val tokens = OdometrixTheme.tokens
            val drainTrendSeries = remember(ui.periods, tokens.statusWarning) {
                listOf(
                    ChartSeriesData(
                        id = "drain",
                        label = "Drain %/h",
                        unit = "%/h",
                        color = tokens.statusWarning,
                        samples = ui.periods.mapIndexed { idx, p ->
                            ChartSample(
                                x = idx.toDouble(),
                                y = p.drainPctPerHour,
                                label = UnitConverter.formatHumanDate(p.startedAt),
                            )
                        },
                        mark = SeriesMark.BAR,
                    ),
                )
            }
            ExpressiveCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExpressiveSectionHeader(
                        title = "Idle Drain Rate Trend",
                        subtitle = "Per parked period",
                        leading = {
                            ExpressiveIconBadge(
                                icon = Icons.AutoMirrored.Rounded.TrendingDown,
                                containerColor = tokens.statusWarning.copy(alpha = if (tokens.isDark) 0.20f else 0.14f),
                                contentColor = tokens.statusWarning,
                            )
                        },
                    )
                    RichTimeSeriesChart(
                        series = drainTrendSeries,
                        height = 180.dp,
                    )
                }
            }
        }
    }

    // Search row (with optional inline Excluded chip only in standalone mode)
    item(key = "phantom-filter") {
        val haptics = rememberAppHaptics()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = ui.searchQuery,
                onValueChange = onUpdateSearch,
                placeholder = { Text("Search idle periods") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = if (ui.searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { onUpdateSearch("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(999.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.weight(1f),
            )
            if (onToggleExcluded != null) {
                FilterChip(
                    selected = ui.includeExcluded,
                    onClick = {
                        haptics.toggle(!ui.includeExcluded)
                        onToggleExcluded()
                    },
                    label = { Text("Excluded") },
                )
            }
        }
    }

    if (!ui.loading && ui.error == null && filtered.isEmpty()) {
        item(key = "phantom-empty") {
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

    // Idle drain sessions list matching Trips & Charge Sessions Expressive cards
    itemsIndexed(
        items = filtered,
        key = { _, p -> "phantom-${p.id ?: p.startedAt}" },
        contentType = { _, _ -> "idle-drain-card" },
    ) { _, p ->
        IdleSessionCard(
            period = p,
            units = units,
            modifier = Modifier.animateItem(),
        )
    }
}

@Composable
private fun IdleSessionCard(
    period: IdleDrainPeriod,
    units: UnitPreferences,
    modifier: Modifier = Modifier,
) {
    val tokens = OdometrixTheme.tokens
    var expanded by remember(period.id, period.startedAt) { mutableStateOf(false) }

    val rate = period.drainPctPerHour
    val rateColor = when {
        rate == null -> MaterialTheme.colorScheme.onSurfaceVariant
        rate <= 0.15 -> tokens.statusPositive
        rate <= 0.40 -> tokens.statusWarning
        else -> tokens.statusDanger
    }
    val sleepColor = when {
        period.sleepSharePct == null -> MaterialTheme.colorScheme.onSurfaceVariant
        period.sleepSharePct!! >= 80.0 -> tokens.statusPositive
        period.sleepSharePct!! >= 50.0 -> tokens.statusWarning
        else -> tokens.statusDanger
    }

    val startSoc = period.socStart?.coerceIn(0.0, 100.0)
    val endSoc = period.socEnd?.coerceIn(0.0, 100.0)
    val startFrac = ((startSoc ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f)
    val endFrac = ((endSoc ?: startSoc ?: 0.0) / 100.0).toFloat().coerceIn(0f, startFrac)

    val durationText = formatDurationHours(period.durationHours)
    val rangeLostText = period.rangeLostMi?.let { lost ->
        val formatted = UnitConverter.formatDistance(kotlin.math.abs(lost), units, decimals = 1)
        if (lost > 0.05) "-$formatted" else formatted
    }

    ExpressiveCard(
        shape = RoundedCornerShape(22.dp),
        onClick = { expanded = !expanded },
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Top header row: Parked date & duration on left, Energy & Range lost optically aligned on right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = UnitConverter.formatHumanDateTime(period.startedAt),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (durationText != UnitConverter.NO_DATA) "Parked $durationText" else "Idle session",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = UnitConverter.formatEnergy(period.energyDrainedKwh),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (period.energyDrainedKwh != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    if (rangeLostText != null) {
                        Text(
                            text = rangeLostText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum",
                            ),
                            color = rateColor,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Visual SoC Bar + status pills (Cold Range / Excluded) cleanly aligned
            if (startSoc != null || endSoc != null || period.reducedRange || period.isExcluded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (startSoc != null || endSoc != null) {
                                val socLabel = when {
                                    startSoc != null && endSoc != null -> "Battery ${startSoc.toInt()}% → ${endSoc.toInt()}%"
                                    startSoc != null -> "Started at ${startSoc.toInt()}%"
                                    else -> "Ended at ${endSoc!!.toInt()}%"
                                }
                                Text(
                                    text = socLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                val lostPct = period.socLostPct
                                if (lostPct != null) {
                                    Text(
                                        text = if (lostPct > 0.05) "-${"%.1f".format(lostPct)}%" else "0%",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = rateColor,
                                    )
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (period.reducedRange) {
                                Surface(
                                    shape = CircleShape,
                                    color = tokens.statusInfo.copy(alpha = if (tokens.isDark) 0.22f else 0.14f),
                                ) {
                                    Text(
                                        text = "Cold Impact",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.statusInfo,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                    )
                                }
                            }
                            if (period.isExcluded) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                ) {
                                    Text(
                                        text = "Excluded",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (startSoc != null || endSoc != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(startFrac)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(rateColor),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(endFrac)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.outlineVariant),
                            )
                        }
                    }
                }
            }

            // Symmetrical 3-column readable metric strip with subtle hairlines
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IdleCardMetric(
                        label = "Drain Rate",
                        value = rate?.let { "${"%.2f".format(it)}%/h" } ?: UnitConverter.NO_DATA,
                        valueColor = rateColor,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(24.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    )
                    IdleCardMetric(
                        label = "Avg Draw",
                        value = period.avgPowerW?.let { "${"%.0f".format(it)} W" } ?: UnitConverter.NO_DATA,
                        valueColor = if (period.avgPowerW != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(24.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    )
                    IdleCardMetric(
                        label = "Sleep",
                        value = period.sleepSharePct?.let { "${"%.0f".format(it)}%" } ?: UnitConverter.NO_DATA,
                        valueColor = sleepColor,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Tap-to-expand period diagnostics
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (!period.periodEnd.isNullOrBlank()) {
                        IdleDetailRow("Ended", UnitConverter.formatHumanDateTime(period.periodEnd))
                    }
                    if (period.rangeStartMi != null && period.rangeEndMi != null) {
                        IdleDetailRow(
                            "Range",
                            "${UnitConverter.formatDistance(period.rangeStartMi, units, 0)} → ${UnitConverter.formatDistance(period.rangeEndMi, units, 0)}",
                        )
                    }
                    period.stateCoveragePct?.let { cov ->
                        IdleDetailRow("Telemetry coverage", "${"%.0f".format(cov)}%")
                    }
                    period.sampleCount?.let { count ->
                        IdleDetailRow("Samples", count.toString())
                    }
                    period.validationReason?.takeIf { it.isNotBlank() }?.let { reason ->
                        IdleDetailRow("Note", reason.humanizeTelemetry())
                    }
                }
            }
        }
    }
}

@Composable
private fun IdleCardMetric(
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

@Composable
private fun IdleDetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface,
        )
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
    val vehicle = session.selectedVehicle
    val units = session.preferences.units
    val listState = rememberLazyListState()
    val fastScrollEntries = remember(ui.periods, ui.searchQuery) {
        buildIdleDrainFastScrollEntries(ui.periods, ui.searchQuery)
    }

    LaunchedEffect(vehicle?.id) {
        vehicle?.id?.let { viewModel.load(it) }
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
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    phantomDrainSectionItems(
                        ui = ui,
                        units = units,
                        onSelectWindow = viewModel::selectParkedWindow,
                        onUpdateSearch = viewModel::updateSearch,
                        onToggleExcluded = { vehicle?.id?.let { viewModel.load(it, !ui.includeExcluded) } },
                        onRetry = { vehicle?.id?.let { viewModel.load(it) } },
                        showSectionHeader = false,
                    )
                }
            }

            if (fastScrollEntries.isNotEmpty() && !ui.loading) {
                ExpressiveDateFastScroller(
                    listState = listState,
                    entries = fastScrollEntries,
                    bottomClearanceDp = 20,
                )
            }

            NonShiftingTopProgressBar(
                visible = ui.loading && !ui.isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter),
            )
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
