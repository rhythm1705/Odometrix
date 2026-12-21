package app.odometrix.feature.health

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.TireRepair
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.odometrix.core.data.OdometrixSessionRepository
import app.odometrix.core.data.TelemetryRepository
import app.odometrix.core.designsystem.AuthenticatedVehicleArtwork
import app.odometrix.core.designsystem.CollapsibleSectionCard
import app.odometrix.core.designsystem.ExpressiveCard
import app.odometrix.core.designsystem.ExpressiveErrorCard
import app.odometrix.core.designsystem.ExpressiveIconBadge
import app.odometrix.core.designsystem.ExpressiveLoadingIndicator
import app.odometrix.core.designsystem.ExpressiveLoadingSkeleton
import app.odometrix.core.designsystem.ExpressivePullToRefreshBox
import app.odometrix.core.designsystem.ExpressiveSectionHeader
import app.odometrix.core.designsystem.InlineMetricItem
import app.odometrix.core.designsystem.InlineMetricStrip
import app.odometrix.core.designsystem.NonShiftingTopProgressBar
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.designsystem.SensorChipCard
import app.odometrix.core.designsystem.efficiencyStatusColor
import app.odometrix.core.designsystem.rememberAppHaptics
import app.odometrix.core.designsystem.tirePressureStatusColor
import app.odometrix.core.model.UnitConverter
import app.odometrix.core.model.UnitPreferences
import app.odometrix.core.model.VehicleHealthResponse
import app.odometrix.core.model.VehicleSummary
import app.odometrix.core.model.humanizeTelemetry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class HealthUiState(
    val loading: Boolean = false,
    val isRefreshing: Boolean = false,
    val loadedAtMs: Long = 0L,
    val loadedVehicleId: String? = null,
    val data: VehicleHealthResponse? = null,
    val evInsights: app.odometrix.core.model.EvInsightsResponse? = null,
    val error: String? = null,
)

@HiltViewModel
class VehicleHealthViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: OdometrixSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(HealthUiState())
    val ui: StateFlow<HealthUiState> = _ui.asStateFlow()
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
            telemetryRepo.getVehicleHealth(vehicleId, forceRefresh = isRefresh).fold(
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
                            error = e.message ?: "Unable to load vehicle health.",
                        )
                    }
                },
            )
            runCatching { telemetryRepo.api.getEvInsights(vehicleId) }
                .onSuccess { insights -> _ui.update { it.copy(evInsights = insights) } }
        }
    }
}

/**
 * Reusable [LazyListScope] section for Vehicle Health & Diagnostics.
 *
 * When [showHeroAndTires] is `false` (embedded inside the unified single-page Vehicle hub),
 * the duplicate vehicle artwork hero, 4-wheel tire pressure grid, and doors/closures card
 * (which are already rendered by the overview vehicle card) are omitted so zero information
 * is repeated on the page.
 */
@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.vehicleHealthSectionItems(
    ui: HealthUiState,
    vehicle: VehicleSummary?,
    serverBaseUrl: String?,
    units: UnitPreferences,
    showTitle: Boolean = false,
    showHeroAndTires: Boolean = true,
    showFullHistory: Boolean,
    onToggleFullHistory: () -> Unit,
    onRetry: () -> Unit,
) {
    val latest = ui.data?.latest
    val runtime = ui.data?.runtime
    val ext = ui.data?.extendedTelemetry
    val tires = ui.data?.tires
    val closures = ui.data?.closures

    if (showTitle) {
        item(key = "health-title") {
            Text(
                text = "Vehicle Health",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }

    if (ui.error != null) {
        item(key = "health-error") {
            ExpressiveErrorCard(
                title = "Couldn't load vehicle health",
                message = ui.error,
                onRetry = onRetry,
            )
        }
    }

    if (ui.loading && ui.data == null && !showHeroAndTires) {
        item(key = "health-loading") {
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

    // Live 4-Stage OTA Tracker Card (Flagged → Download → Prepare → Install)
    ui.evInsights?.otaTracker?.let { tracker ->
        item(key = "health-ota-tracker") {
            app.odometrix.core.designsystem.OtaTrackerCard(
                tracker = tracker,
                showWhenIdle = true,
            )
        }
    }

    // Embedded Vehicle Overview hub: single collapsible Vehicle Diagnostics card (matches Stitch Vehicle.html)
    if (!showHeroAndTires) {
        item(key = "health-diagnostics-collapsed") {
            val tokens = OdometrixTheme.tokens
            val haptics = rememberAppHaptics()
            var expanded by rememberSaveable { mutableStateOf(false) }

            val collectorState = runtime?.workerHealth ?: ext?.collector?.status ?: "ok"
            val isHealthy = collectorState.lowercase() in setOf("ok", "healthy", "online", "running", "connected")
            val isWarning = collectorState.lowercase() in setOf("stale", "degraded", "warning")
            val collectorTone = when {
                isHealthy -> tokens.statusPositive
                isWarning -> tokens.statusWarning
                else -> tokens.statusDanger
            }
            val collectorLabel = collectorState.humanizeTelemetry("Connected")
            val twelveV = latest?.twelveVoltHealth ?: "Nominal"
            val twelveVTone = when {
                twelveV.contains("ok", true) || twelveV.contains("nom", true) || twelveV.contains("good", true) -> tokens.statusPositive
                twelveV.contains("warn", true) || twelveV.contains("low", true) -> tokens.statusWarning
                twelveV.contains("fault", true) || twelveV.contains("crit", true) || twelveV.contains("bad", true) -> tokens.statusDanger
                else -> tokens.accent
            }
            val swVersion = ui.data?.currentSoftwareVersion ?: latest?.otaCurrentVersion
            val thermalCount = ui.data?.thermalEvents30d ?: 0
            val summaryText = listOfNotNull(
                collectorLabel,
                "12V ${twelveV.humanizeTelemetry("Nominal")}",
                swVersion?.let { "SW $it" },
            ).joinToString(" · ")
            val net = ext?.network
            val eff = ext?.efficiency
            val mass = ext?.mass
            val learnedWhPerMi = eff?.learnedWhPerKm?.let { it * UnitConverter.MILES_TO_KM }
            val history = ui.data?.softwareHistory.orEmpty()

            CollapsibleSectionCard(
                title = "Vehicle Diagnostics",
                summary = summaryText,
                expanded = expanded,
                onToggle = { expanded = !expanded },
                icon = if (isHealthy) Icons.Rounded.VerifiedUser else Icons.Rounded.Warning,
                iconContainerColor = collectorTone.copy(alpha = if (tokens.isDark) 0.20f else 0.14f),
                iconContentColor = collectorTone,
                badgeText = if (!isHealthy) collectorLabel else null,
                badgeColor = collectorTone,
            ) {
                InlineMetricStrip(
                    items = listOf(
                        InlineMetricItem("Collector", collectorLabel, valueColor = collectorTone),
                        InlineMetricItem("12V", twelveV.humanizeTelemetry("Nominal"), valueColor = twelveVTone),
                        InlineMetricItem(
                            "Thermal 30d",
                            thermalCount.toString(),
                            valueColor = if (thermalCount == 0) tokens.statusPositive else tokens.statusWarning,
                        ),
                    ),
                )

                InlineMetricStrip(
                    items = listOf(
                        InlineMetricItem(
                            "Wi-Fi",
                            net?.wifiRssiDbm?.let { "$it dBm" } ?: "—",
                            supportingText = when (net?.wifiConnected) {
                                true -> "Connected"
                                false -> "Offline"
                                null -> null
                            },
                        ),
                        InlineMetricItem(
                            "Est. Eff.",
                            UnitConverter.formatEfficiencyFromWhPerMi(learnedWhPerMi, units),
                            valueColor = efficiencyStatusColor(learnedWhPerMi),
                        ),
                        InlineMetricItem(
                            "Mass",
                            mass?.estimatedMassKg?.let { kg ->
                                if (units.distanceUnit == "kilometers") "${kg.toInt()} kg"
                                else "${(kg * UnitConverter.KG_TO_LBS).toInt()} lbs"
                            } ?: "—",
                        ),
                    ),
                )

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Signal freshness",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Last event: ${UnitConverter.formatHumanDateTime(runtime?.lastEventAt ?: ext?.collector?.lastEventAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "API snapshot: ${UnitConverter.formatHumanDateTime(ui.data?.generatedAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Parallax: ${ext?.parallax?.status.humanizeTelemetry("Standby")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (!latest?.otaAvailableVersion.isNullOrBlank()) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Update available: ${latest!!.otaAvailableVersion}",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }

                if (history.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Firmware history (${history.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (history.size > 3) {
                                TextButton(onClick = {
                                    haptics.click()
                                    onToggleFullHistory()
                                }) {
                                    Text(if (showFullHistory) "Show less" else "Show all")
                                }
                            }
                        }
                        val visible = if (showFullHistory) history else history.take(3)
                        visible.forEachIndexed { idx, fw ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = fw.version?.takeIf { it.isNotBlank() } ?: "Unknown version",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = UnitConverter.formatHumanDate(fw.installedAt ?: fw.firstSeenAt, includeYear = true),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    // Status summary chips (full Hero with vehicle artwork only in standalone mode; compact status card when embedded)
    item(key = "health-hero") {
        val tokens = OdometrixTheme.tokens
        ExpressiveCard(emphasized = showHeroAndTires) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (showHeroAndTires) {
                    AuthenticatedVehicleArtwork(
                        vehicle = vehicle,
                        serverBaseUrl = serverBaseUrl,
                        usage = "health",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(152.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = ui.data?.vehicle?.name ?: vehicle?.effectiveName ?: "Rivian",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = listOfNotNull(
                                ui.data?.vehicle?.model ?: vehicle?.model,
                                ui.data?.vehicle?.trim ?: vehicle?.trim,
                                (ui.data?.vehicle?.vin ?: vehicle?.vin)?.let { "VIN …${it.takeLast(6)}" },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    ExpressiveSectionHeader(
                        title = "System Health",
                        subtitle = listOfNotNull(
                            (ui.data?.vehicle?.vin ?: vehicle?.vin)?.let { "VIN …${it.takeLast(6)}" },
                            ui.data?.currentSoftwareVersion?.let { "SW $it" },
                        ).joinToString(" · ").ifBlank { null },
                        leading = {
                            ExpressiveIconBadge(
                                icon = Icons.Rounded.HealthAndSafety,
                                containerColor = tokens.statusPositive.copy(alpha = if (tokens.isDark) 0.20f else 0.12f),
                                contentColor = tokens.statusPositive,
                            )
                        },
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val collectorState = runtime?.workerHealth ?: ext?.collector?.status ?: "ok"
                    val collectorTone = when (collectorState.lowercase()) {
                        "ok", "healthy", "online", "running" -> tokens.statusPositive
                        "stale", "degraded", "warning" -> tokens.statusWarning
                        else -> tokens.statusDanger
                    }
                    SuggestionChip(
                        onClick = {},
                        icon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp), tint = collectorTone) },
                        label = { Text("Collector: ${collectorState.humanizeTelemetry("Healthy")}", color = collectorTone) },
                    )
                    val twelveV = latest?.twelveVoltHealth ?: "Nominal"
                    val twelveVTone = when {
                        twelveV.contains("ok", true) || twelveV.contains("nom", true) || twelveV.contains("good", true) -> tokens.statusPositive
                        twelveV.contains("warn", true) || twelveV.contains("low", true) -> tokens.statusWarning
                        twelveV.contains("fault", true) || twelveV.contains("crit", true) || twelveV.contains("bad", true) -> tokens.statusDanger
                        else -> tokens.accent
                    }
                    SuggestionChip(
                        onClick = {},
                        icon = { Icon(Icons.Rounded.BatteryStd, contentDescription = null, modifier = Modifier.size(16.dp), tint = twelveVTone) },
                        label = { Text("12V: ${twelveV.humanizeTelemetry("Nominal")}", color = twelveVTone) },
                    )
                    val thermalCount = ui.data?.thermalEvents30d ?: 0
                    val thermalTone = if (thermalCount == 0) tokens.statusPositive else tokens.statusWarning
                    SuggestionChip(
                        onClick = {},
                        icon = { Icon(Icons.Rounded.Thermostat, contentDescription = null, modifier = Modifier.size(16.dp), tint = thermalTone) },
                        label = { Text("Thermal 30d: $thermalCount", color = thermalTone) },
                    )
                    val swVersion = ui.data?.currentSoftwareVersion ?: latest?.otaCurrentVersion
                    if (!swVersion.isNullOrBlank()) {
                        SuggestionChip(
                            onClick = {},
                            icon = { Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp), tint = tokens.statusInfo) },
                            label = { Text("SW: $swVersion") },
                        )
                    }
                }
            }
        }
    }

    // 4-Wheel Tire Pressure Card (standalone only — already in OverviewVehicleWidget when embedded)
    if (showHeroAndTires && tires != null && listOf(tires.tireFlPsi, tires.tireFrPsi, tires.tireRlPsi, tires.tireRrPsi).any { it != null }) {
        item(key = "health-tires") {
            val tokens = OdometrixTheme.tokens
            ExpressiveCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ExpressiveSectionHeader(
                        title = "Tire Pressures",
                        subtitle = UnitConverter.formatHumanDateTime(tires.ts).takeIf { it != UnitConverter.NO_DATA },
                        leading = {
                            ExpressiveIconBadge(
                                icon = Icons.Rounded.TireRepair,
                                containerColor = tokens.statusInfo.copy(alpha = if (tokens.isDark) 0.22f else 0.14f),
                                contentColor = tokens.statusInfo,
                            )
                        },
                    )
                    val knownTires = listOfNotNull(
                        tires.tireFlPsi,
                        tires.tireFrPsi,
                        tires.tireRlPsi,
                        tires.tireRrPsi,
                    )
                    val peerAvgPsi = if (knownTires.size >= 2) knownTires.average() else null
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SensorChipCard(
                            label = "Front Left",
                            value = UnitConverter.formatPressure(tires.tireFlPsi, units),
                            subtitle = tires.tireFlStatus,
                            iconName = "tire",
                            valueColorOverride = tirePressureStatusColor(
                                tires.tireFlPsi,
                                tires.tireFlStatus,
                                peerAvgPsi
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        SensorChipCard(
                            label = "Front Right",
                            value = UnitConverter.formatPressure(tires.tireFrPsi, units),
                            subtitle = tires.tireFrStatus,
                            iconName = "tire",
                            valueColorOverride = tirePressureStatusColor(
                                tires.tireFrPsi,
                                tires.tireFrStatus,
                                peerAvgPsi
                            ),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SensorChipCard(
                            label = "Rear Left",
                            value = UnitConverter.formatPressure(tires.tireRlPsi, units),
                            subtitle = tires.tireRlStatus,
                            iconName = "tire",
                            valueColorOverride = tirePressureStatusColor(
                                tires.tireRlPsi,
                                tires.tireRlStatus,
                                peerAvgPsi
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        SensorChipCard(
                            label = "Rear Right",
                            value = UnitConverter.formatPressure(tires.tireRrPsi, units),
                            subtitle = tires.tireRrStatus,
                            iconName = "tire",
                            valueColorOverride = tirePressureStatusColor(
                                tires.tireRrPsi,
                                tires.tireRrStatus,
                                peerAvgPsi
                            ),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }

    // Closures & Doors Card (standalone only — already in OverviewVehicleWidget when embedded)
    if (showHeroAndTires && closures != null) {
        val closureEntries = listOfNotNull(
            closures.closureFrunkClosed?.let { "Frunk" to it },
            closures.closureTailgateClosed?.let { "Tailgate" to it },
            closures.closureLiftgateClosed?.let { "Liftgate" to it },
            closures.doorFrontLeftClosed?.let { "Front Left" to it },
            closures.doorFrontRightClosed?.let { "Front Right" to it },
            closures.doorRearLeftClosed?.let { "Rear Left" to it },
            closures.doorRearRightClosed?.let { "Rear Right" to it },
        )
        if (closureEntries.isNotEmpty()) {
            item(key = "health-closures") {
                val tokens = OdometrixTheme.tokens
                ExpressiveCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ExpressiveSectionHeader(
                            title = "Doors & Closures",
                            subtitle = if (closureEntries.all { it.second }) "All closed" else "Open closure detected",
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            closureEntries.forEach { (label, isClosed) ->
                                SuggestionChip(
                                    onClick = {},
                                    icon = {
                                        Icon(
                                            imageVector = if (isClosed) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = if (isClosed) tokens.statusPositive else tokens.statusWarning,
                                        )
                                    },
                                    label = { Text("$label: ${if (isClosed) "Closed" else "Open"}") },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Connectivity & Extended Telemetry Card
    item(key = "health-connectivity") {
        val tokens = OdometrixTheme.tokens
        val net = ext?.network
        val eff = ext?.efficiency
        val mass = ext?.mass
        val cold = ext?.coldWeather
        ExpressiveCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ExpressiveSectionHeader(
                    title = "Connectivity & Extended",
                    subtitle = net?.cellularAccessTechnology?.humanizeTelemetry(),
                    leading = {
                        ExpressiveIconBadge(
                            icon = Icons.Rounded.Wifi,
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val wifiTone = net?.wifiRssiDbm?.let { rssi ->
                        when {
                            rssi >= -65 -> tokens.statusPositive
                            rssi >= -78 -> tokens.statusWarning
                            else -> tokens.statusDanger
                        }
                    }
                    SensorChipCard(
                        label = "Wi-Fi Signal",
                        value = net?.wifiRssiDbm?.let { "$it dBm" } ?: UnitConverter.NO_DATA,
                        subtitle = when (net?.wifiConnected) {
                            true -> "Connected"
                            false -> "Disconnected"
                            null -> "Unavailable"
                        },
                        iconName = "wifi",
                        seriesSlot = "series-03",
                        valueColorOverride = wifiTone,
                        modifier = Modifier.weight(1f),
                    )
                    SensorChipCard(
                        label = "Throughput",
                        value = net?.wifiLinkSpeedMbps?.let { "${"%.1f".format(it)} Mbps" } ?: UnitConverter.NO_DATA,
                        subtitle = listOfNotNull(
                            net?.wifiFrequencyMhz?.let { "${"%.1f".format(it / 1000.0)} GHz" },
                            net?.wifiChannelWidthMhz?.let { "$it MHz" },
                        ).joinToString(" · ").ifBlank { null },
                        iconName = "activity",
                        seriesSlot = "series-05",
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val learnedWhPerMi = eff?.learnedWhPerKm?.let { it * UnitConverter.MILES_TO_KM }
                    SensorChipCard(
                        label = "Est. Efficiency",
                        value = UnitConverter.formatEfficiencyFromWhPerMi(learnedWhPerMi, units),
                        iconName = "gauge",
                        seriesSlot = "series-04",
                        valueColorOverride = efficiencyStatusColor(learnedWhPerMi),
                        modifier = Modifier.weight(1f),
                    )
                    SensorChipCard(
                        label = "Vehicle Mass",
                        value = mass?.estimatedMassKg?.let { kg ->
                            if (units.distanceUnit == "kilometers") "${kg.toInt()} kg"
                            else "${(kg * UnitConverter.KG_TO_LBS).toInt()} lbs"
                        } ?: UnitConverter.NO_DATA,
                        subtitle = cold?.coldRangeImpactKm?.let { km ->
                            "Cold: ${UnitConverter.formatDistance(km / UnitConverter.MILES_TO_KM, units, 0)}"
                        },
                        iconName = "truck",
                        seriesSlot = "series-02",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    // Signal Freshness & Parallax
    item(key = "health-freshness") {
        ExpressiveCard {
            Column(Modifier.padding(vertical = 8.dp)) {
                Text(
                    text = "Signal Freshness",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    leadingContent = { Icon(Icons.Rounded.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    headlineContent = { Text("Last vehicle event") },
                    supportingContent = { Text(UnitConverter.formatHumanDateTime(runtime?.lastEventAt ?: ext?.collector?.lastEventAt)) },
                )
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    leadingContent = { Icon(Icons.Rounded.CloudDone, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                    headlineContent = { Text("Last API snapshot") },
                    supportingContent = { Text(UnitConverter.formatHumanDateTime(ui.data?.generatedAt)) },
                )
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    leadingContent = { Icon(Icons.Rounded.Sensors, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary) },
                    headlineContent = { Text("Parallax acquisition") },
                    supportingContent = { Text(ext?.parallax?.status.humanizeTelemetry("Standby")) },
                )
            }
        }
    }

    // Software History Timeline
    val history = ui.data?.softwareHistory.orEmpty()
    item(key = "health-firmware") {
        val haptics = rememberAppHaptics()
        ExpressiveCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExpressiveSectionHeader(
                    title = "Firmware History (${history.size})",
                    leading = {
                        ExpressiveIconBadge(
                            icon = Icons.Rounded.SystemUpdate,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    },
                    trailing = if (history.size > 3) {
                        {
                            TextButton(onClick = {
                                haptics.click()
                                onToggleFullHistory()
                            }) {
                                Text(if (showFullHistory) "Show less" else "Show all")
                            }
                        }
                    } else null,
                )
                if (!latest?.otaAvailableVersion.isNullOrBlank()) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Update available: ${latest!!.otaAvailableVersion}",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
                if (history.isEmpty()) {
                    Text(
                        text = "No firmware updates recorded yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val visible = if (showFullHistory) history else history.take(3)
                    visible.forEachIndexed { idx, fw ->
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = fw.version?.takeIf { it.isNotBlank() } ?: "Unknown version",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = UnitConverter.formatHumanDate(fw.installedAt ?: fw.firstSeenAt, includeYear = true),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Native Material 3 Expressive Vehicle Health & Diagnostics screen (standalone route).
 */
@Composable
fun VehicleHealthScreen(
    viewModel: VehicleHealthViewModel,
    showTitle: Boolean = false,
) {
    val ui by viewModel.ui.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val vehicle = session.selectedVehicle
    val units = session.preferences.units

    LaunchedEffect(vehicle?.id) {
        vehicle?.id?.let { viewModel.load(it) }
    }

    var showFullHistory by remember { mutableStateOf(false) }

    ExpressivePullToRefreshBox(
        isRefreshing = ui.isRefreshing,
        onRefresh = { vehicle?.id?.let { viewModel.load(it, isRefresh = true) } },
        modifier = Modifier.fillMaxSize(),
    ) {
        if (ui.loading && ui.data == null) {
            ExpressiveLoadingSkeleton(
                showHeroCard = true,
                cardCount = 2,
                loadingLabel = "Loading vehicle health…",
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                vehicleHealthSectionItems(
                    ui = ui,
                    vehicle = vehicle,
                    serverBaseUrl = session.activeServer?.baseUrl,
                    units = units,
                    showTitle = showTitle,
                    showHeroAndTires = true,
                    showFullHistory = showFullHistory,
                    onToggleFullHistory = { showFullHistory = !showFullHistory },
                    onRetry = { vehicle?.id?.let { viewModel.load(it) } },
                )
            }
        }
        NonShiftingTopProgressBar(
            visible = ui.loading && ui.data != null && !ui.isRefreshing,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}
