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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.odometrix.core.designsystem.*
import app.odometrix.core.maps.GeoPoint
import app.odometrix.core.maps.MapLocationPin
import app.odometrix.core.maps.NavigationIntents
import app.odometrix.core.maps.OverviewDriveWave
import app.odometrix.core.maps.RiviamigoMapSurface
import app.odometrix.core.model.*
import kotlin.math.roundToInt

/**
 * Stitch-aligned Material 3 Expressive Vehicle Overview hero + separate Location Map card:
 * - Card 1: Title + subtitle on left, single active status pill on right; clean tappable artwork;
 *   oversized SoC % + range + Limit + 10-segment pill battery bar; compact 3-column stat strip.
 * - Card 2 (separate card when coordinates exist): Edge-to-edge map + city/freshness + Navigate pill.
 */
@Composable
fun OverviewVehicleWidget(
    vehicle: VehicleSummary?,
    status: VehicleStatus?,
    navigation: LiveNavigationState?,
    serverBaseUrl: String?,
    units: UnitPreferences,
    @Suppress("UNUSED_PARAMETER") overviewView: String, // kept for signature compatibility
    mapExpanded: Boolean,
    mapStyle: String = "follow-theme",
    @Suppress("UNUSED_PARAMETER") onToggleView: (String) -> Unit,
    @Suppress("UNUSED_PARAMETER") onToggleMapExpanded: (Boolean) -> Unit,
    onOpenSpatialStatus: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = OdometrixTheme.tokens
    val haptics = rememberAppHaptics()
    val context = LocalContext.current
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
    val isCharging = status?.isCharging == true
    val socTone = if (isCharging) tokens.statusWarning else socStatusColor(soc)
    val vehicleDisplayName = vehicle?.effectiveName ?: "Vehicle Overview"

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ExpressiveCard(
            emphasized = isCharging,
            shape = MaterialTheme.shapes.extraLarge,
            onClick = onOpenSpatialStatus,
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header: Vehicle name + concise subtitle on left, SINGLE active status pill on right
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = vehicleDisplayName,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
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

                    val pillIcon = when {
                        isCharging -> Icons.Rounded.Bolt
                        status?.isDriving == true -> Icons.Rounded.Navigation
                        spatial.isSleeping -> Icons.Rounded.Bedtime
                        spatial.overallLockState == SpatialLockState.UNLOCKED -> Icons.Rounded.LockOpen
                        else -> Icons.Rounded.Lock
                    }
                    val pillLabel = when {
                        isCharging -> UnitConverter.formatPower(status?.chargePowerKw, fallback = "Charging")
                        status?.isDriving == true -> "Driving"
                        spatial.isSleeping -> "Asleep"
                        spatial.openClosureCount > 0 -> "${spatial.openClosureCount} open"
                        spatial.overallLockState == SpatialLockState.UNLOCKED -> "Unlocked"
                        spatial.overallLockState == SpatialLockState.LOCKED -> "Locked"
                        else -> status?.powerState?.humanizeTelemetry("Ready") ?: "Ready"
                    }
                    val pillColor = when {
                        isCharging -> tokens.statusWarning
                        status?.isDriving == true -> tokens.statusInfo
                        spatial.openClosureCount > 0 || spatial.overallLockState == SpatialLockState.UNLOCKED -> tokens.statusWarning
                        spatial.overallLockState == SpatialLockState.LOCKED -> tokens.statusPositive
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val pillBg = when {
                        isCharging -> tokens.statusWarning.copy(alpha = if (tokens.isDark) 0.22f else 0.16f)
                        status?.isDriving == true -> tokens.statusInfo.copy(alpha = if (tokens.isDark) 0.22f else 0.14f)
                        spatial.openClosureCount > 0 || spatial.overallLockState == SpatialLockState.UNLOCKED -> tokens.statusWarning.copy(alpha = if (tokens.isDark) 0.20f else 0.14f)
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                    Surface(
                        shape = CircleShape,
                        color = pillBg,
                        onClick = {
                            haptics.click()
                            onOpenSpatialStatus?.invoke()
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = pillIcon,
                                contentDescription = null,
                                tint = pillColor,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = pillLabel,
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = pillColor,
                                maxLines = 1,
                            )
                        }
                    }
                }

                // Clean full-width vehicle artwork — zero borders, zero overlaid pills; tap opens Spatial Status
                val inspectDescription = "Inspect $vehicleDisplayName spatial status"
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = if (spatial.hasAnyAlert) {
                        tokens.statusWarning
                            .copy(alpha = if (tokens.isDark) 0.10f else 0.07f)
                            .compositeOver(MaterialTheme.colorScheme.surfaceContainerHigh)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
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
                            .height(172.dp),
                    ) {
                        AuthenticatedVehicleArtwork(
                            vehicle = vehicle,
                            serverBaseUrl = serverBaseUrl,
                            usage = "side",
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                        if (onOpenSpatialStatus != null) {
                            val statusPillTone = if (spatial.hasAnyAlert) tokens.statusWarning else MaterialTheme.colorScheme.onSurface
                            val statusPillBg = if (spatial.hasAnyAlert) {
                                tokens.statusWarning
                                    .copy(alpha = if (tokens.isDark) 0.22f else 0.14f)
                                    .compositeOver(MaterialTheme.colorScheme.surfaceContainerLow)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f)
                            }
                            Surface(
                                shape = CircleShape,
                                color = statusPillBg,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = if (spatial.hasAnyAlert) {
                                            val count = spatial.openClosureCount + spatial.openWindowCount + spatial.tireAlertCount
                                            if (count > 0) "$count alert${if (count > 1) "s" else ""}" else "Details"
                                        } else {
                                            "Vehicle status"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = statusPillTone,
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = statusPillTone,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Battery SoC % + range + Limit (directly on hero card, no nested box)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = soc?.let { "${it.roundToInt()}%" } ?: "—",
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = if (soc != null) socTone else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = UnitConverter.formatDistance(status?.effectiveRangeMiles, units, decimals = 0, fallback = "—"),
                                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(bottom = 5.dp),
                            )
                        }
                        if (limit != null) {
                            Text(
                                text = "Limit ${limit.roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                    }

                    // 10-segment rounded pill battery bar with target limit indicator
                    val totalSegments = 10
                    val filledSegments = (((soc ?: 0.0) / 100.0) * totalSegments).roundToInt().coerceIn(0, totalSegments)
                    val limitIndex = limit?.let { (((it / 100.0) * totalSegments).roundToInt() - 1).coerceIn(0, totalSegments - 1) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        repeat(totalSegments) { idx ->
                            val isLit = idx < filledSegments
                            val isLimitBoundary = limitIndex != null && idx == limitIndex && !isLit
                            val segColor by animateColorAsState(
                                targetValue = when {
                                    isLit -> socTone
                                    isLimitBoundary -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                animationSpec = tween(240),
                                label = "home-soc-seg-$idx",
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(segColor),
                            )
                        }
                    }
                }

                // Compact tonal 3-column summary strip (matches Stitch Vehicle.html)
                val stripItems = if (isCharging) {
                    listOf(
                        InlineMetricItem(
                            label = "Power",
                            value = UnitConverter.formatPower(status?.chargePowerKw, fallback = "—"),
                            valueColor = tokens.statusWarning,
                        ),
                        InlineMetricItem(
                            label = "Drive mode",
                            value = status?.driveMode.humanizeTelemetry("—"),
                        ),
                        InlineMetricItem(
                            label = "Odometer",
                            value = UnitConverter.formatDistance(status?.effectiveOdometerMiles, units, decimals = 0, fallback = "—"),
                        ),
                    )
                } else {
                    listOf(
                        InlineMetricItem(
                            label = "Odometer",
                            value = UnitConverter.formatDistance(status?.effectiveOdometerMiles, units, decimals = 0, fallback = "—"),
                        ),
                        InlineMetricItem(
                            label = "Drive mode",
                            value = status?.driveMode.humanizeTelemetry("—"),
                        ),
                        InlineMetricItem(
                            label = "Cabin",
                            value = UnitConverter.formatTemperature(status?.cabinTempC, units, fallback = "—"),
                        ),
                    )
                }
                InlineMetricStrip(items = stripItems)
            }
        }

        // Separate Stitch-aligned Location Map Card (edge-to-edge map + city/address + Navigate pill)
        if (vehicleGeoPoint != null) {
            val activeStop = navigation?.takeIf { it.active }?.route?.stops?.lastOrNull()
            val mapNavTarget = activeStop?.let { GeoPoint(it.latitude, it.longitude) } ?: vehicleGeoPoint
            val mapNavLabel = activeStop?.name?.takeIf { it.isNotBlank() } ?: vehicleDisplayName
            val locationTitle = activeStop?.name?.takeIf { it.isNotBlank() } ?: "Parked location"
            val coordsFallback = "${"%.4f".format(vehicleGeoPoint.latitude)}, ${"%.4f".format(vehicleGeoPoint.longitude)}"
            val locationSubtitle = when {
                status?.isDriving == true -> "Driving · Live telemetry"
                isCharging -> "Charging · Live telemetry"
                else -> coordsFallback
            }

            val vehicleMapPins = remember(vehicleGeoPoint, activeStop, vehicleDisplayName, locationSubtitle) {
                buildList {
                    add(
                        MapLocationPin(
                            id = "vehicle",
                            name = vehicleDisplayName,
                            address = locationSubtitle,
                            badge = if (isCharging) "Charging" else if (status?.isDriving == true) "Driving" else "Parked",
                            detail = "${"%.4f".format(vehicleGeoPoint.latitude)}, ${"%.4f".format(vehicleGeoPoint.longitude)}",
                            point = vehicleGeoPoint,
                        ),
                    )
                    if (activeStop != null && (activeStop.latitude != 0.0 || activeStop.longitude != 0.0)) {
                        add(
                            MapLocationPin(
                                id = "destination",
                                name = activeStop.name?.takeIf { it.isNotBlank() } ?: "Destination",
                                address = null,
                                badge = "Destination",
                                detail = null,
                                point = GeoPoint(activeStop.latitude, activeStop.longitude),
                            ),
                        )
                    }
                }
            }

            ExpressiveCard(shape = MaterialTheme.shapes.extraLarge) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    RiviamigoMapSurface(
                        routes = emptyList(),
                        locations = vehicleMapPins,
                        height = if (mapExpanded) 240.dp else 180.dp,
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
                            if (status?.isDriving == true) {
                                OverviewDriveWave(
                                    status = status,
                                    navigation = navigation,
                                    units = units,
                                    modifier = Modifier.align(Alignment.BottomCenter),
                                )
                            }
                        },
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = locationTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = locationSubtitle,
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            onClick = {
                                haptics.click()
                                NavigationIntents.openLocation(
                                    context = context,
                                    latitude = mapNavTarget.latitude,
                                    longitude = mapNavTarget.longitude,
                                    label = mapNavLabel,
                                )
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NearMe,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Navigate",
                                    style = MaterialTheme.typography.labelMedium,
                                )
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
