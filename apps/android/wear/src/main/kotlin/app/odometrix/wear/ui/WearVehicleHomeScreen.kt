package app.odometrix.wear.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import kotlin.math.roundToInt

/**
 * Stitch-inspired Wear OS Live Status home screen:
 * - Full-perimeter 270° curved battery arc (track, charge limit, green/red/blue active SoC)
 * - Compact live status/power pill at top
 * - Oversized tabular battery % + range/limit readout in center (tap to refresh)
 * - Bottom edge-hugging Controls button
 */
@Composable
fun WearVehicleHomeScreen(
    state: WearUiState,
    onRefresh: () -> Unit,
    onSwitchVehicle: () -> Unit,
    onOpenActions: () -> Unit,
) {
    val soc = state.status?.batteryLevel?.coerceIn(0.0, 100.0)
    val socFraction = ((soc ?: 0.0) / 100.0).toFloat()
    val limit = (state.status?.batteryLimit ?: 80.0).coerceIn(20.0, 100.0)
    val limitFraction = (limit / 100.0).toFloat()
    val rangeMiles = state.status?.rangeMiles ?: state.status?.distanceToEmpty
    val cabinTempF = state.status?.cabinTempC?.let { (it * 9.0 / 5.0 + 32.0).roundToInt() }
    val isCharging = state.status?.chargerState?.contains("charg", ignoreCase = true) == true &&
        state.status?.chargerState?.contains("complete", ignoreCase = true) != true
    val isDriving = state.status?.powerState.equals("go", ignoreCase = true) ||
        state.status?.powerState.equals("drive", ignoreCase = true)
    val powerKw = state.status?.chargePowerKw?.takeIf { it > 0.1 }
    val isLocked = state.status?.doorsLocked

    val targetArcColor = when {
        isCharging -> Color(0xFF22C55E) // Green charging
        isDriving -> Color(0xFFEAB308) // Yellow driving
        soc != null && soc < 20.0 -> Color(0xFFEF4444) // Red low battery
        else -> Color(0xFF38BDF8) // Crisp blue parked
    }
    val arcColor by animateColorAsState(
        targetValue = targetArcColor,
        animationSpec = tween(320),
        label = "wear-arc-color",
    )
    val statusBadge = when {
        isCharging && powerKw != null -> "${"%.1f".format(powerKw)} kW"
        isCharging -> "Charging"
        isDriving -> "Driving"
        state.status?.powerState.equals("sleep", ignoreCase = true) -> "Asleep"
        cabinTempF != null -> "${cabinTempF}°F"
        else -> state.selectedVehicle?.model ?: "Ready"
    }

    ScreenScaffold(
        timeText = { TimeText() },
    ) { contentPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0E1216))
                .clickable(onClick = onRefresh),
            contentAlignment = Alignment.Center,
        ) {
            // Full-perimeter 270° curved battery ring
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
            ) {
                val strokeWidth = 7.dp.toPx()
                val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                // Track
                drawArc(
                    color = Color(0xFF263038),
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    style = stroke,
                )
                // Charge limit marker arc
                drawArc(
                    color = arcColor.copy(alpha = 0.25f),
                    startAngle = 135f,
                    sweepAngle = 270f * limitFraction,
                    useCenter = false,
                    style = stroke,
                )
                // Active battery arc
                if (socFraction > 0.01f) {
                    drawArc(
                        color = arcColor,
                        startAngle = 135f,
                        sweepAngle = 270f * socFraction,
                        useCenter = false,
                        style = stroke,
                    )
                }
            }

            if (state.isLoading && state.status == null) {
                CircularProgressIndicator()
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .padding(contentPadding)
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                ) {
                    // Top compact status / power pill
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(arcColor.copy(alpha = 0.18f))
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    ) {
                        Icon(
                            imageVector = if (isCharging) Icons.Rounded.Bolt else Icons.Rounded.DirectionsCar,
                            contentDescription = null,
                            tint = arcColor,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = statusBadge,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = arcColor,
                            maxLines = 1,
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Oversized Battery %
                    Text(
                        text = soc?.let { "${it.roundToInt()}%" } ?: "--%",
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = 38.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = arcColor,
                        maxLines = 1,
                    )

                    // Range & Limit subtitle
                    Text(
                        text = buildString {
                            append(rangeMiles?.let { "${it.roundToInt()} mi" } ?: "-- mi")
                            append(" · ${limit.roundToInt()}% cap")
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = Color(0xFFE2E8F0),
                        maxLines = 1,
                    )

                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = when {
                            state.isLoading -> "Refreshing…"
                            else -> state.selectedVehicle?.effectiveName ?: "Odometrix"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (isLocked != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = null,
                                tint = if (isLocked) Color(0xFF94A3B8) else Color(0xFFF59E0B),
                                modifier = Modifier.size(11.dp),
                            )
                            Text(
                                text = if (isLocked) "Locked" else "Unlocked",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isLocked) Color(0xFF94A3B8) else Color(0xFFF59E0B),
                            )
                        }
                    }

                    if (state.vehicles.size > 1) {
                        Spacer(modifier = Modifier.height(4.dp))
                        CompactButton(onClick = onSwitchVehicle) {
                            Text("Switch")
                        }
                    }
                }
            }

            EdgeButton(
                onClick = onOpenActions,
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Text("Controls")
            }
        }
    }
}
