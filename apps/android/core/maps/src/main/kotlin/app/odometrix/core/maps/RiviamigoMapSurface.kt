package app.odometrix.core.maps

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.odometrix.core.designsystem.ExpressiveLoadingIndicator
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.designsystem.rememberAppHaptics
import app.odometrix.core.model.LiveNavigationState
import app.odometrix.core.model.TelemetryLabelFormatter
import app.odometrix.core.model.UnitConverter
import app.odometrix.core.model.UnitPreferences
import app.odometrix.core.model.VehicleStatus
import app.odometrix.core.model.humanizeTelemetry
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
import org.maplibre.compose.map.GestureOptions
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
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@Immutable
data class MapRouteOverlay(
    val id: String,
    val points: List<GeoPoint>,
    val color: Color,
    val strokeWidthDp: Float = 3.5f,
    val alpha: Float = 1f,
    val selected: Boolean = false,
)

@Immutable
data class MapLocationPin(
    val id: String,
    val name: String,
    val address: String? = null,
    val badge: String? = null,
    val detail: String? = null,
    val point: GeoPoint,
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RiviamigoMapSurface(
    routes: List<MapRouteOverlay>,
    modifier: Modifier = Modifier,
    height: Dp = 260.dp,
    vehicleLocation: GeoPoint? = null,
    vehicleFacingDeg: Float? = null,
    activeHoverPoint: GeoPoint? = null,
    navigation: LiveNavigationState? = null,
    locations: List<MapLocationPin> = emptyList(),
    selectedLocationId: String? = null,
    onLocationSelected: ((MapLocationPin) -> Unit)? = null,
    mapStyle: String = "follow-theme",
    loading: Boolean = false,
    showExpandControl: Boolean = false,
    expanded: Boolean = false,
    onToggleExpand: (() -> Unit)? = null,
    wholeRouteMode: Boolean = false,
    onToggleWholeRoute: (() -> Unit)? = null,
    onRouteTap: ((String) -> Unit)? = null,
    interactive: Boolean = false,
    enablePopupOnTap: Boolean = !interactive,
    popupTitle: String = "Interactive Map",
    popupSubtitle: String = "Drag to pan · Pinch to zoom",
    navigationTarget: GeoPoint? = null,
    navigationLabel: String? = null,
    onMapClick: (() -> Unit)? = null,
    bottomOverlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    val tokens = OdometrixTheme.tokens
    val haptics = rememberAppHaptics()
    val context = LocalContext.current
    val groundColor = remember(tokens) { BasemapThemeTransformer.mapGround(tokens) }
    val roadGridColor = remember(tokens) { BasemapThemeTransformer.roadFill(tokens) }
    val isPreview = LocalInspectionMode.current
    var showAttribution by remember { mutableStateOf(false) }
    var mapReady by remember { mutableStateOf(false) }
    var showInteractivePopup by remember { mutableStateOf(false) }
    var showLocationsSheet by remember { mutableStateOf(false) }
    var internalSelectedId by remember(selectedLocationId) { mutableStateOf(selectedLocationId) }

    val effectiveLocations = remember(locations, navigation) {
        if (locations.isNotEmpty()) {
            locations.filter { it.point.latitude != 0.0 || it.point.longitude != 0.0 }
        } else {
            navigation?.takeIf { it.active }?.route?.stops.orEmpty().mapIndexedNotNull { idx, stop ->
                if (stop.latitude == 0.0 && stop.longitude == 0.0) null
                else MapLocationPin(
                    id = "nav-stop-$idx",
                    name = stop.name?.takeIf { it.isNotBlank() } ?: "Stop ${idx + 1}",
                    badge = if (idx == 0) "Next Stop" else "Stop ${idx + 1}",
                    detail = null,
                    point = GeoPoint(stop.latitude, stop.longitude),
                )
            }
        }
    }
    val hasMultiLocations = effectiveLocations.size > 1

    val effectiveStaticTap: (() -> Unit)? = remember(interactive, onMapClick, enablePopupOnTap, hasMultiLocations) {
        if (interactive) {
            null
        } else if (hasMultiLocations) {
            {
                haptics.click()
                showLocationsSheet = true
            }
        } else if (onMapClick != null) {
            onMapClick
        } else if (enablePopupOnTap) {
            {
                haptics.click()
                showInteractivePopup = true
            }
        } else {
            null
        }
    }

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

    val allGeoPoints = remember(validRoutes, vehicleLocation, navPoints, navigation, effectiveLocations) {
        buildList {
            validRoutes.forEach { route ->
                route.points.filterTo(this) { it.latitude != 0.0 || it.longitude != 0.0 }
            }
            navPoints.filterTo(this) { it.latitude != 0.0 || it.longitude != 0.0 }
            navigation?.route?.stops?.forEach {
                if (it.latitude != 0.0 || it.longitude != 0.0) add(GeoPoint(it.latitude, it.longitude))
            }
            effectiveLocations.forEach { add(it.point) }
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

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .then(if (height != Dp.Unspecified) Modifier.height(height) else Modifier)
            .clip(MaterialTheme.shapes.medium)
            .background(groundColor),
    ) {
        val density = LocalDensity.current
        val boxWidthDp = maxWidth.value.roundToInt().coerceIn(220, 720)
        val boxHeightDp = maxHeight.value.roundToInt().coerceIn(140, 480)
        val snapshotRequest = remember(
            styleUrl,
            minLat,
            maxLat,
            minLng,
            maxLng,
            allGeoPoints.size <= 1,
            bottomOverlay != null,
            boxWidthDp,
            boxHeightDp,
            density.density,
        ) {
            MapSnapshotRequest(
                styleUrl = styleUrl,
                minLat = minLat,
                maxLat = maxLat,
                minLng = minLng,
                maxLng = maxLng,
                singlePoint = allGeoPoints.size <= 1,
                bottomOverlayExtraPad = bottomOverlay != null,
                widthDp = boxWidthDp,
                heightDp = boxHeightDp,
                pixelRatio = density.density.coerceIn(1f, 2f),
            )
        }
        val cachedSnapshotKey = snapshotRequest.cacheKey
        var cachedSnapshot by remember(cachedSnapshotKey) {
            mutableStateOf(MapSnapshotCache.peekMemory(cachedSnapshotKey))
        }
        if (!isPreview && (!interactive || cachedSnapshot == null)) {
            LaunchedEffect(cachedSnapshotKey, allGeoPoints.isNotEmpty()) {
                if (allGeoPoints.isNotEmpty() && cachedSnapshot == null) {
                    val loaded = MapSnapshotCache.getOrRender(context, snapshotRequest)
                    if (loaded != null) {
                        cachedSnapshot = loaded
                    }
                }
            }
        }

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
        } else if (!interactive) {
            // Inline card map: zero-stutter cached MapLibre OpenFreeMap bitmap + exact Mercator vector overlay.
            // Scrolling out of a LazyColumn and back in hits LruCache synchronously (0ms, zero SurfaceView churn).
            val snap = cachedSnapshot
            if (snap != null) {
                Image(
                    bitmap = snap.imageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            val hoverState = rememberUpdatedState(activeHoverPoint)
            val vehicleState = rememberUpdatedState(vehicleLocation)
            val stops = navigation?.route?.stops.orEmpty()
            val accentColor = tokens.accent
            val bgSurfaceColor = tokens.bgSurface
            val driveWaveLineColor = tokens.driveWaveLine
            val driveWaveCrestColor = tokens.driveWaveCrest

            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val w = size.width.coerceAtLeast(1f)
                        val h = size.height.coerceAtLeast(1f)
                        val proj = snap?.projection

                        // Fallback projection while the very first off-screen MapSnapshotter render is in flight
                        val pad = 28.dp.toPx()
                        val fbW = (w - pad * 2).coerceAtLeast(1f)
                        val fbH = (h - pad * 2).coerceAtLeast(1f)
                        fun projectPoint(lat: Double, lng: Double): Offset =
                            proj?.project(lat, lng, w, h) ?: Offset(
                                pad + (((lng - minLng) / lngSpan).toFloat() * fbW),
                                pad + ((1f - ((lat - minLat) / latSpan).toFloat()) * fbH),
                            )

                        data class PreparedRoute(
                            val path: Path,
                            val casingColor: Color,
                            val casingStroke: Stroke,
                            val lineColor: Color,
                            val lineStroke: Stroke,
                        )

                        val preparedRoutes = validRoutes.map { route ->
                            val path = Path()
                            var started = false
                            for (pt in route.points) {
                                if (pt.latitude == 0.0 && pt.longitude == 0.0) continue
                                val o = projectPoint(pt.latitude, pt.longitude)
                                if (!started) {
                                    path.moveTo(o.x, o.y)
                                    started = true
                                } else {
                                    path.lineTo(o.x, o.y)
                                }
                            }
                            val strokeDp =
                                if (route.selected) route.strokeWidthDp + 1.5f else route.strokeWidthDp
                            val layerAlpha = if (route.selected) 1f else route.alpha
                            PreparedRoute(
                                path = path,
                                casingColor = bgSurfaceColor.copy(alpha = layerAlpha * 0.72f),
                                casingStroke = Stroke(
                                    width = (strokeDp + 2.5f).dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                                lineColor = route.color.copy(alpha = layerAlpha),
                                lineStroke = Stroke(
                                    width = strokeDp.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                        }

                        val navPath = if (navPoints.size >= 2) {
                            Path().apply {
                                navPoints.forEachIndexed { idx, pt ->
                                    val o = projectPoint(pt.latitude, pt.longitude)
                                    if (idx == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
                                }
                            }
                        } else null
                        val navCasingStroke = Stroke(
                            width = 7.5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                        val navLineStroke = Stroke(
                            width = 5.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                        val stopOffsets = stops.mapNotNull { st ->
                            if (st.latitude == 0.0 && st.longitude == 0.0) null
                            else projectPoint(st.latitude, st.longitude)
                        }
                        val gridStrokePx = 1.dp.toPx()
                        val stopRadius = 7.dp.toPx()
                        val stopBorder = 2.5.dp.toPx()
                        val vehHaloRadius = 14.dp.toPx()
                        val vehDotRadius = 7.5.dp.toPx()
                        val vehBorder = 2.5.dp.toPx()
                        val hoverHaloRadius = 12.dp.toPx()
                        val hoverDotRadius = 6.5.dp.toPx()

                        onDrawBehind {
                            if (snap == null) {
                                // Clean subtle vector grid placeholder while first-ever tiles snapshot renders
                                for (i in 1..7) {
                                    val gx = (w / 8f) * i
                                    val gy = (h / 8f) * i
                                    drawLine(
                                        roadGridColor.copy(alpha = 0.22f),
                                        Offset(gx, 0f),
                                        Offset(gx, h),
                                        gridStrokePx
                                    )
                                    drawLine(
                                        roadGridColor.copy(alpha = 0.22f),
                                        Offset(0f, gy),
                                        Offset(w, gy),
                                        gridStrokePx
                                    )
                                }
                            }

                            for (r in preparedRoutes) {
                                drawPath(
                                    path = r.path,
                                    color = r.casingColor,
                                    style = r.casingStroke
                                )
                                drawPath(path = r.path, color = r.lineColor, style = r.lineStroke)
                            }

                            if (navPath != null) {
                                drawPath(
                                    path = navPath,
                                    color = bgSurfaceColor.copy(alpha = 0.75f),
                                    style = navCasingStroke
                                )
                                drawPath(
                                    path = navPath,
                                    color = driveWaveLineColor,
                                    style = navLineStroke
                                )
                            }

                            for (stPos in stopOffsets) {
                                drawCircle(
                                    color = bgSurfaceColor,
                                    radius = stopRadius + stopBorder,
                                    center = stPos
                                )
                                drawCircle(
                                    color = driveWaveCrestColor,
                                    radius = stopRadius,
                                    center = stPos
                                )
                            }

                            for (pin in effectiveLocations) {
                                val pinPos = projectPoint(pin.point.latitude, pin.point.longitude)
                                val isSelected = pin.id == internalSelectedId
                                if (isSelected) {
                                    drawCircle(
                                        color = accentColor.copy(alpha = 0.28f),
                                        radius = vehHaloRadius,
                                        center = pinPos,
                                    )
                                }
                                drawCircle(
                                    color = bgSurfaceColor,
                                    radius = (if (isSelected) stopRadius * 1.25f else stopRadius) + stopBorder,
                                    center = pinPos,
                                )
                                drawCircle(
                                    color = if (isSelected) accentColor else driveWaveCrestColor,
                                    radius = if (isSelected) stopRadius * 1.25f else stopRadius,
                                    center = pinPos,
                                )
                            }

                            val vLoc = vehicleState.value
                            if (vLoc != null && (vLoc.latitude != 0.0 || vLoc.longitude != 0.0)) {
                                val vp = projectPoint(vLoc.latitude, vLoc.longitude)
                                drawCircle(
                                    color = accentColor.copy(alpha = 0.24f),
                                    radius = vehHaloRadius,
                                    center = vp
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = vehDotRadius + vehBorder,
                                    center = vp
                                )
                                drawCircle(color = accentColor, radius = vehDotRadius, center = vp)
                            }

                            val hp = hoverState.value
                            if (hp != null && (hp.latitude != 0.0 || hp.longitude != 0.0)) {
                                val hPos = projectPoint(hp.latitude, hp.longitude)
                                drawCircle(
                                    color = accentColor.copy(alpha = 0.28f),
                                    radius = hoverHaloRadius,
                                    center = hPos
                                )
                                drawCircle(
                                    color = bgSurfaceColor,
                                    radius = hoverDotRadius + vehBorder,
                                    center = hPos
                                )
                                drawCircle(
                                    color = accentColor,
                                    radius = hoverDotRadius,
                                    center = hPos
                                )
                            }
                        }
                    },
            )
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

            // Dismiss the loading veil promptly once routes are rendered or after a short settle timeout
            LaunchedEffect(styleUrl, validRoutes.isNotEmpty()) {
                if (!mapReady) {
                    kotlinx.coroutines.delay(if (validRoutes.isNotEmpty()) 450.milliseconds else 1200.milliseconds)
                    mapReady = true
                }
            }

            MaplibreMap(
                modifier = Modifier.fillMaxSize(),
                baseStyle = BaseStyle.Uri(styleUrl),
                cameraState = cameraState,
                options = MapOptions(
                    gestureOptions = GestureOptions.Standard,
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

        // Static-mode touch shield: sits above MaplibreMap so scrolls/swipes pass cleanly to
        // parent containers while tapping opens the interactive Material 3 Card popup.
        if (!interactive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (effectiveStaticTap != null) {
                            Modifier.clickable(
                                onClickLabel = "Open interactive map",
                                onClick = effectiveStaticTap,
                            )
                        } else {
                            Modifier.pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        awaitPointerEvent()
                                    }
                                }
                            }
                        },
                    ),
            )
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

        // Top-right action tab group (Whole-Route + Expand / Static Tap-to-Explore pill)
        if (!interactive && effectiveStaticTap != null) {
            Surface(
                onClick = effectiveStaticTap,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.90f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInFull,
                        contentDescription = "Open interactive map",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "Explore",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        } else if (showExpandControl || onToggleWholeRoute != null) {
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

        // Material 3 Expressive Loading overlay — only shown while initial telemetry loads or
        // while an interactive full-screen MaplibreMap initializes (cached card maps render immediately).
        val showLoadingVeil =
            (loading && validRoutes.isEmpty() && vehicleLocation == null && cachedSnapshot == null) ||
                    (!isPreview && interactive && !mapReady && allGeoPoints.isNotEmpty())
        if (showLoadingVeil) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.68f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 24.dp),
                ) {
                    ExpressiveLoadingIndicator(compact = height != Dp.Unspecified && height < 240.dp, delayed = false)
                    Text(
                        text = "Loading map",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }

    // Universal interactive Material 3 Card popup with bottom Navigate & Close buttons
    if (showInteractivePopup) {
        val resolvedNavTarget = navigationTarget
            ?: vehicleLocation?.takeIf { it.latitude != 0.0 || it.longitude != 0.0 }
            ?: navigation?.route?.stops?.lastOrNull()
                ?.takeIf { it.latitude != 0.0 || it.longitude != 0.0 }
                ?.let { GeoPoint(it.latitude, it.longitude) }
            ?: validRoutes.firstOrNull()?.points?.lastOrNull()
                ?.takeIf { it.latitude != 0.0 || it.longitude != 0.0 }
        val resolvedNavLabel = navigationLabel?.takeIf { it.isNotBlank() }
            ?: navigation?.route?.stops?.lastOrNull()?.name?.takeIf { it.isNotBlank() }
            ?: popupTitle
        val canNavigate = resolvedNavTarget != null || !navigationLabel.isNullOrBlank()

        Dialog(
            onDismissRequest = { showInteractivePopup = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            ElevatedCard(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 22.dp)
                    .systemBarsPadding(),
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = 8.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = if (canNavigate) {
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    haptics.click()
                                    NavigationIntents.openLocation(
                                        context = context,
                                        latitude = resolvedNavTarget?.latitude,
                                        longitude = resolvedNavTarget?.longitude,
                                        label = resolvedNavLabel,
                                        query = navigationLabel,
                                    )
                                }
                                .padding(vertical = 2.dp)
                        } else {
                            Modifier.fillMaxWidth()
                        },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = popupTitle,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (canNavigate) {
                                Icon(
                                    imageVector = Icons.Rounded.Directions,
                                    contentDescription = "Open in navigation app",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Text(
                            text = popupSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(MaterialTheme.shapes.large),
                    ) {
                        RiviamigoMapSurface(
                            routes = routes,
                            modifier = Modifier.fillMaxSize(),
                            height = Dp.Unspecified,
                            vehicleLocation = vehicleLocation,
                            vehicleFacingDeg = vehicleFacingDeg,
                            activeHoverPoint = activeHoverPoint,
                            navigation = navigation,
                            mapStyle = mapStyle,
                            loading = loading,
                            wholeRouteMode = wholeRouteMode,
                            onToggleWholeRoute = onToggleWholeRoute,
                            onRouteTap = onRouteTap,
                            interactive = true,
                            enablePopupOnTap = false,
                            bottomOverlay = bottomOverlay,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (canNavigate) {
                            Button(
                                onClick = {
                                    haptics.click()
                                    NavigationIntents.openLocation(
                                        context = context,
                                        latitude = resolvedNavTarget?.latitude,
                                        longitude = resolvedNavTarget?.longitude,
                                        label = resolvedNavLabel,
                                        query = navigationLabel,
                                    )
                                },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Directions,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Navigate")
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                haptics.click()
                                showInteractivePopup = false
                            },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Close")
                        }
                    }
                }
            }
        }
    }

    if (showLocationsSheet && effectiveLocations.isNotEmpty()) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(
            onDismissRequest = { showLocationsSheet = false },
            sheetState = sheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = popupTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${effectiveLocations.size} locations on map",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            haptics.click()
                            showLocationsSheet = false
                            showInteractivePopup = true
                        },
                    ) {
                        Text("Full Map")
                    }
                }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(effectiveLocations, key = { it.id }) { pin ->
                        val isSelected = pin.id == internalSelectedId
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.large)
                                .clickable {
                                    haptics.click()
                                    internalSelectedId = pin.id
                                    onLocationSelected?.invoke(pin)
                                    showLocationsSheet = false
                                },
                        ) {
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                leadingContent = {
                                    Icon(
                                        imageVector = Icons.Rounded.LocationOn,
                                        contentDescription = null,
                                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                },
                                headlineContent = {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = pin.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        pin.badge?.takeIf { it.isNotBlank() }?.let { badge ->
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                            ) {
                                                Text(
                                                    text = badge,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                },
                                supportingContent = {
                                    val sub = listOfNotNull(
                                        pin.address?.takeIf { it.isNotBlank() },
                                        pin.detail?.takeIf { it.isNotBlank() },
                                    ).joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                },
                                trailingContent = {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clean floating Material 3 Expressive drive-status pill integrated inside the bottom edge
 * of the Overview map, displaying gear/charging state, speed or "Parked", and destination ETA.
 */
@Composable
fun OverviewDriveWave(
    status: VehicleStatus?,
    navigation: LiveNavigationState?,
    units: UnitPreferences,
    modifier: Modifier = Modifier,
) {
    val tokens = OdometrixTheme.tokens
    val gear = TelemetryLabelFormatter.formatGearShort(status?.effectiveGear)
    val inReverse = gear == "R"
    val isDriving = status?.isDriving == true
    val isPlugged = status?.isPluggedIn == true
    val isCharging = status?.isCharging == true
    val speedParts = UnitConverter.formatSpeedParts(status?.effectiveSpeedMph, units)
    val remainingMin = status?.timeToEndOfChargeMin?.toInt()?.takeIf { it > 0 }
    val etaFormatted = remember(navigation?.destinationEta) {
        val raw = navigation?.destinationEta?.trim().orEmpty()
        if (raw.isEmpty()) null else runCatching {
            val instant = java.time.OffsetDateTime.parse(raw).toInstant()
            java.time.format.DateTimeFormatter.ofPattern("h:mm a")
                .withZone(java.time.ZoneId.systemDefault())
                .format(instant)
        }.getOrElse { raw.takeLast(8).take(5) }
    }
    val destName = navigation?.route?.stops?.lastOrNull()?.name?.takeIf { it.isNotBlank() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 4.dp,
            shadowElevation = 4.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    isDriving -> {
                        Surface(
                            shape = CircleShape,
                            color = if (inReverse) {
                                tokens.statusWarning.copy(alpha = 0.2f)
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                        ) {
                            Text(
                                text = gear,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = if (inReverse) tokens.statusWarning else MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = speedParts.value,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = speedParts.unit,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 2.dp),
                            )
                        }
                    }
                    isCharging -> {
                        Icon(
                            Icons.Rounded.Bolt,
                            contentDescription = "Charging",
                            tint = tokens.statusPositive,
                            modifier = Modifier.size(16.dp),
                        )
                        val powerLabel = status.chargePowerKw?.takeIf { it > 0.1 }?.let { UnitConverter.formatPower(it) }
                        val remLabel = remainingMin?.let { mins ->
                            if (mins >= 60) "${mins / 60}h ${mins % 60}m left" else "${mins}m left"
                        }
                        Text(
                            text = listOfNotNull("Charging", powerLabel, remLabel).joinToString(" · "),
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                    }
                    isPlugged -> {
                        Icon(
                            Icons.Rounded.Power,
                            contentDescription = "Plugged in",
                            tint = tokens.statusInfo,
                            modifier = Modifier.size(16.dp),
                        )
                        val statusText = status.chargerState?.humanizeTelemetry("Plugged In")
                            ?: "Plugged In"
                        Text(
                            text = if (statusText.equals("Plugged In", ignoreCase = true)) {
                                "Plugged in · Parked"
                            } else {
                                "Plugged in · $statusText"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Text(
                            text = "Parked",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                if (navigation?.active == true && etaFormatted != null) {
                    val destStop = navigation.route?.stops?.lastOrNull()
                    val navContext = LocalContext.current
                    Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(enabled = destStop != null || destName != null) {
                                NavigationIntents.openLocation(
                                    context = navContext,
                                    latitude = destStop?.latitude,
                                    longitude = destStop?.longitude,
                                    label = destName,
                                    query = destName,
                                )
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = if (destName != null) "ETA $etaFormatted · $destName" else "ETA $etaFormatted",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (destStop != null || destName != null) {
                            Icon(
                                imageVector = Icons.Rounded.Directions,
                                contentDescription = "Open destination in navigation app",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                } else {
                    val loc = status?.resolvedLocation
                    val locLat = loc?.resolvedLat
                    val locLng = loc?.resolvedLng
                    if (locLat != null && locLng != null && (locLat != 0.0 || locLng != 0.0)) {
                        val navContext = LocalContext.current
                        Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    NavigationIntents.openLocation(
                                        context = navContext,
                                        latitude = locLat,
                                        longitude = locLng,
                                        label = "Vehicle Location",
                                    )
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Directions,
                                contentDescription = "Navigate to vehicle",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "Navigate",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}
