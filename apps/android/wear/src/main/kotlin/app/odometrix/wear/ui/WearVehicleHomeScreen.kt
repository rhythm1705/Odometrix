package app.odometrix.wear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import kotlin.math.roundToInt

@Composable
fun WearVehicleHomeScreen(
    state: WearUiState,
    onRefresh: () -> Unit,
    onSwitchVehicle: () -> Unit,
    onOpenActions: () -> Unit,
) {
    val soc = state.status?.batteryLevel?.coerceIn(0.0, 100.0)
    val socFraction = ((soc ?: 0.0) / 100.0).toFloat()
    val rangeMiles = state.status?.rangeMiles ?: state.status?.distanceToEmpty
    val cabinTempF = state.status?.cabinTempC?.let { (it * 9.0 / 5.0 + 32.0).roundToInt() }
    val statusBadge = when {
        state.status?.chargerState?.contains("charg", ignoreCase = true) == true -> "Charging"
        state.status?.powerState.equals("sleep", ignoreCase = true) -> "Asleep"
        state.status?.powerState.equals("ready", ignoreCase = true) -> "Ready"
        state.status?.powerState.equals("go", ignoreCase = true) -> "Driving"
        else -> state.selectedVehicle?.model ?: "Connected"
    }

    ScreenScaffold(
        timeText = { TimeText() },
    ) { contentPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            if (state.isLoading && state.status == null) {
                CircularProgressIndicator()
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 36.dp),
                ) {
                    Text(
                        text = state.selectedVehicle?.effectiveName ?: "Odometrix",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { socFraction },
                            modifier = Modifier.size(80.dp),
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = soc?.let { "${it.roundToInt()}%" } ?: "--%",
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                text = rangeMiles?.let { "${it.roundToInt()} mi" } ?: "-- mi",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = buildString {
                            append(statusBadge)
                            if (cabinTempF != null) {
                                append(" · ${cabinTempF}°F")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onRefresh) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh",
                            )
                        }
                        if (state.vehicles.size > 1) {
                            CompactButton(onClick = onSwitchVehicle) {
                                Text("Switch")
                            }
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
