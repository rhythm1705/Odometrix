package app.odometrix.feature.dashboards

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.odometrix.core.designsystem.OdometrixTheme
import kotlin.math.roundToInt

/**
 * Shared Material 3 Expressive battery bar:
 * - **Charging:** green `LinearWavyProgressIndicator`
 * - **Below 20% (not charging):** plain rounded red bar
 * - **Driving / Parked (≥ 20%):** plain rounded blue bar
 *
 * Also renders an optional charge-limit tick and cold-weather reserve caption.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SegmentedBatteryBar(
    socPct: Double?,
    modifier: Modifier = Modifier,
    chargeLimitPct: Double? = null,
    coldReservePct: Double? = null,
    isCharging: Boolean = false,
    activeColor: Color? = null,
    totalSegments: Int = 10,
) {
    val tokens = OdometrixTheme.tokens
    val safeSoc = (socPct ?: 0.0).coerceIn(0.0, 100.0)
    val fraction = (safeSoc / 100.0).toFloat()
    val isLowBattery = !isCharging && socPct != null && safeSoc < 20.0

    val targetColor = when {
        isCharging -> tokens.statusPositive
        isLowBattery -> tokens.statusDanger
        activeColor != null -> activeColor
        else -> tokens.statusInfo
    }
    val barColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(320),
        label = "battery-bar-color",
    )
    val trackColor = barColor.copy(alpha = if (tokens.isDark) 0.22f else 0.16f)
    val reserve = (coldReservePct ?: 0.0).coerceAtLeast(0.0)
    val coldColor = tokens.statusInfo

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (isCharging) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                LinearWavyProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp),
                    color = barColor,
                    trackColor = trackColor,
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(trackColor),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(barColor),
                )
                if (reserve > 0.5) {
                    val reserveFrac = (reserve / 100.0).toFloat().coerceIn(0f, 0.5f)
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxWidth(reserveFrac)
                            .fillMaxHeight()
                            .clip(CircleShape),
                    ) {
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
                chargeLimitPct?.let { limit ->
                    val limitFrac = (limit / 100.0).toFloat().coerceIn(0.05f, 0.99f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(limitFrac)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.5.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)),
                        )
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
