package app.riviamigo.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * Maps an item key inside a [LazyListState] to a concise date label shown in the
 * Material 3 Expressive gallery-style fast-scroll callout bubble.
 */
data class FastScrollEntry(
    val itemKey: Any,
    val dateLabel: String,
)

/**
 * Formats an ISO-8601 timestamp into a concise date label for gallery-style fast scrolling
 * (e.g., "Today", "Yesterday", "Dec 8", or "Nov 14, 2025").
 */
fun formatFastScrollDateLabel(isoTimestamp: String?): String {
    val raw = isoTimestamp?.trim().orEmpty()
    if (raw.isEmpty()) return ""
    val zone = ZoneId.systemDefault()
    val localDate = runCatching {
        OffsetDateTime.parse(raw).atZoneSameInstant(zone).toLocalDate()
    }.getOrElse {
        runCatching { LocalDate.parse(raw.take(10)) }.getOrNull()
    } ?: return raw.take(10)

    val today = LocalDate.now(zone)
    return when (localDate) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> {
            val pattern = if (localDate.year == today.year) "MMM d" else "MMM d, yyyy"
            localDate.format(DateTimeFormatter.ofPattern(pattern))
        }
    }
}

/**
 * Native Material 3 Expressive vertical fast-scroller with a draggable pill thumb and
 * a floating teardrop date callout bubble (inspired by Android Gallery / Google Photos).
 *
 * Only appears when [entries] has enough items to scrub (default >= 4), the list is
 * scrollable, AND at least one dated item in [entries] is currently visible on screen
 * (or the user is actively dragging the thumb).
 */
@Composable
fun ExpressiveDateFastScroller(
    listState: LazyListState,
    entries: List<FastScrollEntry>,
    modifier: Modifier = Modifier,
    minEntriesToShow: Int = 4,
    bottomClearanceDp: Int = 92,
) {
    if (entries.size < minEntriesToShow) return

    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var isActive by remember { mutableStateOf(true) }
    var lastHapticLabel by remember { mutableStateOf<String?>(null) }
    var cachedSectionBaseIndex by remember(entries) { mutableIntStateOf(-1) }

    val entryIndexByKey = remember(entries) {
        entries.mapIndexed { idx, e -> e.itemKey to idx }.toMap()
    }

    // Only show when dated entries are actually visible on screen and list can scroll
    val isEntriesSectionVisible by remember(listState, entryIndexByKey) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val scrollable = listState.canScrollForward || listState.canScrollBackward
            scrollable && layoutInfo.visibleItemsInfo.any { it.key in entryIndexByKey }
        }
    }

    // Track scroll fraction within the dated entries list & learn exact base index
    val matchedScrollState by remember(listState, entries, entryIndexByKey) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val matched = layoutInfo.visibleItemsInfo.firstNotNullOfOrNull { info ->
                entryIndexByKey[info.key]?.let { entryIdx -> info.index to entryIdx }
            }
            if (matched != null && entries.size > 1) {
                val (lazyIdx, entryIdx) = matched
                val baseIdx = (lazyIdx - entryIdx).coerceAtLeast(0)
                val visibleMatchedCount = layoutInfo.visibleItemsInfo.count { it.key in entryIndexByKey }
                val maxEntryStart = (entries.size - visibleMatchedCount.coerceAtLeast(1)).coerceAtLeast(1)
                val frac = (entryIdx.toFloat() / maxEntryStart.toFloat()).coerceIn(0f, 1f)
                baseIdx to frac
            } else {
                -1 to 0f
            }
        }
    }

    LaunchedEffect(matchedScrollState.first) {
        if (matchedScrollState.first >= 0) {
            cachedSectionBaseIndex = matchedScrollState.first
        }
    }

    val scrollFraction = matchedScrollState.second
    val isScrolling = listState.isScrollInProgress
    val showScroller = isEntriesSectionVisible || isDragging

    // Highlight on scroll/drag, soften when resting inside the list
    LaunchedEffect(isScrolling, isDragging, showScroller) {
        if (isScrolling || isDragging) {
            isActive = true
        } else if (showScroller) {
            delay(2200L)
            isActive = false
        }
    }

    val activeFraction = if (isDragging) dragFraction else scrollFraction
    val currentEntryIndex = (activeFraction * entries.lastIndex).roundToInt().coerceIn(0, entries.lastIndex)
    val currentDateLabel = entries.getOrNull(currentEntryIndex)?.dateLabel.orEmpty()

    // Subtle haptic tick when scrubbing across dates
    LaunchedEffect(isDragging, currentDateLabel) {
        if (isDragging && currentDateLabel.isNotBlank() && currentDateLabel != lastHapticLabel) {
            lastHapticLabel = currentDateLabel
            haptics.scrubTick()
        } else if (!isDragging) {
            lastHapticLabel = null
        }
    }

    val trackAlpha by animateFloatAsState(
        targetValue = when {
            isDragging -> 1f
            isScrolling || isActive -> 0.92f
            else -> 0.45f
        },
        animationSpec = tween(durationMillis = 220),
        label = "fast-scroller-alpha",
    )

    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging) 28.dp else if (isScrolling) 10.dp else 6.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "fast-scroller-thumb-width",
    )

    val thumbHeight by animateDpAsState(
        targetValue = if (isDragging) 56.dp else 48.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "fast-scroller-thumb-height",
    )

    val animatedBottomClearance by animateDpAsState(
        targetValue = bottomClearanceDp.dp,
        animationSpec = tween(durationMillis = 180),
        label = "fast-scroller-clearance",
    )

    AnimatedVisibility(
        visible = showScroller,
        enter = fadeIn(tween(180)) + slideInHorizontally(initialOffsetX = { it / 2 }),
        exit = fadeOut(tween(180)) + slideOutHorizontally(targetOffsetX = { it / 2 }),
        modifier = modifier.fillMaxSize(),
    ) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 12.dp, bottom = animatedBottomClearance, end = 4.dp),
    ) {
        val trackHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val thumbHeightPx = with(density) { thumbHeight.toPx() }
        val usableTrackPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
        val thumbOffsetY = (activeFraction * usableTrackPx).roundToInt().coerceIn(0, usableTrackPx.roundToInt())

        fun scrollToFraction(fraction: Float) {
            val clamped = fraction.coerceIn(0f, 1f)
            dragFraction = clamped
            val entryIdx = (clamped * entries.lastIndex).roundToInt().coerceIn(0, entries.lastIndex)
            val totalItems = listState.layoutInfo.totalItemsCount
            if (totalItems > 0) {
                val baseOffset = if (cachedSectionBaseIndex >= 0) {
                    cachedSectionBaseIndex
                } else {
                    (totalItems - entries.size).coerceAtLeast(0)
                }
                val targetIndex = (baseOffset + entryIdx).coerceIn(0, totalItems - 1)
                scope.launch {
                    listState.scrollToItem(targetIndex)
                }
            }
        }

        // Floating Material 3 Expressive Date Callout Bubble (teardrop pill)
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 42.dp)
                .offset { IntOffset(0, (thumbOffsetY - 4).coerceAtLeast(0)) },
        ) {
            AnimatedVisibility(
                visible = (isDragging || isScrolling) && currentDateLabel.isNotBlank(),
                enter = fadeIn(tween(120)) + scaleIn(
                    initialScale = 0.86f,
                    transformOrigin = TransformOrigin(1f, 0.5f),
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                ),
                exit = fadeOut(tween(180)) + scaleOut(
                    targetScale = 0.9f,
                    transformOrigin = TransformOrigin(1f, 0.5f),
                    animationSpec = tween(160),
                ),
            ) {
                Surface(
                    shape = RoundedCornerShape(
                        topStart = 24.dp,
                        topEnd = 24.dp,
                        bottomStart = 24.dp,
                        bottomEnd = 6.dp,
                    ),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarToday,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = currentDateLabel,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Draggable vertical fast-scroll touch lane & M3 Expressive pill thumb
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(34.dp)
                .alpha(trackAlpha)
                .pointerInput(entries.size, usableTrackPx) {
                    detectTapGestures { offset ->
                        val frac = ((offset.y - thumbHeightPx / 2f) / usableTrackPx).coerceIn(0f, 1f)
                        haptics.click()
                        scrollToFraction(frac)
                    }
                }
                .pointerInput(entries.size, usableTrackPx) {
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            isDragging = true
                            val frac = ((startOffset.y - thumbHeightPx / 2f) / usableTrackPx).coerceIn(0f, 1f)
                            scrollToFraction(frac)
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            val frac = ((change.position.y - thumbHeightPx / 2f) / usableTrackPx).coerceIn(0f, 1f)
                            scrollToFraction(frac)
                        },
                    )
                },
        ) {
            // Subtle slim track rail while dragging
            if (isDragging) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 11.dp)
                        .fillMaxHeight()
                        .width(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)),
                )
            }

            // Expressive Pill Thumb
            Surface(
                shape = CircleShape,
                color = if (isDragging) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
                },
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = if (isDragging) 6.dp else 2.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, thumbOffsetY) }
                    .width(thumbWidth)
                    .height(thumbHeight),
            ) {
                if (isDragging) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = Icons.Rounded.UnfoldMore,
                            contentDescription = "Scroll by date",
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
    }
}
