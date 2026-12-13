package app.riviamigo.core.designsystem

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.riviamigo.core.model.VehicleCapabilities
import app.riviamigo.core.model.VehicleSummary
import coil3.compose.SubcomposeAsyncImage
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Rivian-assistant style sound wave (`AssistantWave`): ripples are tallest and gold in the center,
 * travel outward, and flatten to teal at both edges. Hidden for the first 250ms so quick loads
 * never flash it.
 */
@Composable
fun AssistantWave(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    delayed: Boolean = true,
) {
    var visible by remember(delayed) { mutableStateOf(!delayed) }
    LaunchedEffect(delayed) {
        if (delayed) {
            delay(250L)
            visible = true
        }
    }
    if (!visible) return

    val tokens = RiviamigoTheme.tokens
    val transition = rememberInfiniteTransition(label = "assistant-wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wave-phase",
    )

    Canvas(modifier = modifier.height(if (compact) 28.dp else 44.dp).fillMaxWidth()) {
        val midY = size.height / 2f
        val maxAmp = size.height * 0.38f
        val freq = if (compact) 3.2f else 5.0f
        val path = Path()
        val steps = 80
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = t * size.width
            val distFromCenter = abs(t - 0.5f) * 2f
            val envelope = (1f - distFromCenter * distFromCenter).coerceAtLeast(0f)
            val y = midY + sin((distFromCenter * freq * PI).toFloat() - phase) * maxAmp * envelope
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            brush = Brush.horizontalGradient(
                0f to tokens.driveWaveLine,
                0.35f to tokens.driveWaveLine,
                0.5f to tokens.driveWaveCrest,
                0.65f to tokens.driveWaveLine,
                1f to tokens.driveWaveLine,
            ),
            style = Stroke(width = if (compact) 2.5.dp.toPx() else 3.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

/**
 * Shared telemetry KPI chip card (`SensorChipCard` / `SensorChipSummary`).
 * Automatically inherits RAD data-category colors when active while keeping Classic monochrome.
 */
@Composable
fun SensorChipCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    iconName: String? = null,
    seriesSlot: String = "series-01",
    accentBorder: Boolean = false,
    infoExplanation: String? = null,
    sparklineContent: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val tokens = RiviamigoTheme.tokens
    val slotColor = if (tokens.isRad) tokens.seriesColor(seriesSlot) else tokens.accent
    val iconTint = if (tokens.isRad || accentBorder) slotColor else tokens.textSecondary
    val borderColor = if (accentBorder) tokens.borderAccent else tokens.borderDefault
    var showInfo by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = MaterialTheme.shapes.medium,
        color = tokens.bgSurface,
        border = BorderStroke(if (accentBorder) 1.5.dp else 1.dp, borderColor),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (sparklineContent != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .padding(top = 28.dp),
                ) {
                    sparklineContent()
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        if (iconName != null) {
                            AppIcon(
                                name = iconName,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = label.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.textTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (infoExplanation != null) {
                        IconButton(
                            onClick = { showInfo = true },
                            modifier = Modifier.size(24.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Info,
                                contentDescription = "More info about $label",
                                tint = tokens.textTertiary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (tokens.isRad && !tokens.isDark && accentBorder) slotColor else tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    if (showInfo && infoExplanation != null) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(label) },
            text = { Text(infoExplanation) },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) { Text("Close") }
            },
        )
    }
}

/**
 * Shared vehicle connection pill distinguishing Online, Connecting, Paused, Feed Unhealthy, and Offline.
 */
@Composable
fun StatusBarPill(
    stateLabel: String,
    tone: Color,
    socText: String?,
    rangeText: String?,
    isCharging: Boolean,
    isPaused: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = RiviamigoTheme.tokens
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = tokens.bgElevated,
        border = BorderStroke(1.dp, tokens.borderDefault),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isPaused) {
                Icon(
                    Icons.Rounded.PauseCircle,
                    contentDescription = "Paused",
                    tint = tokens.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(tone),
                )
            }
            Text(
                text = stateLabel,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = tokens.textPrimary,
            )
            if (socText != null) {
                Text("·", color = tokens.textTertiary)
                if (isCharging) {
                    Icon(
                        Icons.Rounded.Bolt,
                        contentDescription = "Charging",
                        tint = tokens.accent,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Text(
                    text = socText,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.textPrimary,
                )
            }
            if (rangeText != null) {
                Text(
                    text = rangeText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary,
                )
            }
        }
    }
}

/**
 * App-wide priority status banner (`AppStatusBanner`): Gateway sign-in > Offline > Update.
 */
@Composable
fun AppStatusBanner(
    title: String,
    message: String,
    actionLabel: String,
    isWarning: Boolean,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = RiviamigoTheme.tokens
    val tone = if (isWarning) tokens.statusWarning else tokens.accent
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = tokens.bgSurface,
        border = BorderStroke(1.dp, tone.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tone.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isWarning) Icons.Rounded.CloudOff else Icons.Rounded.SystemUpdate,
                    contentDescription = null,
                    tint = tone,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
                Text(message, style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
            }
            FilledTonalButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

/**
 * Real-time password requirement indicator placed directly below new-password fields.
 */
@Composable
fun PasswordRequirementsIndicator(
    password: String,
    confirmPassword: String? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = RiviamigoTheme.tokens
    val lengthOk = password.length >= 12
    val matchOk = confirmPassword == null || (confirmPassword.isNotEmpty() && password == confirmPassword)
    val allMet = lengthOk && matchOk
    val color = when {
        password.isEmpty() -> tokens.textTertiary
        allMet -> tokens.statusPositive
        else -> tokens.statusWarning
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
                imageVector = if (lengthOk) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (password.isEmpty()) tokens.textTertiary else if (lengthOk) tokens.statusPositive else tokens.statusWarning,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = "At least 12 characters (${password.length}/12)",
                style = MaterialTheme.typography.bodySmall,
                color = color,
            )
        }
        if (confirmPassword != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    imageVector = if (matchOk) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (confirmPassword.isEmpty()) tokens.textTertiary else if (matchOk) tokens.statusPositive else tokens.statusDanger,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = "Passwords match",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (confirmPassword.isEmpty()) tokens.textTertiary else if (matchOk) tokens.statusPositive else tokens.statusDanger,
                )
            }
        }
    }
}

/**
 * Shared floating Save / Discard bar for Settings staged drafts (`UnsavedChangesBar`).
 */
@Composable
fun UnsavedChangesBar(
    visible: Boolean,
    saving: Boolean,
    errorMessage: String?,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!visible) return
    val tokens = RiviamigoTheme.tokens
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        shape = MaterialTheme.shapes.large,
        color = tokens.bgElevated,
        tonalElevation = 8.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, tokens.borderAccent),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.statusDanger,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Unsaved changes",
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.textPrimary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDiscard, enabled = !saving) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Discard")
                    }
                    Button(onClick = onSave, enabled = !saving) {
                        if (saving) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("Save")
                    }
                }
            }
        }
    }
}

/**
 * Typed confirmation dialog (`DELETE`, `RESTORE`, etc.) for destructive operations.
 */
@Composable
fun DestructiveTypedConfirmDialog(
    title: String,
    impactSummary: String,
    requiredPhrase: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    var typed by remember { mutableStateOf("") }
    val tokens = RiviamigoTheme.tokens
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = tokens.statusDanger) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(impactSummary, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text("Type $requiredPhrase to confirm") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = typed.trim() == requiredPhrase,
                colors = ButtonDefaults.buttonColors(containerColor = tokens.statusDanger),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/**
 * Searchable modal picker (`SelectPicker` equivalent).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SearchablePickerSheet(
    title: String,
    items: List<T>,
    selectedItem: T?,
    itemLabel: (T) -> String,
    itemSubtitle: (T) -> String? = { null },
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(items, query) {
        if (query.isBlank()) items
        else items.filter {
            itemLabel(it).contains(query, ignoreCase = true) ||
                itemSubtitle(it)?.contains(query, ignoreCase = true) == true
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            LazyColumn(
                modifier = Modifier.heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(filtered) { item ->
                    val isSelected = item == selectedItem
                    ListItem(
                        headlineContent = { Text(itemLabel(item)) },
                        supportingContent = itemSubtitle(item)?.let { sub -> { Text(sub) } },
                        trailingContent = if (isSelected) {
                            { Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = RiviamigoTheme.tokens.accent) }
                        } else null,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .clickable {
                                onSelect(item)
                                onDismiss()
                            },
                    )
                }
            }
        }
    }
}

/**
 * Date-range preset picker sheet (`1h`..`Lifetime`).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DateRangePickerSheet(
    currentPreset: String,
    onSelectPreset: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val presets = listOf(
        "1h" to "1 Hour",
        "6h" to "6 Hours",
        "12h" to "12 Hours",
        "24h" to "24 Hours",
        "7d" to "7 Days",
        "30d" to "30 Days",
        "90d" to "90 Days",
        "1y" to "1 Year",
        "lifetime" to "Lifetime",
    )
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Timeframe", style = MaterialTheme.typography.titleLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.forEach { (key, label) ->
                    val selected = key == currentPreset
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onSelectPreset(key)
                            onDismiss()
                        },
                        label = { Text(label) },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                    )
                }
            }
        }
    }
}

/**
 * Authenticated vehicle artwork loader with AssistantWave loading state and packaged R1T/R1S/R2 fallbacks.
 */
@Composable
fun AuthenticatedVehicleArtwork(
    vehicle: VehicleSummary?,
    serverBaseUrl: String?,
    usage: String, // overview | charging | health | side
    modifier: Modifier = Modifier,
    compactWave: Boolean = false,
) {
    val isDark = RiviamigoTheme.tokens.isDark
    val slug = VehicleCapabilities.fallbackModelSlug(vehicle?.model)
    val fallbackAssetUri = "file:///android_asset/vehicle-fallbacks/$slug/$usage.webp"
    val resolvedRelUrl = remember(vehicle, usage, isDark) {
        val imgObj = vehicle?.images
        val directPair = when (usage) {
            "overview" -> imgObj?.overhead
            "side" -> imgObj?.side
            "health" -> imgObj?.side ?: imgObj?.front
            else -> null
        }
        val fromPair = if (isDark) directPair?.dark ?: directPair?.light else directPair?.light ?: directPair?.dark
        if (!fromPair.isNullOrBlank()) return@remember fromPair

        val all = imgObj?.all.orEmpty()
        val matched = when (usage) {
            "overview" -> all.firstOrNull { it.placement?.contains("overhead", true) == true || it.placement?.contains("top", true) == true }
            "charging" -> all.firstOrNull { it.placement?.contains("charg", true) == true }
            "health" -> all.firstOrNull { it.placement?.contains("hero", true) == true || it.placement?.contains("three_quarter", true) == true }
                ?: all.firstOrNull { it.placement?.contains("side", true) == true }
            else -> all.firstOrNull { it.placement?.contains("side", true) == true }
        }
        if (matched?.restoring == true) null else (matched?.cachedUrl ?: matched?.url)
    }
    val resolvedUrl = remember(resolvedRelUrl, serverBaseUrl, fallbackAssetUri) {
        when {
            resolvedRelUrl.isNullOrBlank() -> fallbackAssetUri
            resolvedRelUrl.startsWith("http://") || resolvedRelUrl.startsWith("https://") -> resolvedRelUrl
            !serverBaseUrl.isNullOrBlank() -> "${serverBaseUrl.trimEnd('/')}/${resolvedRelUrl.trimStart('/')}"
            else -> fallbackAssetUri
        }
    }

    SubcomposeAsyncImage(
        model = resolvedUrl,
        contentDescription = vehicle?.effectiveName ?: "Rivian vehicle",
        modifier = modifier,
        loading = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                AssistantWave(compact = compactWave)
            }
        },
        error = {
            SubcomposeAsyncImage(
                model = fallbackAssetUri,
                contentDescription = vehicle?.effectiveName ?: "Rivian vehicle",
                modifier = Modifier.fillMaxSize(),
            )
        },
    )
}

/**
 * Color picker sheet supporting Theme Series swatches + Hex / RGB sliders for Chart Editor & Theme Studio.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OklchColorPickerSheet(
    title: String,
    initialHex: String,
    onColorSelected: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = RiviamigoTheme.tokens
    val initialColor = remember(initialHex) { parseHexColorOrNull(initialHex) ?: tokens.accent }
    var r by remember { mutableFloatStateOf(initialColor.red) }
    var g by remember { mutableFloatStateOf(initialColor.green) }
    var b by remember { mutableFloatStateOf(initialColor.blue) }
    val currentColor = Color(r, g, b, 1f)
    val hexString = remember(r, g, b) {
        "#%02X%02X%02X".format((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())
    }
    var hexInput by remember(hexString) { mutableStateOf(hexString) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(currentColor)
                        .border(2.dp, tokens.borderStrong, CircleShape),
                )
            }
            Text("Theme Series Palette", style = MaterialTheme.typography.labelMedium, color = tokens.textTertiary)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tokens.chartSeries.distinct().forEach { swatch ->
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .border(1.5.dp, tokens.borderStrong, CircleShape)
                            .clickable {
                                r = swatch.red
                                g = swatch.green
                                b = swatch.blue
                            },
                    )
                }
            }
            OutlinedTextField(
                value = hexInput,
                onValueChange = { next ->
                    hexInput = next
                    parseHexColorOrNull(next)?.let { parsed ->
                        r = parsed.red
                        g = parsed.green
                        b = parsed.blue
                    }
                },
                label = { Text("sRGB Hex") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Red (${(r * 255).toInt()})", style = MaterialTheme.typography.labelSmall)
            Slider(value = r, onValueChange = { r = it })
            Text("Green (${(g * 255).toInt()})", style = MaterialTheme.typography.labelSmall)
            Slider(value = g, onValueChange = { g = it })
            Text("Blue (${(b * 255).toInt()})", style = MaterialTheme.typography.labelSmall)
            Slider(value = b, onValueChange = { b = it })
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    onColorSelected(hexString)
                    onDismiss()
                }) { Text("Apply $hexString") }
            }
        }
    }
}
