package app.riviamigo.core.designsystem

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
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
@Immutable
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
 * Native Material 3 Expressive vertical fast-scroller with a thumb-only drag handle
 * (never hijacks normal edge scrolling), continuous sub-item interpolation, and a
 * smoothly morphing floating date callout pill.
 */
@Composable
fun ExpressiveDateFastScroller(
    listState: LazyListState,
    entries: List<FastScrollEntry>,
    modifier: Modifier = Modifier,
    minEntriesToShow: Int = 4,
    bottomClearanceDp: Int = 96,
) {
    if (entries.size < minEntriesToShow) return

    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var isActive by remember { mutableStateOf(false) }
    var lastHapticLabel by remember { mutableStateOf<String?>(null) }
    var cachedSectionBaseIndex by remember(entries) { mutableIntStateOf(-1) }
    var lastEntryIndex by remember { mutableIntStateOf(0) }
    var scrollingDown by remember { mutableStateOf(true) }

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

    // Continuous sub-item scroll progress within the dated entries list
    val matchedScrollState by remember(listState, entries, entryIndexByKey) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val matched = layoutInfo.visibleItemsInfo.firstNotNullOfOrNull { info ->
                entryIndexByKey[info.key]?.let { entryIdx -> Triple(info.index, entryIdx, info) }
            }
            if (matched != null && entries.size > 1) {
                val (lazyIdx, entryIdx, info) = matched
                val baseIdx = (lazyIdx - entryIdx).coerceAtLeast(0)
                val visibleMatchedCount = layoutInfo.visibleItemsInfo.count { it.key in entryIndexByKey }
                val maxEntryStart = (entries.size - visibleMatchedCount.coerceAtLeast(1)).coerceAtLeast(1)
                val itemFraction = if (info.size > 0) {
                    (-info.offset.toFloat() / info.size.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val continuousIdx = entryIdx.toFloat() + itemFraction
                val frac = (continuousIdx / maxEntryStart.toFloat()).coerceIn(0f, 1f)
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
    val isScrolling by remember(listState) { derivedStateOf { listState.isScrollInProgress } }
    val showScroller = isEntriesSectionVisible || isDragging

    // Highlight on scroll/drag, soften quietly when resting
    LaunchedEffect(isScrolling, isDragging, showScroller) {
        if (isScrolling || isDragging) {
            isActive = true
        } else if (showScroller) {
            delay(1800L)
            isActive = false
        }
    }

    val smoothScrollFraction by animateFloatAsState(
        targetValue = scrollFraction,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "fast-scroller-fraction",
    )

    val activeFraction = if (isDragging) dragFraction else smoothScrollFraction
    val currentEntryIndex = (activeFraction * entries.lastIndex).roundToInt().coerceIn(0, entries.lastIndex)
    val currentDateLabel = entries.getOrNull(currentEntryIndex)?.dateLabel.orEmpty()

    LaunchedEffect(currentEntryIndex) {
        if (currentEntryIndex != lastEntryIndex) {
            scrollingDown = currentEntryIndex > lastEntryIndex
            lastEntryIndex = currentEntryIndex
        }
    }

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
            isScrolling || isActive -> 0.88f
            else -> 0.34f
        },
        animationSpec = tween(durationMillis = 220),
        label = "fast-scroller-alpha",
    )

    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging) 26.dp else if (isScrolling) 8.dp else 5.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "fast-scroller-thumb-width",
    )

    val thumbHeight by animateDpAsState(
        targetValue = if (isDragging) 54.dp else 44.dp,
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

            // Floating Material 3 Expressive Date Callout Bubble with smooth label transitions
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 40.dp)
                    .offset { IntOffset(0, (thumbOffsetY - 2).coerceAtLeast(0)) },
            ) {
                AnimatedVisibility(
                    visible = (isDragging || isScrolling) && currentDateLabel.isNotBlank(),
                    enter = fadeIn(tween(140)) + scaleIn(
                        initialScale = 0.9f,
                        transformOrigin = TransformOrigin(1f, 0.5f),
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                    ),
                    exit = fadeOut(tween(200)) + scaleOut(
                        targetScale = 0.92f,
                        transformOrigin = TransformOrigin(1f, 0.5f),
                        animationSpec = tween(180),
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
                            modifier = Modifier
                                .animateContentSize(
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarToday,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            AnimatedContent(
                                targetState = currentDateLabel,
                                transitionSpec = {
                                    val dir = if (scrollingDown) 1 else -1
                                    (fadeIn(tween(140)) + slideInVertically(tween(140)) { dir * it / 3 }) togetherWith
                                        (fadeOut(tween(100)) + slideOutVertically(tween(100)) { -dir * it / 3 })
                                },
                                label = "fast-scroller-date-label",
                            ) { label ->
                                Text(
                                    text = label,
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
            }

            // Subtle slim track rail shown only while actively dragging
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

            // Thumb-only touch handle: never intercepts vertical scrolling elsewhere along the edge
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, (thumbOffsetY - 6).coerceAtLeast(0)) }
                    .width(34.dp)
                    .height(thumbHeight + 12.dp)
                    .graphicsLayer { alpha = trackAlpha }
                    .pointerInput(entries.size, usableTrackPx) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                isDragging = true
                                dragFraction = scrollFraction
                                haptics.click()
                            },
                            onDragEnd = { isDragging = false },
                            onDragCancel = { isDragging = false },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val nextFrac = (dragFraction + dragAmount / usableTrackPx).coerceIn(0f, 1f)
                                scrollToFraction(nextFrac)
                            },
                        )
                    },
                contentAlignment = Alignment.CenterEnd,
            ) {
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
