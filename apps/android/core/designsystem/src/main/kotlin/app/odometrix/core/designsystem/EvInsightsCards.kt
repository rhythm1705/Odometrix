package app.odometrix.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.odometrix.core.model.ChargeLevelHistoryResponse
import app.odometrix.core.model.OtaTrackerSummary
import app.odometrix.core.model.TelemetryLabelFormatter
import app.odometrix.core.model.UnitConverter
import app.odometrix.core.model.UnitPreferences
import app.odometrix.core.model.VehicleRecordsResponse
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.roundToInt

/**
 * Live 4-Stage OTA Software Update Tracker (`Flagged → Download → Prepare → Install`).
 */
@Composable
fun OtaTrackerCard(
    tracker: OtaTrackerSummary,
    modifier: Modifier = Modifier,
    showWhenIdle: Boolean = false,
) {
    if (!tracker.hasActiveUpdate && !showWhenIdle) return
    val tokens = OdometrixTheme.tokens
    val stages = listOf("Flagged", "Download", "Prepare", "Install")
    val activeIdx = when (tracker.stage) {
        "flagged" -> 0
        "downloading" -> 1
        "preparing" -> 2
        "installing" -> 3
        "complete" -> 4
        else -> -1
    }
    val progressPct = when (tracker.stage) {
        "downloading" -> tracker.downloadProgress
        "installing" -> tracker.installProgress
        else -> null
    }

    ExpressiveCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ExpressiveIconBadge(
                        icon = if (tracker.hasActiveUpdate) Icons.Rounded.SystemUpdate else Icons.Rounded.CheckCircle,
                        modifier = Modifier.size(30.dp),
                    )
                    Column {
                        Text(
                            text = if (tracker.hasActiveUpdate) "Software Update" else "Software Up to Date",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val versionLine = when {
                            tracker.hasActiveUpdate && !tracker.availableVersion.isNullOrBlank() ->
                                "${tracker.currentVersion ?: "Current"} → ${tracker.availableVersion}"
                            !tracker.currentVersion.isNullOrBlank() -> "Version ${tracker.currentVersion}"
                            else -> "No update available"
                        }
                        Text(
                            text = versionLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                tracker.installDurationMin?.takeIf { it > 0 && tracker.hasActiveUpdate }?.let { min ->
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = "~${min} min",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (tracker.hasActiveUpdate || tracker.stage == "complete") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    stages.forEachIndexed { idx, label ->
                        val reached = idx <= activeIdx
                        val isCurrent = idx == activeIdx
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            reached -> if (isCurrent) tokens.accent else tokens.statusPositive
                                            else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                        },
                                    ),
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                color = if (reached) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (progressPct != null) {
                val frac = (progressPct / 100.0).toFloat().coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OtaProgressBar(progress = frac)
                    Text(
                        text = "${progressPct.roundToInt()}% ${if (tracker.stage == "downloading") "downloaded" else "installed"}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Drive-Mode Range Estimates card powered by Parallax `mode_ranges_km`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DriveModeRangesCard(
    modeRangesJson: JsonElement?,
    units: UnitPreferences,
    modifier: Modifier = Modifier,
) {
    val entries = remember(modeRangesJson) { parseModeRangesKm(modeRangesJson) }
    if (entries.isEmpty()) return

    ExpressiveCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Drive-Mode Range Estimates",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                entries.forEach { (mode, km) ->
                    val miles = km * 0.621371
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = TelemetryLabelFormatter.humanize(mode),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = UnitConverter.formatDistance(miles, units, decimals = 0, fallback = "—"),
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

private val parallaxDriveModeNames = mapOf(
    "1" to "All-Purpose",
    "2" to "Conserve",
    "3" to "Sport",
    "4" to "Snow",
    "5" to "All-Terrain",
    "6" to "Soft Sand",
    "7" to "Rock Crawl",
    "8" to "Rally",
    "9" to "Drift",
    "10" to "Towing",
)

fun resolveDriveModeName(raw: String): String =
    parallaxDriveModeNames[raw.trim()] ?: TelemetryLabelFormatter.humanize(raw)

private fun parseModeRangesKm(element: JsonElement?): List<Pair<String, Double>> {
    if (element == null) return emptyList()
    return when (element) {
        is JsonObject -> element.entries.mapNotNull { (key, value) ->
            val km = value.jsonPrimitive.doubleOrNull ?: return@mapNotNull null
            if (km > 0.0) resolveDriveModeName(key) to km else null
        }
        is JsonArray -> element.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val mode = (obj["mode"] ?: obj["drive_mode"] ?: obj["name"])?.jsonPrimitive?.content ?: return@mapNotNull null
            val km = (obj["full_charge_range_km"] ?: obj["range_km"] ?: obj["km"])?.jsonPrimitive?.doubleOrNull
                ?: return@mapNotNull null
            if (km > 0.0) resolveDriveModeName(mode) to km else null
        }
        else -> emptyList()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OtaProgressBar(progress: Float) {
    LinearWavyProgressIndicator(
        progress = { progress },
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp),
        color = OdometrixTheme.tokens.accent,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    )
}

/**
 * Floating min–max Charge Level History bar chart with shaded 20–80% target band.
 */
@Composable
fun ChargeLevelHistoryChart(
    history: ChargeLevelHistoryResponse,
    modifier: Modifier = Modifier,
) {
    val days = history.days
    if (days.isEmpty()) return
    val tokens = OdometrixTheme.tokens
    var selectedIdx by remember(days) { mutableStateOf<Int?>(null) }
    val selected = selectedIdx?.let { days.getOrNull(it) }
    val bandColor = tokens.statusPositive.copy(alpha = 0.14f)
    val barColor = tokens.accent
    val selectedColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    ExpressiveCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Charge Level History",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = selected?.let {
                            "${it.date}: ${it.minSoc.roundToInt()}–${it.maxSoc.roundToInt()}% (avg ${it.avgSoc.roundToInt()}%)"
                        } ?: "Shaded band: ${history.targetBand.low.roundToInt()}–${history.targetBand.high.roundToInt()}% target range",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = "Battery (%)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .height(150.dp)
                        .padding(end = 6.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End,
                ) {
                    Text("100%", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("50%", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("0%", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(150.dp)
                        .pointerInput(days) {
                            detectTapGestures { offset ->
                                val step = size.width.toFloat() / days.size.coerceAtLeast(1)
                                selectedIdx = (offset.x / step).toInt().coerceIn(0, days.lastIndex)
                            }
                        }
                        .pointerInput(days) {
                            detectHorizontalDragGestures { change, _ ->
                                val step = size.width.toFloat() / days.size.coerceAtLeast(1)
                                selectedIdx = (change.position.x / step).toInt().coerceIn(0, days.lastIndex)
                            }
                        },
                ) {
                    val h = size.height
                    val w = size.width
                    val bandTop = h * (1f - (history.targetBand.high / 100.0).toFloat().coerceIn(0f, 1f))
                    val bandBottom = h * (1f - (history.targetBand.low / 100.0).toFloat().coerceIn(0f, 1f))

                    // Target 20–80% band
                    drawRect(
                        color = bandColor,
                        topLeft = Offset(0f, bandTop),
                        size = Size(w, (bandBottom - bandTop).coerceAtLeast(1f)),
                    )
                    drawLine(gridColor, Offset(0f, bandTop), Offset(w, bandTop), strokeWidth = 1.dp.toPx())
                    drawLine(gridColor, Offset(0f, bandBottom), Offset(w, bandBottom), strokeWidth = 1.dp.toPx())

                    val slotW = w / days.size.coerceAtLeast(1)
                    val barW = (slotW * 0.56f).coerceIn(3.dp.toPx(), 14.dp.toPx())
                    days.forEachIndexed { idx, point ->
                        val cx = slotW * idx + slotW / 2f
                        val yTop = h * (1f - (point.maxSoc / 100.0).toFloat().coerceIn(0f, 1f))
                        val yBottom = h * (1f - (point.minSoc / 100.0).toFloat().coerceIn(0f, 1f))
                        val barH = (yBottom - yTop).coerceAtLeast(4.dp.toPx())
                        drawRoundRect(
                            color = if (selectedIdx == idx) selectedColor else barColor,
                            topLeft = Offset(cx - barW / 2f, yTop),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 36.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = days.firstOrNull()?.date.orEmpty(),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (days.size > 2) {
                    Text(
                        text = days[days.size / 2].date,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = days.lastOrNull()?.date.orEmpty(),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "Date",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

enum class PersonalBestsScope {
    ALL,
    CHARGING,
    TRIPS,
}

/**
 * Horizontal Personal Bests strip tapping directly into TripDetail or ChargeSessionDetail.
 */
@Composable
fun PersonalBestsStrip(
    records: VehicleRecordsResponse,
    units: UnitPreferences,
    onOpenTrip: (String) -> Unit,
    onOpenCharge: (String) -> Unit,
    modifier: Modifier = Modifier,
    scope: PersonalBestsScope = PersonalBestsScope.ALL,
) {
    val showTrips = scope == PersonalBestsScope.ALL || scope == PersonalBestsScope.TRIPS
    val showCharges = scope == PersonalBestsScope.ALL || scope == PersonalBestsScope.CHARGING
    val hasAny = (showTrips && (records.longestTrip != null || records.bestEfficiencyTrip != null)) ||
        (showCharges && (
            records.highestPeakChargeRate != null ||
                records.largestEnergyCharge != null ||
                records.longestChargeDuration != null
            ))
    if (!hasAny) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.EmojiEvents,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = OdometrixTheme.tokens.accent,
            )
            Text(
                text = "Personal Bests",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (showTrips) {
                records.longestTrip?.let { best ->
                    PersonalBestCard(
                        icon = Icons.Rounded.Route,
                        label = "Longest Trip",
                        value = UnitConverter.formatDistance(best.distanceMiles, units, decimals = 1, fallback = "—"),
                        onClick = { onOpenTrip(best.tripId) },
                    )
                }
                records.bestEfficiencyTrip?.let { best ->
                    PersonalBestCard(
                        icon = Icons.Rounded.Speed,
                        label = "Best Efficiency",
                        value = UnitConverter.formatEfficiencyFromWhPerMi(best.efficiencyWhPerMile, units, fallback = "—"),
                        onClick = { onOpenTrip(best.tripId) },
                    )
                }
            }
            if (showCharges) {
                records.highestPeakChargeRate?.let { best ->
                    PersonalBestCard(
                        icon = Icons.Rounded.Bolt,
                        label = "Peak Charge",
                        value = UnitConverter.formatPower(best.maxChargeRateKw, fallback = "—"),
                        onClick = { onOpenCharge(best.sessionId) },
                    )
                }
                records.largestEnergyCharge?.let { best ->
                    PersonalBestCard(
                        icon = Icons.Rounded.EvStation,
                        label = "Largest Charge",
                        value = UnitConverter.formatEnergy(best.kwhAdded, fallback = "—"),
                        onClick = { onOpenCharge(best.sessionId) },
                    )
                }
                records.longestChargeDuration?.takeIf { (it.durationMinutes ?: 0) > 0 }?.let { best ->
                    val mins = best.durationMinutes ?: 0
                    val durText = if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins} min"
                    PersonalBestCard(
                        icon = Icons.Rounded.EvStation,
                        label = "Longest Charge",
                        value = durText,
                        onClick = { onOpenCharge(best.sessionId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PersonalBestCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    onClick: () -> Unit,
) {
    ExpressiveCard(
        modifier = Modifier
            .width(168.dp)
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = OdometrixTheme.tokens.accent,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(0.dp))
        }
    }
}
