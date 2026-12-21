package app.odometrix.core.designsystem

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.odometrix.core.model.VehicleCapabilities
import app.odometrix.core.model.VehicleSummary
import coil3.compose.SubcomposeAsyncImage
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Riviamigo brand icon mark using the webapp's official icon (Classic or RAD palette)
 * rendered inside an AndroidX Graphics Shapes expressive squircle container.
 */
@Composable
fun RiviamigoBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    shape: Shape = ExpressiveShapes.Squircle,
) {
    val tokens = OdometrixTheme.tokens
    Surface(
        modifier = modifier.size(size),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        if (tokens.isRad) {
            SubcomposeAsyncImage(
                model = "file:///android_asset/brand/rad-icon.svg",
                contentDescription = "Odometrix RAD",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                error = {
                    Image(
                        painter = painterResource(id = R.drawable.ic_odometrix_brand),
                        contentDescription = "Odometrix",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                },
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.ic_odometrix_brand),
                contentDescription = "Odometrix",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Riviamigo wordmark SVG from the webapp's brand assets, automatically adapting to light/dark
 * and Classic/RAD palettes.
 */
@Composable
fun OdometrixWordmark(
    modifier: Modifier = Modifier,
    height: Dp = 22.dp,
) {
    val tokens = OdometrixTheme.tokens
    val assetFile = when {
        tokens.isRad && tokens.isDark -> "rad-text_white.svg"
        tokens.isRad -> "rad-text_black.svg"
        tokens.isDark -> "text_white.svg"
        else -> "text_black.svg"
    }
    SubcomposeAsyncImage(
        model = "file:///android_asset/brand/$assetFile",
        contentDescription = "Odometrix",
        contentScale = ContentScale.Fit,
        modifier = modifier.height(height),
        error = {
            Text(
                text = "Odometrix",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
    )
}

/**
 * Semantic status color helpers (green = good, amber = warning, red = bad/critical, blue = info)
 * derived strictly from Riviamigo design tokens.
 */
@Composable
fun socStatusColor(soc: Double?): Color {
    val tokens = OdometrixTheme.tokens
    return when {
        soc == null -> MaterialTheme.colorScheme.onSurface
        soc >= 50.0 -> tokens.statusPositive
        soc >= 20.0 -> tokens.statusWarning
        else -> tokens.statusDanger
    }
}

enum class TirePressureSeverity {
    UNKNOWN,
    NORMAL,
    WARNING,
    DANGER,
}

/**
 * Classifies tire pressure health with numeric PSI taking precedence over borderline TPMS labels
 * so a balanced 42 psi tire is never falsely flagged orange unless it drops below 40 psi,
 * exceeds 54 psi, deviates by > 2.0 psi from its peer tires, or reports a critical/flat fault.
 */
fun classifyTirePressureSeverity(
    psi: Double?,
    status: String?,
    peerAveragePsi: Double? = null,
): TirePressureSeverity {
    val normalized = status?.lowercase().orEmpty()
    if (normalized.contains("crit") || normalized.contains("flat")) {
        return TirePressureSeverity.DANGER
    }
    if (psi != null) {
        val peerDelta = if (peerAveragePsi != null) abs(psi - peerAveragePsi) else 0.0
        return when {
            psi < 36.0 -> TirePressureSeverity.DANGER
            psi < 40.0 || psi > 54.0 || peerDelta > 2.0 -> TirePressureSeverity.WARNING
            else -> TirePressureSeverity.NORMAL
        }
    }
    return when {
        normalized.contains("low") -> TirePressureSeverity.DANGER
        normalized.contains("warn") || normalized.contains("high") -> TirePressureSeverity.WARNING
        else -> TirePressureSeverity.UNKNOWN
    }
}

@Composable
fun tirePressureStatusColor(
    psi: Double?,
    status: String?,
    peerAveragePsi: Double? = null,
): Color {
    val tokens = OdometrixTheme.tokens
    return when (classifyTirePressureSeverity(psi, status, peerAveragePsi)) {
        TirePressureSeverity.DANGER -> tokens.statusDanger
        TirePressureSeverity.WARNING -> tokens.statusWarning
        TirePressureSeverity.NORMAL -> tokens.statusPositive
        TirePressureSeverity.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

@Composable
fun efficiencyStatusColor(whPerMi: Double?): Color {
    val tokens = OdometrixTheme.tokens
    return when {
        whPerMi == null || whPerMi <= 0.0 -> MaterialTheme.colorScheme.onSurface
        whPerMi <= 420.0 -> tokens.statusPositive
        whPerMi <= 560.0 -> tokens.statusWarning
        else -> tokens.statusDanger
    }
}

@Composable
fun batteryHealthStatusColor(healthPct: Double?): Color {
    val tokens = OdometrixTheme.tokens
    return when {
        healthPct == null -> MaterialTheme.colorScheme.onSurface
        healthPct >= 90.0 -> tokens.statusPositive
        healthPct >= 80.0 -> tokens.statusWarning
        else -> tokens.statusDanger
    }
}

@Composable
fun temperatureStatusColor(tempC: Double?): Color {
    val tokens = OdometrixTheme.tokens
    return when {
        tempC == null -> MaterialTheme.colorScheme.onSurface
        tempC <= 4.0 -> tokens.statusInfo
        tempC <= 30.0 -> tokens.statusPositive
        tempC <= 40.0 -> tokens.statusWarning
        else -> tokens.statusDanger
    }
}

/**
 * Material 3 Expressive PullToRefreshBox using the official morphing polygon
 * `PullToRefreshDefaults.LoadingIndicator` per https://m3.material.io/components/loading-indicator.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressivePullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = state,
        modifier = modifier,
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(
                state = state,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        },
        content = content,
    )
}

/**
 * Non-shifting top wavy progress bar designed to overlay at the top edge of a Box
 * so starting/stopping a refresh NEVER pushes content downward or causes layout jumps.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NonShiftingTopProgressBar(
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(240)),
        modifier = modifier.fillMaxWidth(),
    ) {
        LinearWavyProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp),
            trackColor = Color.Transparent,
        )
    }
}

/**
 * Fluid Material 3 Expressive shimmering skeleton placeholder paired with a morphing
 * Material 3 Expressive `LoadingIndicator` for initial screen loads so screens never flash
 * stale content from a previously viewed item or jump on load completion.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveLoadingSkeleton(
    modifier: Modifier = Modifier,
    showHeroCard: Boolean = true,
    cardCount: Int = 3,
    loadingLabel: String? = null,
) {
    val transition = rememberInfiniteTransition(label = "skeleton-shimmer")
    val shimmerAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.78f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeleton-alpha",
    )
    val base = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = shimmerAlpha)
    val subtle = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = shimmerAlpha)

    Box(modifier = modifier.fillMaxWidth()) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showHeroCard) {
            ExpressiveCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(20.dp)
                            .clip(CircleShape)
                            .background(base),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .background(subtle),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(base),
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(base),
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            repeat(2) {
                ExpressiveCard(modifier = Modifier.weight(1f)) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(base),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.6f)
                                    .height(12.dp)
                                    .clip(CircleShape)
                                    .background(subtle),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.75f)
                                .height(26.dp)
                                .clip(CircleShape)
                                .background(base),
                        )
                    }
                }
            }
        }
        repeat(cardCount) {
            ExpressiveCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.38f)
                            .height(16.dp)
                            .clip(CircleShape)
                            .background(base),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .background(subtle),
                    )
                }
            }
        }
    }
    if (!loadingLabel.isNullOrBlank()) {
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
            shadowElevation = 4.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ContainedLoadingIndicator(modifier = Modifier.size(30.dp))
                Text(
                    text = loadingLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
    }
}

/**
 * Material 3 Expressive grouped list item shape: generous 24dp outer corners on the first and
 * last items with crisp 6dp inner corners between adjacent items (Pixel Weather / Android 16 style).
 */
fun expressiveGroupedItemShape(index: Int, count: Int): RoundedCornerShape = when {
    count <= 1 -> RoundedCornerShape(20.dp)
    index == 0 -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
    index == count - 1 -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
    else -> RoundedCornerShape(6.dp)
}

/**
 * Native Material 3 Expressive container card using pure borderless tonal surface elevation
 * (`surfaceContainerLow` / `surfaceContainerHigh` with subtle `primaryContainer` tint) and
 * spring press-scale + tactile haptic feedback when interactive.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
fun ExpressiveCard(
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    shape: Shape = MaterialTheme.shapes.large,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = OdometrixTheme.tokens
    val haptics = rememberAppHaptics()
    val containerColor = if (emphasized) {
        MaterialTheme.colorScheme.primaryContainer
            .copy(alpha = if (tokens.isDark) 0.18f else 0.24f)
            .compositeOver(MaterialTheme.colorScheme.surfaceContainerLow)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val colors = CardDefaults.cardColors(
        containerColor = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
    )
    if (onLongClick != null && onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (pressed) 0.982f else 1f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "card-press-scale",
        )
        Card(
            modifier = modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(shape)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = ripple(),
                    onClick = {
                        haptics.click()
                        onClick()
                    },
                    onLongClick = {
                        haptics.confirm()
                        onLongClick()
                    },
                ),
            shape = shape,
            colors = colors,
            content = content,
        )
    } else if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (pressed) 0.982f else 1f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "card-press-scale",
        )
        Card(
            onClick = {
                haptics.click()
                onClick()
            },
            interactionSource = interactionSource,
            modifier = modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
            shape = shape,
            colors = colors,
            content = content,
        )
    } else {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            colors = colors,
            content = content,
        )
    }
}

/**
 * Secondary stat pill inside a [BentoHeroCard].
 */
@Immutable
data class BentoHeroStat(
    val label: String,
    val value: String,
    val valueColor: Color? = null,
)

/**
 * Full-width Material 3 Expressive Bento hero card (Pixel Weather / Tessie inspired) with
 * borderless tonal elevation, oversized tabular hero numeral, squircle icon badge, optional
 * sparkline background, and secondary stat pills.
 */
private fun isUnavailableMetricValue(value: String): Boolean {
    val trimmed = value.trim()
    return trimmed.equals("No data", ignoreCase = true) ||
        trimmed.equals("Unavailable", ignoreCase = true) ||
        trimmed.equals("Not recorded", ignoreCase = true) ||
        trimmed == "—"
}

private fun normalizeCalmMetricValue(value: String): String =
    if (isUnavailableMetricValue(value)) "—" else value

/**
 * Single column entry for [InlineMetricStrip].
 */
@Immutable
data class InlineMetricItem(
    val label: String,
    val value: String,
    val valueColor: Color? = null,
    val supportingText: String? = null,
)

/**
 * Borderless tonal horizontal metric strip (Material 3 Expressive decluttered summary row)
 * with equal-weight columns separated by subtle `1.dp` vertical hairlines and tabular numerals.
 */
@Composable
fun InlineMetricStrip(
    items: List<InlineMetricItem>,
    modifier: Modifier = Modifier,
    showDividers: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    if (items.isEmpty()) return
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { idx, item ->
                if (showDividers && idx > 0) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(26.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    )
                }
                val displayValue = normalizeCalmMetricValue(item.value)
                val unavailable = isUnavailableMetricValue(displayValue)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = displayValue,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (unavailable) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            item.valueColor ?: MaterialTheme.colorScheme.onSurface
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!item.supportingText.isNullOrBlank()) {
                        Text(
                            text = item.supportingText,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Secondary stat column inside a [CompactHeroCard].
 */
@Immutable
data class CompactHeroStat(
    val label: String,
    val value: String,
    val valueColor: Color? = null,
    val onClick: (() -> Unit)? = null,
)

/**
 * Tonal pill action button inside a [CompactHeroCard].
 */
@Immutable
data class CompactHeroAction(
    val label: String,
    val icon: ImageVector,
    val primary: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Stitch-aligned compact Material 3 Expressive hero card (`28.dp` borderless tonal card):
 * - Optional top banner (e.g. live charging strip)
 * - Single compact metrics row: left-aligned primary numeral, right-aligned 2–3 stat columns
 * - Equal-weight bottom tonal pill action buttons (`Details` sheets)
 */
@Composable
fun CompactHeroCard(
    label: String,
    value: String,
    stats: List<CompactHeroStat>,
    modifier: Modifier = Modifier,
    actions: List<CompactHeroAction> = emptyList(),
    valueColor: Color? = null,
    topBanner: (@Composable () -> Unit)? = null,
) {
    val haptics = rememberAppHaptics()
    val displayValue = normalizeCalmMetricValue(value)
    val valueMissing = isUnavailableMetricValue(displayValue)

    ExpressiveCard(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (topBanner != null) {
                topBanner()
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(end = 10.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = displayValue,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (valueMissing) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            valueColor ?: MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    stats.forEach { stat ->
                        val statVal = normalizeCalmMetricValue(stat.value)
                        val statMissing = isUnavailableMetricValue(statVal)
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = if (stat.onClick != null) {
                                Modifier
                                    .clip(MaterialTheme.shapes.small)
                                    .clickable {
                                        haptics.click()
                                        stat.onClick.invoke()
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            } else {
                                Modifier
                            },
                        ) {
                            Text(
                                text = stat.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                            Text(
                                text = statVal,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = if (statMissing) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    stat.valueColor ?: MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            if (actions.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    actions.forEach { action ->
                        Surface(
                            shape = CircleShape,
                            color = if (action.primary) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            contentColor = if (action.primary) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            onClick = {
                                haptics.click()
                                action.onClick()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = action.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = action.label,
                                    style = if (action.label.length > 14) {
                                        MaterialTheme.typography.labelSmall
                                    } else {
                                        MaterialTheme.typography.labelMedium
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Borderless tonal stat tile matching Stitch 2×2 and 3×2 detail grids (`16.dp` radius, tabular numerals).
 */
@Composable
fun CompactStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unitOrSubtitle: String? = null,
    valueColor: Color? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    val displayValue = normalizeCalmMetricValue(value)
    val missing = isUnavailableMetricValue(displayValue)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                softWrap = true,
            )
            Text(
                text = displayValue,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = if (missing) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    valueColor ?: MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                softWrap = false,
            )
            if (!unitOrSubtitle.isNullOrBlank()) {
                Text(
                    text = unitOrSubtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Compact horizontal row of borderless tonal filter pills (matches Stitch `All | AC | DC` and chart tabs).
 */
@Composable
fun TonalFilterPillRow(
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberAppHaptics()
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (key, label) ->
            val selected = selectedKey == key
            Surface(
                shape = CircleShape,
                color = if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                onClick = {
                    if (!selected) {
                        haptics.toggle(true)
                        onSelect(key)
                    }
                },
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }
    }
}

/**
 * Borderless tonal collapsible card for secondary diagnostics/details that stay tucked away
 * by default until the user expands them.
 */
@Composable
fun CollapsibleSectionCard(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    icon: ImageVector,
    iconContainerColor: Color,
    iconContentColor: Color,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    badgeColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val haptics = rememberAppHaptics()
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "collapsible-chevron-$title",
    )
    ExpressiveCard(
        modifier = modifier.animateContentSize(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
        ),
        onClick = {
            haptics.toggle(!expanded)
            onToggle()
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExpressiveIconBadge(
                    icon = icon,
                    containerColor = iconContainerColor,
                    contentColor = iconContentColor,
                    modifier = Modifier.size(38.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (!badgeText.isNullOrBlank()) {
                            val resolvedBadgeColor = badgeColor ?: MaterialTheme.colorScheme.primary
                            Surface(
                                shape = CircleShape,
                                color = resolvedBadgeColor.copy(alpha = 0.16f),
                            ) {
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = resolvedBadgeColor,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    if (summary.isNotBlank()) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer { rotationZ = chevronRotation },
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    content()
                }
            }
        }
    }
}

@Composable
fun BentoHeroCard(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    iconName: String? = null,
    valueColorOverride: Color? = null,
    secondaryStats: List<BentoHeroStat> = emptyList(),
    sparklineContent: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val tokens = OdometrixTheme.tokens
    val badgeBg = if (valueColorOverride != null) {
        valueColorOverride.copy(alpha = if (tokens.isDark) 0.22f else 0.14f)
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val badgeFg = valueColorOverride ?: MaterialTheme.colorScheme.onPrimaryContainer

    ExpressiveCard(
        modifier = modifier,
        emphasized = true,
        shape = MaterialTheme.shapes.extraLarge,
        onClick = onClick,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (sparklineContent != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .padding(top = 44.dp),
                ) {
                    sparklineContent()
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        if (iconName != null) {
                            Surface(
                                shape = ExpressiveShapes.Squircle,
                                color = badgeBg,
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    AppIcon(
                                        name = iconName,
                                        contentDescription = null,
                                        tint = badgeFg,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (onClick != null) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                AnimatedContent(
                    targetState = value,
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInVertically { it / 4 }) togetherWith
                            (fadeOut(tween(150)) + slideOutVertically { -it / 4 })
                    },
                    label = "bento-hero-$title",
                ) { currentValue ->
                    val displayValue = normalizeCalmMetricValue(currentValue)
                    val isUnavailable = isUnavailableMetricValue(displayValue)
                    Text(
                        text = displayValue,
                        style = if (isUnavailable) {
                            MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium)
                        } else {
                            MaterialTheme.typography.displaySmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                            )
                        },
                        color = if (isUnavailable) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            valueColorOverride ?: MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (secondaryStats.isNotEmpty()) {
                    val stripItems = secondaryStats.map { stat ->
                        InlineMetricItem(
                            label = stat.label,
                            value = stat.value,
                            valueColor = stat.valueColor,
                        )
                    }
                    val stripColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f)
                    if (stripItems.size == 4) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            InlineMetricStrip(
                                items = stripItems.take(2),
                                containerColor = stripColor,
                            )
                            InlineMetricStrip(
                                items = stripItems.drop(2),
                                containerColor = stripColor,
                            )
                        }
                    } else {
                        InlineMetricStrip(
                            items = stripItems,
                            containerColor = stripColor,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Material 3 Expressive tonal pill/segmented sub-tab bar replacing thin underline tab indicators.
 * Uses cohesive `surfaceContainerHigh` capsule + spring-animated `primaryContainer` active pill
 * and tactile `tabSwitch()` haptics.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressivePillTabBar(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberAppHaptics()
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                val bg by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "pill-tab-bg-$index",
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "pill-tab-fg-$index",
                )
                Surface(
                    onClick = {
                        if (!selected) {
                            haptics.tabSwitch()
                            onSelect(index)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp),
                    shape = CircleShape,
                    color = bg,
                    contentColor = fg,
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Native Material 3 section header with optional top-left leading icon/badge and
 * optional top-right interactive trailing affordance (action button or chevron).
 */
@Composable
fun ExpressiveSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        trailing?.invoke()
    }
}

/**
 * High-contrast tonal icon container using AndroidX Graphics Shapes expressive squircle.
 */
@Composable
fun ExpressiveIconBadge(
    icon: ImageVector,
    contentDescription: String? = null,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    shape: Shape = ExpressiveShapes.Squircle,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.size(42.dp),
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * Standardized native error state card with Retry action so detail pages never render blank.
 */
@Composable
fun ExpressiveErrorCard(
    title: String,
    message: String,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Error,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            if (onRetry != null) {
                FilledTonalButton(onClick = onRetry) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Retry")
                }
            }
        }
    }
}

/**
 * Standardized native empty state card.
 */
@Composable
fun ExpressiveEmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    ExpressiveCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ExpressiveIconBadge(
                icon = icon,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(48.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                FilledTonalButton(onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}

/**
 * Native Material 3 Expressive loading indicator (morphing polygon `ContainedLoadingIndicator` /
 * `LoadingIndicator`) replacing the web app's custom squiggly wave. Hidden for the first 200ms
 * when `delayed = true` so fast loads never flash.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveLoadingIndicator(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    contained: Boolean = !compact,
    delayed: Boolean = true,
) {
    var visible by remember(delayed) { mutableStateOf(!delayed) }
    LaunchedEffect(delayed) {
        if (delayed) {
            delay(200L)
            visible = true
        }
    }
    if (!visible) return

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (contained) {
            ContainedLoadingIndicator(modifier = Modifier.size(if (compact) 36.dp else 48.dp))
        } else {
            LoadingIndicator(modifier = Modifier.size(if (compact) 28.dp else 40.dp))
        }
    }
}

/**
 * Compatibility alias delegating to [ExpressiveLoadingIndicator] so all loading surfaces
 * uniformly use Material 3 Expressive loading indicators.
 */
@Composable
fun AssistantWave(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    delayed: Boolean = true,
) {
    ExpressiveLoadingIndicator(
        modifier = modifier,
        compact = compact,
        contained = !compact,
        delayed = delayed,
    )
}

/**
 * Native Material 3 Expressive telemetry KPI card (`SensorChipCard`).
 * Uses borderless tonal surface containers, uniform cohesive tonal icon badges (reserving
 * green/amber/red strictly for semantic statuses), tabular numerals, and non-truncating 2-line labels.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SensorChipCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    iconName: String? = null,
    @Suppress("UNUSED_PARAMETER") seriesSlot: String = "series-01",
    accentBorder: Boolean = false,
    valueColorOverride: Color? = null,
    infoExplanation: String? = null,
    sparklineContent: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val tokens = OdometrixTheme.tokens
    val haptics = rememberAppHaptics()
    val resolvedIconName = iconName?.takeIf { it.isNotBlank() } ?: "gauge"
    val iconTint = MaterialTheme.colorScheme.onSecondaryContainer
    val iconContainer = MaterialTheme.colorScheme.secondaryContainer
    var showInfo by remember { mutableStateOf(false) }

    val containerColor = if (accentBorder) {
        MaterialTheme.colorScheme.primaryContainer
            .copy(alpha = if (tokens.isDark) 0.16f else 0.22f)
            .compositeOver(MaterialTheme.colorScheme.surfaceContainerLow)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val cardColors = CardDefaults.cardColors(
        containerColor = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
    )

    val cardContent: @Composable ColumnScope.() -> Unit = {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (sparklineContent != null) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .padding(top = 30.dp),
                ) {
                    sparklineContent()
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = iconContainer,
                            modifier = Modifier.size(30.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                AppIcon(
                                    name = resolvedIconName,
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (infoExplanation != null) {
                        IconButton(
                            onClick = {
                                haptics.click()
                                showInfo = true
                            },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Info,
                                contentDescription = "More info about $label",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else if (onClick != null) {
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                AnimatedContent(
                    targetState = value,
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInVertically { it / 4 }) togetherWith
                            (fadeOut(tween(150)) + slideOutVertically { -it / 4 })
                    },
                    label = "sensor-value-$label",
                ) { currentValue ->
                    val isUnavailable = isUnavailableMetricValue(currentValue)
                    Text(
                        text = currentValue,
                        style = if (isUnavailable) {
                            MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal)
                        } else {
                            MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            )
                        },
                        color = if (isUnavailable) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            valueColorOverride ?: MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (pressed) 0.975f else 1f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "sensor-press-scale",
        )
        Card(
            onClick = {
                haptics.click()
                onClick()
            },
            interactionSource = interactionSource,
            modifier = modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
            shape = MaterialTheme.shapes.large,
            colors = cardColors,
            content = cardContent,
        )
    } else {
        Card(
            modifier = modifier,
            shape = MaterialTheme.shapes.large,
            colors = cardColors,
            content = cardContent,
        )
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
 * Native Material 3 status pill for the TopAppBar showing connection, battery %, range,
 * and an unobtrusive background-sync pulse indicator during SWR revalidation.
 */
@Composable
fun StatusBarPill(
    stateLabel: String,
    tone: Color,
    socText: String?,
    rangeText: String?,
    isCharging: Boolean,
    isPaused: Boolean,
    isSyncing: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isSyncing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    strokeWidth = 1.75.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else if (isPaused) {
                Icon(
                    Icons.Rounded.PauseCircle,
                    contentDescription = "Paused",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            } else {
                val pulseTransition = rememberInfiniteTransition(label = "live-dot")
                val pulseScale by pulseTransition.animateFloat(
                    initialValue = 0.85f,
                    targetValue = 1.25f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1200, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "live-dot-scale",
                )
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .graphicsLayer {
                            scaleX = pulseScale
                            scaleY = pulseScale
                        }
                        .clip(CircleShape)
                        .background(tone),
                )
            }
            Text(
                text = stateLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (socText != null) {
                Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (isCharging) {
                    Icon(
                        Icons.Rounded.Bolt,
                        contentDescription = "Charging",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Text(
                    text = socText,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
            if (rangeText != null) {
                Text(
                    text = rangeText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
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
    val tokens = OdometrixTheme.tokens
    val tone = if (isWarning) tokens.statusWarning else MaterialTheme.colorScheme.primary
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        border = BorderStroke(1.dp, tone.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpressiveIconBadge(
                icon = if (isWarning) Icons.Rounded.CloudOff else Icons.Rounded.SystemUpdate,
                containerColor = tone.copy(alpha = 0.16f),
                contentColor = tone,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    val tokens = OdometrixTheme.tokens
    val lengthOk = password.length >= 12
    val matchOk = confirmPassword == null || (confirmPassword.isNotEmpty() && password == confirmPassword)
    val allMet = lengthOk && matchOk
    val color = when {
        password.isEmpty() -> MaterialTheme.colorScheme.onSurfaceVariant
        allMet -> tokens.statusPositive
        else -> tokens.statusWarning
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
                imageVector = if (lengthOk) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (password.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else if (lengthOk) tokens.statusPositive else tokens.statusWarning,
                modifier = Modifier.size(16.dp),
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
                    tint = if (confirmPassword.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else if (matchOk) tokens.statusPositive else tokens.statusDanger,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Passwords match",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (confirmPassword.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else if (matchOk) tokens.statusPositive else tokens.statusDanger,
                )
            }
        }
    }
}

/**
 * Shared floating Save / Discard bar for Settings staged drafts (`UnsavedChangesBar`),
 * animated with Expressive slide-and-fade transitions and Haze 2.2.0 GPU blur.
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
    val tokens = OdometrixTheme.tokens
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
        ) { it } + fadeIn(tween(180)),
        exit = slideOutVertically { it } + fadeOut(tween(150)),
        modifier = modifier,
    ) {
        val barShape = MaterialTheme.shapes.extraLarge
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .clip(barShape)
                .riviamigoHazeBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    blurRadius = 24.dp,
                    tintAlpha = 0.78f,
                ),
            shape = barShape,
            color = Color.Transparent,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDiscard, enabled = !saving) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Discard")
                        }
                        Button(onClick = onSave, enabled = !saving) {
                            if (saving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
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
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(impactSummary, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text("Type $requiredPhrase to confirm") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = typed.trim() == requiredPhrase,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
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
 * Searchable native Material 3 modal bottom sheet picker (`SearchablePickerSheet`).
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
                .imePadding()
                .navigationBarsPadding()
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
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                } else null,
                singleLine = true,
                shape = CircleShape,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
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
                            { Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary) }
                        } else null,
                        colors = ListItemDefaults.colors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            } else {
                                Color.Transparent
                            },
                        ),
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
                .navigationBarsPadding()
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
    val isDark = OdometrixTheme.tokens.isDark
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
                ExpressiveLoadingIndicator(compact = compactWave)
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
    val tokens = OdometrixTheme.tokens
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
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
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
                        .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape),
                )
            }
            Text("Theme Series Palette", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                            .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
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
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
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

/**
 * Animated pulsing status indicator dot for live Driving, Charging, and Preconditioning banners.
 */
@Composable
fun PulsingStatusDot(
    color: Color,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 10.dp,
) {
    val transition = rememberInfiniteTransition(label = "pulsing-status-dot")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse-alpha",
    )
    val pulseScale by transition.animateFloat(
        initialValue = 1.0f,
        targetValue = 2.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse-scale",
    )
    Box(
        modifier = modifier.size(size * 2f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = pulseScale
                    scaleY = pulseScale
                    alpha = pulseAlpha
                }
                .clip(CircleShape)
                .background(color),
        )
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(color),
        )
    }
}

/**
 * Material 3 specification floating snackbar host:
 * anchored popup at bottom, 4dp rounded corner, 6dp elevation, inverseSurface / inverseOnSurface,
 * 48dp minimum height, optional action in inversePrimary, and subtle leading status icon.
 */
@Composable
fun ExpressiveSnackbarHost(
    hostState: androidx.compose.material3.SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val tokens = OdometrixTheme.tokens
    androidx.compose.material3.SnackbarHost(
        hostState = hostState,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    ) { data ->
        val message = data.visuals.message
        val lower = message.lowercase()
        val isError = lower.contains("couldn't") ||
            lower.contains("can't") ||
            lower.contains("failed") ||
            lower.contains("error") ||
            lower.contains("expired") ||
            lower.contains("permission") ||
            lower.contains("timed out") ||
            lower.contains("unavailable") ||
            lower.contains("wrong") ||
            lower.contains("declined") ||
            lower.contains("not available")
        val iconColor = if (isError) tokens.statusDanger else tokens.statusPositive

        Surface(
            shape = RoundedCornerShape(4.dp),
            color = MaterialTheme.colorScheme.inverseSurface,
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = if (isError) {
                        androidx.compose.material.icons.Icons.Rounded.Warning
                    } else {
                        androidx.compose.material.icons.Icons.Rounded.CheckCircle
                    },
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier.weight(1f),
                )
                data.visuals.actionLabel?.let { label ->
                    TextButton(
                        onClick = { data.performAction() },
                    ) {
                        Text(
                            text = label,
                            color = MaterialTheme.colorScheme.inversePrimary,
                        )
                    }
                }
            }
        }
    }
}
