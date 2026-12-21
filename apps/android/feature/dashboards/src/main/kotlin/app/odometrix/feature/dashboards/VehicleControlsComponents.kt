package app.odometrix.feature.dashboards

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.odometrix.core.designsystem.ExpressiveCard
import app.odometrix.core.designsystem.ExpressiveIconBadge
import app.odometrix.core.designsystem.ExpressiveSectionHeader
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.designsystem.rememberAppHaptics
import app.odometrix.core.model.UnitPreferences
import app.odometrix.core.model.VehicleActionDescriptor
import kotlin.math.roundToInt

/**
 * Compact horizontal Quick Action Bar for the Vehicle tab (and subset on Home).
 */
@Composable
fun VehicleQuickActionBar(
    ui: VehicleControlsUiState,
    canControl: Boolean,
    onActionClick: (VehicleActionDescriptor) -> Unit,
    onOpenPrecondition: () -> Unit,
    onOpenSendLocation: () -> Unit,
    onOpenSpatial: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberAppHaptics()
    if (!canControl) return

    val lockAction = ui.capabilities?.actions?.firstOrNull { it.action == "lock" }
    val frunkAction = ui.capabilities?.actions?.firstOrNull { it.action == "open_frunk" }
    val liftgateAction = ui.capabilities?.actions?.firstOrNull { it.action == "open_liftgate" }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        QuickActionChip(
            label = "Precondition",
            icon = Icons.Rounded.AcUnit,
            enabled = ui.executingAction == null,
            loading = ui.executingAction == "precondition_now",
            prominent = true,
            onClick = {
                haptics.click()
                onOpenPrecondition()
            },
        )
        QuickActionChip(
            label = "Send Nav",
            icon = Icons.Rounded.Navigation,
            enabled = ui.executingAction == null,
            loading = ui.executingAction == "send_location",
            prominent = true,
            onClick = {
                haptics.click()
                onOpenSendLocation()
            },
        )
        if (lockAction != null && lockAction.supported) {
            QuickActionChip(
                label = "Lock",
                icon = Icons.Rounded.Lock,
                enabled = lockAction.available && ui.executingAction == null,
                loading = ui.executingAction == "lock",
                onClick = {
                    haptics.click()
                    onActionClick(lockAction)
                },
            )
        }
        if (frunkAction != null && frunkAction.supported) {
            QuickActionChip(
                label = "Frunk",
                icon = Icons.Rounded.DirectionsCar,
                enabled = frunkAction.available && ui.executingAction == null,
                loading = ui.executingAction == "open_frunk",
                onClick = {
                    haptics.click()
                    onActionClick(frunkAction)
                },
            )
        }
        if (liftgateAction != null && liftgateAction.supported) {
            QuickActionChip(
                label = "Liftgate",
                icon = Icons.Rounded.DirectionsCar,
                enabled = liftgateAction.available && ui.executingAction == null,
                loading = ui.executingAction == "open_liftgate",
                onClick = {
                    haptics.click()
                    onActionClick(liftgateAction)
                },
            )
        }
        if (onOpenSpatial != null) {
            QuickActionChip(
                label = "Status View",
                icon = Icons.Rounded.Refresh,
                enabled = true,
                loading = false,
                onClick = {
                    haptics.click()
                    onOpenSpatial()
                },
            )
        }
    }
}

@Composable
private fun QuickActionChip(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    loading: Boolean,
    prominent: Boolean = false,
    onClick: () -> Unit,
) {
    val tokens = OdometrixTheme.tokens
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (prominent && enabled) tokens.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Full Vehicle Controls Hub cards (R2-aware) shown on the Vehicle tab.
 */
@Composable
fun VehicleControlsSection(
    vehicleId: String,
    ui: VehicleControlsUiState,
    canControl: Boolean,
    onExecute: (VehicleActionDescriptor) -> Unit,
    onOpenPrecondition: () -> Unit,
    onOpenSendLocation: () -> Unit,
    onOpenPhoneKeySettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!canControl) return
    val tokens = OdometrixTheme.tokens
    var pendingConfirm by remember { mutableStateOf<VehicleActionDescriptor?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ExpressiveSectionHeader(
            title = "Vehicle Controls",
            subtitle = if (ui.capabilities?.phoneKeyPaired == true) {
                "${ui.capabilities.model ?: "Rivian"} · Phone key paired"
            } else {
                "Cloud actions ready · Pair phone key for direct controls"
            },
        )

        if (!ui.feedbackMessage.isNullOrBlank()) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = if (ui.feedbackIsError) {
                    tokens.statusDanger.copy(alpha = 0.14f)
                } else {
                    tokens.statusPositive.copy(alpha = 0.14f)
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = ui.feedbackMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (ui.feedbackIsError) tokens.statusDanger else tokens.statusPositive,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }

        // Tier A — Climate & Navigation (work immediately without phone key)
        ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onOpenPrecondition,
                        enabled = ui.executingAction == null,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.AcUnit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Precondition", maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = onOpenSendLocation,
                        enabled = ui.executingAction == null,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Send Nav", maxLines = 1)
                    }
                }
                if (ui.capabilities?.phoneKeyPaired != true) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenPhoneKeySettings() }
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Pair a Rivian phone key to unlock Lock, Frunk, Liftgate & Charging",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onOpenPhoneKeySettings) {
                            Text("Pair")
                        }
                    }
                }
            }
        }

        // Tier B — R2-aware Direct Controls (only supported actions shown)
        val signedActions = ui.capabilities?.actions
            ?.filter { it.tier == "signed" && it.supported }
            .orEmpty()
        if (signedActions.isNotEmpty()) {
            ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Closures, Security & Charging",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    signedActions.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            pair.forEach { descriptor ->
                                FilledTonalButton(
                                    onClick = {
                                        if (descriptor.requiresConfirmation) {
                                            pendingConfirm = descriptor
                                        } else {
                                            onExecute(descriptor)
                                        }
                                    },
                                    enabled = descriptor.available && ui.executingAction == null,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = descriptor.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Recent command history
        if (ui.history.isNotEmpty()) {
            ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.Rounded.History,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Recent Commands",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    ui.history.take(5).forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = item.action.replace('_', ' ').replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = item.status.replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.labelSmall,
                                color = when (item.status) {
                                    "succeeded", "sent" -> tokens.statusPositive
                                    "failed", "timed_out" -> tokens.statusDanger
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    pendingConfirm?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            title = { Text(target.label) },
            text = { Text("Send this command to your vehicle?") },
            confirmButton = {
                TextButton(onClick = {
                    pendingConfirm = null
                    onExecute(target)
                }) {
                    Text("Confirm")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirm = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

/**
 * Standardized bottom sheet (Close X icon) for Precondition Now.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreconditionSheet(
    units: UnitPreferences,
    isSending: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (targetTempC: Double, defrost: Boolean) -> Unit,
) {
    val isCelsius = units.temperatureUnit.equals("c", ignoreCase = true) ||
        units.temperatureUnit.equals("celsius", ignoreCase = true)
    var tempC by remember { mutableDoubleStateOf(21.0) }
    var defrost by remember { mutableStateOf(false) }

    val displayTemp = if (isCelsius) {
        "${tempC.roundToInt()}°C"
    } else {
        "${(tempC * 9.0 / 5.0 + 32.0).roundToInt()}°F"
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Precondition Cabin", style = MaterialTheme.typography.titleLarge)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Target temperature: $displayTemp",
                    style = MaterialTheme.typography.titleMedium,
                )
                Slider(
                    value = tempC.toFloat(),
                    onValueChange = { tempC = it.toDouble() },
                    valueRange = 15f..30f,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Front defrost", style = MaterialTheme.typography.bodyLarge)
                Switch(checked = defrost, onCheckedChange = { defrost = it })
            }
            Button(
                onClick = {
                    onConfirm(tempC, defrost)
                    onDismiss()
                },
                enabled = !isSending,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Start Preconditioning")
            }
        }
    }
}

/**
 * Standardized bottom sheet (Close X icon) for sending an address/place to Rivian Nav.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SendLocationSheet(
    ui: VehicleControlsUiState,
    initialQuery: String = "",
    onSearch: (String) -> Unit,
    onDismiss: () -> Unit,
    onSend: (lat: Double, lng: Double, name: String?, address: String?) -> Unit,
) {
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }

    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotBlank()) {
            onSearch(initialQuery)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Send to Rivian Nav", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    onSearch(it)
                },
                placeholder = { Text("Search address or place") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (ui.isSearchingPlaces) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
            }

            if (ui.searchResults.isNotEmpty()) {
                Text("Search Results", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ui.searchResults.take(5).forEach { result ->
                    val lat = result.resolvedLat
                    val lng = result.resolvedLng
                    val label = result.displayName
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSend(lat, lng, label.substringBefore(','), label)
                                onDismiss()
                            }
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    HorizontalDivider()
                }
            }

            if (ui.savedPlaces.isNotEmpty()) {
                Text("Saved Places", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ui.savedPlaces.take(5).forEach { place ->
                    val lat = place.latitude
                    val lng = place.longitude
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSend(lat, lng, place.name, null)
                                onDismiss()
                            }
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.EvStation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(place.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}
