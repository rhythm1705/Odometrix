package app.riviamigo.core.charts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.riviamigo.core.designsystem.RiviamigoTheme
import app.riviamigo.core.designsystem.rememberAppHaptics
import kotlinx.collections.immutable.toImmutableList
import kotlin.math.abs

enum class SeriesMark {
    LINE,
    STEP,
    BAR,
    SCATTER,
}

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

data class AxisManualBounds(
    val min: Double? = null,
    val max: Double? = null,
)

@Composable
fun RichTimeSeriesChart(
    series: List<ChartSeriesData>,
    modifier: Modifier = Modifier,
    height: Dp = 240.dp,
    smoothing: SmoothingLevel = SmoothingLevel.MIN_15,
    showGrid: Boolean = true,
    showReadings: Boolean = true,
    yBounds: AxisManualBounds = AxisManualBounds(),
    y2Bounds: AxisManualBounds = AxisManualBounds(),
    syncState: ChartCursorSyncState = rememberChartCursorSyncState(),
    xLabelFormatter: (Double) -> String = { "%.0f".format(it) },
    onBarTap: ((Int, ChartSample) -> Unit)? = null,
) {
    val tokens = RiviamigoTheme.tokens
    val haptics = rememberAppHaptics()
    val smoothedSeries = remember(series, smoothing) {
        series.map { s ->
            if (s.allowSmoothing && s.mark == SeriesMark.LINE && smoothing != SmoothingLevel.OFF) {
                s.copy(samples = ChartSmoothing.smoothSeries(s.samples, smoothing))
            } else {
                s
            }
        }
    }

    val allX = remember(smoothedSeries) {
        smoothedSeries.flatMap { it.samples }.map { it.x }.filter { it.isFinite() }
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

    val canUseVicoLine = remember(smoothedSeries, hasRightAxis, onBarTap) {
        !hasRightAxis &&
            onBarTap == null &&
            smoothedSeries.isNotEmpty() &&
            smoothedSeries.all { s ->
                s.mark == SeriesMark.LINE &&
                    s.samples.count { it.x.isFinite() && it.y != null && it.y.isFinite() } >= 2
            }
    }

    // Key entrance reveal stably on series IDs & sample counts so scrubbing/recomposition NEVER replays reveal
    val revealKey = remember(series) {
        series.map { Triple(it.id, it.samples.size, it.samples.firstOrNull()?.x) }
    }
    var revealTarget by remember(revealKey) { mutableFloatStateOf(0f) }
    LaunchedEffect(revealKey) { revealTarget = 1f }
    val revealProgress by animateFloatAsState(
        targetValue = revealTarget,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "chart-reveal",
    )

    val inspectedX = syncState.activeX

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Fixed-height chart container — scrub readout floats as an overlay inside this Box
        // so dragging NEVER shifts vertical layout height or causes screen flicker.
        Box(modifier = Modifier.fillMaxWidth().height(height)) {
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
            } else if (canUseVicoLine) {
                val immutableSeries = remember(smoothedSeries) { smoothedSeries.toImmutableList() }
                VicoTimeSeriesLineChart(
                    series = immutableSeries,
                    height = height,
                    smooth = smoothing != SmoothingLevel.OFF,
                    showGrid = showGrid,
                    yBounds = yBounds,
                    xLabelFormatter = xLabelFormatter,
                    modifier = Modifier.fillMaxSize(),
                )
                // Transparent scrub/cursor overlay so multi-chart synchronized scrubbing still works seamlessly
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(xMin, xMax, smoothedSeries) {
                            detectHorizontalDragGestures(
                                onDragEnd = {},
                                onHorizontalDrag = { change, _ ->
                                    val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    val xVal = xMin + frac * (xMax - xMin)
                                    syncState.activeX = xVal
                                    val first = smoothedSeries.firstOrNull()?.samples.orEmpty()
                                    val nextIdx = first.indices.minByOrNull { abs(first[it].x - xVal) }
                                    if (nextIdx != null && nextIdx != syncState.activeIndex) {
                                        haptics.scrubTick()
                                    }
                                    syncState.activeIndex = nextIdx
                                },
                            )
                        }
                        .pointerInput(xMin, xMax, smoothedSeries) {
                            detectTapGestures { offset ->
                                val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                val xVal = xMin + frac * (xMax - xMin)
                                syncState.activeX = xVal
                                val first = smoothedSeries.firstOrNull()?.samples.orEmpty()
                                val nextIdx = first.indices.minByOrNull { abs(first[it].x - xVal) }
                                if (nextIdx != null && nextIdx != syncState.activeIndex) {
                                    haptics.scrubTick()
                                }
                                syncState.activeIndex = nextIdx
                            }
                        },
                ) {
                    if (inspectedX != null) {
                        val cx = (((inspectedX - xMin) / (xMax - xMin)).toFloat().coerceIn(0f, 1f)) * size.width
                        drawLine(
                            color = tokens.textSecondary.copy(alpha = 0.65f),
                            start = Offset(cx, 8.dp.toPx()),
                            end = Offset(cx, size.height - 20.dp.toPx()),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                        )
                    }
                }
            } else {
                val hasBarSeries = remember(smoothedSeries) { smoothedSeries.any { it.mark == SeriesMark.BAR } }
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(xMin, xMax, smoothedSeries) {
                            detectHorizontalDragGestures(
                                onDragEnd = {},
                                onHorizontalDrag = { change, _ ->
                                    val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    val xVal = xMin + frac * (xMax - xMin)
                                    syncState.activeX = xVal
                                    val first = smoothedSeries.firstOrNull()?.samples.orEmpty()
                                    val nextIdx = first.indices.minByOrNull { abs(first[it].x - xVal) }
                                    if (nextIdx != null && nextIdx != syncState.activeIndex) {
                                        haptics.scrubTick()
                                    }
                                    syncState.activeIndex = nextIdx
                                },
                            )
                        }
                        .pointerInput(xMin, xMax, smoothedSeries, onBarTap) {
                            detectTapGestures { offset ->
                                val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                val xVal = xMin + frac * (xMax - xMin)
                                syncState.activeX = xVal
                                val first = smoothedSeries.firstOrNull()?.samples.orEmpty()
                                val idx = first.indices.minByOrNull { abs(first[it].x - xVal) }
                                if (idx != null && idx != syncState.activeIndex) {
                                    haptics.scrubTick()
                                }
                                syncState.activeIndex = idx
                                if (idx != null && onBarTap != null) {
                                    onBarTap(idx, first[idx])
                                }
                            }
                        },
                ) {
                    val horizontalInset = if (hasBarSeries || isSingleX) 24.dp.toPx() else 8.dp.toPx()
                    val leftPad = horizontalInset
                    val rightPad = horizontalInset
                    val topPad = 12.dp.toPx()
                    val bottomPad = 14.dp.toPx()
                    val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                    val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                    fun mapX(x: Double): Float = if (isSingleX) {
                        leftPad + plotW * 0.5f
                    } else {
                        leftPad + (((x - xMin) / (xMax - xMin)).toFloat().coerceIn(0f, 1f) * plotW)
                    }

                    fun mapY(y: Double, rightAxis: Boolean): Float {
                        val lo = if (rightAxis) rightMin else leftMin
                        val hi = if (rightAxis) rightMax else leftMax
                        val norm = ((y - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f)
                        return topPad + plotH * (1f - norm)
                    }

                    if (showGrid) {
                        val gridLines = 4
                        for (i in 0..gridLines) {
                            val gy = topPad + (plotH / gridLines) * i
                            drawLine(
                                color = tokens.chartGrid,
                                start = Offset(leftPad, gy),
                                end = Offset(leftPad + plotW, gy),
                                strokeWidth = 1.dp.toPx(),
                            )
                        }
                    }

                    clipRect(right = size.width * revealProgress.coerceIn(0f, 1f)) {
                    smoothedSeries.forEach { s ->
                        when (s.mark) {
                            SeriesMark.BAR -> {
                                val count = s.samples.size.coerceAtLeast(1)
                                val barW = if (count == 1) {
                                    36.dp.toPx().coerceAtMost(plotW * 0.35f)
                                } else {
                                    (plotW / count * 0.64f).coerceIn(5.dp.toPx(), 32.dp.toPx())
                                }
                                val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                                s.samples.forEach { pt ->
                                    val yv = pt.y ?: return@forEach
                                    val cx = mapX(pt.x)
                                    val top = mapY(yv, s.rightAxis)
                                    val base = topPad + plotH
                                    val rect = Rect(cx - barW / 2f, top, cx + barW / 2f, base)
                                    // Rounded top corners only, flat base per branding rules
                                    val path = Path().apply {
                                        addRoundRect(
                                            RoundRect(
                                                rect = rect,
                                                topLeft = radius,
                                                topRight = radius,
                                                bottomLeft = CornerRadius.Zero,
                                                bottomRight = CornerRadius.Zero,
                                            ),
                                        )
                                    }
                                    drawPath(path, color = s.color.copy(alpha = 0.88f))
                                }
                            }
                            SeriesMark.SCATTER -> {
                                if (showReadings) {
                                    val r = 2.6.dp.toPx()
                                    s.samples.forEach { pt ->
                                        val yv = pt.y ?: return@forEach
                                        val color = if (pt.estimated) tokens.statusWarning else s.color.copy(alpha = 0.55f)
                                        drawCircle(
                                            color = color,
                                            radius = r,
                                            center = Offset(mapX(pt.x), mapY(yv, s.rightAxis)),
                                        )
                                    }
                                }
                            }
                            SeriesMark.STEP -> {
                                val path = Path()
                                var started = false
                                var prevPt: Offset? = null
                                s.samples.forEach { pt ->
                                    val yv = pt.y
                                    if (yv == null) {
                                        started = false
                                        prevPt = null
                                    } else {
                                        val cur = Offset(mapX(pt.x), mapY(yv, s.rightAxis))
                                        if (!started) {
                                            path.moveTo(cur.x, cur.y)
                                            started = true
                                        } else {
                                            path.lineTo(cur.x, prevPt!!.y)
                                            path.lineTo(cur.x, cur.y)
                                        }
                                        prevPt = cur
                                    }
                                }
                                drawPath(
                                    path = path,
                                    color = s.color,
                                    style = Stroke(width = s.strokeWidthDp.dp.toPx(), cap = StrokeCap.Round),
                                )
                            }
                            SeriesMark.LINE -> {
                                // Render contiguous non-null runs separately
                                val runs = mutableListOf<MutableList<Offset>>()
                                var currentRun = mutableListOf<Offset>()
                                s.samples.forEach { pt ->
                                    val yv = pt.y
                                    if (yv == null) {
                                        if (currentRun.isNotEmpty()) {
                                            runs.add(currentRun)
                                            currentRun = mutableListOf()
                                        }
                                    } else {
                                        currentRun.add(Offset(mapX(pt.x), mapY(yv, s.rightAxis)))
                                    }
                                }
                                if (currentRun.isNotEmpty()) runs.add(currentRun)

                                runs.forEach { pts ->
                                    val linePath = if (smoothing == SmoothingLevel.OFF) {
                                        Path().apply {
                                            pts.forEachIndexed { idx, p ->
                                                if (idx == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                                            }
                                        }
                                    } else {
                                        ChartSmoothing.buildMonotoneCubicPath(pts)
                                    }
                                    if (s.fill && pts.size >= 2) {
                                        val fillPath = Path().apply {
                                            addPath(linePath)
                                            lineTo(pts.last().x, topPad + plotH)
                                            lineTo(pts.first().x, topPad + plotH)
                                            close()
                                        }
                                        drawPath(
                                            path = fillPath,
                                            brush = Brush.verticalGradient(
                                                colors = listOf(s.color.copy(alpha = 0.24f), Color.Transparent),
                                                startY = topPad,
                                                endY = topPad + plotH,
                                            ),
                                        )
                                    }
                                    drawPath(
                                        path = linePath,
                                        color = s.color,
                                        style = Stroke(width = s.strokeWidthDp.dp.toPx(), cap = StrokeCap.Round),
                                    )
                                }
                            }
                        }
                    }
                    }

                    // Active cursor line
                    if (inspectedX != null) {
                        val cx = mapX(inspectedX)
                        drawLine(
                            color = tokens.textSecondary.copy(alpha = 0.65f),
                            start = Offset(cx, topPad),
                            end = Offset(cx, topPad + plotH),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                        )
                    }
                }
            }

            // Floating scrub readout pill overlaid inside the fixed-height chart Box
            // so touching or dragging NEVER alters layout height.
            androidx.compose.animation.AnimatedVisibility(
                visible = inspectedX != null && smoothedSeries.isNotEmpty(),
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(120)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                if (inspectedX != null) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shadowElevation = 2.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = xLabelFormatter(inspectedX),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            smoothedSeries.take(4).forEach { s ->
                                val nearest = s.samples.minByOrNull { abs(it.x - inspectedX) }
                                val valText = nearest?.y?.let { "%.1f%s".format(it, if (s.unit.isNotEmpty()) " ${s.unit}" else "") } ?: "No data"
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.size(8.dp).padding(1.dp)) {
                                        Canvas(Modifier.fillMaxSize()) { drawCircle(s.color) }
                                    }
                                    Text(
                                        text = valText,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Compact axis bounds + legend footer
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${"%.0f".format(leftMin)} – ${"%.0f".format(leftMax)} ${smoothedSeries.firstOrNull { !it.rightAxis }?.unit.orEmpty()}".trim(),
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textTertiary,
            )
            if (hasRightAxis) {
                Text(
                    text = "${"%.0f".format(rightMin)} – ${"%.0f".format(rightMax)} ${smoothedSeries.firstOrNull { it.rightAxis }?.unit.orEmpty()}".trim(),
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.statusInfo,
                )
            }
        }
    }
}
