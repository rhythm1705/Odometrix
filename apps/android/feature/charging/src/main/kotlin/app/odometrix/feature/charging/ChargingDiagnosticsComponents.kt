package app.odometrix.feature.charging

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachMoney
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.model.ChargeEnergyBreakdownDto
import app.odometrix.core.model.ChargeSlowdownBandDto
import app.odometrix.core.model.CurrencyTotalDto
import app.odometrix.core.model.TelemetryLabelFormatter
import app.odometrix.core.model.UnitConverter

enum class ChargeCurveAxis(val label: String) {
    TIME("Time"),
    SOC("SoC %"),
}

@Composable
fun ChargeAxisToggle(
    selected: ChargeCurveAxis,
    onSelect: (ChargeCurveAxis) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ChargeCurveAxis.entries.forEach { axis ->
            FilterChip(
                selected = selected == axis,
                onClick = { onSelect(axis) },
                label = { Text(axis.label) },
            )
        }
    }
}

@Composable
fun ChargeEnergyBreakdownBar(
    breakdown: ChargeEnergyBreakdownDto,
    modifier: Modifier = Modifier,
) {
    val dispensed = breakdown.dispensedKwh ?: return
    val delivered = breakdown.deliveredKwh ?: return
    if (dispensed <= 0.0) return
    val deliveredFrac = (delivered / dispensed).toFloat().coerceIn(0f, 1f)
    val lossFrac = (1f - deliveredFrac).coerceAtLeast(0f)
    val tokens = OdometrixTheme.tokens

    ExpressiveCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Dispensed vs. Delivered",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                Box(
                    modifier = Modifier
                        .weight(deliveredFrac.coerceAtLeast(0.01f))
                        .fillMaxHeight()
                        .background(tokens.statusPositive),
                )
                if (lossFrac > 0.005f) {
                    Box(
                        modifier = Modifier
                            .weight(lossFrac)
                            .fillMaxHeight()
                            .background(tokens.statusWarning),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Delivered ${UnitConverter.formatEnergy(delivered)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = tokens.statusPositive,
                )
                Text(
                    text = "Loss ${"%.1f".format(breakdown.cableLossPct ?: (lossFrac * 100f))}%",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = tokens.statusWarning,
                )
                Text(
                    text = "Dispensed ${UnitConverter.formatEnergy(dispensed)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChargeSlowdownBandsCard(
    bands: List<ChargeSlowdownBandDto>,
    modifier: Modifier = Modifier,
) {
    if (bands.isEmpty()) return
    val tokens = OdometrixTheme.tokens

    ExpressiveCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Charge Slowdown Reasons",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                bands.distinctBy { it.reason }.forEach { band ->
                    Surface(
                        shape = CircleShape,
                        color = tokens.statusWarning.copy(alpha = 0.16f),
                    ) {
                        Text(
                            text = TelemetryLabelFormatter.humanize(band.reason),
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.statusWarning,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CurrencyTotalsRow(
    totals: List<CurrencyTotalDto>,
    modifier: Modifier = Modifier,
) {
    if (totals.size <= 1) return
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        totals.forEach { entry ->
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = "${entry.currency} ${"%.2f".format(entry.total)} (${entry.sessionCount})",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
fun MissingCostChip(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val warn = OdometrixTheme.tokens.statusWarning
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = CircleShape,
        color = warn.copy(alpha = 0.16f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AttachMoney,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = warn,
            )
            Text(
                text = "Missing Cost",
                style = MaterialTheme.typography.labelSmall,
                color = warn,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
