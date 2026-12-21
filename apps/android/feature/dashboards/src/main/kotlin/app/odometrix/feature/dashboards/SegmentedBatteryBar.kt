package app.odometrix.feature.dashboards

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.odometrix.core.designsystem.OdometrixTheme
import kotlin.math.roundToInt

/**
 * Shared 10-segment rounded pill battery bar with optional charge-limit indicator
 * and optional cold-weather unavailable reserve hatched stripe.
 */
@Composable
fun SegmentedBatteryBar(
    socPct: Double?,
    modifier: Modifier = Modifier,
    chargeLimitPct: Double? = null,
    coldReservePct: Double? = null,
    activeColor: Color = OdometrixTheme.tokens.accent,
    totalSegments: Int = 10,
) {
    val filledSegments = (((socPct ?: 0.0) / 100.0) * totalSegments)
        .roundToInt()
        .coerceIn(0, totalSegments)
    val reserve = (coldReservePct ?: 0.0).coerceAtLeast(0.0)
    val reserveSegments = if (reserve > 0.5) {
        ((reserve / 100.0) * totalSegments).roundToInt().coerceAtLeast(1)
    } else {
        0
    }
    val reserveStart = (totalSegments - reserveSegments).coerceIn(filledSegments, totalSegments)
    val limitIndex = chargeLimitPct?.let {
        (((it / 100.0) * totalSegments).roundToInt() - 1).coerceIn(0, totalSegments - 1)
    }
    val coldColor = OdometrixTheme.tokens.statusInfo

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            repeat(totalSegments) { idx ->
                val isLit = idx < filledSegments
                val isColdReserve = !isLit && idx >= reserveStart && reserveSegments > 0
                val isLimitBoundary = limitIndex != null && idx == limitIndex && !isLit && !isColdReserve
                val segColor by animateColorAsState(
                    targetValue = when {
                        isLit -> activeColor
                        isLimitBoundary -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    animationSpec = tween(240),
                    label = "soc-seg-$idx",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(segColor),
                ) {
                    if (isColdReserve) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val step = 6.dp.toPx()
                            var x = -size.height
                            while (x < size.width + size.height) {
                                drawLine(
                                    color = coldColor.copy(alpha = 0.72f),
                                    start = Offset(x, size.height),
                                    end = Offset(x + size.height, 0f),
                                    strokeWidth = 2.dp.toPx(),
                                )
                                x += step
                            }
                        }
                    }
                }
            }
        }
        if (reserve > 0.5) {
            Text(
                text = "${reserve.roundToInt()}% cold-weather reserve unavailable",
                style = MaterialTheme.typography.labelSmall,
                color = coldColor,
                maxLines = 1,
            )
        }
    }
}
