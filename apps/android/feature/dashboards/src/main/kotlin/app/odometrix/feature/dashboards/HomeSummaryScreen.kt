package app.odometrix.feature.dashboards

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.odometrix.core.data.TimeframeBounds
import app.odometrix.core.designsystem.AuthenticatedVehicleArtwork
import app.odometrix.core.designsystem.ExpressiveCard
import app.odometrix.core.designsystem.ExpressiveIconBadge
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.designsystem.OtaTrackerCard
import app.odometrix.core.designsystem.PulsingStatusDot
import app.odometrix.core.designsystem.batteryHealthStatusColor
import app.odometrix.core.designsystem.rememberAppHaptics
import app.odometrix.core.model.TelemetryLabelFormatter
import app.odometrix.core.model.UnitConverter
import app.odometrix.core.model.humanizeTelemetry
import androidx.compose.material.icons.rounded.ChevronRight
import kotlin.math.roundToInt

/**
 * Default `Home` tab summarizing Live Status (tappable), Vehicle (with artwork, wavy/colored
 * battery bar, quick actions), Battery, Charging, and Trips in a crisp 2×2 bento layout.
 */
@Composable
fun HomeSummaryScreen(
    dashboardViewModel: DashboardViewModel,
    controlsViewModel: VehicleControlsViewModel,
    onOpenVehicleTab: () -> Unit,
    onOpenBatteryTab: () -> Unit,
    onOpenChargingTab: () -> Unit,
    onOpenTripsTab: () -> Unit,
    onOpenActiveCharge: ((String?) -> Unit)? = null,
    onOpenActiveDrive: ((String?) -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val session by dashboardViewModel.sessionState.collectAsState()
    val liveStatus by dashboardViewModel.liveStatus.collectAsState()
    val snapshots by dashboardViewModel.snapshots.collectAsState()
    val localPrefs by dashboardViewModel.localPrefs.collectAsState()
    val controlsUi by controlsViewModel.uiState.collectAsState()
    val evInsights by dashboardViewModel.evInsights.collectAsState()
    val haptics = rememberAppHaptics()

    val vehicle = session.selectedVehicle
    val units = session.preferences.units
    val preset = localPrefs.selectedTimeframePreset
    val canControl = vehicle != null && !vehicle.isDemo && vehicle.membershipRole in setOf("owner", "manager")

    var showPreconditionSheet by remember { mutableStateOf(false) }
    var showSendLocationSheet by remember { mutableStateOf(false) }

    LaunchedEffect(vehicle?.id, preset) {
        vehicle?.id?.let { vid ->
            val bounds = TimeframeBounds.fromPreset(preset)
            controlsViewModel.loadForVehicle(vid)
            dashboardViewModel.loadEvInsights(vid)
            dashboardViewModel.loadDashboard("dashboard", vid, bounds)
            dashboardViewModel.loadDashboard("battery", vid, bounds)
            dashboardViewModel.loadDashboard("charging", vid, bounds)
            dashboardViewModel.loadDashboard("trips", vid, bounds)
        }
    }

    val dashSnap = snapshots[dashboardViewModel.snapshotKey("dashboard", vehicle?.id, preset)]
    val batterySnap = snapshots[dashboardViewModel.snapshotKey("battery", vehicle?.id, preset)]
    val chargingSnap = snapshots[dashboardViewModel.snapshotKey("charging", vehicle?.id, preset)]
    val tripsSnap = snapshots[dashboardViewModel.snapshotKey("trips", vehicle?.id, preset)]

    val soc = liveStatus?.batteryLevel ?: dashSnap?.overview?.live?.batteryLevel
    val chargeLimit = liveStatus?.batteryLimit
    val rangeMiles = liveStatus?.rangeMiles ?: liveStatus?.distanceToEmpty
    val powerState = liveStatus?.powerState ?: dashSnap?.overview?.live?.powerState
    val chargerState = liveStatus?.chargerState
    val cabinTemp = liveStatus?.cabinTempC
    val outsideTemp = liveStatus?.outsideTempC
    val odometer = liveStatus?.odometerMiles
    val healthPct = batterySnap?.batteryHealth?.healthPct
    val chargingSummary = chargingSnap?.chargingSummary
    val efficiencySummary = tripsSnap?.efficiencySummary
    val latestTrip by dashboardViewModel.latestTrip.collectAsState()
    val latestCharge by dashboardViewModel.latestCharge.collectAsState()
    val tokens = OdometrixTheme.tokens

    val isChargingNow = chargerState?.contains("charging", ignoreCase = true) == true &&
        !chargerState.contains("complete", ignoreCase = true) &&
        !chargerState.contains("no_chrg", ignoreCase = true) &&
        !chargerState.contains("not_charging", ignoreCase = true)
    val isDrivingNow = powerState?.equals("go", ignoreCase = true) == true ||
        powerState?.equals("drive", ignoreCase = true) == true ||
        (liveStatus?.speedMph ?: 0.0) > 2.0
    val isPreconditioningNow = liveStatus?.cabinPreconStatus?.let {
        it.contains("active", ignoreCase = true) || it.contains("on", ignoreCase = true)
    } == true

    val liveBannerTitle: String
    val liveBannerSubtitle: String
    val liveBannerIcon: ImageVector
    val liveBannerColor: Color
    val liveBannerPulsing: Boolean
    val liveBannerClick: () -> Unit
    when {
        isChargingNow -> {
            liveBannerTitle = "Charging"
            liveBannerSubtitle = listOfNotNull(
                soc?.let { "${it.roundToInt()}%" },
                liveStatus?.chargePowerKw?.takeIf { it > 0.1 }?.let { UnitConverter.formatPower(it, fallback = "") },
                "Tap to view session",
            ).joinToString(" · ")
            liveBannerIcon = Icons.Rounded.EvStation
            liveBannerColor = tokens.statusPositive
            liveBannerPulsing = true
            liveBannerClick = {
                if (onOpenActiveCharge != null) {
                    onOpenActiveCharge(latestCharge?.takeIf { it.endedAt == null }?.id)
                } else {
                    onOpenChargingTab()
                }
            }
        }
        isDrivingNow -> {
            liveBannerTitle = "Driving"
            liveBannerSubtitle = listOfNotNull(
                liveStatus?.speedMph?.takeIf { it > 0.5 }?.let { UnitConverter.formatSpeed(it, units, fallback = "") },
                soc?.let { "${it.roundToInt()}%" },
                "Tap to view trip",
            ).joinToString(" · ")
            liveBannerIcon = Icons.Rounded.DirectionsCar
            liveBannerColor = tokens.statusInfo
            liveBannerPulsing = true
            liveBannerClick = {
                if (onOpenActiveDrive != null) {
                    onOpenActiveDrive(latestTrip?.takeIf { it.endedAt == null }?.id)
                } else {
                    onOpenTripsTab()
                }
            }
        }
        isPreconditioningNow -> {
            liveBannerTitle = "Preconditioning Cabin"
            liveBannerSubtitle = cabinTemp?.let {
                "Cabin ${UnitConverter.formatTemperature(it, units, fallback = "—")} · Tap for controls"
            } ?: "Tap for vehicle controls"
            liveBannerIcon = Icons.Rounded.AcUnit
            liveBannerColor = tokens.accent
            liveBannerPulsing = true
            liveBannerClick = onOpenVehicleTab
        }
        else -> {
            val stateLabel = powerState?.humanizeTelemetry("Parked") ?: "Parked"
            liveBannerTitle = stateLabel
            liveBannerSubtitle = listOfNotNull(
                soc?.let { "${it.roundToInt()}%" },
                rangeMiles?.let { UnitConverter.formatDistance(it, units, decimals = 0, fallback = "") },
                "Tap for vehicle details",
            ).joinToString(" · ")
            liveBannerIcon = Icons.Rounded.DirectionsCar
            liveBannerColor = MaterialTheme.colorScheme.onSurfaceVariant
            liveBannerPulsing = false
            liveBannerClick = onOpenVehicleTab
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Prominent tappable Live Vehicle Status banner at top of Home
        item(key = "home-live-status-banner") {
            Surface(
                shape = CircleShape,
                color = if (liveBannerPulsing) {
                    liveBannerColor.copy(alpha = if (tokens.isDark) 0.20f else 0.12f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .clickable {
                        haptics.click()
                        liveBannerClick()
                    },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (liveBannerPulsing) {
                        PulsingStatusDot(color = liveBannerColor, size = 8.dp)
                    } else {
                        Icon(
                            imageVector = liveBannerIcon,
                            contentDescription = null,
                            tint = liveBannerColor,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = liveBannerTitle,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (liveBannerPulsing) liveBannerColor else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (liveBannerSubtitle.isNotBlank()) {
                            Text(
                                text = liveBannerSubtitle,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = if (liveBannerPulsing) liveBannerColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // Vehicle Hero Card with Rivian Artwork, Battery Bar, Live Metrics & Quick Actions
        item(key = "home-vehicle-hero") {
            ExpressiveCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptics.click()
                        onOpenVehicleTab()
                    },
                shape = MaterialTheme.shapes.extraLarge,
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = vehicle?.effectiveName ?: "My Vehicle",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOfNotNull(
                                    TelemetryLabelFormatter.formatVehicleSubtitle(
                                        year = vehicle?.year,
                                        model = vehicle?.model,
                                        trim = vehicle?.trim,
                                    ).takeIf { it.isNotBlank() },
                                    powerState?.humanizeTelemetry("Connected") ?: "Connected",
                                    chargerState?.takeIf { it.contains("charg", ignoreCase = true) }?.let { "Charging" },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = soc?.let { "${it.roundToInt()}%" } ?: "—",
                                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = tokens.accent,
                            )
                            Text(
                                text = UnitConverter.formatDistance(rangeMiles, units, decimals = 0, fallback = "—"),
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (vehicle != null) {
                        AuthenticatedVehicleArtwork(
                            vehicle = vehicle,
                            serverBaseUrl = session.activeServer?.baseUrl,
                            usage = "side",
                            compactWave = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp),
                        )
                    }

                    SegmentedBatteryBar(
                        socPct = soc,
                        chargeLimitPct = chargeLimit,
                        coldReservePct = evInsights?.coldWeather?.coldLimitedSocPct,
                        isCharging = isChargingNow,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        if (cabinTemp != null) {
                            HomeMetaChip(label = "Cabin", value = UnitConverter.formatTemperature(cabinTemp, units, fallback = "—"))
                        }
                        if (outsideTemp != null) {
                            HomeMetaChip(label = "Outside", value = UnitConverter.formatTemperature(outsideTemp, units, fallback = "—"))
                        }
                        HomeMetaChip(label = "Odometer", value = UnitConverter.formatDistance(odometer, units, decimals = 0, fallback = "—"))
                    }

                    if (canControl) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = { showPreconditionSheet = true },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.AcUnit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Precondition", maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = { showSendLocationSheet = true },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Navigation, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Send Nav", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // 2x2 Bento Summary Grid
        item(key = "home-bento-row-1") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HomeBentoTile(
                    icon = Icons.Rounded.BatteryChargingFull,
                    title = "Battery",
                    headline = healthPct?.let { "${"%.1f".format(it)}%" } ?: (soc?.let { "${it.roundToInt()}%" } ?: "—"),
                    subtitle = if (healthPct != null) "Battery Health" else "Battery Level",
                    headlineColor = batteryHealthStatusColor(healthPct),
                    onClick = {
                        haptics.click()
                        onOpenBatteryTab()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                HomeBentoTile(
                    icon = Icons.Rounded.EvStation,
                    title = "Charging",
                    headline = chargingSummary?.takeIf { it.sessionCount > 0 }?.let {
                        UnitConverter.formatEnergy(it.totalEnergyKwh, fallback = "—")
                    } ?: "—",
                    subtitle = chargingSummary?.takeIf { it.sessionCount > 0 }?.let {
                        "${it.sessionCount} sessions" + (it.totalCostUsd?.let { c -> " · $${"%.2f".format(c)}" } ?: "")
                    } ?: (chargerState?.replace('_', ' ')?.replaceFirstChar { it.uppercase() } ?: "Unplugged"),
                    onClick = {
                        haptics.click()
                        onOpenChargingTab()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        }

        item(key = "home-bento-row-2") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HomeBentoTile(
                    icon = Icons.Rounded.Route,
                    title = "Trips",
                    headline = efficiencySummary?.totalMiles?.takeIf { it > 0.0 }?.let {
                        UnitConverter.formatDistance(it, units, decimals = 0, fallback = "—")
                    } ?: "—",
                    subtitle = efficiencySummary?.avgEfficiencyWhMi?.let {
                        UnitConverter.formatEfficiencyFromWhPerMi(it, units, fallback = "Efficiency")
                    } ?: "View trips",
                    onClick = {
                        haptics.click()
                        onOpenTripsTab()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                HomeBentoTile(
                    icon = Icons.Rounded.Tune,
                    title = "Controls",
                    headline = if (controlsUi.capabilities?.phoneKeyPaired == true) "Key Ready" else "Actions Ready",
                    subtitle = if (controlsUi.capabilities?.phoneKeyPaired == true) {
                        "Phone key paired"
                    } else {
                        "Precondition & Nav"
                    },
                    onClick = {
                        haptics.click()
                        onOpenVehicleTab()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        }

        evInsights?.otaTracker?.takeIf { it.hasActiveUpdate }?.let { tracker ->
            item(key = "home-ota-tracker") {
                OtaTrackerCard(tracker = tracker)
            }
        }

        val tripItem = latestTrip
        val chargeItem = latestCharge
        if (tripItem != null || chargeItem != null) {
            item(key = "home-recent-activity") {
                ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ExpressiveIconBadge(
                                icon = Icons.Rounded.History,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                text = "Recent Activity",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (tripItem != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        haptics.click()
                                        onOpenTripsTab()
                                    }
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Latest Trip",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = tripItem.endLabel,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = UnitConverter.formatDistance(tripItem.distanceMiles, units, decimals = 1, fallback = "—"),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.SemiBold,
                                    color = tokens.accent,
                                )
                            }
                        }
                        if (tripItem != null && chargeItem != null) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                        if (chargeItem != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        haptics.click()
                                        onOpenChargingTab()
                                    }
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Latest Charge",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = chargeItem.displayLocation,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = UnitConverter.formatEnergy(chargeItem.resolvedEnergyKwh, fallback = "—"),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.SemiBold,
                                    color = tokens.statusPositive,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPreconditionSheet && vehicle != null) {
        PreconditionSheet(
            units = units,
            isSending = controlsUi.executingAction == "precondition_now",
            onDismiss = { showPreconditionSheet = false },
            onConfirm = { tempC, defrost ->
                controlsViewModel.preconditionNow(vehicle.id, tempC, defrost)
            },
        )
    }

    if (showSendLocationSheet && vehicle != null) {
        SendLocationSheet(
            ui = controlsUi,
            onSearch = controlsViewModel::searchPlaces,
            onDismiss = { showSendLocationSheet = false },
            onSend = { lat, lng, name, address ->
                controlsViewModel.sendLocation(vehicle.id, lat, lng, name, address)
            },
        )
    }
}

@Composable
private fun HomeMetaChip(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun HomeBentoTile(
    icon: ImageVector,
    title: String,
    headline: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    headlineColor: Color? = null,
) {
    ExpressiveCard(
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExpressiveIconBadge(
                    icon = icon,
                    modifier = Modifier.size(30.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = headlineColor ?: MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
