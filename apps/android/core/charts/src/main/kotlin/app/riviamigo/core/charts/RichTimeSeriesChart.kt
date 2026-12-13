package app.riviamigo.core.charts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.riviamigo.core.designsystem.RiviamigoTheme
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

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
    val xMin = allX.minOrNull() ?: 0.0
    val xMax = (allX.maxOrNull() ?: 1.0).let { if (it <= xMin) xMin + 1.0 else it }

    val leftVals = remember(smoothedSeries) {
        smoothedSeries.filterNot { it.rightAxis }.flatMap { it.samples }.mapNotNull { it.y }.filter { it.isFinite() }
    }
    val rightVals = remember(smoothedSeries) {
        smoothedSeries.filter { it.rightAxis }.flatMap { it.samples }.mapNotNull { it.y }.filter { it.isFinite() }
    }

    val leftMin = yBounds.min ?: (leftVals.minOrNull() ?: 0.0)
    val leftMax = (yBounds.max ?: (leftVals.maxOrNull() ?: 100.0)).let { if (it <= leftMin) leftMin + 1.0 else it }
    val rightMin = y2Bounds.min ?: (rightVals.minOrNull() ?: 0.0)
    val rightMax = (y2Bounds.max ?: (rightVals.maxOrNull() ?: 100.0)).let { if (it <= rightMin) rightMin + 1.0 else it }
    val hasRightAxis = rightVals.isNotEmpty()

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Active scrub readout strip
        val inspectedX = syncState.activeX
        if (inspectedX != null && smoothedSeries.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = tokens.bgElevated,
                border = BorderStroke(1.dp, tokens.borderDefault),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = xLabelFormatter(inspectedX),
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textSecondary,
                    )
                    smoothedSeries.take(4).forEach { s ->
                        val nearest = s.samples.minByOrNull { abs(it.x - inspectedX) }
                        val valText = nearest?.y?.let { "%.1f%s".format(it, if (s.unit.isNotEmpty()) " ${s.unit}" else "") } ?: "—"
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.size(8.dp).padding(1.dp)) {
                                Canvas(Modifier.fillMaxSize()) { drawCircle(s.color) }
                            }
                            Text(
                                text = valText,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = tokens.textPrimary,
                            )
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth().height(height)) {
            if (allX.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No telemetry samples in timeframe", style = MaterialTheme.typography.bodySmall, color = tokens.textTertiary)
                }
            } else {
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
                                    syncState.activeIndex = first.indices.minByOrNull { abs(first[it].x - xVal) }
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
                                syncState.activeIndex = idx
                                if (idx != null && onBarTap != null) {
                                    onBarTap(idx, first[idx])
                                }
                            }
                        },
                ) {
                    val leftPad = 8.dp.toPx()
                    val rightPad = 8.dp.toPx()
                    val topPad = 10.dp.toPx()
                    val bottomPad = 14.dp.toPx()
                    val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                    val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                    fun mapX(x: Double): Float =
                        leftPad + (((x - xMin) / (xMax - xMin)).toFloat().coerceIn(0f, 1f) * plotW)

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

                    smoothedSeries.forEach { s ->
                        when (s.mark) {
                            SeriesMark.BAR -> {
                                val count = s.samples.size.coerceAtLeast(1)
                                val barW = (plotW / count * 0.68f).coerceIn(3.dp.toPx(), 28.dp.toPx())
                                val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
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

@Composable
fun MiniSparkline(
    values: List<Double>,
    color: Color,
    mode: String = "area", // line | area | bar | daily_delta
    modifier: Modifier = Modifier,
) {
    if (values.size < 2) return
    val minV = values.min()
    val maxV = values.max().let { if (it <= minV) minV + 1.0 else it }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (mode == "bar" || mode == "daily_delta") {
            val barW = (w / values.size * 0.6f).coerceAtLeast(2f)
            values.forEachIndexed { idx, v ->
                val norm = ((v - minV) / (maxV - minV)).toFloat().coerceIn(0.08f, 1f)
                val x = (idx.toFloat() / values.size) * w + barW * 0.25f
                val top = h * (1f - norm * 0.7f)
                drawRect(
                    color = color.copy(alpha = 0.22f),
                    topLeft = Offset(x, top),
                    size = Size(barW, h - top),
                )
            }
        } else {
            val pts = values.mapIndexed { idx, v ->
                val x = (idx.toFloat() / (values.size - 1)) * w
                val norm = ((v - minV) / (maxV - minV)).toFloat().coerceIn(0f, 1f)
                Offset(x, h * (0.85f - norm * 0.65f))
            }
            val path = ChartSmoothing.buildMonotoneCubicPath(pts)
            if (mode == "area") {
                val fill = Path().apply {
                    addPath(path)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(
                    fill,
                    brush = Brush.verticalGradient(listOf(color.copy(alpha = 0.18f), Color.Transparent)),
                )
            }
            drawPath(path, color = color.copy(alpha = 0.45f), style = Stroke(width = 1.6.dp.toPx()))
        }
    }
}
