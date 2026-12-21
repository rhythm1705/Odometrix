package app.odometrix.core.charts

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.designsystem.rememberAppHaptics
import app.odometrix.core.model.UnitConverter
import kotlin.math.abs

enum class SeriesMark {
    LINE,
    STEP,
    BAR,
    SCATTER,
}

@Immutable
data class ChartSeriesData(
    val id: String,
    val label: String,
    val unit: String = "",
    val color: Color,
    val samples: List<ChartSample>,
    val mark: SeriesMark = SeriesMark.LINE,
    val rightAxis: Boolean = false,
    val fill: Boolean = false,
    val strokeWidthDp: Float = 2f,
    val allowSmoothing: Boolean = true,
    val showInReadout: Boolean = true,
)

/**
 * Shared synchronization state across multiple charts (e.g., Trip Detail's 6 synchronized charts).
 */
@Stable
class ChartCursorSyncState {
    var activeX by mutableStateOf<Double?>(null)
    var activeIndex by mutableStateOf<Int?>(null)

    fun clear() {
        activeX = null
        activeIndex = null
    }
}

@Composable
fun rememberChartCursorSyncState(): ChartCursorSyncState = remember { ChartCursorSyncState() }

@Immutable
data class AxisManualBounds(
    val min: Double? = null,
    val max: Double? = null,
)

private fun formatSampleLabel(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    // Convert raw ISO-8601 timestamps or YYYY-MM-DD dates into concise human labels
    if (trimmed.length >= 10 && trimmed[4] == '-' && trimmed[7] == '-') {
        val formatted = if (trimmed.contains('T')) {
            UnitConverter.formatHumanDateTime(trimmed)
        } else {
            UnitConverter.formatHumanDate(trimmed)
        }
        if (formatted != UnitConverter.NO_DATA) return formatted
    }
    return trimmed
}

private fun formatEpochMsForSpan(epochMs: Long, spanMs: Double): String {
    val instant = runCatching { java.time.Instant.ofEpochMilli(epochMs) }.getOrNull() ?: return ""
    val zoned = instant.atZone(java.time.ZoneId.systemDefault())
    val pattern = when {
        spanMs <= 24.0 * 3_600_000.0 -> "h:mma"
        spanMs <= 7.0 * 86_400_000.0 -> "MMM d"
        else -> "MMM d"
    }
    return java.time.format.DateTimeFormatter.ofPattern(pattern, java.util.Locale.getDefault())
        .format(zoned)
        .lowercase(java.util.Locale.getDefault())
}

@Composable
fun RichTimeSeriesChart(
    series: List<ChartSeriesData>,
    modifier: Modifier = Modifier,
    height: Dp = 240.dp,
    smoothing: SmoothingLevel = SmoothingLevel.MIN_15,
    showGrid: Boolean = true,
    showReadings: Boolean = true,
    connectGaps: Boolean = true,
    yBounds: AxisManualBounds = AxisManualBounds(),
    y2Bounds: AxisManualBounds = AxisManualBounds(),
    syncState: ChartCursorSyncState = rememberChartCursorSyncState(),
    xLabelFormatter: ((Double) -> String)? = null,
    xAxisLabel: String? = null,
    yAxisLabel: String? = null,
    onBarTap: ((Int, ChartSample) -> Unit)? = null,
) {
    val tokens = OdometrixTheme.tokens
    val haptics = rememberAppHaptics()
    val density = LocalDensity.current

    val smoothedSeries = remember(series, smoothing, connectGaps) {
        series.map { s ->
            if (s.allowSmoothing && s.mark == SeriesMark.LINE && smoothing != SmoothingLevel.OFF) {
                s.copy(
                    samples = ChartSmoothing.smoothSeries(
                        s.samples,
                        smoothing,
                        spanGaps = connectGaps
                    )
                )
            } else {
                s
            }
        }
    }

    val allX = remember(smoothedSeries) {
        smoothedSeries.flatMap { it.samples }
            .filter { it.x.isFinite() && it.y != null && it.y.isFinite() }
            .map { it.x }
    }
    val isSingleX = remember(allX) { allX.distinct().size <= 1 }
    val xMin = allX.minOrNull() ?: 0.0
    val xMax = (allX.maxOrNull() ?: 1.0).let { if (it <= xMin) xMin + 1.0 else it }

    val leftVals = remember(smoothedSeries) {
        smoothedSeries.filterNot { it.rightAxis }.flatMap { it.samples }.mapNotNull { it.y }.filter { it.isFinite() }
    }
    val rightVals = remember(smoothedSeries) {
        smoothedSeries.filter { it.rightAxis }.flatMap { it.samples }.mapNotNull { it.y }.filter { it.isFinite() }
    }
    val hasValidData = allX.isNotEmpty() && (leftVals.isNotEmpty() || rightVals.isNotEmpty())

    val leftMin = yBounds.min ?: (leftVals.minOrNull() ?: 0.0)
    val leftMax = (yBounds.max ?: (leftVals.maxOrNull() ?: 100.0)).let { if (it <= leftMin) leftMin + 1.0 else it }
    val rightMin = y2Bounds.min ?: (rightVals.minOrNull() ?: 0.0)
    val rightMax = (y2Bounds.max ?: (rightVals.maxOrNull() ?: 100.0)).let { if (it <= rightMin) rightMin + 1.0 else it }
    val hasRightAxis = rightVals.isNotEmpty()

    // Remember revealed status across LazyColumn scroll-out/scroll-in so charts NEVER replay reveal or stutter
    val revealHash = remember(series) {
        series.map { Triple(it.id, it.samples.size, it.samples.firstOrNull()?.x) }.hashCode()
    }
    val alreadyRevealed = remember(revealHash) { RevealedChartCache.hasRevealed(revealHash) }
    var revealTarget by remember(revealHash) { mutableFloatStateOf(if (alreadyRevealed) 1f else 0f) }
    LaunchedEffect(revealHash) {
        revealTarget = 1f
        RevealedChartCache.markRevealed(revealHash)
    }
    val revealProgress by animateFloatAsState(
        targetValue = revealTarget,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "chart-reveal",
    )

    // Pre-compute readout-eligible series (exclude scatter duplicates & empty series)
    val readoutSeries = remember(smoothedSeries) {
        smoothedSeries.filter { s ->
            s.showInReadout && s.samples.any { it.x.isFinite() && it.y != null && it.y.isFinite() }
        }
    }

    // Pre-build O(log N) curve evaluators for smooth continuous scrubbing directly along each drawn curve
    val readoutEvaluators = remember(readoutSeries, connectGaps, smoothing) {
        val monotoneCubic = smoothing != SmoothingLevel.OFF
        readoutSeries.map { s ->
            SeriesCurveEvaluator(
                samples = s.samples,
                mark = s.mark,
                connectGaps = connectGaps,
                monotoneCubic = monotoneCubic,
            )
        }
    }

    val isDiscreteChart = remember(smoothedSeries) {
        smoothedSeries.isNotEmpty() && smoothedSeries.all { it.mark == SeriesMark.BAR || it.mark == SeriesMark.SCATTER }
    }

    // Full shared timeline (longest series) for route-map activeIndex synchronization and X labels
    val timelineSamples = remember(smoothedSeries) {
        smoothedSeries.maxByOrNull { it.samples.size }?.samples.orEmpty()
    }

    // Primary reference series for discrete bar/scatter tap callbacks
    val primarySeriesSamples = remember(smoothedSeries) {
        smoothedSeries.firstOrNull { s -> s.samples.any { it.y != null && it.y.isFinite() } }?.samples.orEmpty()
    }

    val resolvedLeftUnit = remember(smoothedSeries) {
        smoothedSeries.firstOrNull { !it.rightAxis }?.unit.orEmpty()
    }
    val resolvedYAxisLabel = remember(yAxisLabel, resolvedLeftUnit, smoothedSeries) {
        yAxisLabel?.takeIf { it.isNotBlank() }
            ?: resolvedLeftUnit.takeIf { it.isNotBlank() }
            ?: smoothedSeries.firstOrNull { !it.rightAxis }?.label
    }
    val resolvedRightUnit = remember(smoothedSeries) {
        smoothedSeries.firstOrNull { it.rightAxis }?.unit.orEmpty()
    }
    val resolvedXAxisLabel = remember(xAxisLabel, xMin, xMax) {
        xAxisLabel?.takeIf { it.isNotBlank() } ?: "Time"
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (hasValidData && !resolvedYAxisLabel.isNullOrBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = resolvedYAxisLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textSecondary,
                    maxLines = 1,
                )
                if (hasRightAxis && resolvedRightUnit.isNotBlank()) {
                    Text(
                        text = resolvedRightUnit,
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.statusInfo,
                        maxLines = 1,
                    )
                }
            }
        }
        // Fixed-height chart container — scrub readout floats as an overlay inside the inner plot Box
        // so dragging NEVER shifts vertical layout height or affects mapX touch coordinates.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasValidData) {
                val leftMid = (leftMin + leftMax) / 2.0
                Column(
                    modifier = Modifier
                        .height(height)
                        .padding(end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(
                        text = "%.0f".format(leftMax),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = tokens.textTertiary,
                        maxLines = 1,
                    )
                    Text(
                        text = "%.0f".format(leftMid),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = tokens.textTertiary,
                        maxLines = 1,
                    )
                    Text(
                        text = "%.0f".format(leftMin),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = tokens.textTertiary,
                        maxLines = 1,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(height),
            ) {
            if (!hasValidData) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.QueryStats,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "No chart data yet",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Try expanding the timeframe or recording more trips.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                    )
                }
            } else {
                val hasBarSeries =
                    remember(smoothedSeries) { smoothedSeries.any { it.mark == SeriesMark.BAR } }
                val horizontalInsetPx =
                    with(density) { (if (hasBarSeries || isSingleX) 24.dp else 10.dp).toPx() }
                val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) }
                val revealState = rememberUpdatedState(revealProgress)
                val bgSurfaceColor = tokens.bgSurface

                fun updateCursorFromTouch(
                    touchX: Float,
                    widthPx: Int,
                    triggerTapCallback: Boolean = false
                ) {
                    val plotW = (widthPx - horizontalInsetPx * 2f).coerceAtLeast(1f)
                    val frac =
                        if (isSingleX) 0.5f else ((touchX - horizontalInsetPx) / plotW).coerceIn(
                            0f,
                            1f
                        )
                    val xVal = if (isSingleX) xMin else xMin + frac * (xMax - xMin)

                    if (isDiscreteChart) {
                        // Discrete bar/scatter charts snap crisply to the nearest valid bar or point
                        val nearestPrimary =
                            ChartSmoothing.findNearestValidSample(primarySeriesSamples, xVal)
                        val snappedX = nearestPrimary?.x ?: xVal
                        syncState.activeX = snappedX
                        val nextIdx = if (nearestPrimary != null) {
                            primarySeriesSamples.indexOfFirst { it === nearestPrimary }
                                .takeIf { it >= 0 }
                                ?: primarySeriesSamples.indices.minByOrNull {
                                    abs(
                                        primarySeriesSamples[it].x - snappedX
                                    )
                                }
                        } else {
                            primarySeriesSamples.indices.minByOrNull { abs(primarySeriesSamples[it].x - snappedX) }
                        }
                        if (nextIdx != null && nextIdx != syncState.activeIndex) {
                            haptics.scrubTick()
                        }
                        syncState.activeIndex = nextIdx
                        if (triggerTapCallback && nextIdx != null && onBarTap != null) {
                            primarySeriesSamples.getOrNull(nextIdx)?.let { onBarTap(nextIdx, it) }
                        }
                    } else {
                        // Continuous line/step charts glide smoothly with the finger (no jumpy snapping
                        // to sparse primary readings) while syncing activeIndex to the full timeline.
                        syncState.activeX = xVal
                        val nextIdx =
                            timelineSamples.indices.minByOrNull { abs(timelineSamples[it].x - xVal) }
                        if (nextIdx != null && nextIdx != syncState.activeIndex) {
                            haptics.scrubTick()
                        }
                        syncState.activeIndex = nextIdx
                        if (triggerTapCallback && nextIdx != null && onBarTap != null) {
                            timelineSamples.getOrNull(nextIdx)?.let { onBarTap(nextIdx, it) }
                        }
                    }
                }

                Spacer(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(
                            xMin,
                            xMax,
                            isSingleX,
                            isDiscreteChart,
                            horizontalInsetPx,
                            timelineSamples,
                            primarySeriesSamples
                        ) {
                            detectHorizontalDragGestures(
                                onDragEnd = {},
                                onHorizontalDrag = { change, _ ->
                                    updateCursorFromTouch(change.position.x, size.width)
                                },
                            )
                        }
                        .pointerInput(
                            xMin,
                            xMax,
                            isSingleX,
                            isDiscreteChart,
                            horizontalInsetPx,
                            timelineSamples,
                            primarySeriesSamples,
                            onBarTap
                        ) {
                            detectTapGestures { offset ->
                                updateCursorFromTouch(
                                    offset.x,
                                    size.width,
                                    triggerTapCallback = true
                                )
                            }
                        }
                        .drawWithCache {
                            val leftPad = horizontalInsetPx
                            val rightPad = horizontalInsetPx
                            val topPad = 14.dp.toPx()
                            val bottomPad = 14.dp.toPx()
                            val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                            val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                            val gridStrokePx = 1.dp.toPx()
                            val cursorStrokePx = 1.2.dp.toPx()
                            val activeHaloRadius = 9.dp.toPx()
                            val activeDotRadius = 4.5.dp.toPx()
                            val activeBorderRadius = 6.dp.toPx()

                            fun mapX(x: Double): Float = if (isSingleX) {
                                leftPad + plotW * 0.5f
                            } else {
                                leftPad + (((x - xMin) / (xMax - xMin)).toFloat()
                                    .coerceIn(0f, 1f) * plotW)
                            }

                            fun mapY(y: Double, rightAxis: Boolean): Float {
                                val lo = if (rightAxis) rightMin else leftMin
                                val hi = if (rightAxis) rightMax else leftMax
                                val norm = ((y - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f)
                                return topPad + plotH * (1f - norm)
                            }

                            // Pre-build all paths, strokes, and vertical gradient brushes once per size/data change
                            val cachedBarPaths = mutableListOf<Pair<Path, Color>>()
                            val cachedScatterPts = mutableListOf<Triple<Offset, Float, Color>>()
                            val cachedStrokePaths = mutableListOf<Triple<Path, Color, Stroke>>()
                            val cachedFillPaths = mutableListOf<Pair<Path, Brush>>()
                            val cachedSingleDots = mutableListOf<Pair<Offset, Color>>()

                            for (sIdx in smoothedSeries.indices) {
                                val s = smoothedSeries[sIdx]
                                when (s.mark) {
                                    SeriesMark.BAR -> {
                                        val count = s.samples.size.coerceAtLeast(1)
                                        val barW = if (count == 1) {
                                            36.dp.toPx().coerceAtMost(plotW * 0.35f)
                                        } else {
                                            (plotW / count * 0.64f).coerceIn(
                                                5.dp.toPx(),
                                                32.dp.toPx()
                                            )
                                        }
                                        val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                                        val barColor = s.color.copy(alpha = 0.88f)
                                        val mergedBars = Path()
                                        val base = topPad + plotH
                                        for (pIdx in s.samples.indices) {
                                            val pt = s.samples[pIdx]
                                            val yv = pt.y?.takeIf { it.isFinite() } ?: continue
                                            val cx = mapX(pt.x)
                                            val top = mapY(
                                                yv,
                                                s.rightAxis
                                            ).coerceAtMost(base - 2.dp.toPx())
                                            mergedBars.addRoundRect(
                                                RoundRect(
                                                    rect = Rect(
                                                        cx - barW / 2f,
                                                        top,
                                                        cx + barW / 2f,
                                                        base
                                                    ),
                                                    topLeft = radius,
                                                    topRight = radius,
                                                    bottomLeft = CornerRadius.Zero,
                                                    bottomRight = CornerRadius.Zero,
                                                ),
                                            )
                                        }
                                        cachedBarPaths.add(mergedBars to barColor)
                                    }

                                    SeriesMark.SCATTER -> {
                                        if (showReadings) {
                                            val r = 2.6.dp.toPx()
                                            val normalColor = s.color.copy(alpha = 0.55f)
                                            for (pIdx in s.samples.indices) {
                                                val pt = s.samples[pIdx]
                                                val yv = pt.y?.takeIf { it.isFinite() } ?: continue
                                                val c =
                                                    if (pt.estimated) tokens.statusWarning else normalColor
                                                cachedScatterPts.add(
                                                    Triple(
                                                        Offset(
                                                            mapX(pt.x),
                                                            mapY(yv, s.rightAxis)
                                                        ), r, c
                                                    )
                                                )
                                            }
                                        }
                                    }

                                    SeriesMark.STEP -> {
                                        val path = Path()
                                        var started = false
                                        var prevY = 0f
                                        for (pIdx in s.samples.indices) {
                                            val pt = s.samples[pIdx]
                                            val yv = pt.y?.takeIf { it.isFinite() }
                                            if (yv == null) {
                                                if (!connectGaps) started = false
                                            } else {
                                                val cx = mapX(pt.x)
                                                val cy = mapY(yv, s.rightAxis)
                                                if (!started) {
                                                    path.moveTo(cx, cy)
                                                    started = true
                                                } else {
                                                    path.lineTo(cx, prevY)
                                                    path.lineTo(cx, cy)
                                                }
                                                prevY = cy
                                            }
                                        }
                                        cachedStrokePaths.add(
                                            Triple(
                                                path,
                                                s.color,
                                                Stroke(
                                                    width = s.strokeWidthDp.dp.toPx(),
                                                    cap = StrokeCap.Round
                                                ),
                                            ),
                                        )
                                    }

                                    SeriesMark.LINE -> {
                                        val runs = mutableListOf<MutableList<Offset>>()
                                        var currentRun = mutableListOf<Offset>()
                                        var prevX = Double.NEGATIVE_INFINITY
                                        for (pIdx in s.samples.indices) {
                                            val pt = s.samples[pIdx]
                                            val yv = pt.y?.takeIf { it.isFinite() }
                                            if (!pt.x.isFinite() || yv == null) {
                                                if (!connectGaps && currentRun.isNotEmpty()) {
                                                    runs.add(currentRun)
                                                    currentRun = mutableListOf()
                                                    prevX = Double.NEGATIVE_INFINITY
                                                }
                                            } else {
                                                if (currentRun.isNotEmpty() && pt.x < prevX) {
                                                    runs.add(currentRun)
                                                    currentRun = mutableListOf()
                                                }
                                                currentRun.add(
                                                    Offset(
                                                        mapX(pt.x),
                                                        mapY(yv, s.rightAxis)
                                                    )
                                                )
                                                prevX = pt.x
                                            }
                                        }
                                        if (currentRun.isNotEmpty()) runs.add(currentRun)
                                        val stroke = Stroke(
                                            width = s.strokeWidthDp.dp.toPx(),
                                            cap = StrokeCap.Round
                                        )
                                        val fillBrush = if (s.fill || smoothedSeries.size == 1) {
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    s.color.copy(alpha = 0.24f),
                                                    Color.Transparent
                                                ),
                                                startY = topPad,
                                                endY = topPad + plotH,
                                            )
                                        } else null

                                        for (rIdx in runs.indices) {
                                            val pts = runs[rIdx]
                                            if (pts.size == 1) {
                                                cachedSingleDots.add(pts.first() to s.color)
                                                continue
                                            }
                                            val linePath = if (smoothing == SmoothingLevel.OFF) {
                                                Path().apply {
                                                    for (i in pts.indices) {
                                                        val p = pts[i]
                                                        if (i == 0) moveTo(
                                                            p.x,
                                                            p.y
                                                        ) else lineTo(p.x, p.y)
                                                    }
                                                }
                                            } else {
                                                ChartSmoothing.buildMonotoneCubicPath(pts)
                                            }
                                            if (fillBrush != null && pts.size >= 2) {
                                                val fillPath = Path().apply {
                                                    addPath(linePath)
                                                    lineTo(pts.last().x, topPad + plotH)
                                                    lineTo(pts.first().x, topPad + plotH)
                                                    close()
                                                }
                                                cachedFillPaths.add(fillPath to fillBrush)
                                            }
                                            cachedStrokePaths.add(Triple(linePath, s.color, stroke))
                                        }
                                    }
                                }
                            }

                            onDrawBehind {
                                if (showGrid) {
                                    val gridLines = 4
                                    for (i in 0..gridLines) {
                                        val gy = topPad + (plotH / gridLines) * i
                                        drawLine(
                                            color = tokens.chartGrid,
                                            start = Offset(leftPad, gy),
                                            end = Offset(leftPad + plotW, gy),
                                            strokeWidth = gridStrokePx,
                                        )
                                    }
                                }

                                clipRect(right = size.width * revealState.value.coerceIn(0f, 1f)) {
                                    for (i in cachedBarPaths.indices) {
                                        val (path, color) = cachedBarPaths[i]
                                        drawPath(path, color = color)
                                    }
                                    for (i in cachedFillPaths.indices) {
                                        val (path, brush) = cachedFillPaths[i]
                                        drawPath(path = path, brush = brush)
                                    }
                                    for (i in cachedStrokePaths.indices) {
                                        val (path, color, stroke) = cachedStrokePaths[i]
                                        drawPath(path = path, color = color, style = stroke)
                                    }
                                    for (i in cachedScatterPts.indices) {
                                        val (center, r, color) = cachedScatterPts[i]
                                        drawCircle(color = color, radius = r, center = center)
                                    }
                                    for (i in cachedSingleDots.indices) {
                                        val (center, color) = cachedSingleDots[i]
                                        drawCircle(
                                            color = color.copy(alpha = 0.22f),
                                            radius = activeHaloRadius,
                                            center = center
                                        )
                                        drawCircle(
                                            color = color,
                                            radius = activeDotRadius,
                                            center = center
                                        )
                                    }
                                }

                                val curInspected = syncState.activeX
                                if (curInspected != null) {
                                    val cx = mapX(curInspected)
                                    drawLine(
                                        color = tokens.textSecondary.copy(alpha = 0.65f),
                                        start = Offset(cx, topPad),
                                        end = Offset(cx, topPad + plotH),
                                        strokeWidth = cursorStrokePx,
                                        pathEffect = dashEffect,
                                    )
                                    // Highlight exact point directly on each series' rendered curve at cursor X
                                    // (strictly no extrapolation outside a series' recorded [firstValidX, lastValidX]).
                                    for (i in readoutSeries.indices) {
                                        val s = readoutSeries[i]
                                        val eval = readoutEvaluators.getOrNull(i)
                                            ?.evaluate(
                                                curInspected,
                                                allowSinglePointSnap = isSingleX
                                            )
                                            ?: continue
                                        val dotCenter =
                                            Offset(mapX(eval.x), mapY(eval.y, s.rightAxis))
                                        drawCircle(
                                            color = s.color.copy(alpha = 0.24f),
                                            radius = activeHaloRadius,
                                            center = dotCenter
                                        )
                                        drawCircle(
                                            color = bgSurfaceColor,
                                            radius = activeBorderRadius,
                                            center = dotCenter
                                        )
                                        drawCircle(
                                            color = s.color,
                                            radius = activeDotRadius,
                                            center = dotCenter
                                        )
                                    }
                                }
                            }
                        },
                )
            }

            // Isolated floating readout pill — reads syncState.activeX locally so dragging at 120Hz
            // never recomposes RichTimeSeriesChart or invalidates drawWithCache paths.
            ChartScrubReadoutPill(
                syncState = syncState,
                readoutSeries = readoutSeries,
                readoutEvaluators = readoutEvaluators,
                timelineSamples = timelineSamples,
                xMin = xMin,
                xMax = xMax,
                isSingleX = isSingleX,
                xLabelFormatter = xLabelFormatter,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
            }
            if (hasValidData && hasRightAxis) {
                val rightMid = (rightMin + rightMax) / 2.0
                Column(
                    modifier = Modifier
                        .height(height)
                        .padding(start = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.Start,
                ) {
                    Text(
                        text = "%.0f".format(rightMax),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = tokens.statusInfo,
                        maxLines = 1,
                    )
                    Text(
                        text = "%.0f".format(rightMid),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = tokens.statusInfo,
                        maxLines = 1,
                    )
                    Text(
                        text = "%.0f".format(rightMin),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = tokens.statusInfo,
                        maxLines = 1,
                    )
                }
            }
        }

        val xFirstLabel = remember(primarySeriesSamples, xMin, xLabelFormatter) {
            xLabelFormatter?.invoke(xMin)
                ?: formatSampleLabel(primarySeriesSamples.firstOrNull { !it.label.isNullOrBlank() }?.label)
                ?: if (xMin > 1_000_000_000_000.0) formatEpochMsForSpan(xMin.toLong(), xMax - xMin) else ""
        }
        val xMidLabel = remember(primarySeriesSamples, xMin, xMax, xLabelFormatter) {
            val midX = (xMin + xMax) / 2.0
            xLabelFormatter?.invoke(midX)
                ?: formatSampleLabel(primarySeriesSamples.getOrNull(primarySeriesSamples.size / 2)?.label)
                ?: if (midX > 1_000_000_000_000.0) formatEpochMsForSpan(midX.toLong(), xMax - xMin) else ""
        }
        val xLastLabel = remember(primarySeriesSamples, xMax, xLabelFormatter) {
            xLabelFormatter?.invoke(xMax)
                ?: formatSampleLabel(primarySeriesSamples.lastOrNull { !it.label.isNullOrBlank() }?.label)
                ?: if (xMax > 1_000_000_000_000.0) formatEpochMsForSpan(xMax.toLong(), xMax - xMin) else ""
        }
        if (hasValidData && (xFirstLabel.isNotBlank() || xLastLabel.isNotBlank())) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 28.dp, end = if (hasRightAxis) 28.dp else 0.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = xFirstLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = tokens.textTertiary,
                    maxLines = 1,
                )
                if (xMidLabel.isNotBlank() && xMidLabel != xFirstLabel && xMidLabel != xLastLabel) {
                    Text(
                        text = xMidLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = tokens.textTertiary,
                        maxLines = 1,
                    )
                }
                Text(
                    text = xLastLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = tokens.textTertiary,
                    maxLines = 1,
                )
            }
        }
        if (hasValidData) {
            Text(
                text = resolvedXAxisLabel,
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
                maxLines = 1,
            )
        }

        // Compact legend BELOW axis labels for visual clarity
        if (readoutSeries.size > 1) {
            androidx.compose.foundation.layout.ExperimentalLayoutApi::class.let {
                androidx.compose.foundation.layout.FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    readoutSeries.forEach { s ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(Modifier.size(8.dp)) {
                                Canvas(Modifier.fillMaxSize()) { drawCircle(s.color) }
                            }
                            Text(
                                text = if (s.unit.isNotBlank()) "${s.label} (${s.unit})" else s.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ChartScrubReadoutPill(
    syncState: ChartCursorSyncState,
    readoutSeries: List<ChartSeriesData>,
    readoutEvaluators: List<SeriesCurveEvaluator>,
    timelineSamples: List<ChartSample>,
    xMin: Double,
    xMax: Double,
    isSingleX: Boolean,
    xLabelFormatter: ((Double) -> String)?,
    modifier: Modifier = Modifier,
) {
    val inspectedX = syncState.activeX
    androidx.compose.animation.AnimatedVisibility(
        visible = inspectedX != null && readoutSeries.isNotEmpty(),
        enter = fadeIn(tween(120)),
        exit = fadeOut(tween(120)),
        modifier = modifier.fillMaxWidth(),
    ) {
        if (inspectedX != null && readoutSeries.isNotEmpty()) {
            val nearestTimeline = timelineSamples.minByOrNull { abs(it.x - inspectedX) }
            // Never show raw datapoint index numbers (e.g. "0", "14", "23").
            val rawHeader = xLabelFormatter?.invoke(inspectedX)
                ?: (if (inspectedX > 1_000_000_000_000.0) {
                    formatEpochMsForSpan(inspectedX.toLong(), xMax - xMin).ifBlank { null }
                } else null)
                ?: formatSampleLabel(nearestTimeline?.label)
            val xHeader = rawHeader?.trim()?.takeIf { header ->
                header.isNotEmpty() && !header.all { it.isDigit() }
            }

            val evaluatedEntries = readoutSeries.take(4).mapIndexedNotNull { idx, s ->
                val eval = readoutEvaluators.getOrNull(idx)
                    ?.evaluate(inspectedX, allowSinglePointSnap = isSingleX)
                    ?: return@mapIndexedNotNull null
                s to eval
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 3.dp,
                modifier = Modifier.padding(end = 6.dp),
            ) {
                androidx.compose.foundation.layout.FlowRow(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    if (xHeader != null) {
                        Text(
                            text = xHeader,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    evaluatedEntries.forEach { (s, eval) ->
                        val valText = buildString {
                            if (evaluatedEntries.size > 1) {
                                append(s.label)
                                append(": ")
                            }
                            append("%.1f%s".format(eval.y, if (s.unit.isNotEmpty()) " ${s.unit}" else ""))
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .padding(1.dp),
                            ) {
                                Canvas(Modifier.fillMaxSize()) { drawCircle(s.color) }
                            }
                            Text(
                                text = valText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
