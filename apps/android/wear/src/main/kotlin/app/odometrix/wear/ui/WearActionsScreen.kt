package app.odometrix.wear.ui

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.ElectricalServices
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Luggage
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import app.odometrix.core.model.VehicleActionDescriptor
import kotlin.math.roundToInt

private fun wearIconForAction(action: String): ImageVector = when (action) {
    "lock" -> Icons.Rounded.Lock
    "unlock" -> Icons.Rounded.LockOpen
    "precondition_now", "climate_on", "climate_off" -> Icons.Rounded.AcUnit
    "send_location" -> Icons.Rounded.Navigation
    "open_frunk", "close_frunk" -> Icons.Rounded.Inventory2
    "open_liftgate", "close_liftgate" -> Icons.Rounded.Luggage
    "open_charge_port", "close_charge_port" -> Icons.Rounded.ElectricalServices
    "start_charging", "stop_charging" -> Icons.Rounded.EvStation
    "defrost_on", "defrost_off" -> Icons.Rounded.Whatshot
    "pet_mode_on", "pet_mode_off" -> Icons.Rounded.Pets
    "wake" -> Icons.Rounded.PowerSettingsNew
    "panic_alarm" -> Icons.Rounded.NotificationsActive
    "refresh_state" -> Icons.Rounded.Refresh
    else -> Icons.Rounded.DirectionsCar
}

@Composable
fun WearActionsScreen(
    state: WearUiState,
    onExecuteAction: (VehicleActionDescriptor) -> Unit,
    onClearFeedback: () -> Unit,
) {
    val context = LocalContext.current
    val listState = rememberTransformingLazyColumnState()
    var pendingConfirmation by remember { mutableStateOf<VehicleActionDescriptor?>(null) }

    LaunchedEffect(state.feedbackMessage, state.feedbackIsError) {
        if (!state.feedbackMessage.isNullOrBlank()) {
            triggerHaptic(context, isError = state.feedbackIsError)
        }
    }

    val socLabel = state.status?.batteryLevel?.roundToInt()?.let { "$it%" }
    val lockLabel = when (state.status?.doorsLocked) {
        true -> "Locked"
        false -> "Unlocked"
        null -> null
    }
    val subline = listOfNotNull(socLabel, lockLabel).joinToString(" · ")

    ScreenScaffold(
        scrollState = listState,
        timeText = { TimeText() },
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                ListHeader {
                    Text(
                        text = buildString {
                            append(state.selectedVehicle?.effectiveName ?: "Controls")
                            if (subline.isNotEmpty()) append(" · $subline")
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!state.feedbackMessage.isNullOrBlank()) {
                item {
                    Text(
                        text = state.feedbackMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.feedbackIsError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            items(state.orderedActions, key = { it.action }) { descriptor ->
                val isExecuting = state.executingAction == descriptor.action
                Button(
                    enabled = descriptor.available && state.executingAction == null,
                    colors = if (descriptor.tier == "cloud") {
                        ButtonDefaults.buttonColors()
                    } else {
                        ButtonDefaults.filledTonalButtonColors()
                    },
                    onClick = {
                        onClearFeedback()
                        if (descriptor.requiresConfirmation) {
                            pendingConfirmation = descriptor
                        } else {
                            onExecuteAction(descriptor)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Text(
                            text = descriptor.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    secondaryLabel = {
                        when {
                            isExecuting -> Text("Sending…")
                            !descriptor.available && !descriptor.unavailableReason.isNullOrBlank() ->
                                Text(
                                    text = "Pair phone key in app",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            descriptor.tier == "cloud" -> Text("Ready")
                        }
                    },
                    icon = {
                        if (isExecuting) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp))
                        } else {
                            Icon(
                                imageVector = wearIconForAction(descriptor.action),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                )
            }
        }
    }

    pendingConfirmation?.let { target ->
        AlertDialog(
            visible = true,
            onDismissRequest = { pendingConfirmation = null },
            title = { Text(target.label) },
            text = { Text("Send this command to your vehicle?") },
            confirmButton = {
                AlertDialogDefaults.ConfirmButton(
                    onClick = {
                        pendingConfirmation = null
                        onExecuteAction(target)
                    },
                )
            },
            dismissButton = {
                AlertDialogDefaults.DismissButton(
                    onClick = { pendingConfirmation = null },
                )
            },
        )
    }
}

private fun triggerHaptic(context: Context, isError: Boolean) {
    runCatching {
        val vibrator = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        } ?: return
        val effect = if (isError) {
            VibrationEffect.createWaveform(longArrayOf(0, 60, 40, 60), -1)
        } else {
            VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vibrator.vibrate(effect)
    }
}
