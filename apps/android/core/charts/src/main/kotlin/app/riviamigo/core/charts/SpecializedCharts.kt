package app.riviamigo.core.charts

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.riviamigo.core.designsystem.RiviamigoTheme
import app.riviamigo.core.designsystem.rememberAppHaptics
import app.riviamigo.core.model.ChargeCurvePoint
import app.riviamigo.core.model.OwnershipTimelinePoint
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Charge-session detail chart (`ChargeSessionTraceChart`):
 * - Translucent accent power readings (scatter) + 2dp accent trend line on left kW axis starting at 0
 * - Amber markers for points estimated from battery level
 * - Battery SoC % as 1.5dp sky line on right axis framed in whole tens
 */
@Composable
fun ChargeSessionTraceChart(
    points: List<ChargeCurvePoint>,
    showReadings: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val tokens = RiviamigoTheme.tokens
    val powerSamples = remember(points) {
        points.mapIndexed { idx, p ->
            val min = p.minutesElapsed ?: idx.toDouble()
            ChartSample(
                x = min,
                y = p.resolvedPowerKw,
                label = "${min.roundToInt()} min",
                estimated = p.estimated,
            )
        }
    }
    val socSamples = remember(points) {
        points.mapIndexed { idx, p ->
            val min = p.minutesElapsed ?: idx.toDouble()
            ChartSample(
                x = min,
                y = p.resolvedSoc,
                label = "${min.roundToInt()} min",
            )
        }
    }
    val socMin = remember(points) {
        val raw = points.mapNotNull { it.resolvedSoc }.minOrNull() ?: 0.0
        (floor(raw / 10.0) * 10.0).coerceAtLeast(0.0)
    }
    val socMax = remember(points) {
        val raw = points.mapNotNull { it.resolvedSoc }.maxOrNull() ?: 100.0
        (ceil(raw / 10.0) * 10.0).coerceAtMost(100.0).coerceAtLeast(socMin + 10.0)
    }
    val maxKw = remember(points) {
        ((points.mapNotNull { it.resolvedPowerKw }.maxOrNull() ?: 10.0) * 1.1).coerceAtLeast(5.0)
    }

    RichTimeSeriesChart(
        series = listOf(
            ChartSeriesData(
                id = "power-readings",
                label = "Readings",
                unit = "kW",
                color = tokens.accent,
                samples = powerSamples,
                mark = SeriesMark.SCATTER,
                allowSmoothing = false,
                showInReadout = false,
            ),
            ChartSeriesData(
                id = "power-trend",
                label = "Charge Rate",
                unit = "kW",
                color = tokens.accent,
                samples = powerSamples,
                mark = SeriesMark.LINE,
                strokeWidthDp = 2.2f,
            ),
            ChartSeriesData(
                id = "soc",
                label = "Battery %",
                unit = "%",
                color = tokens.statusInfo,
                samples = socSamples,
                mark = SeriesMark.LINE,
                rightAxis = true,
                strokeWidthDp = 1.6f,
            ),
        ),
        height = 280.dp,
        smoothing = SmoothingLevel.CURVE,
        showReadings = showReadings,
        yBounds = AxisManualBounds(min = 0.0, max = maxKw),
        y2Bounds = AxisManualBounds(min = socMin, max = socMax),
        modifier = modifier,
    )
}

/**
 * Speed Histogram chart (5 mph or 10 km/h bins) with synchronized active-speed highlight
 * and flicker-free interactive touch scrubbing inside a single fixed-height Canvas.
 */
@Composable
fun SpeedHistogramChart(
    speeds: List<Double>,
    binSize: Double,
    unitLabel: String,
    highlightedSpeed: Double? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = RiviamigoTheme.tokens
    val haptics = rememberAppHaptics()
    val bins = remember(speeds, binSize) {
        if (speeds.isEmpty()) emptyList()
        else {
            val maxSpeed = speeds.max().coerceAtLeast(binSize)
            val bucketCount = ceil(maxSpeed / binSize).toInt().coerceIn(1, 20)
            val counts = IntArray(bucketCount)
            speeds.forEach { s ->
                val idx = (s / binSize).toInt().coerceIn(0, bucketCount - 1)
                counts[idx]++
            }
            counts.mapIndexed { idx, count ->
                Triple(idx * binSize, (idx + 1) * binSize, count)
            }
        }
    }
    val maxCount = (bins.maxOfOrNull { it.third } ?: 1).coerceAtLeast(1)
    val totalSamples = speeds.size.coerceAtLeast(1)
    var localBinIdx by remember(bins.size, speeds.size) { mutableStateOf<Int?>(null) }

    // Remember revealed status across scroll-out/scroll-in so histogram never replays animation
    val revealHash = remember(bins.size, speeds.size, unitLabel) {
        31 * (31 * bins.size + speeds.size) + unitLabel.hashCode()
    }
    val alreadyRevealed = remember(revealHash) { RevealedChartCache.hasRevealed(revealHash) }
    var revealTarget by remember(revealHash) { mutableFloatStateOf(if (alreadyRevealed) 1f else 0f) }
    LaunchedEffect(revealHash) {
        revealTarget = 1f
        RevealedChartCache.markRevealed(revealHash)
    }
    val reveal by animateFloatAsState(
        targetValue = revealTarget,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "speed-hist-reveal",
    )

    val activeBinIdx = remember(bins, highlightedSpeed, localBinIdx) {
        when {
            highlightedSpeed != null && bins.isNotEmpty() ->
                bins.indexOfFirst { highlightedSpeed >= it.first && highlightedSpeed < it.second }
                    .let { if (it >= 0) it else if (highlightedSpeed >= bins.last().first) bins.lastIndex else null }
            else -> localBinIdx
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (bins.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("No speed samples yet", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            }
        } else {
            // Single consistent 175dp Canvas with reused Path — zero per-bar allocations
            val reusableBarPath = remember { Path() }
            Box(modifier = Modifier
                .fillMaxWidth()
                .height(175.dp)) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(bins) {
                            detectHorizontalDragGestures(
                                onDragEnd = { localBinIdx = null },
                                onDragCancel = { localBinIdx = null },
                                onHorizontalDrag = { change, _ ->
                                    val idx =
                                        ((change.position.x / size.width.coerceAtLeast(1)) * bins.size)
                                            .toInt()
                                            .coerceIn(0, bins.lastIndex)
                                    if (idx != localBinIdx) {
                                        haptics.scrubTick()
                                    }
                                    localBinIdx = idx
                                },
                            )
                        }
                        .pointerInput(bins) {
                            detectTapGestures { offset ->
                                val idx = ((offset.x / size.width.coerceAtLeast(1)) * bins.size)
                                    .toInt()
                                    .coerceIn(0, bins.lastIndex)
                                haptics.scrubTick()
                                localBinIdx = if (localBinIdx == idx) null else idx
                            }
                        },
                ) {
                    val topPad = 24.dp.toPx()
                    val bottomPad = 4.dp.toPx()
                    val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                    val baseY = topPad + plotH

                    // Subtle horizontal gridlines
                    val gridSteps = 3
                    for (g in 0..gridSteps) {
                        val gy = topPad + (plotH / gridSteps) * g
                        drawLine(
                            color = tokens.chartGrid,
                            start = Offset(0f, gy),
                            end = Offset(size.width, gy),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }

                    val gap = 4.dp.toPx()
                    val barW = ((size.width - gap * (bins.size - 1)) / bins.size).coerceAtLeast(4f)
                    val radius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                    for (idx in bins.indices) {
                        val count = bins[idx].third
                        val rawH = (count.toFloat() / maxCount) * plotH * reveal
                        if (rawH > 0.5f) {
                            val left = idx * (barW + gap)
                            val top = baseY - rawH
                            val isActive = idx == activeBinIdx
                            val color = when {
                                isActive -> tokens.accent
                                activeBinIdx != null -> tokens.statusInfo.copy(alpha = 0.42f)
                                else -> tokens.statusInfo.copy(alpha = 0.82f)
                            }
                            reusableBarPath.rewind()
                            reusableBarPath.addRoundRect(
                                RoundRect(
                                    rect = Rect(left, top, left + barW, baseY),
                                    topLeft = radius,
                                    topRight = radius,
                                    bottomLeft = CornerRadius.Zero,
                                    bottomRight = CornerRadius.Zero,
                                ),
                            )
                            drawPath(path = reusableBarPath, color = color)
                        }
                    }
                }

                // Floating bin readout pill inside the fixed-height Box — zero vertical shift
                val inspectedBin = activeBinIdx?.let { bins.getOrNull(it) }
                androidx.compose.animation.AnimatedVisibility(
                    visible = inspectedBin != null,
                    enter = fadeIn(tween(110)),
                    exit = fadeOut(tween(110)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 2.dp),
                ) {
                    if (inspectedBin != null) {
                        val pct = (inspectedBin.third * 100.0 / totalSamples).roundToInt()
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
                            border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.55f)),
                        ) {
                            Text(
                                text = "${inspectedBin.first.roundToInt()}–${inspectedBin.second.roundToInt()} $unitLabel · $pct%",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = tokens.accent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("0 $unitLabel", style = MaterialTheme.typography.labelSmall, color = tokens.textTertiary)
            val midSpeed = ((bins.lastOrNull()?.second ?: 0.0) / 2.0).roundToInt()
            if (midSpeed > 0) {
                Text("$midSpeed $unitLabel", style = MaterialTheme.typography.labelSmall, color = tokens.textTertiary)
            }
            Text(
                text = "${(bins.lastOrNull()?.second ?: 0.0).roundToInt()} $unitLabel",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textTertiary,
            )
        }
    }
}

/**
 * Ownership running-cost timeline chart (`CostTimelineChart`) with draggable MonthSlider and readout.
 */
@Composable
fun CostTimelineChart(
    timeline: List<OwnershipTimelinePoint>,
    seriesNames: Map<String, String>,
    showNetOfResale: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = RiviamigoTheme.tokens
    if (timeline.isEmpty()) {
        Text("No ownership cost timeline data yet", style = MaterialTheme.typography.bodySmall, color = tokens.textTertiary)
        return
    }
    var selectedIdx by remember(timeline) {
        mutableIntStateOf(timeline.indexOfLast { !it.projected }.coerceAtLeast(0))
    }
    val todayIdx = remember(timeline) { timeline.indexOfLast { !it.projected }.coerceAtLeast(0) }
    val keys = remember(timeline, showNetOfResale) {
        timeline.flatMap { if (showNetOfResale) it.netTotals.keys else it.totals.keys }.distinct()
    }
    val seriesData = remember(timeline, keys, showNetOfResale, tokens) {
        keys.mapIndexed { i, id ->
            ChartSeriesData(
                id = id,
                label = seriesNames[id] ?: id,
                unit = "$",
                color = tokens.chartSeries[i % tokens.chartSeries.size],
                samples = timeline.mapIndexed { idx, pt ->
                    val map = if (showNetOfResale) pt.netTotals else pt.totals
                    ChartSample(x = idx.toDouble(), y = map[id], label = pt.date)
                },
                mark = SeriesMark.LINE,
                strokeWidthDp = if (i == 0) 3f else 1.8f,
                allowSmoothing = false,
            )
        }
    }
    val syncState = rememberChartCursorSyncState()
    LaunchedEffect(selectedIdx) { syncState.activeX = selectedIdx.toDouble() }
    LaunchedEffect(syncState.activeX) {
        val dragged = syncState.activeX?.roundToInt()?.coerceIn(0, timeline.lastIndex)
        if (dragged != null && dragged != selectedIdx) {
            selectedIdx = dragged
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RichTimeSeriesChart(
            series = seriesData,
            height = 220.dp,
            smoothing = SmoothingLevel.OFF,
            syncState = syncState,
            xLabelFormatter = { idx -> timeline.getOrNull(idx.roundToInt())?.date ?: "M${idx.roundToInt()}" },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val activePoint = timeline.getOrNull(selectedIdx)
            Text(
                text = "${activePoint?.date.orEmpty()} ${if (activePoint?.projected == true) "(Projected)" else ""}".trim(),
                style = MaterialTheme.typography.labelLarge,
                color = tokens.textPrimary,
            )
            if (selectedIdx != todayIdx) {
                TextButton(onClick = { selectedIdx = todayIdx }) { Text("Back to today") }
            }
        }
        Slider(
            value = selectedIdx.toFloat(),
            onValueChange = { selectedIdx = it.roundToInt().coerceIn(0, timeline.lastIndex) },
            valueRange = 0f..max(1, timeline.lastIndex).toFloat(),
        )
        // Side-by-side / stacked readout
        val point = timeline.getOrNull(selectedIdx)
        val values = if (showNetOfResale) point?.netTotals.orEmpty() else point?.totals.orEmpty()
        val primaryVal = keys.firstOrNull()?.let { values[it] } ?: 0.0
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            keys.forEachIndexed { idx, id ->
                val amount = values[id] ?: 0.0
                val diff = amount - primaryVal
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(10.dp)) {
                            Canvas(Modifier.fillMaxSize()) {
                                drawCircle(tokens.chartSeries[idx % tokens.chartSeries.size])
                            }
                        }
                        Text(seriesNames[id] ?: id, style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("$${"%,.0f".format(amount)}", style = MaterialTheme.typography.labelLarge)
                        if (idx > 0) {
                            val sign = if (diff >= 0) "+" else "-"
                            Text(
                                text = "$sign$${"%,.0f".format(kotlin.math.abs(diff))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (diff >= 0) tokens.statusPositive else tokens.statusDanger,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Shared chart settings modal (`ChartSettingsSheet`): Smoothing slider, Show readings switch,
 * and collapsible per-axis Auto / Manual range controls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChartSettingsSheet(
    smoothing: SmoothingLevel,
    showReadings: Boolean,
    supportsReadingsToggle: Boolean,
    yBounds: AxisManualBounds,
    onSmoothingChange: (SmoothingLevel) -> Unit,
    onShowReadingsChange: (Boolean) -> Unit,
    onYBoundsChange: (AxisManualBounds) -> Unit,
    onDismiss: () -> Unit,
) {
    val levels = SmoothingLevel.entries
    var minText by remember(yBounds.min) { mutableStateOf(yBounds.min?.toString().orEmpty()) }
    var maxText by remember(yBounds.max) { mutableStateOf(yBounds.max?.toString().orEmpty()) }
    var manualRange by remember(yBounds) { mutableStateOf(yBounds.min != null || yBounds.max != null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Chart Settings", style = MaterialTheme.typography.titleLarge)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Smoothing", style = MaterialTheme.typography.titleMedium)
                    Text(smoothing.label, style = MaterialTheme.typography.labelLarge, color = RiviamigoTheme.tokens.accent)
                }
                Slider(
                    value = levels.indexOf(smoothing).toFloat(),
                    onValueChange = { idx -> onSmoothingChange(levels[idx.roundToInt().coerceIn(0, levels.lastIndex)]) },
                    valueRange = 0f..(levels.lastIndex.toFloat()),
                    steps = levels.size - 2,
                )
            }
            if (supportsReadingsToggle) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Show readings", style = MaterialTheme.typography.titleMedium)
                    Switch(checked = showReadings, onCheckedChange = onShowReadingsChange)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Manual Y-axis range", style = MaterialTheme.typography.titleMedium)
                Switch(
                    checked = manualRange,
                    onCheckedChange = { enabled ->
                        manualRange = enabled
                        if (!enabled) onYBoundsChange(AxisManualBounds())
                    },
                )
            }
            if (manualRange) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = minText,
                        onValueChange = {
                            minText = it
                            onYBoundsChange(AxisManualBounds(it.toDoubleOrNull(), maxText.toDoubleOrNull()))
                        },
                        label = { Text("Min") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = maxText,
                        onValueChange = {
                            maxText = it
                            onYBoundsChange(AxisManualBounds(minText.toDoubleOrNull(), it.toDoubleOrNull()))
                        },
                        label = { Text("Max") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/**
 * Opaque edge-to-edge fullscreen chart viewer (`FullscreenChartViewer`) with tap-to-toggle chrome.
 */
@Composable
fun FullscreenChartViewer(
    title: String,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    chartContent: @Composable (Modifier) -> Unit,
) {
    val tokens = RiviamigoTheme.tokens
    var showChrome by remember { mutableStateOf(true) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .clickable { showChrome = !showChrome },
            color = tokens.bgPage,
        ) {
            Box(modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(16.dp)) {
                chartContent(Modifier
                    .fillMaxSize()
                    .padding(top = 48.dp))
                if (showChrome) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            color = tokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            actions()
                            FilledTonalIconButton(onClick = onDismiss) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Close fullscreen chart"
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
