package app.odometrix.feature.battery

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.odometrix.core.data.OdometrixSessionRepository
import app.odometrix.core.data.TelemetryRepository
import app.odometrix.core.designsystem.ExpressiveCard
import app.odometrix.core.designsystem.ExpressiveEmptyState
import app.odometrix.core.designsystem.ExpressiveLoadingIndicator
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.model.DailyTimelineResponse
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlin.math.roundToInt

@Immutable
data class DailyTimelineUiState(
    val loading: Boolean = false,
    val rangeDays: Long = 1L,
    val data: DailyTimelineResponse? = null,
    val error: String? = null,
)

@HiltViewModel
class DailyTimelineViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: OdometrixSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(DailyTimelineUiState())
    val ui: StateFlow<DailyTimelineUiState> = _ui.asStateFlow()
    val sessionState = sessionRepo.state

    fun load(vehicleId: String, rangeDays: Long) {
        val now = Instant.now()
        val from = now.minus(rangeDays, ChronoUnit.DAYS)
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, rangeDays = rangeDays, error = null) }
            runCatching {
                telemetryRepo.api.getDailyTimeline(
                    vehicleId = vehicleId,
                    from = from.toString(),
                    to = now.toString(),
                )
            }.onSuccess { res ->
                _ui.update { it.copy(loading = false, data = res, error = null) }
            }.onFailure { e ->
                _ui.update { it.copy(loading = false, error = e.message ?: "Unable to load timeline.") }
            }
        }
    }
}

private val tenStateOrder = listOf(
    "drive",
    "charging",
    "camping",
    "pet_mode",
    "preconditioning",
    "gear_guard",
    "service_mode",
    "updating",
    "idle",
    "sleep",
)

private fun stateDisplayName(state: String): String = when (state) {
    "drive" -> "Driving"
    "charging" -> "Charging"
    "camping" -> "Camping"
    "pet_mode" -> "Pet Mode"
    "preconditioning" -> "Preconditioning"
    "gear_guard" -> "Gear Guard"
    "service_mode" -> "Service Mode"
    "updating" -> "Software Update"
    "idle" -> "Idle"
    "sleep" -> "Asleep"
    else -> state.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

@Composable
private fun stateColor(state: String): Color {
    val tokens = OdometrixTheme.tokens
    val cs = MaterialTheme.colorScheme
    return when (state) {
        "drive" -> tokens.accent
        "charging" -> tokens.statusPositive
        "camping" -> cs.tertiary
        "pet_mode" -> tokens.statusWarning
        "preconditioning" -> tokens.statusInfo
        "gear_guard" -> cs.secondary
        "service_mode" -> tokens.statusDanger
        "updating" -> cs.primary
        "idle" -> cs.outline
        "sleep" -> cs.surfaceVariant
        else -> cs.outlineVariant
    }
}

private fun formatDurationCompact(seconds: Long): String {
    if (seconds < 60) return "${seconds}s"
    val mins = seconds / 60
    val hrs = mins / 60
    val remMins = mins % 60
    return if (hrs > 0) "${hrs}h ${remMins}m" else "${mins}m"
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DailyTimelineScreen(
    onBack: () -> Unit,
    viewModel: DailyTimelineViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val vehicle = session.selectedVehicle

    LaunchedEffect(vehicle?.id, ui.rangeDays) {
        vehicle?.id?.let { viewModel.load(it, ui.rangeDays) }
    }

    val ranges = listOf(1L to "24h", 3L to "3d", 7L to "7d", 30L to "30d", 90L to "90d")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Daily Activity") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "timeline-ranges") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ranges.forEach { (days, label) ->
                        FilterChip(
                            selected = ui.rangeDays == days,
                            onClick = {
                                vehicle?.id?.let { viewModel.load(it, days) }
                            },
                            label = { Text(label) },
                        )
                    }
                }
            }

            if (ui.loading && ui.data == null) {
                item(key = "timeline-loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ExpressiveLoadingIndicator(delayed = false)
                    }
                }
                return@LazyColumn
            }

            val data = ui.data
            if (data == null || (data.socPoints.isEmpty() && data.aggregateBars.isEmpty())) {
                item(key = "timeline-empty") {
                    ExpressiveEmptyState(
                        icon = Icons.Rounded.Timeline,
                        title = "No timeline data yet",
                        message = ui.error ?: "Your vehicle's daily activity and battery history will appear here.",
                    )
                }
                return@LazyColumn
            }

            item(key = "timeline-summary-bar") {
                val activeStates = tenStateOrder
                    .map { it to (data.totalsByState[it] ?: 0L) }
                    .filter { it.second > 0L }
                val totalSecs = activeStates.sumOf { it.second }.coerceAtLeast(1L)
                ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Time Breakdown",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "How your vehicle spent its time and how battery changed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (activeStates.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(14.dp)
                                    .clip(CircleShape),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                activeStates.forEach { (st, secs) ->
                                    val w = (secs.toFloat() / totalSecs.toFloat()).coerceAtLeast(0.02f)
                                    Box(
                                        modifier = Modifier
                                            .weight(w)
                                            .height(14.dp)
                                            .background(stateColor(st)),
                                    )
                                }
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            activeStates.forEach { (st, secs) ->
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(stateColor(st)),
                                        )
                                        Text(
                                            text = "${stateDisplayName(st)} · ${formatDurationCompact(secs)}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (data.granularity == "raw" && data.socPoints.size >= 2) {
                item(key = "timeline-soc-curve") {
                    TenStateSocCurveCard(data = data)
                }
            } else if (data.aggregateBars.isNotEmpty()) {
                item(key = "timeline-bars") {
                    TenStateStackedBarsCard(data = data)
                }
            }

            if (data.spans.isNotEmpty()) {
                item(key = "timeline-activity-feed") {
                    ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Activity Feed",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            data.spans.asReversed().take(25).forEach { span ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(stateColor(span.state)),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stateDisplayName(span.state),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        val startLbl = span.startedAt.substringAfter('T').take(5)
                                        val endLbl = span.endedAt?.substringAfter('T')?.take(5) ?: "Now"
                                        Text(
                                            text = "$startLbl – $endLbl",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = formatDurationCompact(span.durationSeconds),
                                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TenStateSocCurveCard(data: DailyTimelineResponse) {
    val points = data.socPoints
    var scrubIdx by remember(points) { mutableStateOf<Int?>(null) }
    val active = scrubIdx?.let { points.getOrNull(it) }
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    val stateColors = tenStateOrder.associateWith { stateColor(it) }

    ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "State of Charge by Vehicle State",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = active?.let {
                    "${it.ts.take(16).replace('T', ' ')} · ${it.socPct.roundToInt()}% · ${stateDisplayName(it.state)}"
                } ?: "Drag across the chart to inspect exact timestamp, SoC, and state",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                text = "SoC (%)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .height(180.dp)
                        .padding(end = 6.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End,
                ) {
                    Text("100%", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("50%", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("0%", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(180.dp)
                        .pointerInput(points) {
                            detectTapGestures { offset ->
                                val idx = ((offset.x / size.width.coerceAtLeast(1)) * points.lastIndex)
                                    .roundToInt()
                                    .coerceIn(0, points.lastIndex)
                                scrubIdx = idx
                            }
                        }
                        .pointerInput(points) {
                            detectHorizontalDragGestures { change, _ ->
                                val idx = ((change.position.x / size.width.coerceAtLeast(1)) * points.lastIndex)
                                    .roundToInt()
                                    .coerceIn(0, points.lastIndex)
                                scrubIdx = idx
                            }
                        },
                ) {
                    val h = size.height
                    val w = size.width
                    listOf(0.2f, 0.5f, 0.8f).forEach { frac ->
                        val y = h * (1f - frac)
                        drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
                    }

                    for (i in 0 until points.lastIndex) {
                        val p0 = points[i]
                        val p1 = points[i + 1]
                        val x0 = w * i / points.lastIndex
                        val x1 = w * (i + 1) / points.lastIndex
                        val y0 = h * (1f - (p0.socPct / 100.0).toFloat().coerceIn(0f, 1f))
                        val y1 = h * (1f - (p1.socPct / 100.0).toFloat().coerceIn(0f, 1f))
                        val segColor = stateColors[p0.state] ?: gridColor
                        drawLine(
                            color = segColor,
                            start = Offset(x0, y0),
                            end = Offset(x1, y1),
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }

                    scrubIdx?.let { idx ->
                        val p = points[idx]
                        val x = w * idx / points.lastIndex
                        val y = h * (1f - (p.socPct / 100.0).toFloat().coerceIn(0f, 1f))
                        drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1.dp.toPx())
                        drawCircle(
                            color = stateColors[p.state] ?: gridColor,
                            radius = 5.dp.toPx(),
                            center = Offset(x, y),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 36.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = points.firstOrNull()?.ts?.let { app.odometrix.core.model.UnitConverter.formatHumanTime(it) }.orEmpty(),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = points.lastOrNull()?.ts?.let { app.odometrix.core.model.UnitConverter.formatHumanTime(it) }.orEmpty(),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "Time",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun TenStateStackedBarsCard(data: DailyTimelineResponse) {
    val bars = data.aggregateBars
    val stateColors = tenStateOrder.associateWith { stateColor(it) }

    ExpressiveCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "State Breakdown (${data.granularity.replaceFirstChar { it.uppercase() }})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Share (%)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .height(170.dp)
                        .padding(end = 6.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End,
                ) {
                    Text("100%", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("50%", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("0%", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(170.dp),
                ) {
                    val w = size.width
                    val h = size.height
                    val slotW = w / bars.size.coerceAtLeast(1)
                    val barW = (slotW * 0.68f).coerceIn(4.dp.toPx(), 24.dp.toPx())

                    bars.forEachIndexed { idx, bar ->
                        val total = bar.durationsByState.values.sum().coerceAtLeast(1L).toFloat()
                        var yCursor = h
                        val left = slotW * idx + (slotW - barW) / 2f
                        tenStateOrder.forEach { st ->
                            val sec = bar.durationsByState[st] ?: 0L
                            if (sec <= 0L) return@forEach
                            val segH = (sec / total) * h
                            yCursor -= segH
                            drawRect(
                                color = stateColors[st] ?: Color.Gray,
                                topLeft = Offset(left, yCursor),
                                size = Size(barW, segH.coerceAtLeast(1f)),
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 36.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = bars.firstOrNull()?.bucket.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = bars.lastOrNull()?.bucket.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "Period",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
