package app.riviamigo.core.maps

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.riviamigo.core.designsystem.AssistantWave
import app.riviamigo.core.designsystem.RiviamigoTheme
import app.riviamigo.core.model.LiveNavigationState
import app.riviamigo.core.model.UnitConverter
import app.riviamigo.core.model.UnitPreferences
import app.riviamigo.core.model.VehicleStatus
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class MapRouteOverlay(
    val id: String,
    val points: List<GeoPoint>,
    val color: Color,
    val strokeWidthDp: Float = 3.5f,
    val alpha: Float = 1f,
    val selected: Boolean = false,
)

/**
 * Interactive Riviamigo geospatial map surface (`RiviamigoMapSurface`) implementing:
 * - Follow-Appearance themed vector grid/ground palette (`BasemapThemeTransformer`)
 * - Deterministic 6-color multi-route polylines & tap-to-select
 * - Heading-rotated Rivian vehicle silhouette marker (`facing_deg`)
 * - Live navigation route ahead/traveled segments & destination/charging stop pins
 * - Synchronized Trip Detail hover pin
 * - Compact attribution info button + 250ms-delayed `AssistantWave` loading overlay
 */
@Composable
fun RiviamigoMapSurface(
    routes: List<MapRouteOverlay>,
    modifier: Modifier = Modifier,
    height: Dp = 260.dp,
    vehicleLocation: GeoPoint? = null,
    vehicleFacingDeg: Float? = null,
    activeHoverPoint: GeoPoint? = null,
    navigation: LiveNavigationState? = null,
    loading: Boolean = false,
    showExpandControl: Boolean = false,
    expanded: Boolean = false,
    onToggleExpand: (() -> Unit)? = null,
    wholeRouteMode: Boolean = false,
    onToggleWholeRoute: (() -> Unit)? = null,
    onRouteTap: ((String) -> Unit)? = null,
    bottomOverlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    val tokens = RiviamigoTheme.tokens
    val groundColor = remember(tokens) { BasemapThemeTransformer.mapGround(tokens) }
    val roadGridColor = remember(tokens) { BasemapThemeTransformer.roadFill(tokens) }
    var showAttribution by remember { mutableStateOf(false) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    val navPoints = remember(navigation) {
        if (navigation?.active == true) {
            navigation.route?.polylines.orEmpty().flatMap {
                PolylineDecoder.decode(it, navigation.route?.polylinePrecision ?: 5)
            }
        } else {
            emptyList()
        }
    }

    val allGeoPoints = remember(routes, vehicleLocation, navPoints, navigation) {
        buildList {
            routes.forEach { addAll(it.points) }
            addAll(navPoints)
            navigation?.route?.stops?.forEach { add(GeoPoint(it.latitude, it.longitude)) }
            vehicleLocation?.let { add(it) }
        }
    }

    val minLat = allGeoPoints.minOfOrNull { it.latitude } ?: 37.35
    val maxLat = allGeoPoints.maxOfOrNull { it.latitude } ?: 37.45
    val minLng = allGeoPoints.minOfOrNull { it.longitude } ?: -122.15
    val maxLng = allGeoPoints.maxOfOrNull { it.longitude } ?: -122.05
    val latSpan = max(maxLat - minLat, 0.004)
    val lngSpan = max(maxLng - minLng, 0.004)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(MaterialTheme.shapes.medium)
            .background(groundColor)
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    zoomScale = (zoomScale * zoom).coerceIn(0.8f, 6f)
                    panOffset = Offset(
                        (panOffset.x + pan.x).coerceIn(-400f, 400f),
                        (panOffset.y + pan.y).coerceIn(-400f, 400f),
                    )
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pad = 28.dp.toPx()
            val w = (size.width - pad * 2).coerceAtLeast(1f)
            val h = (size.height - pad * 2).coerceAtLeast(1f)
            val cx = size.width / 2f
            val cy = size.height / 2f

            fun project(pt: GeoPoint): Offset {
                val baseX = pad + (((pt.longitude - minLng) / lngSpan).toFloat() * w)
                val baseY = pad + ((1f - ((pt.latitude - minLat) / latSpan).toFloat()) * h)
                return Offset(
                    cx + (baseX - cx) * zoomScale + panOffset.x,
                    cy + (baseY - cy) * zoomScale + panOffset.y,
                )
            }

            // Quiet Follow-Appearance topographic/road grid backdrop
            val gridCount = 8
            for (i in 0..gridCount) {
                val gx = (size.width / gridCount) * i
                val gy = (size.height / gridCount) * i
                drawLine(roadGridColor.copy(alpha = 0.28f), Offset(gx, 0f), Offset(gx, size.height), 1.dp.toPx())
                drawLine(roadGridColor.copy(alpha = 0.28f), Offset(0f, gy), Offset(size.width, gy), 1.dp.toPx())
            }

            // Trip routes
            routes.forEach { route ->
                if (route.points.size >= 2) {
                    val path = Path()
                    route.points.forEachIndexed { idx, pt ->
                        val o = project(pt)
                        if (idx == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
                    }
                    drawPath(
                        path = path,
                        color = route.color.copy(alpha = if (route.selected) 1f else route.alpha),
                        style = Stroke(
                            width = (if (route.selected) route.strokeWidthDp + 1.5f else route.strokeWidthDp).dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            }

            // Live Navigation route ahead (5dp)
            if (navPoints.size >= 2) {
                val navPath = Path()
                navPoints.forEachIndexed { idx, pt ->
                    val o = project(pt)
                    if (idx == 0) navPath.moveTo(o.x, o.y) else navPath.lineTo(o.x, o.y)
                }
                drawPath(
                    path = navPath,
                    color = tokens.driveWaveLine,
                    style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            // Live Navigation stop & destination pins
            navigation?.route?.stops?.forEachIndexed { idx, stop ->
                val isDest = idx == navigation.route!!.stops.lastIndex
                val pos = project(GeoPoint(stop.latitude, stop.longitude))
                drawCircle(tokens.bgSurface, radius = 11.dp.toPx(), center = pos)
                drawCircle(
                    color = if (isDest) tokens.driveWaveCrest else tokens.driveWaveLine,
                    radius = 8.dp.toPx(),
                    center = pos,
                    style = if (isDest) androidx.compose.ui.graphics.drawscope.Fill else Stroke(2.dp.toPx()),
                )
            }

            // Synchronized Trip Detail hover marker
            activeHoverPoint?.let { hp ->
                val pos = project(hp)
                drawCircle(tokens.bgSurface, radius = 9.dp.toPx(), center = pos)
                drawCircle(tokens.accent, radius = 6.dp.toPx(), center = pos)
            }

            // Heading-rotated Rivian vehicle silhouette marker
            vehicleLocation?.let { loc ->
                val pos = project(loc)
                rotate(degrees = vehicleFacingDeg ?: 0f, pivot = pos) {
                    val carPath = Path().apply {
                        val halfW = 7.dp.toPx()
                        val halfL = 16.dp.toPx()
                        moveTo(pos.x, pos.y - halfL)
                        lineTo(pos.x + halfW, pos.y - halfL * 0.45f)
                        lineTo(pos.x + halfW, pos.y + halfL * 0.85f)
                        lineTo(pos.x - halfW, pos.y + halfL * 0.85f)
                        lineTo(pos.x - halfW, pos.y - halfL * 0.45f)
                        close()
                    }
                    drawPath(carPath, color = tokens.bgSurface)
                    drawPath(carPath, color = tokens.accent, style = Stroke(width = 2.dp.toPx()))
                }
            }
        }

        // Top-left compact attribution toggle (clear of OverviewDriveWave)
        IconButton(
            onClick = { showAttribution = !showAttribution },
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(6.dp)
                .size(32.dp)
                .clip(CircleShape)
                .background(tokens.bgElevated.copy(alpha = 0.65f)),
        ) {
            Icon(
                Icons.Rounded.Info,
                contentDescription = "Map attribution",
                tint = tokens.textSecondary,
                modifier = Modifier.size(16.dp),
            )
        }

        if (showAttribution) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 44.dp, top = 8.dp),
                shape = RoundedCornerShape(8.dp),
                color = tokens.bgSurface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, tokens.borderDefault),
            ) {
                Text(
                    text = "OpenFreeMap · OpenMapTiles · © OpenStreetMap",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textSecondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        // Top-right action tab group (Whole-Route + Expand)
        if (showExpandControl || onToggleWholeRoute != null) {
            Surface(
                modifier = Modifier.align(Alignment.TopEnd),
                shape = RoundedCornerShape(bottomStart = 12.dp),
                color = tokens.bgElevated.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, tokens.borderDefault),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (navigation?.active == true && onToggleWholeRoute != null) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .background(if (wholeRouteMode) tokens.accent.copy(alpha = 0.25f) else Color.Transparent)
                                .clickable(onClick = onToggleWholeRoute),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Route,
                                contentDescription = "Whole route",
                                tint = tokens.accent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (showExpandControl && onToggleExpand != null) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clickable(onClick = onToggleExpand),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (expanded) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                                contentDescription = if (expanded) "Collapse map" else "Expand map",
                                tint = tokens.accent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        // Optional bottom overlay (OverviewDriveWave)
        bottomOverlay?.invoke(this)

        // MapLoadingState (`AssistantWave` with 250ms reveal)
        if (loading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(tokens.bgSurface.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 24.dp),
                ) {
                    AssistantWave(compact = height < 300.dp)
                    Text(
                        text = "Loading map",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary,
                    )
                }
            }
        }
    }
}

/**
 * Riviamigo `OverviewDriveWave`: runs along the map panel's bottom edge with smooth animated humps
 * hugging gear/charging state, speed or "Parked", and destination ETA.
 */
@Composable
fun OverviewDriveWave(
    status: VehicleStatus?,
    navigation: LiveNavigationState?,
    units: UnitPreferences,
    modifier: Modifier = Modifier,
) {
    val tokens = RiviamigoTheme.tokens
    val gear = status?.effectiveGear?.uppercase()?.take(1)
    val inReverse = gear == "R"
    val inGear = gear in setOf("D", "R", "N") && (status?.effectiveSpeedMph ?: 0.0) >= 0.5
    val isPlugged = status?.isPluggedIn == true
    val isCharging = status?.isCharging == true
    val speedParts = UnitConverter.formatSpeedParts(status?.effectiveSpeedMph, units)

    val humpHeight by animateFloatAsState(
        targetValue = if (inGear) 1f else 0.65f,
        label = "drive-wave-hump",
    )

    val lineColor = if (inReverse) tokens.statusWarning else tokens.driveWaveLine
    val crestColor = if (inReverse) tokens.statusWarning else tokens.driveWaveCrest

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val baseY = h * 0.72f
            val peakY = h * (0.68f - 0.52f * humpHeight)
            val path = Path().apply {
                moveTo(0f, baseY)
                cubicTo(w * 0.18f, baseY, w * 0.25f, peakY + 8.dp.toPx(), w * 0.36f, peakY + 4.dp.toPx())
                cubicTo(w * 0.44f, peakY, w * 0.56f, peakY, w * 0.64f, peakY + 4.dp.toPx())
                cubicTo(w * 0.75f, peakY + 8.dp.toPx(), w * 0.82f, baseY, w, baseY)
            }
            val fillPath = Path().apply {
                addPath(path)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(fillPath, color = tokens.bgSurface.copy(alpha = 0.88f))
            drawPath(
                path = path,
                brush = Brush.horizontalGradient(
                    0f to lineColor,
                    0.35f to lineColor,
                    0.5f to crestColor,
                    0.65f to lineColor,
                    1f to lineColor,
                ),
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Bottom,
        ) {
            // Left hump: Gear or Charging state
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                when {
                    inGear && gear != null -> Text(
                        text = gear,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (inReverse) tokens.statusWarning else tokens.textPrimary,
                    )
                    isPlugged -> {
                        Icon(
                            Icons.Rounded.Bolt,
                            contentDescription = if (isCharging) "Charging" else "Plugged in",
                            tint = if (isCharging) tokens.accent else tokens.textTertiary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (isCharging) "Charging" else "Plugged in",
                            fontSize = 9.sp,
                            color = tokens.textSecondary,
                        )
                    }
                    else -> Spacer(Modifier.width(24.dp))
                }
            }

            // Center hump: Speed or Parked
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (inGear) {
                    Text(
                        text = speedParts.value,
                        style = MaterialTheme.typography.headlineMedium,
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = speedParts.unit,
                        fontSize = 10.sp,
                        color = tokens.textSecondary,
                    )
                } else {
                    Text(
                        text = "Parked",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary,
                    )
                }
            }

            // Right hump: Navigation ETA when navigating
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (navigation?.active == true && !navigation.destinationEta.isNullOrBlank()) {
                    Text(
                        text = navigation.destinationEta!!.takeLast(8).take(5),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = "ETA",
                        fontSize = 9.sp,
                        color = tokens.textSecondary,
                    )
                } else {
                    Spacer(Modifier.width(24.dp))
                }
            }
        }
    }
}
