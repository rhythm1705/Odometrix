package app.odometrix.core.charts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.odometrix.core.designsystem.ExpressiveCard
import app.odometrix.core.designsystem.ExpressiveIconBadge
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.designsystem.rememberAppHaptics

@Immutable
data class ChartTabItem(
    val id: String,
    val chipLabel: String,
    val title: String,
    val unitLabel: String? = null,
)

/**
 * Single active chart container with a horizontal scrollable row of Material 3 [FilterChip]s.
 * Keeps vertical scroll depth compact whenever a screen offers multiple charts.
 */
@Composable
fun MultiChartSelectorCard(
    tabs: List<ChartTabItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    trailingAction: (@Composable () -> Unit)? = null,
    chartContent: @Composable (ChartTabItem) -> Unit,
) {
    val activeTab = tabs.firstOrNull { it.id == selectedId } ?: tabs.firstOrNull() ?: return
    val tokens = OdometrixTheme.tokens
    val haptics = rememberAppHaptics()

    ExpressiveCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ExpressiveIconBadge(
                        icon = Icons.AutoMirrored.Rounded.ShowChart,
                        containerColor = tokens.accent.copy(alpha = if (tokens.isDark) 0.18f else 0.12f),
                        contentColor = tokens.accent,
                        modifier = Modifier.size(34.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeTab.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        activeTab.unitLabel?.takeIf { it.isNotBlank() }?.let { unit ->
                            Text(
                                text = "Unit: $unit",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
                trailingAction?.invoke()
            }

            if (tabs.size > 1) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(tabs, key = { it.id }) { tab ->
                        val selected = tab.id == activeTab.id
                        FilterChip(
                            selected = selected,
                            onClick = {
                                haptics.toggle(!selected)
                                onSelect(tab.id)
                            },
                            label = {
                                Text(
                                    text = tab.chipLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }

            chartContent(activeTab)
        }
    }
}

