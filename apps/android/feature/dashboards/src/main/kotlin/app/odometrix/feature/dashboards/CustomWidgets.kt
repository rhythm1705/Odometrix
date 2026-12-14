package app.odometrix.feature.dashboards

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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.odometrix.core.designsystem.*
import app.odometrix.core.maps.GeoPoint
import app.odometrix.core.maps.OverviewDriveWave
import app.odometrix.core.maps.RiviamigoMapSurface
import app.odometrix.core.model.*
import kotlin.math.roundToInt

/**
 * Native Material 3 Expressive homepage vehicle & battery card:
 * - Top-left vehicle badge + name/model; top-right interactive Cluster/Map segmented toggle
 * - Prominent uncluttered vehicle artwork clickable (`Role.Button` + haptics) to open the Spatial Vehicle Status screen
 * - Clean M3 Expressive battery section (tabular SoC %, range, linear segmented battery bar with target limit marker, concise tonal status pills)
 * - Toggleable Cluster summary or Live Location Map below
 */
@OptIn(ExperimentalLayoutApi::class)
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
    onOpenSpatialStatus: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = OdometrixTheme.tokens
    val haptics = rememberAppHaptics()
    var wholeRouteMode by remember { mutableStateOf(false) }
    val vehicleGeoPoint = remember(status?.resolvedLocation) {
        status?.resolvedLocation?.let {
            val lat = it.resolvedLat
            val lng = it.resolvedLng
            if (lat != null && lng != null) GeoPoint(lat, lng) else null
        }
    }

    val spatial = remember(vehicle, status, units) {
        VehicleSpatialStatus.from(vehicle, status, units)
    }
    val soc = status?.batteryLevel?.coerceIn(0.0, 100.0)
    val limit = status?.batteryLimit?.coerceIn(0.0, 100.0)
    val socTone = socStatusColor(soc)
    val vehicleDisplayName = vehicle?.effectiveName ?: "Vehicle Overview"
    val isPickup = VehicleCapabilities.isPickup(vehicle?.model)

    ExpressiveCard(modifier = modifier, emphasized = status?.isCharging == true) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header: top-left category icon + vehicle identity, top-right Cluster/Map toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExpressiveIconBadge(
                    icon = if (isPickup) Icons.Rounded.LocalShipping else Icons.Rounded.DirectionsCar,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(40.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = vehicleDisplayName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOfNotNull(vehicle?.year?.toString(), vehicle?.model, vehicle?.trim)
                            .joinToString(" · ")
                            .ifBlank { status?.powerState?.humanizeTelemetry() ?: "Live telemetry" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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

            // Prominent uncluttered vehicle artwork — clickable to open Spatial Vehicle Status screen
            val inspectDescription = "Inspect $vehicleDisplayName spatial status"
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = if (spatial.hasAnyAlert) {
                    BorderStroke(1.dp, tokens.statusWarning.copy(alpha = 0.55f))
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .then(
                        if (onOpenSpatialStatus != null) {
                            Modifier
                                .semantics(mergeDescendants = true) {
                                    role = Role.Button
                                    contentDescription = inspectDescription
                                }
                                .clickable(role = Role.Button) {
                                    haptics.click()
                                    onOpenSpatialStatus()
                                }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    AuthenticatedVehicleArtwork(
                        vehicle = vehicle,
                        serverBaseUrl = serverBaseUrl,
                        usage = "side",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 14.dp),
                    )
                    if (onOpenSpatialStatus != null) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                            modifier = Modifier.align(Alignment.BottomEnd),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = if (spatial.hasAnyAlert) {
                                        val count = spatial.openClosureCount + spatial.openWindowCount + spatial.tireAlertCount
                                        if (count > 0) "$count Status Alert${if (count > 1) "s" else ""}" else "Inspect Status"
                                    } else {
                                        "Vehicle Status"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (spatial.hasAnyAlert) tokens.statusWarning else MaterialTheme.colorScheme.onSurface,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = if (spatial.hasAnyAlert) tokens.statusWarning else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Material 3 Expressive Battery & Range section
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Battery & Range",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = soc?.let { "${it.roundToInt()}%" } ?: UnitConverter.NO_DATA,
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = if (soc != null) socTone else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = UnitConverter.formatDistance(status?.effectiveRangeMiles, units, decimals = 0),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(bottom = 3.dp),
                                )
                            }
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (status?.isCharging == true) {
                                Text(
                                    text = UnitConverter.formatPower(status.chargePowerKw),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = tokens.statusPositive,
                                )
                            }
                            if (limit != null) {
                                Text(
                                    text = "Limit ${limit.roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // Clean 10-segment Expressive Battery Indicator with Target Limit marker
                    val totalSegments = 10
                    val filledSegments = (((soc ?: 0.0) / 100.0) * totalSegments).roundToInt().coerceIn(0, totalSegments)
                    val limitIndex = limit?.let { (((it / 100.0) * totalSegments).roundToInt() - 1).coerceIn(0, totalSegments - 1) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        repeat(totalSegments) { idx ->
                            val isLit = idx < filledSegments
                            val isLimitBoundary = limitIndex != null && idx == limitIndex && !isLit
                            val segColor by animateColorAsState(
                                targetValue = when {
                                    isLit -> if (status?.isCharging == true) tokens.accent else socTone
                                    isLimitBoundary -> tokens.statusInfo.copy(alpha = 0.45f)
                                    else -> MaterialTheme.colorScheme.surfaceContainerLowest
                                },
                                animationSpec = tween(240),
                                label = "home-soc-seg-$idx",
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(segColor),
                            )
                        }
                    }
                }
            }

            // Concise Tonal Status Pills (high-signal vehicle summary only; details live on Spatial Status screen)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val lockIcon = when (spatial.overallLockState) {
                    SpatialLockState.LOCKED -> Icons.Rounded.Lock
                    SpatialLockState.UNLOCKED -> Icons.Rounded.LockOpen
                    SpatialLockState.UNKNOWN -> Icons.Rounded.Lock
                }
                val lockLabel = when {
                    spatial.openClosureCount > 0 -> "${spatial.openClosureCount} Open"
                    spatial.overallLockState == SpatialLockState.LOCKED -> "Locked"
                    spatial.overallLockState == SpatialLockState.UNLOCKED -> "Unlocked"
                    else -> "Status Unknown"
                }
                val lockTone = when {
                    spatial.openClosureCount > 0 || spatial.overallLockState == SpatialLockState.UNLOCKED -> tokens.statusWarning
                    spatial.overallLockState == SpatialLockState.LOCKED -> tokens.statusPositive
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                OverviewStatusChip(
                    icon = lockIcon,
                    label = lockLabel,
                    tone = lockTone,
                    emphasized = spatial.openClosureCount > 0 || spatial.overallLockState == SpatialLockState.UNLOCKED,
                    onClick = {
                        haptics.click()
                        onOpenSpatialStatus?.invoke()
                    },
                )

                val stateLabel = when {
                    status?.isCharging == true -> "Charging"
                    status?.isDriving == true -> "Driving"
                    spatial.isSleeping -> "Asleep"
                    spatial.isTelemetryStale -> "Telemetry Stale"
                    else -> status?.powerState?.humanizeTelemetry("Ready") ?: "Ready"
                }
                val stateTone = when {
                    status?.isCharging == true -> tokens.accent
                    status?.isDriving == true -> tokens.statusInfo
                    spatial.isTelemetryStale -> tokens.statusWarning
                    else -> tokens.statusPositive
                }
                val stateIcon = when {
                    status?.isCharging == true -> Icons.Rounded.Bolt
                    status?.isDriving == true -> Icons.Rounded.Navigation
                    spatial.isSleeping -> Icons.Rounded.Bedtime
                    else -> Icons.Rounded.Sensors
                }
                OverviewStatusChip(
                    icon = stateIcon,
                    label = stateLabel,
                    tone = stateTone,
                    emphasized = status?.isCharging == true || spatial.isTelemetryStale,
                    onClick = {
                        haptics.click()
                        onOpenSpatialStatus?.invoke()
                    },
                )

                if (spatial.tireAlertCount > 0) {
                    OverviewStatusChip(
                        icon = Icons.Rounded.TireRepair,
                        label = "${spatial.tireAlertCount} Tire Alert${if (spatial.tireAlertCount > 1) "s" else ""}",
                        tone = tokens.statusDanger,
                        emphasized = true,
                        onClick = {
                            haptics.click()
                            onOpenSpatialStatus?.invoke()
                        },
                    )
                }

                status?.resolvedPreconditioningLabel?.let { preconLabel ->
                    OverviewStatusChip(
                        icon = Icons.Rounded.AcUnit,
                        label = preconLabel,
                        tone = MaterialTheme.colorScheme.onSecondaryContainer,
                        emphasized = false,
                        containerColorOverride = MaterialTheme.colorScheme.secondaryContainer,
                        onClick = {
                            haptics.click()
                            onOpenSpatialStatus?.invoke()
                        },
                    )
                }
                if (status?.isPetModeActive == true) {
                    val petOk = status.petModeTempOk != false
                    OverviewStatusChip(
                        icon = Icons.Rounded.Pets,
                        label = if (petOk) "Pet Mode" else "Pet Mode Alert",
                        tone = if (petOk) tokens.statusPositive else tokens.statusDanger,
                        emphasized = true,
                        onClick = {
                            haptics.click()
                            onOpenSpatialStatus?.invoke()
                        },
                    )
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
                    val mapNavLabel = activeStop?.name?.takeIf { it.isNotBlank() } ?: vehicleDisplayName
                    RiviamigoMapSurface(
                        routes = emptyList(),
                        height = if (mapExpanded) 300.dp else 210.dp,
                        vehicleLocation = vehicleGeoPoint,
                        vehicleFacingDeg = (status?.facingDeg ?: status?.headingDeg)?.toFloat(),
                        navigation = navigation,
                        mapStyle = mapStyle,
                        interactive = false,
                        popupTitle = vehicleDisplayName,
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
                        "Outside / Cabin" to "${UnitConverter.formatTemperature(status?.outsideTempC, units)} · ${UnitConverter.formatTemperature(status?.cabinTempC, units)}",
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
                                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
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
    val tokens = OdometrixTheme.tokens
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
    val tokens = OdometrixTheme.tokens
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
                    text = UnitConverter.formatPower(liveSession?.resolvedPowerKw ?: status?.chargePowerKw, fallback = "—"),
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
                Text("Added ${UnitConverter.formatEnergy(liveSession?.resolvedEnergyKwh, fallback = "—")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Left ${liveSession?.resolvedTimeRemainingMin?.roundToInt()?.let { "${it}m" } ?: "—"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    val tokens = OdometrixTheme.tokens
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
    val tokens = OdometrixTheme.tokens
    ExpressiveCard(modifier = modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ExpressiveSectionHeader(
                title = "Charging Networks",
                leading = {
                    ExpressiveIconBadge(
                        icon = Icons.Rounded.EvStation,
                        containerColor = tokens.accent.copy(alpha = if (tokens.isDark) 0.18f else 0.12f),
                        contentColor = tokens.accent,
                    )
                },
            )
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
