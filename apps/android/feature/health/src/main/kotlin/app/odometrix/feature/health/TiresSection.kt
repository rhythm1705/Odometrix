package app.odometrix.feature.health

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.TireRepair
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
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
import app.odometrix.core.model.TiresOverviewResponse
import app.odometrix.core.model.UnitConverter
import app.odometrix.core.model.UnitPreferences
import kotlin.math.roundToInt

/**
 * Wheels & Tires card showing active tire set, rotation interval progress
 * (90% warning / 100% overdue), projected rotation date, and per-set efficiency.
 */
@Composable
fun TiresOverviewCard(
    overview: TiresOverviewResponse,
    units: UnitPreferences,
    onLogRotation: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = OdometrixTheme.tokens
    val active = overview.sets.firstOrNull { it.isActive } ?: return
    val progress = (active.rotationProgressPct / 100.0).toFloat().coerceIn(0f, 1f)
    val barColor = when (active.rotationStatus) {
        "overdue" -> tokens.statusDanger
        "due_soon" -> tokens.statusWarning
        else -> tokens.statusPositive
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
                    ExpressiveIconBadge(icon = Icons.Rounded.TireRepair, modifier = Modifier.size(30.dp))
                    Column {
                        Text(active.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            listOfNotNull(active.brand, active.model, active.sizeSpec).joinToString(" · ")
                                .ifBlank { "${UnitConverter.formatDistance(active.milesOnSet, units, 0)} on set" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Surface(shape = CircleShape, color = barColor.copy(alpha = 0.16f)) {
                    Text(
                        text = when (active.rotationStatus) {
                            "overdue" -> "Rotation due"
                            "due_soon" -> "Due soon"
                            else -> "On track"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = barColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        "Rotation: ${active.rotationProgressPct.roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    active.projectedRotationDate?.let { date ->
                        Text(
                            "Est. $date",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape),
                    color = barColor,
                    trackColor = barColor.copy(alpha = 0.18f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                active.avgEfficiencyWhPerMile?.let { wh ->
                    Text(
                        text = "Avg ${UnitConverter.formatEfficiencyFromWhPerMi(wh, units)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } ?: Spacer(Modifier.width(1.dp))
                FilledTonalButton(onClick = { onLogRotation(active.id) }) {
                    Icon(Icons.Rounded.Autorenew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Log Rotation")
                }
            }
        }
    }
}
