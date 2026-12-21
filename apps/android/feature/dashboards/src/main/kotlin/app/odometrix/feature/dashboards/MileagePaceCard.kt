package app.odometrix.feature.dashboards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.odometrix.core.designsystem.ExpressiveCard
import app.odometrix.core.designsystem.ExpressiveIconBadge
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.model.MileageGoalResponse
import app.odometrix.core.model.UnitConverter
import app.odometrix.core.model.UnitPreferences
import kotlin.math.abs

/**
 * Lease / Mileage Pace Card comparing miles driven against allowance pace
 * (optionally excluding road trips from the usual daily baseline).
 */
@Composable
fun MileagePaceCard(
    data: MileageGoalResponse,
    units: UnitPreferences,
    modifier: Modifier = Modifier,
) {
    val tokens = OdometrixTheme.tokens
    val statusColor = when (data.status) {
        "over_pace" -> tokens.statusDanger
        "under_pace" -> tokens.statusPositive
        else -> tokens.statusInfo
    }
    val statusLabel = when (data.status) {
        "over_pace" -> "Over pace"
        "under_pace" -> "Under pace"
        else -> "On pace"
    }
    val progress = (data.milesDriven / data.goal.allowanceMiles.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)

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
                    ExpressiveIconBadge(icon = Icons.Rounded.Speed, modifier = Modifier.size(30.dp))
                    Text(
                        text = "${data.goal.goalType.replaceFirstChar { it.uppercase() }} Mileage Pace",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Surface(shape = CircleShape, color = statusColor.copy(alpha = 0.16f)) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape),
                color = statusColor,
                trackColor = statusColor.copy(alpha = 0.18f),
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Remaining", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        UnitConverter.formatDistance(data.remainingMiles, units, decimals = 0),
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Pace", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val sign = if (data.paceDeltaMiles >= 0) "+" else "−"
                    Text(
                        "$sign${UnitConverter.formatDistance(abs(data.paceDeltaMiles), units, decimals = 0)}",
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Projected", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        UnitConverter.formatDistance(data.projectedEndMiles, units, decimals = 0),
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
