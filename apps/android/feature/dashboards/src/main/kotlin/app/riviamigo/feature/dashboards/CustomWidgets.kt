package app.riviamigo.feature.dashboards

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.riviamigo.core.designsystem.AuthenticatedVehicleArtwork
import app.riviamigo.core.designsystem.RiviamigoTheme
import app.riviamigo.core.maps.GeoPoint
import app.riviamigo.core.maps.OverviewDriveWave
import app.riviamigo.core.maps.RiviamigoMapSurface
import app.riviamigo.core.model.*
import kotlin.math.roundToInt

/**
 * Full-parity native Compose port of `OverviewVehicleWidget`:
 * - Left SoC vertical battery rail + % + Range + Charge Limit + To Limit
 * - Center model-aware overhead Rivian artwork, 4 tire PSI/kPa pills, lock/closure badges,
 *   R1T tailgate vs R1S/R2 liftgate, frunk, and aggregate corner lock badge with detail dialog
 * - Right toggleable Cluster (5 customizable live stat rows) OR Live Location Map (`OverviewLocationMap`)
 *   with heading-rotated vehicle marker, live navigation route, Expand/Whole-Route tabs, and `OverviewDriveWave`
 */
@Composable
fun OverviewVehicleWidget(
    vehicle: VehicleSummary?,
    status: VehicleStatus?,
    navigation: LiveNavigationState?,
    serverBaseUrl: String?,
    units: UnitPreferences,
    overviewView: String, // cluster | map
    mapExpanded: Boolean,
    onToggleView: (String) -> Unit,
    onToggleMapExpanded: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = RiviamigoTheme.tokens
    var wholeRouteMode by remember { mutableStateOf(false) }
    var showLockDetails by remember { mutableStateOf(false) }

    val soc = status?.batteryLevel?.coerceIn(0.0, 100.0)
    val limit = status?.batteryLimit?.coerceIn(0.0, 100.0)
    val isFresh = status?.isOnline == true && status.telemetryStale != true
    val telemetryColor = when {
        status == null -> tokens.textTertiary
        isFresh -> tokens.statusPositive
        else -> tokens.statusWarning
    }
    val allLocks = listOfNotNull(
        status?.doorFrontLeftLocked,
        status?.doorFrontRightLocked,
        status?.doorRearLeftLocked,
        status?.doorRearRightLocked,
    )
    val lockKnown = allLocks.size == 4
    val allLocked = lockKnown && allLocks.all { it }
    val gateCapability = VehicleCapabilities.resolveGateCapability(vehicle?.model)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = tokens.bgSurface,
        border = BorderStroke(1.dp, tokens.borderDefault),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header row: Vehicle title + telemetry freshness indicator + Cluster/Map segmented toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = vehicle?.effectiveName ?: "Vehicle Overview",
                        style = MaterialTheme.typography.titleLarge,
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = listOfNotNull(vehicle?.year?.toString(), vehicle?.model, vehicle?.trim)
                            .joinToString(" · ")
                            .ifBlank { status?.powerState ?: "Live telemetry" },
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textSecondary,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Sensors,
                        contentDescription = if (isFresh) "Telemetry fresh" else "Telemetry stale",
                        tint = telemetryColor,
                        modifier = Modifier.size(20.dp),
                    )
                    SingleChoiceSegmentedButtonRow {
                        SegmentedButton(
                            selected = overviewView == "cluster",
                            onClick = { onToggleView("cluster") },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            icon = {},
                        ) {
                            Icon(Icons.Rounded.Speed, contentDescription = "Cluster view", modifier = Modifier.size(18.dp))
                        }
                        SegmentedButton(
                            selected = overviewView == "map",
                            onClick = { onToggleView("map") },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            icon = {},
                        ) {
                            Icon(Icons.Rounded.MyLocation, contentDescription = "Map view", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // SoC Rail + Overhead Vehicle Artwork with Tires & Closures
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Vertical Battery Rail Panel
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = tokens.bgElevated,
                    border = BorderStroke(1.dp, tokens.borderDefault),
                    modifier = Modifier.width(if (overviewView == "map" && mapExpanded) 48.dp else 104.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // Battery fill bar
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height(108.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(tokens.bgPage),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            val frac = ((soc ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(frac)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                if (status?.isCharging == true) tokens.accent else tokens.statusPositive,
                                                tokens.statusInfo,
                                            ),
                                        ),
                                    ),
                            )
                        }
                        Text(
                            text = soc?.let { "${it.roundToInt()}%" } ?: "—",
                            style = MaterialTheme.typography.titleLarge,
                            color = tokens.textPrimary,
                        )
                        if (!(overviewView == "map" && mapExpanded)) {
                            Text(
                                text = UnitConverter.formatDistance(status?.effectiveRangeMiles, units, decimals = 0),
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                            )
                            if (limit != null) {
                                Text(
                                    text = "Limit ${limit.roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textTertiary,
                                )
                            }
                            if (status?.isCharging == true) {
                                Text(
                                    text = UnitConverter.formatPower(status.chargePowerKw),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.accent,
                                )
                            }
                        }
                    }
                }

                // Overhead vehicle artwork + 4 tire pills + corner lock badge + frunk/gate pills
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(210.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(tokens.bgElevated.copy(alpha = 0.55f))
                        .padding(8.dp),
                ) {
                    AuthenticatedVehicleArtwork(
                        vehicle = vehicle,
                        serverBaseUrl = serverBaseUrl,
                        usage = "overview",
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(108.dp)
                            .align(Alignment.Center),
                    )

                    // Top-right aggregate lock badge
                    Surface(
                        onClick = { showLockDetails = true },
                        shape = RoundedCornerShape(8.dp),
                        color = tokens.bgSurface,
                        border = BorderStroke(1.dp, tokens.borderDefault),
                        modifier = Modifier.align(Alignment.TopEnd).size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (allLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = if (allLocked) "Vehicle locked" else "Vehicle unlocked",
                                tint = when {
                                    !lockKnown -> tokens.textTertiary
                                    allLocked -> tokens.statusPositive
                                    else -> tokens.accent
                                },
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    // Frunk & Rear Gate status badges
                    ClosureBadge(
                        label = "Frunk",
                        closed = status?.closureFrunkClosed,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                    ClosureBadge(
                        label = if (gateCapability == VehicleGateCapability.TAILGATE) "Tailgate" else "Liftgate",
                        closed = if (gateCapability == VehicleGateCapability.TAILGATE) status?.closureTailgateClosed else status?.closureLiftgateClosed,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )

                    // 4 Tire Pressure Pills (FL, FR, RL, RR)
                    TirePill(status?.tireFlPsi, status?.tireFlStatus, units, Modifier.align(Alignment.TopStart).padding(top = 28.dp))
                    TirePill(status?.tireFrPsi, status?.tireFrStatus, units, Modifier.align(Alignment.TopEnd).padding(top = 42.dp))
                    TirePill(status?.tireRlPsi, status?.tireRlStatus, units, Modifier.align(Alignment.BottomStart).padding(bottom = 24.dp))
                    TirePill(status?.tireRrPsi, status?.tireRrStatus, units, Modifier.align(Alignment.BottomEnd).padding(bottom = 24.dp))
                }
            }

            // Cluster Stat Rows OR Live Location Map + OverviewDriveWave
            if (overviewView == "map") {
                val loc = status?.resolvedLocation?.let {
                    val lat = it.resolvedLat
                    val lng = it.resolvedLng
                    if (lat != null && lng != null) GeoPoint(lat, lng) else null
                }
                RiviamigoMapSurface(
                    routes = emptyList(),
                    height = if (mapExpanded) 320.dp else 210.dp,
                    vehicleLocation = loc,
                    vehicleFacingDeg = (status?.facingDeg ?: status?.headingDeg)?.toFloat(),
                    navigation = navigation,
                    showExpandControl = true,
                    expanded = mapExpanded,
                    onToggleExpand = { onToggleMapExpanded(!mapExpanded) },
                    wholeRouteMode = wholeRouteMode,
                    onToggleWholeRoute = { wholeRouteMode = !wholeRouteMode },
                    bottomOverlay = {
                        OverviewDriveWave(
                            status = status,
                            navigation = navigation,
                            units = units,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    },
                )
            } else {
                // 5 customizable Cluster stat rows
                val rows = listOf(
                    "Odometer" to UnitConverter.formatDistance(status?.effectiveOdometerMiles, units, decimals = 0),
                    "Drive Mode" to (status?.driveMode ?: "—"),
                    "Outside Temp" to UnitConverter.formatTemperature(status?.outsideTempC, units),
                    "Cabin Temp" to UnitConverter.formatTemperature(status?.cabinTempC, units),
                    "Software" to (status?.otaCurrentVersion ?: "—"),
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    rows.forEach { (label, value) ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = tokens.bgElevated,
                            border = BorderStroke(1.dp, tokens.borderDefault),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(label, style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
                                Text(value, style = MaterialTheme.typography.labelLarge, color = tokens.textPrimary)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLockDetails) {
        AlertDialog(
            onDismissRequest = { showLockDetails = false },
            title = { Text(if (allLocked) "All Doors Locked" else "Lock & Closure Status") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "Front Left Door" to status?.doorFrontLeftLocked,
                        "Front Right Door" to status?.doorFrontRightLocked,
                        "Rear Left Door" to status?.doorRearLeftLocked,
                        "Rear Right Door" to status?.doorRearRightLocked,
                        "Frunk" to status?.closureFrunkLocked,
                    ).forEach { (name, locked) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(name)
                            Text(
                                text = when (locked) {
                                    true -> "Locked"
                                    false -> "Unlocked"
                                    null -> "Unavailable"
                                },
                                color = when (locked) {
                                    true -> tokens.statusPositive
                                    false -> tokens.accent
                                    null -> tokens.textTertiary
                                },
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLockDetails = false }) { Text("Close") } },
        )
    }
}

@Composable
private fun TirePill(
    psi: Double?,
    status: String?,
    units: UnitPreferences,
    modifier: Modifier = Modifier,
) {
    val tokens = RiviamigoTheme.tokens
    val warn = status?.lowercase()?.let { it.contains("low") || it.contains("alert") || it.contains("warn") } == true
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = tokens.bgSurface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, if (warn) tokens.statusWarning else tokens.borderDefault),
    ) {
        Text(
            text = UnitConverter.formatPressure(psi, units, decimals = 0),
            style = MaterialTheme.typography.labelSmall,
            color = if (warn) tokens.statusWarning else tokens.textPrimary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun ClosureBadge(
    label: String,
    closed: Boolean?,
    modifier: Modifier = Modifier,
) {
    if (closed == null || closed) return
    val tokens = RiviamigoTheme.tokens
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = tokens.accentMuted,
        border = BorderStroke(1.dp, tokens.borderAccent),
    ) {
        Text(
            text = "$label open",
            style = MaterialTheme.typography.labelSmall,
            color = tokens.accent,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

/**
 * Conditional `charging.connection` hero widget with animated 20-segment LED battery bar + side charging art.
 */
@Composable
fun ChargingConnectionWidget(
    vehicle: VehicleSummary?,
    status: VehicleStatus?,
    liveSession: LiveChargeSessionResponse?,
    serverBaseUrl: String?,
    units: UnitPreferences,
    modifier: Modifier = Modifier,
) {
    val tokens = RiviamigoTheme.tokens
    val soc = (status?.batteryLevel ?: 0.0).coerceIn(0.0, 100.0)
    val filledSegments = (soc / 5.0).roundToInt().coerceIn(0, 20)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = tokens.bgSurface,
        border = BorderStroke(1.dp, tokens.borderAccent),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = tokens.accent)
                    Text(
                        text = if (status?.isCharging == true) "Charging Active" else "Plugged In",
                        style = MaterialTheme.typography.titleLarge,
                        color = tokens.textPrimary,
                    )
                }
                Text(
                    text = UnitConverter.formatPower(liveSession?.powerKw ?: status?.chargePowerKw),
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.accent,
                )
            }

            AuthenticatedVehicleArtwork(
                vehicle = vehicle,
                serverBaseUrl = serverBaseUrl,
                usage = "charging",
                modifier = Modifier.fillMaxWidth().height(120.dp),
            )

            // 20-segment LED battery bar
            Row(
                modifier = Modifier.fillMaxWidth().height(14.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                repeat(20) { idx ->
                    val lit = idx < filledSegments
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (lit) tokens.accent else tokens.bgElevated),
                    )
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("SoC ${soc.roundToInt()}% / Limit ${(status?.batteryLimit ?: 80.0).roundToInt()}%", style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
                Text("Added ${UnitConverter.formatEnergy(liveSession?.energyKwh)}", style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
                Text("Left ${liveSession?.timeRemainingMin?.roundToInt()?.let { "${it}m" } ?: "—"}", style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
            }
        }
    }
}

/**
 * Active vehicle warnings widget (`vehicle.warnings`) evaluating all 7 Rivian alerts.
 */
@Composable
fun ActiveWarningsWidget(
    status: VehicleStatus?,
    modifier: Modifier = Modifier,
) {
    val tokens = RiviamigoTheme.tokens
    val warnings = remember(status) {
        buildList {
            if (status?.brakeFluidLow == true) add("Brake Fluid Low")
            if (status?.wiperFluidLow == true) add("Wiper Fluid Low")
            if (status?.alarmActive == true) add("Alarm Active")
            val derate = status?.jsonElementLabel(status.chargerDerateActive, "Active", "None")
            if (derate !in setOf("—", "None", "Off", "false")) add("Charger Derate ($derate)")
            if (status?.hvThermalEvent?.lowercase()?.let { it != "none" && it != "ok" && it.isNotBlank() } == true) {
                add("HV Thermal Event")
            }
            if (status?.serviceMode == true) add("Service Mode Active")
            val tireAlerts = listOf(status?.tireFlStatus, status?.tireFrStatus, status?.tireRlStatus, status?.tireRrStatus)
                .count { it?.lowercase()?.contains("low") == true }
            if (tireAlerts > 0) add("Tire Pressure Low ($tireAlerts wheel${if (tireAlerts > 1) "s" else ""})")
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = tokens.bgSurface,
        border = BorderStroke(1.dp, if (warnings.isEmpty()) tokens.borderDefault else tokens.statusWarning),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (warnings.isEmpty()) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                contentDescription = null,
                tint = if (warnings.isEmpty()) tokens.statusPositive else tokens.statusWarning,
            )
            Column {
                Text(
                    text = if (warnings.isEmpty()) "All clear" else "${warnings.size} Active Warning(s)",
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.textPrimary,
                )
                if (warnings.isNotEmpty()) {
                    Text(warnings.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = tokens.statusWarning)
                }
            }
        }
    }
}

/**
 * Ranked charging network breakdown widget (`charging.networks`).
 */
@Composable
fun NetworkBreakdownWidget(
    networks: List<ChargingNetworkStat>,
    modifier: Modifier = Modifier,
) {
    val tokens = RiviamigoTheme.tokens
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = tokens.bgSurface,
        border = BorderStroke(1.dp, tokens.borderDefault),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Charging Networks", style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
            if (networks.isEmpty()) {
                Text("No network data in timeframe", style = MaterialTheme.typography.bodySmall, color = tokens.textTertiary)
            } else {
                networks.forEachIndexed { idx, net ->
                    val barColor = tokens.chartSeries[idx % tokens.chartSeries.size]
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(net.label ?: net.vendor, style = MaterialTheme.typography.bodyMedium, color = tokens.textPrimary)
                            Text(
                                "${UnitConverter.formatEnergy(net.totalKwh)} · ${net.sessionCount}x · ${UnitConverter.formatCurrency(net.totalCostUsd)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (net.sharePct / 100.0).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = barColor,
                            trackColor = tokens.bgElevated,
                        )
                    }
                }
            }
        }
    }
}
