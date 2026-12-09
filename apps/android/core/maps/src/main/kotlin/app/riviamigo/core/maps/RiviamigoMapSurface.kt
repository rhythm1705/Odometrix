package app.riviamigo.core.maps

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalInspectionMode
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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.rememberCameraState
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.expressions.value.LineCap
import org.maplibre.compose.expressions.value.LineJoin
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.layers.LineLayer
import org.maplibre.compose.map.MapOptions
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.OrnamentOptions
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.style.BaseStyle
import org.maplibre.compose.util.ClickResult
import org.maplibre.spatialk.geojson.BoundingBox
import org.maplibre.spatialk.geojson.Position
import kotlin.math.max
import kotlin.time.Duration.Companion.milliseconds

data class MapRouteOverlay(
    val id: String,
    val points: List<GeoPoint>,
    val color: Color,
    val strokeWidthDp: Float = 3.5f,
    val alpha: Float = 1f,
    val selected: Boolean = false,
)

private fun resolveOpenFreeMapStyleUrl(mapStyle: String, isDark: Boolean): String = when (mapStyle) {
    "positron" -> "https://tiles.openfreemap.org/styles/positron"
    "bright" -> "https://tiles.openfreemap.org/styles/bright"
    "liberty", "3d" -> "https://tiles.openfreemap.org/styles/liberty"
    "dark" -> "https://tiles.openfreemap.org/styles/dark"
    "fiord" -> "https://tiles.openfreemap.org/styles/fiord"
    else -> if (isDark) {
        "https://tiles.openfreemap.org/styles/dark"
    } else {
        "https://tiles.openfreemap.org/styles/positron"
    }
}

private fun buildLineStringGeoJson(points: List<GeoPoint>, id: String = "route"): String =
    buildJsonObject {
        put("type", "FeatureCollection")
        put(
            "features",
            buildJsonArray {
                if (points.size >= 2) {
                    add(
                        buildJsonObject {
                            put("type", "Feature")
                            put("properties", buildJsonObject { put("id", id) })
                            put(
                                "geometry",
                                buildJsonObject {
                                    put("type", "LineString")
                                    put(
                                        "coordinates",
                                        buildJsonArray {
                                            points.forEach { pt ->
                                                add(JsonArray(listOf(JsonPrimitive(pt.longitude), JsonPrimitive(pt.latitude))))
                                            }
                                        },
                                    )
                                },
                            )
                        },
                    )
                }
            },
        )
    }.toString()

private fun buildPointsGeoJson(points: List<GeoPoint>): String =
    buildJsonObject {
        put("type", "FeatureCollection")
        put(
            "features",
            buildJsonArray {
                points.forEachIndexed { idx, pt ->
                    add(
                        buildJsonObject {
                            put("type", "Feature")
                            put("properties", buildJsonObject { put("index", idx) })
                            put(
                                "geometry",
                                buildJsonObject {
                                    put("type", "Point")
                                    put("coordinates", JsonArray(listOf(JsonPrimitive(pt.longitude), JsonPrimitive(pt.latitude))))
                                },
                            )
                        },
                    )
                }
            },
        )
    }.toString()

/**
 * Interactive Riviamigo geospatial map surface (`RiviamigoMapSurface`) backed by MapLibre Compose + OpenFreeMap vector tiles:
 * - Real OpenFreeMap vector tiles matching dark/light appearance & user basemap preference
 * - Deterministic multi-route GeoJSON polylines with tap-to-select
 * - Vehicle location marker, live navigation polylines & stop pins, and synchronized Trip Detail hover pin
 * - Compact attribution info button + `AssistantWave` loading overlay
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
    mapStyle: String = "follow-theme",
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
    val isPreview = LocalInspectionMode.current
    var showAttribution by remember { mutableStateOf(false) }
    var mapReady by remember { mutableStateOf(false) }

    val navPoints = remember(navigation) {
        if (navigation?.active == true) {
            navigation.route?.polylines.orEmpty().flatMap {
                PolylineDecoder.decode(it, navigation.route?.polylinePrecision ?: 5)
            }
        } else {
            emptyList()
        }
    }

    val validRoutes = remember(routes) {
        routes.filter { route ->
            route.points.count { it.latitude != 0.0 || it.longitude != 0.0 } >= 2
        }
    }

    val allGeoPoints = remember(validRoutes, vehicleLocation, navPoints, navigation) {
        buildList {
            validRoutes.forEach { route ->
                route.points.filterTo(this) { it.latitude != 0.0 || it.longitude != 0.0 }
            }
            navPoints.filterTo(this) { it.latitude != 0.0 || it.longitude != 0.0 }
            navigation?.route?.stops?.forEach {
                if (it.latitude != 0.0 || it.longitude != 0.0) add(GeoPoint(it.latitude, it.longitude))
            }
            vehicleLocation?.takeIf { it.latitude != 0.0 || it.longitude != 0.0 }?.let { add(it) }
        }
    }

    val minLat = allGeoPoints.minOfOrNull { it.latitude } ?: 37.35
    val maxLat = allGeoPoints.maxOfOrNull { it.latitude } ?: 37.45
    val minLng = allGeoPoints.minOfOrNull { it.longitude } ?: -122.15
    val maxLng = allGeoPoints.maxOfOrNull { it.longitude } ?: -122.05
    val centerLat = (minLat + maxLat) / 2.0
    val centerLng = (minLng + maxLng) / 2.0
    val latSpan = max(maxLat - minLat, 0.004)
    val lngSpan = max(maxLng - minLng, 0.004)
    val styleUrl = remember(mapStyle, tokens.isDark) { resolveOpenFreeMapStyleUrl(mapStyle, tokens.isDark) }
    val tiltDeg = if (mapStyle == "3d") 45.0 else 0.0

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(MaterialTheme.shapes.medium)
            .background(groundColor),
    ) {
        if (isPreview) {
            // Lightweight Compose Preview fallback when OpenGL/MapLibre isn't available
            Canvas(modifier = Modifier.fillMaxSize()) {
                val pad = 28.dp.toPx()
                val w = (size.width - pad * 2).coerceAtLeast(1f)
                val h = (size.height - pad * 2).coerceAtLeast(1f)
                fun project(pt: GeoPoint): Offset = Offset(
                    pad + (((pt.longitude - minLng) / lngSpan).toFloat() * w),
                    pad + ((1f - ((pt.latitude - minLat) / latSpan).toFloat()) * h),
                )
                for (i in 0..8) {
                    val gx = (size.width / 8) * i
                    val gy = (size.height / 8) * i
                    drawLine(roadGridColor.copy(alpha = 0.25f), Offset(gx, 0f), Offset(gx, size.height), 1.dp.toPx())
                    drawLine(roadGridColor.copy(alpha = 0.25f), Offset(0f, gy), Offset(size.width, gy), 1.dp.toPx())
                }
                validRoutes.forEach { route ->
                    val path = Path()
                    route.points.forEachIndexed { idx, pt ->
                        val o = project(pt)
                        if (idx == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
                    }
                    drawPath(
                        path = path,
                        color = route.color.copy(alpha = if (route.selected) 1f else route.alpha),
                        style = Stroke(width = route.strokeWidthDp.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                vehicleLocation?.let { loc ->
                    val pos = project(loc)
                    rotate(degrees = vehicleFacingDeg ?: 0f, pivot = pos) {
                        drawCircle(tokens.accent, radius = 7.dp.toPx(), center = pos)
                    }
                }
            }
        } else {
            val cameraState = rememberCameraState(
                firstPosition = CameraPosition(
                    target = Position(longitude = centerLng, latitude = centerLat),
                    zoom = if (allGeoPoints.size <= 1) 14.0 else 11.0,
                    tilt = tiltDeg,
                ),
            )

            // Fit camera whenever route set, vehicle location, or wholeRouteMode changes
            val cameraFitKey = remember(allGeoPoints.size, minLat, maxLat, minLng, maxLng, wholeRouteMode, expanded, tiltDeg) {
                "${allGeoPoints.size}:${"%.4f".format(minLat)}:${"%.4f".format(maxLat)}:${"%.4f".format(minLng)}:${"%.4f".format(maxLng)}:$wholeRouteMode:$expanded:$tiltDeg"
            }
            LaunchedEffect(cameraFitKey) {
                if (allGeoPoints.isEmpty()) return@LaunchedEffect
                if (allGeoPoints.size == 1 || (maxLat - minLat < 0.0008 && maxLng - minLng < 0.0008)) {
                    val target = vehicleLocation ?: allGeoPoints.first()
                    cameraState.animateTo(
                        finalPosition = CameraPosition(
                            target = Position(longitude = target.longitude, latitude = target.latitude),
                            zoom = 14.5,
                            tilt = tiltDeg,
                        ),
                        duration = 450.milliseconds,
                    )
                } else {
                    cameraState.animateTo(
                        boundingBox = BoundingBox(
                            west = minLng,
                            south = minLat,
                            east = maxLng,
                            north = maxLat,
                        ),
                        tilt = tiltDeg,
                        padding = PaddingValues(
                            start = 36.dp,
                            top = 36.dp,
                            end = 36.dp,
                            bottom = if (bottomOverlay != null) 82.dp else 36.dp,
                        ),
                        duration = 500.milliseconds,
                    )
                }
            }

            MaplibreMap(
                modifier = Modifier.fillMaxSize(),
                baseStyle = BaseStyle.Uri(styleUrl),
                cameraState = cameraState,
                options = MapOptions(
                    ornamentOptions = OrnamentOptions(
                        isLogoEnabled = false,
                        isAttributionEnabled = false,
                        isCompassEnabled = false,
                        isScaleBarEnabled = false,
                    ),
                ),
                onMapLoadFinished = { mapReady = true },
                onMapLoadFailed = { mapReady = true },
            ) {
                // Render each trip route as a smooth GeoJSON LineLayer with casing
                validRoutes.forEachIndexed { idx, route ->
                    val geoJson = remember(route.id, route.points) { buildLineStringGeoJson(route.points, route.id) }
                    val source = rememberGeoJsonSource(data = GeoJsonData.JsonString(geoJson))
                    val strokeDp = if (route.selected) route.strokeWidthDp + 1.5f else route.strokeWidthDp
                    val layerAlpha = if (route.selected) 1f else route.alpha

                    LineLayer(
                        id = "trip-route-casing-$idx-${route.id}",
                        source = source,
                        color = const(tokens.bgSurface),
                        opacity = const(layerAlpha * 0.7f),
                        width = const((strokeDp + 2.5f).dp),
                        cap = const(LineCap.Round),
                        join = const(LineJoin.Round),
                    )
                    LineLayer(
                        id = "trip-route-line-$idx-${route.id}",
                        source = source,
                        color = const(route.color),
                        opacity = const(layerAlpha),
                        width = const(strokeDp.dp),
                        cap = const(LineCap.Round),
                        join = const(LineJoin.Round),
                        onClick = if (onRouteTap != null) {
                            {
                                onRouteTap(route.id)
                                ClickResult.Consume
                            }
                        } else {
                            null
                        },
                    )
                }

                // Live Navigation polyline ahead
                if (navPoints.size >= 2) {
                    val navJson = remember(navPoints) { buildLineStringGeoJson(navPoints, "live-nav") }
                    val navSource = rememberGeoJsonSource(data = GeoJsonData.JsonString(navJson))
                    LineLayer(
                        id = "trip-live-nav-casing",
                        source = navSource,
                        color = const(tokens.bgSurface),
                        opacity = const(0.75f),
                        width = const(7.5.dp),
                        cap = const(LineCap.Round),
                        join = const(LineJoin.Round),
                    )
                    LineLayer(
                        id = "trip-live-nav-line",
                        source = navSource,
                        color = const(tokens.driveWaveLine),
                        width = const(5.dp),
                        cap = const(LineCap.Round),
                        join = const(LineJoin.Round),
                    )
                }

                // Live Navigation stop & destination pins
                val stops = navigation?.route?.stops.orEmpty()
                if (stops.isNotEmpty()) {
                    val stopsJson = remember(stops) {
                        buildPointsGeoJson(stops.map { GeoPoint(it.latitude, it.longitude) })
                    }
                    val stopsSource = rememberGeoJsonSource(data = GeoJsonData.JsonString(stopsJson))
                    CircleLayer(
                        id = "trip-nav-stops",
                        source = stopsSource,
                        radius = const(7.dp),
                        color = const(tokens.driveWaveCrest),
                        strokeColor = const(tokens.bgSurface),
                        strokeWidth = const(2.5.dp),
                    )
                }

                // Vehicle live location marker with soft halo
                vehicleLocation?.takeIf { it.latitude != 0.0 || it.longitude != 0.0 }?.let { loc ->
                    val vehJson = remember(loc) { buildPointsGeoJson(listOf(loc)) }
                    val vehSource = rememberGeoJsonSource(data = GeoJsonData.JsonString(vehJson))
                    CircleLayer(
                        id = "trip-vehicle-halo",
                        source = vehSource,
                        radius = const(14.dp),
                        color = const(tokens.accent),
                        opacity = const(0.24f),
                    )
                    CircleLayer(
                        id = "trip-vehicle-dot",
                        source = vehSource,
                        radius = const(7.5.dp),
                        color = const(tokens.accent),
                        strokeColor = const(Color.White),
                        strokeWidth = const(2.5.dp),
                    )
                }

                // Synchronized Trip Detail chart-scrub hover marker
                activeHoverPoint?.takeIf { it.latitude != 0.0 || it.longitude != 0.0 }?.let { hp ->
                    val hoverJson = remember(hp) { buildPointsGeoJson(listOf(hp)) }
                    val hoverSource = rememberGeoJsonSource(data = GeoJsonData.JsonString(hoverJson))
                    CircleLayer(
                        id = "trip-hover-halo",
                        source = hoverSource,
                        radius = const(12.dp),
                        color = const(tokens.accent),
                        opacity = const(0.28f),
                    )
                    CircleLayer(
                        id = "trip-hover-pin",
                        source = hoverSource,
                        radius = const(6.5.dp),
                        color = const(tokens.accent),
                        strokeColor = const(tokens.bgSurface),
                        strokeWidth = const(2.5.dp),
                    )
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
                .background(tokens.bgElevated.copy(alpha = 0.72f)),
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
                color = tokens.bgElevated.copy(alpha = 0.72f),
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

        // MapLoadingState (`AssistantWave`)
        if (loading || (!isPreview && !mapReady && allGeoPoints.isNotEmpty())) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(tokens.bgSurface.copy(alpha = 0.58f)),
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
