package app.odometrix.core.charts

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/**
 * High-performance Compose sparkline built with [Modifier.drawWithCache] so paths,
 * geometry, and vertical gradient shaders are computed once per layout/data change
 * instead of allocating on every frame.
 */
@Composable
fun CachedSparkline(
    values: ImmutableList<Double>,
    color: Color,
    modifier: Modifier = Modifier,
    mode: String = "area", // line | area | bar | daily_delta
    animateReveal: Boolean = true,
    showEndDot: Boolean = false,
) {
    if (values.size < 2) return
    val revealHash = remember(values, mode) { 31 * values.hashCode() + mode.hashCode() }
    val alreadyRevealed = remember(revealHash) { RevealedChartCache.hasRevealed(revealHash) }
    var targetReveal by remember(revealHash) {
        mutableFloatStateOf(if (!animateReveal || alreadyRevealed) 1f else 0f)
    }
    LaunchedEffect(revealHash, animateReveal) {
        targetReveal = 1f
        RevealedChartCache.markRevealed(revealHash)
    }
    val reveal by animateFloatAsState(
        targetValue = targetReveal,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "sparkline-reveal",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val minV = values.min()
                val maxV = values.max().let { if (it <= minV) minV + 1.0 else it }
                val strokeWidthPx = 1.8.dp.toPx()
                val dotRadiusPx = 3.dp.toPx()

                if (mode == "bar" || mode == "daily_delta") {
                    val barW = (w / values.size * 0.62f).coerceAtLeast(2f)
                    val corner = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    val barColor = color.copy(alpha = 0.28f)
                    val bars = values.mapIndexed { idx, v ->
                        val norm = ((v - minV) / (maxV - minV)).toFloat().coerceIn(0.08f, 1f)
                        val x = (idx.toFloat() / values.size) * w + barW * 0.2f
                        val barH = h * norm * 0.72f
                        Offset(x, h - barH) to Size(barW, barH)
                    }
                    onDrawBehind {
                        clipRect(right = w * reveal) {
                            bars.forEach { (topLeft, barSize) ->
                                drawRoundRect(
                                    color = barColor,
                                    topLeft = topLeft,
                                    size = barSize,
                                    cornerRadius = corner,
                                )
                            }
                        }
                    }
                } else {
                    val pts = values.mapIndexed { idx, v ->
                        val x = (idx.toFloat() / (values.size - 1)) * w
                        val norm = ((v - minV) / (maxV - minV)).toFloat().coerceIn(0f, 1f)
                        Offset(x, h * (0.86f - norm * 0.68f))
                    }
                    val linePath = ChartSmoothing.buildMonotoneCubicPath(pts)
                    val fillPath = if (mode == "area") {
                        Path().apply {
                            addPath(linePath)
                            lineTo(w, h)
                            lineTo(0f, h)
                            close()
                        }
                    } else {
                        null
                    }
                    val fillBrush = Brush.verticalGradient(
                        colors = listOf(color.copy(alpha = 0.22f), Color.Transparent),
                        startY = 0f,
                        endY = h,
                    )
                    val strokeColor = color.copy(alpha = 0.58f)
                    val strokeStyle = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                    val lastPt = pts.last()

                    onDrawBehind {
                        clipRect(right = w * reveal) {
                            if (fillPath != null) {
                                drawPath(path = fillPath, brush = fillBrush)
                            }
                            drawPath(path = linePath, color = strokeColor, style = strokeStyle)
                        }
                        if (showEndDot && reveal > 0.92f) {
                            drawCircle(
                                color = color.copy(alpha = 0.22f),
                                radius = dotRadiusPx * 1.9f,
                                center = lastPt
                            )
                            drawCircle(color = color, radius = dotRadiusPx, center = lastPt)
                        }
                    }
                }
            },
    )
}

@Composable
fun MiniSparkline(
    values: List<Double>,
    color: Color,
    mode: String = "area", // line | area | bar | daily_delta
    modifier: Modifier = Modifier,
) {
    val immutable = remember(values) { values.toImmutableList() }
    CachedSparkline(
        values = immutable,
        color = color,
        modifier = modifier,
        mode = mode,
    )
}
