package app.riviamigo.core.maps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.Style
import org.maplibre.android.snapshotter.MapSnapshot
import org.maplibre.android.snapshotter.MapSnapshotter
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.tan
import kotlin.time.Duration.Companion.seconds

/**
 * Exact normalized `[0..1]` Web Mercator projection calibrated directly from MapLibre's
 * [MapSnapshot.pixelForLatLng], allowing Compose Canvas overlays (routes, live vehicle pin,
 * synchronized trip-scrub cursor) to align sub-pixel-accurately on top of a cached map bitmap.
 */
data class MapSnapshotProjection(
    val refMercX: Double,
    val refMercY: Double,
    val refNormX: Float,
    val refNormY: Float,
    val normPerMercX: Double,
    val normPerMercY: Double,
) {
    fun project(lat: Double, lng: Double, widthPx: Float, heightPx: Float): Offset {
        val mx = mercatorX(lng)
        val my = mercatorY(lat)
        val nx = (refNormX + (mx - refMercX) * normPerMercX).toFloat()
        val ny = (refNormY + (my - refMercY) * normPerMercY).toFloat()
        return Offset(nx * widthPx, ny * heightPx)
    }

    fun serialize(): String = listOf(
        refMercX,
        refMercY,
        refNormX.toDouble(),
        refNormY.toDouble(),
        normPerMercX,
        normPerMercY,
    ).joinToString(",")

    companion object {
        fun mercatorX(lng: Double): Double = lng

        fun mercatorY(lat: Double): Double {
            val clamped = lat.coerceIn(-85.05112878, 85.05112878)
            val rad = Math.toRadians(clamped)
            return ln(tan(PI / 4.0 + rad / 2.0))
        }

        fun deserialize(raw: String): MapSnapshotProjection? {
            val parts = raw.trim().split(",")
            if (parts.size != 6) return null
            val nums = parts.map { it.toDoubleOrNull() ?: return null }
            return MapSnapshotProjection(
                refMercX = nums[0],
                refMercY = nums[1],
                refNormX = nums[2].toFloat(),
                refNormY = nums[3].toFloat(),
                normPerMercX = nums[4],
                normPerMercY = nums[5],
            )
        }

        fun calibrateFromSnapshot(
            snapshot: MapSnapshot,
            widthDp: Int,
            heightDp: Int,
            lat1: Double,
            lng1: Double,
            lat2: Double,
            lng2: Double,
            centerLat: Double,
            centerLng: Double,
        ): MapSnapshotProjection? {
            val bmpW = snapshot.bitmap.width.toFloat().coerceAtLeast(1f)
            val bmpH = snapshot.bitmap.height.toFloat().coerceAtLeast(1f)
            val pCenter = snapshot.pixelForLatLng(LatLng(centerLat, centerLng))
            val p1 = snapshot.pixelForLatLng(LatLng(lat1, lng1))
            val p2 = snapshot.pixelForLatLng(LatLng(lat2, lng2))

            // Detect whether native pixelForLatLng returned bitmap-space or dp-space coordinates
            // by checking which space places the viewport center closest to 0.5.
            val errBmp = abs(pCenter.x / bmpW - 0.5f) + abs(pCenter.y / bmpH - 0.5f)
            val errDp = abs(pCenter.x / widthDp.toFloat().coerceAtLeast(1f) - 0.5f) +
                    abs(pCenter.y / heightDp.toFloat().coerceAtLeast(1f) - 0.5f)
            val spaceW = if (errDp < errBmp) widthDp.toFloat().coerceAtLeast(1f) else bmpW
            val spaceH = if (errDp < errBmp) heightDp.toFloat().coerceAtLeast(1f) else bmpH

            val mx1 = mercatorX(lng1)
            val my1 = mercatorY(lat1)
            val mx2 = mercatorX(lng2)
            val my2 = mercatorY(lat2)
            val dmx = mx2 - mx1
            val dmy = my2 - my1
            if (abs(dmx) < 1e-9 || abs(dmy) < 1e-9) return null

            val nx1 = p1.x / spaceW
            val ny1 = p1.y / spaceH
            val nx2 = p2.x / spaceW
            val ny2 = p2.y / spaceH

            return MapSnapshotProjection(
                refMercX = mx1,
                refMercY = my1,
                refNormX = nx1,
                refNormY = ny1,
                normPerMercX = (nx2 - nx1) / dmx,
                normPerMercY = (ny2 - ny1) / dmy,
            )
        }
    }
}

data class CachedMapSnapshot(
    val cacheKey: String,
    val imageBitmap: ImageBitmap,
    val projection: MapSnapshotProjection,
)

data class MapSnapshotRequest(
    val styleUrl: String,
    val minLat: Double,
    val maxLat: Double,
    val minLng: Double,
    val maxLng: Double,
    val singlePoint: Boolean,
    val bottomOverlayExtraPad: Boolean,
    val widthDp: Int,
    val heightDp: Int,
    val pixelRatio: Float,
) {
    /** Quantized stable cache key so minor GPS noise or 1dp layout jitter reuses cached snapshots. */
    val cacheKey: String
        get() {
            val qW = ((widthDp + 8) / 16) * 16
            val qH = ((heightDp + 8) / 16) * 16
            val pr = (pixelRatio * 10f).roundToInt()
            return buildString {
                append(styleUrl).append('|')
                append("%.4f".format(minLat)).append(',')
                append("%.4f".format(maxLat)).append(',')
                append("%.4f".format(minLng)).append(',')
                append("%.4f".format(maxLng)).append('|')
                append(singlePoint).append('|')
                append(bottomOverlayExtraPad).append('|')
                append(qW).append('x').append(qH).append('@').append(pr)
            }
        }
}

/**
 * Two-tier (in-memory LRU + persistent cacheDir PNG) off-screen MapLibre snapshot cache.
 *
 * Inline card maps (`interactive = false`) render cached OpenFreeMap vector tiles as pure
 * Compose `ImageBitmap` + zero-allocation vector overlays, completely avoiding `SurfaceView`
 * creation/teardown jank when scrolling maps off-screen and back into view in `LazyColumn`s.
 */
object MapSnapshotCache {
    private const val MAX_MEMORY_ENTRIES = 16
    private const val MAX_DISK_ENTRIES = 32
    private const val DISK_DIR_NAME = "map_snapshots_v1"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val renderMutex = Mutex()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<CachedMapSnapshot?>>()
    private val memoryCache = object : LruCache<String, CachedMapSnapshot>(MAX_MEMORY_ENTRIES) {}

    fun peekMemory(cacheKey: String): CachedMapSnapshot? = memoryCache.get(cacheKey)

    private fun hashKey(key: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }

    private fun cacheDir(context: Context): File =
        File(context.applicationContext.cacheDir, DISK_DIR_NAME).apply { mkdirs() }

    private fun readFromDisk(context: Context, cacheKey: String): CachedMapSnapshot? {
        return runCatching {
            val dir = cacheDir(context)
            val hash = hashKey(cacheKey)
            val png = File(dir, "$hash.png")
            val meta = File(dir, "$hash.meta")
            if (!png.exists() || !meta.exists()) return null
            val projection = MapSnapshotProjection.deserialize(meta.readText()) ?: return null
            val bitmap = BitmapFactory.decodeFile(png.absolutePath) ?: return null
            png.setLastModified(System.currentTimeMillis())
            CachedMapSnapshot(
                cacheKey = cacheKey,
                imageBitmap = bitmap.asImageBitmap(),
                projection = projection,
            )
        }.getOrNull()
    }

    private fun writeToDisk(
        context: Context,
        cacheKey: String,
        bitmap: Bitmap,
        projection: MapSnapshotProjection
    ) {
        scope.launch {
            runCatching {
                val dir = cacheDir(context)
                val hash = hashKey(cacheKey)
                val pngTmp = File(dir, "$hash.png.tmp")
                val png = File(dir, "$hash.png")
                val meta = File(dir, "$hash.meta")
                pngTmp.outputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                pngTmp.renameTo(png)
                meta.writeText(projection.serialize())
                pruneDiskCache(dir)
            }
        }
    }

    private fun pruneDiskCache(dir: File) {
        val pngs = dir.listFiles { f -> f.extension == "png" } ?: return
        if (pngs.size <= MAX_DISK_ENTRIES) return
        pngs.sortedBy { it.lastModified() }
            .take(pngs.size - MAX_DISK_ENTRIES)
            .forEach { old ->
                val base = old.nameWithoutExtension
                old.delete()
                File(dir, "$base.meta").delete()
            }
    }

    suspend fun getOrRender(
        context: Context,
        request: MapSnapshotRequest,
    ): CachedMapSnapshot? {
        val key = request.cacheKey
        memoryCache.get(key)?.let { return it }

        // Check persistent disk cache first (survives cold starts with ~5ms read)
        val fromDisk = withContext(Dispatchers.IO) { readFromDisk(context, key) }
        if (fromDisk != null) {
            memoryCache.put(key, fromDisk)
            return fromDisk
        }

        // Deduplicate concurrent renders for the same viewport
        val newDeferred = CompletableDeferred<CachedMapSnapshot?>()
        val existing = inFlight.putIfAbsent(key, newDeferred)
        if (existing != null) {
            return existing.await()
        }

        // Run render in cache-owned scope so scrolling past a card still lets the snapshot finish & cache
        scope.launch {
            val rendered = try {
                renderSnapshot(context.applicationContext, request, key)
            } catch (_: Throwable) {
                null
            }
            if (rendered != null) {
                memoryCache.put(key, rendered)
            }
            newDeferred.complete(rendered)
            inFlight.remove(key, newDeferred)
        }
        return newDeferred.await()
    }

    private suspend fun renderSnapshot(
        appContext: Context,
        req: MapSnapshotRequest,
        key: String,
    ): CachedMapSnapshot? = renderMutex.withLock {
        val widthDp = req.widthDp.coerceIn(220, 720)
        val heightDp = req.heightDp.coerceIn(140, 480)
        val ratio = req.pixelRatio.coerceIn(1f, 2f)

        val latSpan = max(req.maxLat - req.minLat, 0.002)
        val lngSpan = max(req.maxLng - req.minLng, 0.002)
        val centerLat = (req.minLat + req.maxLat) / 2.0
        val centerLng = (req.minLng + req.maxLng) / 2.0

        val isSinglePoint =
            req.singlePoint || (req.maxLat - req.minLat < 0.0008 && req.maxLng - req.minLng < 0.0008)

        // Pad bounds so polylines have comfortable breathing room inside the card & above any bottom overlay
        val padTopFrac = 0.18
        val padBottomFrac = if (req.bottomOverlayExtraPad) 0.34 else 0.18
        val padHorizFrac = 0.16
        val south = (req.minLat - latSpan * padBottomFrac).coerceIn(-84.5, 84.5)
        val north = (req.maxLat + latSpan * padTopFrac).coerceIn(-84.5, 84.5)
        val west = (req.minLng - lngSpan * padHorizFrac).coerceIn(-179.9, 179.9)
        val east = (req.maxLng + lngSpan * padHorizFrac).coerceIn(-179.9, 179.9)

        // Calibration reference points (always well-separated for numerical precision)
        val refLat1 = if (isSinglePoint) (centerLat - 0.005).coerceIn(-84.5, 84.5) else south
        val refLng1 = if (isSinglePoint) (centerLng - 0.005).coerceIn(-179.9, 179.9) else west
        val refLat2 = if (isSinglePoint) (centerLat + 0.005).coerceIn(-84.5, 84.5) else north
        val refLng2 = if (isSinglePoint) (centerLng + 0.005).coerceIn(-179.9, 179.9) else east

        withContext(Dispatchers.Main.immediate) {
            MapLibre.getInstance(appContext)
            val options = MapSnapshotter.Options(widthDp, heightDp)
                .withPixelRatio(ratio)
                .withStyleBuilder(Style.Builder().fromUri(req.styleUrl))
                .withLogo(false)
                .withAttribution(false)

            if (isSinglePoint) {
                val shiftedCenterLat =
                    if (req.bottomOverlayExtraPad) centerLat - 0.0012 else centerLat
                options.withCameraPosition(
                    CameraPosition.Builder()
                        .target(LatLng(shiftedCenterLat, centerLng))
                        .zoom(14.5)
                        .tilt(0.0)
                        .bearing(0.0)
                        .build(),
                )
            } else {
                val bounds = LatLngBounds.Builder()
                    .include(LatLng(south, west))
                    .include(LatLng(north, east))
                    .build()
                options.withRegion(bounds)
            }

            val snapshotter = MapSnapshotter(appContext, options)
            val resultDeferred = CompletableDeferred<CachedMapSnapshot?>()

            snapshotter.start(
                { snapshot ->
                    val proj = MapSnapshotProjection.calibrateFromSnapshot(
                        snapshot = snapshot,
                        widthDp = widthDp,
                        heightDp = heightDp,
                        lat1 = refLat1,
                        lng1 = refLng1,
                        lat2 = refLat2,
                        lng2 = refLng2,
                        centerLat = centerLat,
                        centerLng = centerLng,
                    )
                    if (proj != null) {
                        val copyBmp = snapshot.bitmap.copy(Bitmap.Config.ARGB_8888, false)
                        writeToDisk(appContext, key, copyBmp, proj)
                        resultDeferred.complete(
                            CachedMapSnapshot(
                                cacheKey = key,
                                imageBitmap = copyBmp.asImageBitmap(),
                                projection = proj,
                            ),
                        )
                    } else {
                        resultDeferred.complete(null)
                    }
                },
                { _ ->
                    resultDeferred.complete(null)
                },
            )

            val awaited = withTimeoutOrNull(8.seconds) { resultDeferred.await() }
            if (awaited == null) {
                runCatching { snapshotter.cancel() }
            }
            awaited
        }
    }
}
