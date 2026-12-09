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
    @Suppress("UNUSED_PARAMETER") onToggleMapExpanded: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = RiviamigoTheme.tokens
    val haptics = rememberAppHaptics()
    var wholeRouteMode by remember { mutableStateOf(false) }
    var showLockDetails by remember { mutableStateOf(false) }
    val vehicleGeoPoint = remember(status?.resolvedLocation) {
        status?.resolvedLocation?.let {
            val lat = it.resolvedLat
            val lng = it.resolvedLng
            if (lat != null && lng != null) GeoPoint(lat, lng) else null
        }
    }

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
                            .ifBlank { status?.powerState?.humanizeTelemetry() ?: "Live telemetry" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            haptics.click()
                            showLockDetails = true
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = when {
                                !lockKnown -> MaterialTheme.colorScheme.onSurfaceVariant
                                allLocked -> tokens.statusPositive
                                else -> tokens.statusWarning
                            },
                        ),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = if (allLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = if (allLocked) "Vehicle locked" else "Vehicle unlocked",
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Icon(
                        Icons.Rounded.Sensors,
                        contentDescription = if (isFresh) "Telemetry fresh" else "Telemetry stale",
                        tint = telemetryColor,
                        modifier = Modifier.size(18.dp),
                    )
                    SingleChoiceSegmentedButtonRow {
                        SegmentedButton(
                            selected = overviewView == "cluster",
                            onClick = {
                                haptics.toggle(true)
                                onToggleView("cluster")
                            },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            icon = {},
                        ) {
                            Icon(Icons.Rounded.Speed, contentDescription = "Cluster view", modifier = Modifier.size(18.dp))
                        }
                        SegmentedButton(
                            selected = overviewView == "map",
                            onClick = {
                                haptics.toggle(true)
                                onToggleView("map")
                            },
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
                            text = soc?.let { "${it.roundToInt()}%" } ?: UnitConverter.NO_DATA,
                            style = if (soc != null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelMedium,
                            color = if (soc != null) socTone else MaterialTheme.colorScheme.onSurfaceVariant,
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
                    if (status?.isChargePortOpen == true) {
                        ClosureBadge(
                            label = "Charge Port",
                            closed = false,
                            modifier = Modifier.align(Alignment.CenterStart),
                        )
                    }
                    if (status != null && status.openDoorLabels.isNotEmpty()) {
                        ClosureBadge(
                            label = if (status.openDoorLabels.size == 1) "${status.openDoorLabels.first()} Door" else "${status.openDoorLabels.size} Doors",
                            closed = false,
                            modifier = Modifier.align(Alignment.CenterEnd),
                        )
                    }

                    val knownTires = listOfNotNull(
                        status?.tireFlPsi,
                        status?.tireFrPsi,
                        status?.tireRlPsi,
                        status?.tireRrPsi,
                    )
                    val peerAvgPsi = if (knownTires.size >= 2) knownTires.average() else null
                    TirePill(status?.tireFlPsi, status?.tireFlStatus, units, peerAvgPsi, Modifier.align(Alignment.TopStart).padding(top = 28.dp))
                    TirePill(status?.tireFrPsi, status?.tireFrStatus, units, peerAvgPsi, Modifier.align(Alignment.TopEnd).padding(top = 28.dp))
                    TirePill(status?.tireRlPsi, status?.tireRlStatus, units, peerAvgPsi, Modifier.align(Alignment.BottomStart).padding(bottom = 28.dp))
                    TirePill(status?.tireRrPsi, status?.tireRrStatus, units, peerAvgPsi, Modifier.align(Alignment.BottomEnd).padding(bottom = 28.dp))
                }
            }

            // Live Closures, Windows & Cabin Climate status strip (R2 Parallax + R1 parity)
            if (status != null) {
                val gateLabel = if (gateCapability == VehicleGateCapability.TAILGATE) "Tailgate" else "Liftgate"
                val gateClosed = if (gateCapability == VehicleGateCapability.TAILGATE) status.closureTailgateClosed else status.closureLiftgateClosed
                val openDoors = status.openDoorLabels
                val openWindows = status.openWindowLabels
                val hasClosureOrClimateInfo =
                    status.allDoorsClosed != null ||
                        status.allWindowsClosed != null ||
                        status.closureFrunkClosed != null ||
                        gateClosed != null ||
                        status.isChargePortOpen != null ||
                        status.isPreconditioningActive ||
                        status.isDefrostActive == true ||
                        status.isPetModeActive == true ||
                        status.anySeatClimateActive

                if (hasClosureOrClimateInfo) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Doors summary
                        if (status.allDoorsClosed != null) {
                            val doorsOpen = openDoors.isNotEmpty()
                            OverviewStatusChip(
                                icon = if (doorsOpen) Icons.Rounded.SensorDoor else Icons.Rounded.CheckCircle,
                                label = when {
                                    openDoors.size == 1 -> "${openDoors.first()} Door Open"
                                    openDoors.size > 1 -> "${openDoors.size} Doors Open"
                                    else -> "Doors Closed"
                                },
                                tone = if (doorsOpen) tokens.statusWarning else tokens.statusPositive,
                                emphasized = doorsOpen,
                                onClick = {
                                    haptics.click()
                                    showLockDetails = true
                                },
                            )
                        }

                        // Windows summary (incl. R2 rear liftgate window)
                        if (status.allWindowsClosed != null) {
                            val windowsOpen = openWindows.isNotEmpty()
                            OverviewStatusChip(
                                icon = if (windowsOpen) Icons.Rounded.Window else Icons.Rounded.CheckCircle,
                                label = when {
                                    openWindows.size == 1 -> "${openWindows.first()} Window Open"
                                    openWindows.size > 1 -> "${openWindows.size} Windows Open"
                                    else -> "Windows Closed"
                                },
                                tone = if (windowsOpen) tokens.statusWarning else tokens.statusPositive,
                                emphasized = windowsOpen,
                                onClick = {
                                    haptics.click()
                                    showLockDetails = true
                                },
                            )
                        }

                        // Frunk / Liftgate / Charge Port open alerts
                        if (status.closureFrunkClosed == false) {
                            OverviewStatusChip(
                                icon = Icons.Rounded.DirectionsCar,
                                label = "Frunk Open",
                                tone = tokens.statusWarning,
                                emphasized = true,
                                onClick = {
                                    haptics.click()
                                    showLockDetails = true
                                },
                            )
                        }
                        if (gateClosed == false) {
                            OverviewStatusChip(
                                icon = Icons.Rounded.DirectionsCar,
                                label = "$gateLabel Open",
                                tone = tokens.statusWarning,
                                emphasized = true,
                                onClick = {
                                    haptics.click()
                                    showLockDetails = true
                                },
                            )
                        }
                        if (status.isChargePortOpen == true) {
                            OverviewStatusChip(
                                icon = Icons.Rounded.EvStation,
                                label = "Charge Port Open",
                                tone = if (status.isPluggedIn) tokens.statusInfo else tokens.statusWarning,
                                emphasized = true,
                                onClick = {
                                    haptics.click()
                                    showLockDetails = true
                                },
                            )
                        }

                        // Active Cabin Preconditioning / Defrost / Pet Mode / Seat Climate
                        status.resolvedPreconditioningLabel?.let { preconLabel ->
                            OverviewStatusChip(
                                icon = Icons.Rounded.AcUnit,
                                label = preconLabel,
                                tone = MaterialTheme.colorScheme.onSecondaryContainer,
                                emphasized = false,
                                containerColorOverride = MaterialTheme.colorScheme.secondaryContainer,
                                onClick = {
                                    haptics.click()
                                    showLockDetails = true
                                },
                            )
                        }
                        if (status.isDefrostActive == true) {
                            OverviewStatusChip(
                                icon = Icons.Rounded.Whatshot,
                                label = "Defrost Active",
                                tone = tokens.statusWarning,
                                emphasized = true,
                                onClick = {
                                    haptics.click()
                                    showLockDetails = true
                                },
                            )
                        }
                        if (status.isPetModeActive == true) {
                            val petOk = status.petModeTempOk != false
                            OverviewStatusChip(
                                icon = Icons.Rounded.Pets,
                                label = if (petOk) "Pet Mode On" else "Pet Mode Temp Alert",
                                tone = if (petOk) tokens.statusPositive else tokens.statusDanger,
                                emphasized = true,
                                onClick = {
                                    haptics.click()
                                    showLockDetails = true
                                },
                            )
                        }
                        if (status.anySeatClimateActive) {
                            OverviewStatusChip(
                                icon = Icons.Rounded.AirlineSeatReclineNormal,
                                label = "Seat Climate On",
                                tone = tokens.accent,
                                emphasized = true,
                                onClick = {
                                    haptics.click()
                                    showLockDetails = true
                                },
                            )
                        }
                    }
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
                    val activeStop = navigation?.takeIf { it.active }?.route?.stops?.lastOrNull()
                    val mapNavTarget = activeStop?.let { GeoPoint(it.latitude, it.longitude) } ?: vehicleGeoPoint
                    val mapNavLabel = activeStop?.name?.takeIf { it.isNotBlank() } ?: vehicle?.effectiveName ?: "Vehicle Location"
                    RiviamigoMapSurface(
                        routes = emptyList(),
                        height = if (mapExpanded) 300.dp else 210.dp,
                        vehicleLocation = vehicleGeoPoint,
                        vehicleFacingDeg = (status?.facingDeg ?: status?.headingDeg)?.toFloat(),
                        navigation = navigation,
                        mapStyle = mapStyle,
                        interactive = false,
                        popupTitle = vehicle?.effectiveName ?: "Vehicle Location",
                        navigationTarget = mapNavTarget,
                        navigationLabel = mapNavLabel,
                        wholeRouteMode = wholeRouteMode,
                        onToggleWholeRoute = {
                            haptics.toggle(!wholeRouteMode)
                            wholeRouteMode = !wholeRouteMode
                        },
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
                        "Drive Mode" to status?.driveMode.humanizeTelemetry(UnitConverter.NO_DATA),
                        "Outside Temp" to UnitConverter.formatTemperature(status?.outsideTempC, units),
                        "Cabin Temp" to UnitConverter.formatTemperature(status?.cabinTempC, units),
                        "Software" to (status?.otaCurrentVersion?.takeIf { it.isNotBlank() } ?: UnitConverter.NO_DATA),
                    )
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                            rows.forEachIndexed { idx, (label, value) ->
                                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                val isMissing = value == UnitConverter.NO_DATA
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = value,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (isMissing) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLockDetails) {
        val gateLabel = if (gateCapability == VehicleGateCapability.TAILGATE) "Tailgate" else "Liftgate"
        val gateClosed = if (gateCapability == VehicleGateCapability.TAILGATE) status?.closureTailgateClosed else status?.closureLiftgateClosed
        val gateLocked = if (gateCapability == VehicleGateCapability.TAILGATE) status?.closureTailgateLocked else status?.closureLiftgateLocked
        AlertDialog(
            onDismissRequest = { showLockDetails = false },
            title = { Text(if (allLocked && status?.allDoorsClosed != false) "Closures & Cabin Status" else "Open or Unlocked Closures") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Doors & Compartments",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    listOf(
                        Triple("Front Left Door", status?.doorFrontLeftClosed, status?.doorFrontLeftLocked),
                        Triple("Front Right Door", status?.doorFrontRightClosed, status?.doorFrontRightLocked),
                        Triple("Rear Left Door", status?.doorRearLeftClosed, status?.doorRearLeftLocked),
                        Triple("Rear Right Door", status?.doorRearRightClosed, status?.doorRearRightLocked),
                        Triple("Frunk", status?.closureFrunkClosed, status?.closureFrunkLocked),
                        Triple(gateLabel, gateClosed, gateLocked),
                        Triple("Charge Port", status?.isChargePortOpen?.let { !it }, null),
                    ).forEach { (name, closed, locked) ->
                        val stateParts = buildList {
                            when (closed) {
                                true -> add("Closed")
                                false -> add("Open")
                                null -> Unit
                            }
                            when (locked) {
                                true -> add("Locked")
                                false -> add("Unlocked")
                                null -> Unit
                            }
                        }
                        val isAlert = closed == false || locked == false
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = stateParts.joinToString(" · ").ifEmpty { "Unavailable" },
                                style = MaterialTheme.typography.labelLarge,
                                color = when {
                                    isAlert -> tokens.statusWarning
                                    stateParts.isNotEmpty() -> tokens.statusPositive
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }

                    val windows = listOf(
                        "Front Left" to status?.windowFlClosed,
                        "Front Right" to status?.windowFrClosed,
                        "Rear Left" to status?.windowRlClosed,
                        "Rear Right" to status?.windowRrClosed,
                        "Rear Window" to status?.windowRearClosed,
                    ).filter { it.second != null }

                    if (windows.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = "Windows",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        windows.forEach { (name, closed) ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = if (closed == true) "Closed" else "Open",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (closed == true) tokens.statusPositive else tokens.statusWarning,
                                )
                            }
                        }
                    }

                    val climateEntries = listOfNotNull(
                        status?.cabinPreconStatus?.takeIf { it.isNotBlank() }?.let {
                            "Preconditioning" to (status.resolvedPreconditioningLabel ?: "Off")
                        },
                        status?.isDefrostActive?.let { "Defrost" to if (it) "Active" else "Off" },
                        status?.isPetModeActive?.let {
                            "Pet Mode" to if (it) {
                                if (status.petModeTempOk == false) "Active · Check Temp" else "Active"
                            } else "Off"
                        },
                    )
                    if (climateEntries.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = "Cabin Climate",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        climateEntries.forEach { (name, value) ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (value == "Off") MaterialTheme.colorScheme.onSurfaceVariant else tokens.statusInfo,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLockDetails = false }) { Text("Close") } },
        )
    }
}

@Composable
private fun OverviewStatusChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tone: androidx.compose.ui.graphics.Color,
    emphasized: Boolean,
    containerColorOverride: androidx.compose.ui.graphics.Color? = null,
    onClick: () -> Unit,
) {
    val tokens = RiviamigoTheme.tokens
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = containerColorOverride ?: if (emphasized) {
            tone.copy(alpha = if (tokens.isDark) 0.22f else 0.14f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = if (emphasized && containerColorOverride == null) BorderStroke(1.dp, tone.copy(alpha = 0.45f)) else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tone,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (emphasized || containerColorOverride != null) tone else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun TirePill(
    psi: Double?,
    status: String?,
    units: UnitPreferences,
    peerAveragePsi: Double? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = RiviamigoTheme.tokens
    val tone = tirePressureStatusColor(psi, status, peerAveragePsi)
    val isAlert = tone == tokens.statusDanger || tone == tokens.statusWarning
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
        border = if (isAlert) BorderStroke(1.dp, tone) else null,
    ) {
        Text(
            text = UnitConverter.formatPressure(psi, units, decimals = if (isAlert) 1 else 0),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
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
                Text("Left ${liveSession?.timeRemainingMin?.roundToInt()?.let { "${it}m" } ?: UnitConverter.NO_DATA}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            if (derate !in setOf("—", "Unavailable", UnitConverter.NO_DATA, "None", "Off", "false")) add("Charger Derate ($derate)")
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
