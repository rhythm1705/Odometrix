package app.riviamigo.feature.dashboards

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.riviamigo.core.designsystem.*
import app.riviamigo.core.maps.GeoPoint
import app.riviamigo.core.maps.OverviewDriveWave
import app.riviamigo.core.maps.RiviamigoMapSurface
import app.riviamigo.core.model.*
import kotlin.math.roundToInt

/**
 * Native Material 3 Expressive `OverviewVehicleWidget`:
 * - Left SoC vertical battery rail + % + Range + Charge Limit
 * - Center model-aware overhead Rivian artwork, 4 tire PSI/kPa pills, lock/closure badges
 * - Right toggleable Cluster stat list OR Live Location Map with `OverviewDriveWave`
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
    mapStyle: String = "follow-theme",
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
        status == null -> MaterialTheme.colorScheme.onSurfaceVariant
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

    ExpressiveCard(modifier = modifier, emphasized = status?.isCharging == true) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = vehicle?.effectiveName ?: "Vehicle Overview",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = listOfNotNull(vehicle?.year?.toString(), vehicle?.model, vehicle?.trim)
                            .joinToString(" · ")
                            .ifBlank { status?.powerState ?: "Live telemetry" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .animateContentSize(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                        )
                        .width(if (overviewView == "map" && mapExpanded) 52.dp else 104.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height(108.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            val targetFrac = ((soc ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f)
                            val animatedFrac by animateFloatAsState(
                                targetValue = targetFrac,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessLow,
                                ),
                                label = "soc-rail-fill",
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(animatedFrac)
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
                        val socTone = socStatusColor(soc)
                        Text(
                            text = soc?.let { "${it.roundToInt()}%" } ?: "—",
                            style = MaterialTheme.typography.titleLarge,
                            color = socTone,
                        )
                        if (!(overviewView == "map" && mapExpanded)) {
                            Text(
                                text = UnitConverter.formatDistance(status?.effectiveRangeMiles, units, decimals = 0),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (limit != null) {
                                Text(
                                    text = "Limit ${limit.roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.statusInfo,
                                )
                            }
                            if (status?.isCharging == true) {
                                Text(
                                    text = UnitConverter.formatPower(status.chargePowerKw),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.statusPositive,
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(210.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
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

                    Surface(
                        onClick = { showLockDetails = true },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (allLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = if (allLocked) "Vehicle locked" else "Vehicle unlocked",
                                tint = when {
                                    !lockKnown -> MaterialTheme.colorScheme.onSurfaceVariant
                                    allLocked -> tokens.statusPositive
                                    else -> tokens.statusWarning
                                },
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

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

                    TirePill(status?.tireFlPsi, status?.tireFlStatus, units, Modifier.align(Alignment.TopStart).padding(top = 28.dp))
                    TirePill(status?.tireFrPsi, status?.tireFrStatus, units, Modifier.align(Alignment.TopEnd).padding(top = 44.dp))
                    TirePill(status?.tireRlPsi, status?.tireRlStatus, units, Modifier.align(Alignment.BottomStart).padding(bottom = 24.dp))
                    TirePill(status?.tireRrPsi, status?.tireRrStatus, units, Modifier.align(Alignment.BottomEnd).padding(bottom = 24.dp))
                }
            }

            AnimatedContent(
                targetState = overviewView,
                transitionSpec = {
                    (fadeIn(tween(240)) + scaleIn(initialScale = 0.97f, animationSpec = tween(240))) togetherWith
                        fadeOut(tween(160))
                },
                modifier = Modifier.animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ),
                label = "overview-cluster-map",
            ) { currentView ->
                if (currentView == "map") {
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
                        mapStyle = mapStyle,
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
                    val rows = listOf(
                        "Odometer" to UnitConverter.formatDistance(status?.effectiveOdometerMiles, units, decimals = 0),
                        "Drive Mode" to (status?.driveMode ?: "—"),
                        "Outside Temp" to UnitConverter.formatTemperature(status?.outsideTempC, units),
                        "Cabin Temp" to UnitConverter.formatTemperature(status?.cabinTempC, units),
                        "Software" to (status?.otaCurrentVersion ?: "—"),
                    )
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                            rows.forEachIndexed { idx, (label, value) ->
                                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                                }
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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                    false -> MaterialTheme.colorScheme.primary
                                    null -> MaterialTheme.colorScheme.onSurfaceVariant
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
    val tone = tirePressureStatusColor(psi, status)
    val isAlert = tone == tokens.statusDanger || tone == tokens.statusWarning
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
        border = if (isAlert) BorderStroke(1.dp, tone) else null,
    ) {
        Text(
            text = UnitConverter.formatPressure(psi, units, decimals = 0),
            style = MaterialTheme.typography.labelSmall,
            color = tone,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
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
        color = tokens.statusWarning.copy(alpha = if (tokens.isDark) 0.24f else 0.16f),
        contentColor = tokens.statusWarning,
        border = BorderStroke(1.dp, tokens.statusWarning.copy(alpha = 0.45f)),
    ) {
        Text(
            text = "$label open",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/**
 * Conditional `charging.connection` hero widget with 20-segment LED battery bar + side charging art.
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

    ExpressiveCard(modifier = modifier, emphasized = true) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ExpressiveIconBadge(
                        icon = Icons.Rounded.Bolt,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = ExpressiveShapes.Clover,
                    )
                    Text(
                        text = if (status?.isCharging == true) "Charging Active" else "Plugged In",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                Text(
                    text = UnitConverter.formatPower(liveSession?.powerKw ?: status?.chargePowerKw),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            AuthenticatedVehicleArtwork(
                vehicle = vehicle,
                serverBaseUrl = serverBaseUrl,
                usage = "charging",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp),
            )

            val chargingPulse = if (status?.isCharging == true) {
                val inf = rememberInfiniteTransition(label = "charge-led")
                inf.animateFloat(
                    initialValue = 0.35f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 900, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "charge-led-alpha",
                ).value
            } else {
                1f
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                repeat(20) { idx ->
                    val lit = idx < filledSegments
                    val isTip = status?.isCharging == true && idx == filledSegments.coerceAtMost(19)
                    val targetColor = when {
                        lit -> tokens.accent
                        isTip -> tokens.accent.copy(alpha = chargingPulse)
                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                    }
                    val segmentColor by animateColorAsState(
                        targetValue = targetColor,
                        animationSpec = tween(260),
                        label = "led-seg-$idx",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(3.dp))
                            .background(segmentColor),
                    )
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("SoC ${soc.roundToInt()}% / Limit ${(status?.batteryLimit ?: 80.0).roundToInt()}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Added ${UnitConverter.formatEnergy(liveSession?.energyKwh)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Left ${liveSession?.timeRemainingMin?.roundToInt()?.let { "${it}m" } ?: "—"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

    ExpressiveCard(modifier = modifier, emphasized = warnings.isNotEmpty()) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpressiveIconBadge(
                icon = if (warnings.isEmpty()) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                containerColor = if (warnings.isEmpty()) {
                    tokens.statusPositive.copy(alpha = 0.16f)
                } else {
                    tokens.statusWarning.copy(alpha = 0.18f)
                },
                contentColor = if (warnings.isEmpty()) tokens.statusPositive else tokens.statusWarning,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (warnings.isEmpty()) "All clear" else "${warnings.size} Active Warning(s)",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (warnings.isEmpty()) tokens.statusPositive else tokens.statusWarning,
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
    ExpressiveCard(modifier = modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ExpressiveSectionHeader(title = "Charging Networks")
            if (networks.isEmpty()) {
                Text("No network data in timeframe", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                networks.forEachIndexed { idx, net ->
                    val barColor = tokens.chartSeries[idx % tokens.chartSeries.size]
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(net.label ?: net.vendor, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "${UnitConverter.formatEnergy(net.totalKwh)} · ${net.sessionCount}x · ${UnitConverter.formatCurrency(net.totalCostUsd)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val animatedShare by animateFloatAsState(
                            targetValue = (net.sharePct / 100.0).toFloat().coerceIn(0f, 1f),
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessLow,
                            ),
                            label = "network-share-$idx",
                        )
                        LinearProgressIndicator(
                            progress = { animatedShare },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = barColor,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        )
                    }
                }
            }
        }
    }
}
