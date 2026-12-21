package app.odometrix.feature.dashboards

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.SensorDoor
import androidx.compose.material.icons.rounded.TireRepair
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Window
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.odometrix.core.designsystem.AuthenticatedVehicleArtwork
import app.odometrix.core.designsystem.ExpressiveCard
import app.odometrix.core.designsystem.ExpressiveIconBadge
import app.odometrix.core.designsystem.ExpressiveSectionHeader
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.designsystem.rememberAppHaptics
import app.odometrix.core.model.ClosureSlot
import app.odometrix.core.model.ClosureSpatialReading
import app.odometrix.core.model.SpatialAnchor
import app.odometrix.core.model.SpatialLockState
import app.odometrix.core.model.SpatialOpenState
import app.odometrix.core.model.SpatialStatusFilter
import app.odometrix.core.model.SpatialTireSeverity
import app.odometrix.core.model.TireSpatialReading
import app.odometrix.core.model.UnitConverter
import app.odometrix.core.model.VehicleSpatialStatus
import app.odometrix.core.model.VehicleSummary
import app.odometrix.core.model.WindowSpatialReading
import app.odometrix.core.model.humanizeTelemetry
import kotlin.math.roundToInt

private data class SpatialCalloutItem(
    val id: String,
    val title: String,
    val value: String,
    val anchor: SpatialAnchor,
    val tone: Color,
    val emphasized: Boolean,
    val icon: ImageVector? = null,
    val actionKind: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleSpatialStatusScreen(
    vehicleId: String,
    dashboardViewModel: DashboardViewModel,
    onBack: () -> Unit,
    controlsViewModel: VehicleControlsViewModel? = null,
    onOpenPhoneKeySettings: (() -> Unit)? = null,
) {
    val session by dashboardViewModel.sessionState.collectAsState()
    val liveStatus by dashboardViewModel.liveStatus.collectAsState()
    val snapshots by dashboardViewModel.snapshots.collectAsState()
    val localPrefs by dashboardViewModel.localPrefs.collectAsState()
    val haptics = rememberAppHaptics()

    val vehicle = remember(session.vehicles, session.selectedVehicle, vehicleId) {
        session.vehicles.firstOrNull { it.id == vehicleId } ?: session.selectedVehicle
    }
    val units = session.preferences.units
    val dashSnapshot = snapshots[dashboardViewModel.snapshotKey("dashboard", vehicle?.id, localPrefs.selectedTimeframePreset)]
    val resolvedStatus = remember(liveStatus, dashSnapshot, vehicle?.id) {
        liveStatus?.takeIf { it.vehicleId == null || it.vehicleId == vehicle?.id }
            ?: dashSnapshot?.overview?.live?.toVehicleStatus(vehicle?.id.orEmpty())
            ?: liveStatus
    }

    val spatial = remember(vehicle, resolvedStatus, units) {
        VehicleSpatialStatus.from(vehicle, resolvedStatus, units)
    }

    var selectedFilterName by rememberSaveable { mutableStateOf(SpatialStatusFilter.ALL.name) }
    val activeFilter = remember(selectedFilterName) {
        SpatialStatusFilter.entries.firstOrNull { it.name == selectedFilterName } ?: SpatialStatusFilter.ALL
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                title = {
                    Column {
                        Text(
                            text = "${spatial.vehicleName} Status",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = app.odometrix.core.model.TelemetryLabelFormatter.formatVehicleSubtitle(
                                year = vehicle?.year,
                                model = vehicle?.model,
                                trim = vehicle?.trim,
                                fallback = "Spatial Vehicle Overview",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        haptics.click()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = 920.dp)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = padding.calculateBottomPadding() + 28.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Overall Lock & Closure Summary Header
                item(key = "spatial-summary-header") {
                    SpatialSummaryHeaderCard(spatial = spatial)
                }

                // Category Filter Chip Row
                item(key = "spatial-filter-row") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SpatialStatusFilter.entries.forEach { filter ->
                            val selected = filter == activeFilter
                            val alertBadgeCount = when (filter) {
                                SpatialStatusFilter.ALL -> spatial.openClosureCount + spatial.openWindowCount + spatial.tireAlertCount
                                SpatialStatusFilter.TIRES -> spatial.tireAlertCount
                                SpatialStatusFilter.DOORS_AND_GATES -> spatial.openClosureCount + spatial.unlockedClosureCount
                                SpatialStatusFilter.WINDOWS -> spatial.openWindowCount
                            }
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    haptics.toggle(!selected)
                                    selectedFilterName = filter.name
                                },
                                label = {
                                    Text(
                                        text = if (alertBadgeCount > 0 && filter != SpatialStatusFilter.ALL) {
                                            "${filter.label} ($alertBadgeCount)"
                                        } else {
                                            filter.label
                                        },
                                    )
                                },
                            )
                        }
                    }
                }

                // Responsive Spatial Vehicle Canvas
                item(key = "spatial-canvas") {
                    SpatialVehicleCanvasCard(
                        vehicle = vehicle,
                        serverBaseUrl = session.activeServer?.baseUrl,
                        spatial = spatial,
                        activeFilter = activeFilter,
                    )
                }

                // Structured Detail Lists Matching Active Filter
                if (activeFilter == SpatialStatusFilter.ALL || activeFilter == SpatialStatusFilter.TIRES) {
                    item(key = "detail-tires") {
                        SpatialTiresDetailCard(
                            tires = spatial.tires,
                            targetPsi = vehicle?.targetTirePressurePsi,
                            isStale = spatial.isTelemetryStale,
                        )
                    }
                }

                if (activeFilter == SpatialStatusFilter.ALL || activeFilter == SpatialStatusFilter.DOORS_AND_GATES) {
                    item(key = "detail-closures") {
                        SpatialClosuresDetailCard(closures = spatial.closures)
                    }
                }

                if (activeFilter == SpatialStatusFilter.ALL || activeFilter == SpatialStatusFilter.WINDOWS) {
                    item(key = "detail-windows") {
                        SpatialWindowsDetailCard(windows = spatial.windows)
                    }
                }
            }
        }
    }
}

@Composable
private fun SpatialSummaryHeaderCard(
    spatial: VehicleSpatialStatus,
) {
    val tokens = OdometrixTheme.tokens
    val lockTone = when {
        spatial.hasAnyAlert -> tokens.statusWarning
        spatial.overallLockState == SpatialLockState.LOCKED -> tokens.statusPositive
        spatial.overallLockState == SpatialLockState.UNLOCKED -> tokens.statusWarning
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val lockIcon = when {
        spatial.isSleeping && spatial.overallLockState == SpatialLockState.UNKNOWN -> Icons.Rounded.Bedtime
        spatial.hasAnyAlert -> Icons.Rounded.Warning
        spatial.overallLockState == SpatialLockState.LOCKED -> Icons.Rounded.Lock
        spatial.overallLockState == SpatialLockState.UNLOCKED -> Icons.Rounded.LockOpen
        else -> Icons.AutoMirrored.Rounded.HelpOutline
    }
    val lastUpdatedLabel = remember(spatial.lastUpdatedIso) {
        UnitConverter.formatHumanDateTime(spatial.lastUpdatedIso, fallback = "No timestamp")
    }

    ExpressiveCard(emphasized = spatial.hasAnyAlert) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExpressiveIconBadge(
                    icon = lockIcon,
                    containerColor = lockTone.copy(alpha = if (tokens.isDark) 0.20f else 0.14f),
                    contentColor = lockTone,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = spatial.overallClosureSummary,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Updated $lastUpdatedLabel",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val statePillLabel = when {
                    spatial.isSleeping -> "Asleep"
                    spatial.isTelemetryStale -> "Stale"
                    else -> spatial.powerState?.humanizeTelemetry("Live") ?: "Live"
                }
                val statePillTone = when {
                    spatial.isTelemetryStale || spatial.isSleeping -> tokens.statusWarning
                    else -> tokens.statusPositive
                }
                Surface(
                    shape = CircleShape,
                    color = statePillTone.copy(alpha = if (tokens.isDark) 0.20f else 0.14f),
                ) {
                    Text(
                        text = statePillLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = statePillTone,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SpatialVehicleCanvasCard(
    vehicle: VehicleSummary?,
    serverBaseUrl: String?,
    spatial: VehicleSpatialStatus,
    activeFilter: SpatialStatusFilter,
) {
    val tokens = OdometrixTheme.tokens
    val neutralColor = MaterialTheme.colorScheme.onSurfaceVariant
    val callouts = remember(spatial, activeFilter, tokens, neutralColor) {
        buildSpatialCallouts(
            spatial = spatial,
            filter = activeFilter,
            positiveColor = tokens.statusPositive,
            warningColor = tokens.statusWarning,
            dangerColor = tokens.statusDanger,
            infoColor = tokens.statusInfo,
            neutralColor = neutralColor,
        )
    }

    ExpressiveCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpressiveSectionHeader(
                title = "Spatial Layout",
                subtitle = when (activeFilter) {
                    SpatialStatusFilter.ALL -> "Tires, frunk, rear gate & active alerts"
                    SpatialStatusFilter.TIRES -> "4-wheel TPMS readings"
                    SpatialStatusFilter.DOORS_AND_GATES -> "Doors, frunk, charge port & rear gate"
                    SpatialStatusFilter.WINDOWS -> "Window closure sensors"
                },
                leading = {
                    ExpressiveIconBadge(
                        icon = Icons.Rounded.DirectionsCar,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(36.dp),
                    )
                },
            )

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(356.dp)
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                val canvasHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val isNarrow = maxWidth < 360.dp
                val carWidth: Dp = if (isNarrow) 108.dp else 132.dp
                val badgeMaxWidth: Dp = if (isNarrow) 96.dp else 118.dp

                // Centered vehicle overhead artwork
                AuthenticatedVehicleArtwork(
                    vehicle = vehicle,
                    serverBaseUrl = serverBaseUrl,
                    usage = "overview",
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxHeight(0.76f)
                        .width(carWidth),
                )

                // Position badges at normalized (xFraction, yFraction) anchors with left/center/right gutter alignment
                callouts.forEach { callout ->
                    val isLeftGutter = callout.anchor.xFraction < 0.35f
                    val isRightGutter = callout.anchor.xFraction > 0.65f
                    val horizontalAlignment = when {
                        isLeftGutter -> Alignment.TopStart
                        isRightGutter -> Alignment.TopEnd
                        else -> Alignment.TopCenter
                    }
                    val targetY = ((callout.anchor.yFraction * canvasHeightPx) - 24f)
                        .roundToInt()
                        .coerceIn(8, (canvasHeightPx - 52f).roundToInt().coerceAtLeast(8))
                    val horizontalPad = if (isLeftGutter || isRightGutter) 10.dp else 0.dp

                    Box(
                        modifier = Modifier
                            .align(horizontalAlignment)
                            .padding(horizontal = horizontalPad)
                            .offset { IntOffset(0, targetY) }
                            .widthIn(max = badgeMaxWidth),
                    ) {
                        SpatialAnchorPill(callout = callout)
                    }
                }
            }
        }
    }
}

@Composable
private fun SpatialAnchorPill(
    callout: SpatialCalloutItem,
    onClick: (() -> Unit)? = null,
) {
    val tokens = OdometrixTheme.tokens
    val containerColor = if (callout.emphasized) {
        callout.tone.copy(alpha = if (tokens.isDark) 0.24f else 0.16f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f)
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (callout.emphasized) callout.tone.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = if (onClick != null) {
            Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
        } else {
            Modifier
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (callout.icon != null) {
                Icon(
                    imageVector = callout.icon,
                    contentDescription = null,
                    tint = callout.tone,
                    modifier = Modifier.size(13.dp),
                )
            }
            Column {
                Text(
                    text = callout.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = callout.value,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (callout.emphasized) callout.tone else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun buildSpatialCallouts(
    spatial: VehicleSpatialStatus,
    filter: SpatialStatusFilter,
    positiveColor: Color,
    warningColor: Color,
    dangerColor: Color,
    infoColor: Color,
    neutralColor: Color,
): List<SpatialCalloutItem> {
    fun tireTone(sev: SpatialTireSeverity): Color = when (sev) {
        SpatialTireSeverity.LOW -> dangerColor
        SpatialTireSeverity.HIGH, SpatialTireSeverity.STALE -> warningColor
        SpatialTireSeverity.NORMAL -> positiveColor
        SpatialTireSeverity.UNKNOWN -> neutralColor
    }

    fun closureTone(reading: ClosureSpatialReading): Color = when {
        reading.openState == SpatialOpenState.OPEN -> warningColor
        reading.lockState == SpatialLockState.UNLOCKED -> warningColor
        reading.openState == SpatialOpenState.CLOSED -> positiveColor
        else -> neutralColor
    }

    fun windowTone(reading: WindowSpatialReading): Color = when (reading.openState) {
        SpatialOpenState.OPEN -> warningColor
        SpatialOpenState.CLOSED -> positiveColor
        SpatialOpenState.UNKNOWN -> neutralColor
    }

    return when (filter) {
        SpatialStatusFilter.TIRES -> spatial.tires.map { tire ->
            SpatialCalloutItem(
                id = "tire-${tire.slot.name}",
                title = tire.slot.shortLabel,
                value = tire.formattedValue,
                anchor = tire.slot.anchor,
                tone = tireTone(tire.severity),
                emphasized = tire.isAlert || tire.severity == SpatialTireSeverity.STALE,
            )
        }

        SpatialStatusFilter.DOORS_AND_GATES -> spatial.closures.map { c ->
            SpatialCalloutItem(
                id = "closure-${c.slot.name}",
                title = when (c.slot) {
                    ClosureSlot.FRONT_LEFT_DOOR -> "FL Door"
                    ClosureSlot.FRONT_RIGHT_DOOR -> "FR Door"
                    ClosureSlot.REAR_LEFT_DOOR -> "RL Door"
                    ClosureSlot.REAR_RIGHT_DOOR -> "RR Door"
                    else -> c.label
                },
                value = when {
                    c.openState == SpatialOpenState.OPEN -> "Open"
                    c.lockState == SpatialLockState.UNLOCKED -> "Unlocked"
                    c.lockState == SpatialLockState.LOCKED -> "Locked"
                    c.openState == SpatialOpenState.CLOSED -> "Closed"
                    else -> "Unknown"
                },
                anchor = c.slot.anchor,
                tone = closureTone(c),
                emphasized = c.isAlert,
                icon = when {
                    c.slot == ClosureSlot.CHARGE_PORT -> Icons.Rounded.EvStation
                    c.openState == SpatialOpenState.OPEN -> Icons.Rounded.SensorDoor
                    c.lockState == SpatialLockState.LOCKED -> Icons.Rounded.Lock
                    c.lockState == SpatialLockState.UNLOCKED -> Icons.Rounded.LockOpen
                    else -> null
                },
            )
        }

        SpatialStatusFilter.WINDOWS -> spatial.windows.map { w ->
            SpatialCalloutItem(
                id = "window-${w.slot.name}",
                title = "${w.slot.shortLabel} Win",
                value = w.summaryText,
                anchor = w.slot.anchor,
                tone = windowTone(w),
                emphasized = w.isAlert,
                icon = Icons.Rounded.Window,
            )
        }

        SpatialStatusFilter.ALL -> buildList {
            // Stagger cleanly: top-center Frunk, bottom-center Liftgate/Tailgate, 4 corner tires,
            // plus middle-gutter badges only for active door/window/charge-port alerts so nothing overlaps on phones.
            spatial.closures.firstOrNull { it.slot == ClosureSlot.FRUNK }?.let { frunk ->
                add(
                    SpatialCalloutItem(
                        id = "all-frunk",
                        title = frunk.label,
                        value = if (frunk.openState == SpatialOpenState.OPEN) "Open" else frunk.summaryText.substringBefore(" · "),
                        anchor = frunk.slot.anchor,
                        tone = closureTone(frunk),
                        emphasized = frunk.isAlert,
                    ),
                )
            }
            spatial.closures.firstOrNull { it.slot == ClosureSlot.TRUNK }?.let { trunk ->
                add(
                    SpatialCalloutItem(
                        id = "all-trunk",
                        title = trunk.label,
                        value = if (trunk.openState == SpatialOpenState.OPEN) "Open" else trunk.summaryText.substringBefore(" · "),
                        anchor = trunk.slot.anchor,
                        tone = closureTone(trunk),
                        emphasized = trunk.isAlert,
                    ),
                )
            }
            spatial.tires.forEach { tire ->
                add(
                    SpatialCalloutItem(
                        id = "all-tire-${tire.slot.name}",
                        title = tire.slot.shortLabel,
                        value = tire.formattedValue,
                        anchor = tire.slot.anchor,
                        tone = tireTone(tire.severity),
                        emphasized = tire.isAlert || tire.severity == SpatialTireSeverity.STALE,
                    ),
                )
            }
            val openLeftDoorsOrWindows = spatial.closures.count {
                it.slot in setOf(ClosureSlot.FRONT_LEFT_DOOR, ClosureSlot.REAR_LEFT_DOOR) && it.isAlert
            } + spatial.windows.count {
                it.slot.anchor.xFraction < 0.35f && it.isAlert
            }
            val openRightDoorsOrWindows = spatial.closures.count {
                it.slot in setOf(ClosureSlot.FRONT_RIGHT_DOOR, ClosureSlot.REAR_RIGHT_DOOR) && it.isAlert
            } + spatial.windows.count {
                it.slot.anchor.xFraction > 0.65f && it.isAlert
            }
            val chargePort = spatial.closures.firstOrNull { it.slot == ClosureSlot.CHARGE_PORT }
            if (openLeftDoorsOrWindows > 0) {
                add(
                    SpatialCalloutItem(
                        id = "all-left-alert",
                        title = "Left Side",
                        value = "$openLeftDoorsOrWindows alert${if (openLeftDoorsOrWindows > 1) "s" else ""}",
                        anchor = SpatialAnchor(0.15f, 0.50f),
                        tone = warningColor,
                        emphasized = true,
                        icon = Icons.Rounded.Warning,
                    ),
                )
            } else if (chargePort?.openState == SpatialOpenState.OPEN) {
                add(
                    SpatialCalloutItem(
                        id = "all-charge-port",
                        title = "Charge Port",
                        value = "Open",
                        anchor = SpatialAnchor(0.15f, 0.50f),
                        tone = infoColor,
                        emphasized = true,
                        icon = Icons.Rounded.EvStation,
                    ),
                )
            }
            if (openRightDoorsOrWindows > 0) {
                add(
                    SpatialCalloutItem(
                        id = "all-right-alert",
                        title = "Right Side",
                        value = "$openRightDoorsOrWindows alert${if (openRightDoorsOrWindows > 1) "s" else ""}",
                        anchor = SpatialAnchor(0.85f, 0.50f),
                        tone = warningColor,
                        emphasized = true,
                        icon = Icons.Rounded.Warning,
                    ),
                )
            }
        }
    }
}

@Composable
private fun SpatialTiresDetailCard(
    tires: List<TireSpatialReading>,
    targetPsi: Double?,
    isStale: Boolean,
) {
    val tokens = OdometrixTheme.tokens
    ExpressiveCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ExpressiveSectionHeader(
                title = "Tire Pressures",
                subtitle = when {
                    isStale -> "Readings may be stale while vehicle sleeps"
                    targetPsi != null -> "Target ${targetPsi.roundToInt()} psi"
                    else -> "4-wheel TPMS telemetry"
                },
                leading = {
                    ExpressiveIconBadge(
                        icon = Icons.Rounded.TireRepair,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(36.dp),
                    )
                },
            )
            tires.forEachIndexed { idx, tire ->
                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val tone = when (tire.severity) {
                    SpatialTireSeverity.LOW -> tokens.statusDanger
                    SpatialTireSeverity.HIGH, SpatialTireSeverity.STALE -> tokens.statusWarning
                    SpatialTireSeverity.NORMAL -> tokens.statusPositive
                    SpatialTireSeverity.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                val badge = when (tire.severity) {
                    SpatialTireSeverity.LOW -> "Low"
                    SpatialTireSeverity.HIGH -> "High"
                    SpatialTireSeverity.STALE -> "Stale"
                    SpatialTireSeverity.NORMAL -> "OK"
                    SpatialTireSeverity.UNKNOWN -> "Unknown"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = tire.slot.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = tire.formattedValue,
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        StatusTriStatePill(text = badge, tone = tone)
                    }
                }
            }
        }
    }
}

@Composable
private fun SpatialClosuresDetailCard(closures: List<ClosureSpatialReading>) {
    val tokens = OdometrixTheme.tokens
    ExpressiveCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ExpressiveSectionHeader(
                title = "Doors & Gates",
                subtitle = "Open/closed and lock status",
                leading = {
                    ExpressiveIconBadge(
                        icon = Icons.Rounded.SensorDoor,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(36.dp),
                    )
                },
            )
            closures.forEachIndexed { idx, closure ->
                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val tone = when {
                    closure.openState == SpatialOpenState.OPEN -> tokens.statusWarning
                    closure.lockState == SpatialLockState.UNLOCKED -> tokens.statusWarning
                    closure.openState == SpatialOpenState.CLOSED -> tokens.statusPositive
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = closure.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    StatusTriStatePill(text = closure.summaryText, tone = tone)
                }
            }
        }
    }
}

@Composable
private fun SpatialWindowsDetailCard(windows: List<WindowSpatialReading>) {
    val tokens = OdometrixTheme.tokens
    ExpressiveCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ExpressiveSectionHeader(
                title = "Windows",
                subtitle = "Window closure state",
                leading = {
                    ExpressiveIconBadge(
                        icon = Icons.Rounded.Window,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(36.dp),
                    )
                },
            )
            windows.forEachIndexed { idx, window ->
                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val tone = when (window.openState) {
                    SpatialOpenState.OPEN -> tokens.statusWarning
                    SpatialOpenState.CLOSED -> tokens.statusPositive
                    SpatialOpenState.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = window.slot.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    StatusTriStatePill(text = window.summaryText, tone = tone)
                }
            }
        }
    }
}

@Composable
private fun StatusTriStatePill(
    text: String,
    tone: Color,
) {
    val tokens = OdometrixTheme.tokens
    Surface(
        shape = CircleShape,
        color = tone.copy(alpha = if (tokens.isDark) 0.18f else 0.12f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = tone,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}
