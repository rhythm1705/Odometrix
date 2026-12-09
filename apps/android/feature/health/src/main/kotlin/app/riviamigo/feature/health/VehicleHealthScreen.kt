package app.riviamigo.feature.health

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
import app.riviamigo.core.data.RiviamigoSessionRepository
import app.riviamigo.core.data.TelemetryRepository
import app.riviamigo.core.designsystem.*
import app.riviamigo.core.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HealthUiState(
    val loading: Boolean = false,
    val isRefreshing: Boolean = false,
    val loadedVehicleId: String? = null,
    val data: VehicleHealthResponse? = null,
    val error: String? = null,
)

@HiltViewModel
class VehicleHealthViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: RiviamigoSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(HealthUiState())
    val ui: StateFlow<HealthUiState> = _ui.asStateFlow()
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
            telemetryRepo.getVehicleHealth(vehicleId).fold(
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
                            error = e.message ?: "Unable to load vehicle health.",
                        )
                    }
                },
            )
        }
    }
}

/**
 * Native Material 3 Expressive Vehicle Health & Diagnostics screen.
 * Supports embedded rendering inside the Vehicle hub tab or standalone display.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VehicleHealthScreen(
    viewModel: VehicleHealthViewModel,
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

    val latest = ui.data?.latest
    val runtime = ui.data?.runtime
    val ext = ui.data?.extendedTelemetry
    val tires = ui.data?.tires
    val closures = ui.data?.closures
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
        if (showTitle) {
            item(key = "title") {
                Text(
                    text = "Vehicle Health",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        if (ui.error != null) {
            item(key = "error") {
                ExpressiveErrorCard(
                    title = "Couldn't load vehicle health",
                    message = ui.error ?: "Check your server connection and try again.",
                    onRetry = { vehicle?.id?.let { viewModel.load(it) } },
                )
            }
        }

        // Hero Card
        item(key = "hero") {
            ExpressiveCard(emphasized = true) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AuthenticatedVehicleArtwork(
                        vehicle = vehicle,
                        serverBaseUrl = session.activeServer?.baseUrl,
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
                            label = { Text("Collector: $collectorState", color = collectorTone) },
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
                            label = { Text("12V: $twelveV", color = twelveVTone) },
                        )
                        val thermalCount = ui.data?.thermalEvents30d ?: 0
                        val thermalTone = if (thermalCount == 0) tokens.statusPositive else tokens.statusWarning
                        SuggestionChip(
                            onClick = {},
                            icon = { Icon(Icons.Rounded.Thermostat, contentDescription = null, modifier = Modifier.size(16.dp), tint = thermalTone) },
                            label = { Text("Thermal 30d: $thermalCount", color = thermalTone) },
                        )
                        SuggestionChip(
                            onClick = {},
                            icon = { Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp), tint = tokens.statusInfo) },
                            label = { Text("SW: ${ui.data?.currentSoftwareVersion ?: latest?.otaCurrentVersion ?: "—"}") },
                        )
                    }
                }
            }
        }

        // 4-Wheel Tire Pressure Card
        if (tires != null && listOf(tires.tireFlPsi, tires.tireFrPsi, tires.tireRlPsi, tires.tireRrPsi).any { it != null }) {
            item(key = "tires") {
                ExpressiveCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ExpressiveSectionHeader(
                            title = "Tire Pressures",
                            subtitle = tires.ts?.take(16)?.replace("T", " "),
                            trailing = {
                                ExpressiveIconBadge(
                                    icon = Icons.Rounded.TireRepair,
                                    containerColor = tokens.statusInfo.copy(alpha = if (tokens.isDark) 0.22f else 0.14f),
                                    contentColor = tokens.statusInfo,
                                )
                            },
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SensorChipCard(
                                label = "Front Left",
                                value = UnitConverter.formatPressure(tires.tireFlPsi, units),
                                subtitle = tires.tireFlStatus,
                                iconName = "tire",
                                valueColorOverride = tirePressureStatusColor(tires.tireFlPsi, tires.tireFlStatus),
                                modifier = Modifier.weight(1f),
                            )
                            SensorChipCard(
                                label = "Front Right",
                                value = UnitConverter.formatPressure(tires.tireFrPsi, units),
                                subtitle = tires.tireFrStatus,
                                iconName = "tire",
                                valueColorOverride = tirePressureStatusColor(tires.tireFrPsi, tires.tireFrStatus),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SensorChipCard(
                                label = "Rear Left",
                                value = UnitConverter.formatPressure(tires.tireRlPsi, units),
                                subtitle = tires.tireRlStatus,
                                iconName = "tire",
                                valueColorOverride = tirePressureStatusColor(tires.tireRlPsi, tires.tireRlStatus),
                                modifier = Modifier.weight(1f),
                            )
                            SensorChipCard(
                                label = "Rear Right",
                                value = UnitConverter.formatPressure(tires.tireRrPsi, units),
                                subtitle = tires.tireRrStatus,
                                iconName = "tire",
                                valueColorOverride = tirePressureStatusColor(tires.tireRrPsi, tires.tireRrStatus),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // Closures & Doors Card
        if (closures != null) {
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
                item(key = "closures") {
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
        item(key = "connectivity") {
            val net = ext?.network
            val eff = ext?.efficiency
            val mass = ext?.mass
            val cold = ext?.coldWeather
            ExpressiveCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ExpressiveSectionHeader(
                        title = "Connectivity & Extended",
                        subtitle = net?.cellularAccessTechnology,
                        trailing = {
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
                            value = net?.wifiRssiDbm?.let { "$it dBm" } ?: "—",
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
                            value = net?.wifiLinkSpeedMbps?.let { "${"%.1f".format(it)} Mbps" } ?: "—",
                            subtitle = listOfNotNull(
                                net?.wifiFrequencyMhz?.let { "${"%.1f".format(it / 1000.0)} GHz" },
                                net?.wifiChannelWidthMhz?.let { "$it MHz" },
                            ).joinToString(" · ").ifBlank { "—" },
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
                            } ?: "—",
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
        item(key = "freshness") {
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
                        supportingContent = { Text((runtime?.lastEventAt ?: ext?.collector?.lastEventAt ?: "—").take(19).replace("T", " ")) },
                    )
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        leadingContent = { Icon(Icons.Rounded.CloudDone, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                        headlineContent = { Text("Last API snapshot") },
                        supportingContent = { Text((ui.data?.generatedAt ?: "—").take(19).replace("T", " ")) },
                    )
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        leadingContent = { Icon(Icons.Rounded.Sensors, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary) },
                        headlineContent = { Text("Parallax acquisition") },
                        supportingContent = { Text(ext?.parallax?.status ?: "Standby") },
                    )
                }
            }
        }

        // Software History Timeline
        val history = ui.data?.softwareHistory.orEmpty()
        item(key = "firmware") {
            ExpressiveCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExpressiveSectionHeader(
                        title = "Firmware History (${history.size})",
                        trailing = if (history.size > 3) {
                            {
                                TextButton(onClick = { showFullHistory = !showFullHistory }) {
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
                                    text = (fw.installedAt ?: fw.firstSeenAt ?: "—").take(10),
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
    }
    NonShiftingTopProgressBar(
        visible = ui.loading && ui.data != null && !ui.isRefreshing,
        modifier = Modifier.align(Alignment.TopCenter),
    )
    }
}
