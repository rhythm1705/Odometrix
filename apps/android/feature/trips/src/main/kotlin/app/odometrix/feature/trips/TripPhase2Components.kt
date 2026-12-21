package app.odometrix.feature.trips

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.model.OdometerGapDto
import app.odometrix.core.model.TripUpdateRequest
import app.odometrix.core.model.UnitConverter
import app.odometrix.core.model.UnitPreferences
import kotlin.math.abs
import kotlin.math.roundToInt

enum class TripSortOption(val key: String, val label: String) {
    NEWEST("started_at", "Newest"),
    LONGEST("distance", "Longest"),
    EFFICIENCY("efficiency", "Most Efficient"),
    ENERGY("energy", "Highest Energy"),
}

@Composable
fun TripSortChips(
    selected: TripSortOption,
    sinceLastCharge: Boolean,
    onSelectSort: (TripSortOption) -> Unit,
    onToggleSinceCharge: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = sinceLastCharge,
            onClick = onToggleSinceCharge,
            label = { Text("Since charge") },
        )
        TripSortOption.entries.forEach { option ->
            FilterChip(
                selected = selected == option,
                onClick = { onSelectSort(option) },
                label = { Text(option.label) },
            )
        }
    }
}

@Composable
fun TripGapRow(
    gap: OdometerGapDto,
    units: UnitPreferences,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = OdometrixTheme.tokens.statusWarning.copy(alpha = 0.12f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = OdometrixTheme.tokens.statusWarning,
            )
            Text(
                text = "Unrecorded gap: ${UnitConverter.formatDistance(gap.gapMiles, units, decimals = 1, fallback = "—")}",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TripClimateAndWindPills(
    headwindMph: Double?,
    maxGustMph: Double?,
    defrostUsed: Boolean,
    steeringWheelHeatUsed: Boolean,
    cabinPreconUsed: Boolean,
    trailerActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val hasAny = headwindMph != null || maxGustMph != null || defrostUsed ||
        steeringWheelHeatUsed || cabinPreconUsed || trailerActive
    if (!hasAny) return

    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        headwindMph?.let { hw ->
            val label = if (hw >= 0) "Headwind ${hw.roundToInt()} mph" else "Tailwind ${abs(hw).roundToInt()} mph"
            PillChip(icon = Icons.Rounded.Air, text = label)
        }
        maxGustMph?.takeIf { it > 0 }?.let { gust ->
            PillChip(icon = Icons.Rounded.Air, text = "Gust ${gust.roundToInt()} mph")
        }
        if (defrostUsed) PillChip(icon = Icons.Rounded.AcUnit, text = "Defrost")
        if (steeringWheelHeatUsed) PillChip(icon = Icons.Rounded.AcUnit, text = "Heated Wheel")
        if (cabinPreconUsed) PillChip(icon = Icons.Rounded.AcUnit, text = "Preconditioned")
        if (trailerActive) PillChip(icon = Icons.Rounded.LocalShipping, text = "Trailer")
    }
}

@Composable
private fun PillChip(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripEditNotesSheet(
    initialNotes: String = "",
    initialPlaceOverride: String = "",
    initialDriveMode: String = "",
    initialTrailerActive: Boolean = false,
    initialWheelTireConfig: String = "",
    onDismiss: () -> Unit,
    onSave: (TripUpdateRequest) -> Unit,
    onDelete: () -> Unit,
) {
    var notes by remember { mutableStateOf(initialNotes) }
    var placeOverride by remember { mutableStateOf(initialPlaceOverride) }
    var driveMode by remember { mutableStateOf(initialDriveMode) }
    var trailerActive by remember { mutableStateOf(initialTrailerActive) }
    var wheelTire by remember { mutableStateOf(initialWheelTireConfig) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Edit Trip Details",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
            )
            OutlinedTextField(
                value = placeOverride,
                onValueChange = { placeOverride = it },
                label = { Text("Destination override") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = driveMode,
                onValueChange = { driveMode = it },
                label = { Text("Drive mode") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = wheelTire,
                onValueChange = { wheelTire = it },
                label = { Text("Wheel / tire setup") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Trailer attached", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = trailerActive, onCheckedChange = { trailerActive = it })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        onDelete()
                        onDismiss()
                    },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = OdometrixTheme.tokens.statusDanger,
                    ),
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Delete")
                }
                Button(
                    onClick = {
                        onSave(
                            TripUpdateRequest(
                                notes = notes.ifBlank { null },
                                placeOverride = placeOverride.ifBlank { null },
                                driveMode = driveMode.ifBlank { null },
                                trailerActive = trailerActive,
                                wheelTireConfig = wheelTire.ifBlank { null },
                            ),
                        )
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Save")
                }
            }
        }
    }
}
