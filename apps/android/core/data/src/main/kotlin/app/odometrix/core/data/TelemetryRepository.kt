package app.odometrix.core.data

import app.odometrix.core.data.cache.OfflineSnapshotDao
import app.odometrix.core.data.cache.OfflineSnapshotEntity
import app.odometrix.core.data.cache.RiviamigoOfflineDatabase
import app.odometrix.core.model.BatteryHealthResponse
import app.odometrix.core.model.BundledCatalogs
import app.odometrix.core.model.ChargeCurvePoint
import app.odometrix.core.model.ChargingSummaryResponse
import app.odometrix.core.model.DashboardOverviewResponse
import app.odometrix.core.model.DashboardRecord
import app.odometrix.core.model.EfficiencyByModePoint
import app.odometrix.core.model.EfficiencySummaryResponse
import app.odometrix.core.model.IdleDrainResponse
import app.odometrix.core.model.MetricBatchItem
import app.odometrix.core.model.MetricsBatchRequest
import app.odometrix.core.model.OverviewLiveTile
import app.odometrix.core.model.OwnershipResponse
import app.odometrix.core.model.PaginatedChargingResponse
import app.odometrix.core.model.PaginatedTripsResponse
import app.odometrix.core.model.ParkedEnergyResponse
import app.odometrix.core.model.TripDetailResponse
import app.odometrix.core.model.TripsMapResponse
import app.odometrix.core.model.VehicleHealthResponse
import app.odometrix.core.model.VehicleStatus
import app.odometrix.core.network.AuthSessionStore
import app.odometrix.core.network.OdometrixApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.InternalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

@OptIn(InternalSerializationApi::class)
@Serializable
data class CachedChartSample(
    val x: Double,
    val y: Double? = null,
    val label: String? = null,
    val estimated: Boolean = false,
)

@OptIn(InternalSerializationApi::class)
@Serializable
data class CachedChartSeriesPayload(
    val chartSlug: String,
    val unit: String,
    val isBar: Boolean = false,
    val samples: List<CachedChartSample> = emptyList(),
)

data class TimeframeBounds(
    val preset: String = "30d",
    val fromIso: String? = null,
    val toIso: String? = null,
    val lifetime: Boolean = false,
) {
    val resolvedFromIso: String?
        get() = if (lifetime) null else fromIso ?: fromPreset(preset).fromIso

    val resolvedToIso: String?
        get() = if (lifetime) null else toIso ?: fromPreset(preset).toIso

    companion object {
        fun fromPreset(preset: String, now: Instant = Instant.now()): TimeframeBounds {
            val normalized = preset.trim().lowercase()
            if (normalized == "lifetime") {
                return TimeframeBounds(
                    preset = "lifetime",
                    fromIso = null,
                    toIso = null,
                    lifetime = true,
                )
            }
            val end = now.truncatedTo(ChronoUnit.MINUTES)
            val start = when (normalized) {
                "24h" -> end.minus(24, ChronoUnit.HOURS)
                "7d" -> end.minus(7, ChronoUnit.DAYS)
                "30d" -> end.minus(30, ChronoUnit.DAYS)
                "90d" -> end.minus(90, ChronoUnit.DAYS)
                "1y" -> end.minus(365, ChronoUnit.DAYS)
                else -> end.minus(30, ChronoUnit.DAYS)
            }
            return TimeframeBounds(
                preset = normalized,
                fromIso = start.toString(),
                toIso = end.toString(),
                lifetime = false,
            )
        }
    }
}

/**
 * Offline-first, Stale-While-Revalidate (SWR) telemetry repository.
 *
 * Maintains a fast in-memory cache keyed by `(userId, cacheKey)` with a 45-second freshness
 * threshold backed by Room [OfflineSnapshotDao] for offline resilience. Returning to a recently
 * visited tab returns cached data synchronously/instantly with zero network round-trip; stale
 * entries revalidate silently while exposing [isBackgroundSyncing] for the top bar indicator.
 */
class TelemetryRepository(
    val api: OdometrixApiClient,
    private val sessionStore: AuthSessionStore,
    private val snapshotDao: OfflineSnapshotDao,
    private val json: Json,
) {
    private data class MemoryEntry(
        val value: Any,
        val cachedAtMs: Long,
    )

    private val memoryCache = ConcurrentHashMap<String, MemoryEntry>()
    private val activeSyncCount = AtomicInteger(0)
    private val _isBackgroundSyncing = MutableStateFlow(false)
    val isBackgroundSyncing: StateFlow<Boolean> = _isBackgroundSyncing.asStateFlow()

    companion object {
        const val FRESHNESS_MS: Long = 45_000L
    }

    private fun currentUserId(): String = sessionStore.state.value.userId ?: "anonymous"

    private fun scopedKey(cacheKey: String): String = "${currentUserId()}::$cacheKey"

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> peekCached(cacheKey: String): T? =
        memoryCache[scopedKey(cacheKey)]?.value as? T

    fun isFresh(cacheKey: String, maxAgeMs: Long = FRESHNESS_MS): Boolean {
        val entry = memoryCache[scopedKey(cacheKey)] ?: return false
        return System.currentTimeMillis() - entry.cachedAtMs <= maxAgeMs
    }

    fun invalidate(cacheKeyPrefix: String? = null) {
        if (cacheKeyPrefix == null) {
            memoryCache.clear()
        } else {
            val prefix = scopedKey(cacheKeyPrefix)
            memoryCache.keys.removeIf { it.startsWith(prefix) }
        }
    }

    private inline fun <T> trackSync(block: () -> T): T {
        if (activeSyncCount.incrementAndGet() > 0) {
            _isBackgroundSyncing.value = true
        }
        return try {
            block()
        } finally {
            if (activeSyncCount.decrementAndGet() <= 0) {
                activeSyncCount.set(0)
                _isBackgroundSyncing.value = false
            }
        }
    }

    private suspend inline fun <reified T : Any> fetchWithOfflineCache(
        cacheKey: String,
        forceRefresh: Boolean = false,
        crossinline remote: suspend () -> T,
    ): Result<T> {
        val uid = currentUserId()
        val memKey = "$uid::$cacheKey"
        val existing = memoryCache[memKey]
        if (!forceRefresh && existing != null && System.currentTimeMillis() - existing.cachedAtMs <= FRESHNESS_MS) {
            @Suppress("UNCHECKED_CAST")
            return Result.success(existing.value as T)
        }
        return trackSync {
            runCatching {
                val value = remote()
                val now = System.currentTimeMillis()
                memoryCache[memKey] = MemoryEntry(value, now)
                runCatching {
                    snapshotDao.put(
                        OfflineSnapshotEntity(
                            userId = uid,
                            cacheKey = cacheKey,
                            payloadJson = json.encodeToString(value),
                            cachedAtEpochMs = now,
                        ),
                    )
                }
                value
            }.recoverCatching { err ->
                if (existing != null) {
                    @Suppress("UNCHECKED_CAST")
                    return@recoverCatching existing.value as T
                }
                val cached = snapshotDao.get(uid, cacheKey)
                if (cached != null && System.currentTimeMillis() - cached.cachedAtEpochMs <= RiviamigoOfflineDatabase.OFFLINE_TTL_MS) {
                    val decoded = json.decodeFromString<T>(cached.payloadJson)
                    memoryCache[memKey] = MemoryEntry(decoded, cached.cachedAtEpochMs)
                    decoded
                } else {
                    throw err
                }
            }
        }
    }

    suspend fun getDashboardBySlug(slug: String, forceRefresh: Boolean = false): DashboardRecord =
        fetchWithOfflineCache("dashboard:$slug", forceRefresh = forceRefresh) { api.getDashboardBySlug(slug) }
            .getOrElse { BundledCatalogs.defaultDashboardForSlug(slug) }

    suspend fun getOverview(vehicleId: String, forceRefresh: Boolean = false): Result<DashboardOverviewResponse> =
        fetchWithOfflineCache("overview:$vehicleId", forceRefresh = forceRefresh) { api.getDashboardOverview(vehicleId) }

    suspend fun getBatteryHealth(vehicleId: String, tf: TimeframeBounds, forceRefresh: Boolean = false): Result<BatteryHealthResponse> =
        fetchWithOfflineCache("battery_health:$vehicleId:${tf.preset}", forceRefresh = forceRefresh) {
            api.getBatteryHealth(vehicleId, tf.resolvedFromIso, tf.resolvedToIso, tf.lifetime.takeIf { it })
        }

    suspend fun getChargingSummary(vehicleId: String, tf: TimeframeBounds, forceRefresh: Boolean = false): Result<ChargingSummaryResponse> =
        fetchWithOfflineCache("charging_summary:$vehicleId:${tf.preset}", forceRefresh = forceRefresh) {
            api.getChargingSummary(vehicleId, tf.resolvedFromIso, tf.resolvedToIso, tf.lifetime.takeIf { it })
        }

    suspend fun getEfficiencySummary(
        vehicleId: String,
        tf: TimeframeBounds,
        tagIds: List<String> = emptyList(),
        tagMatch: String = "all",
        untagged: Boolean = false,
        forceRefresh: Boolean = false,
    ): Result<EfficiencySummaryResponse> =
        fetchWithOfflineCache("eff_summary:$vehicleId:${tf.preset}:${tagIds.joinToString(",")}:$untagged", forceRefresh = forceRefresh) {
            api.getEfficiencySummary(
                vehicleId = vehicleId,
                from = tf.resolvedFromIso,
                to = tf.resolvedToIso,
                lifetime = tf.lifetime.takeIf { it },
                tagIds = tagIds.takeIf { it.isNotEmpty() },
                tagMatch = tagMatch.takeIf { tagIds.isNotEmpty() },
                untagged = untagged.takeIf { it },
            )
        }

    suspend fun listTrips(
        vehicleId: String,
        tf: TimeframeBounds,
        page: Int = 1,
        perPage: Int = 50,
        search: String? = null,
        tagIds: List<String> = emptyList(),
        tagMatch: String = "all",
        untagged: Boolean = false,
        forceRefresh: Boolean = false,
    ): Result<PaginatedTripsResponse> =
        fetchWithOfflineCache("trips:$vehicleId:${tf.preset}:$page:${search.orEmpty()}:${tagIds.joinToString(",")}:$untagged", forceRefresh = forceRefresh) {
            api.listTrips(
                vehicleId = vehicleId,
                from = tf.resolvedFromIso,
                to = tf.resolvedToIso,
                lifetime = tf.lifetime.takeIf { it },
                page = page,
                perPage = perPage,
                search = search,
                tagIds = tagIds.takeIf { it.isNotEmpty() },
                tagMatch = tagMatch.takeIf { tagIds.isNotEmpty() },
                untagged = untagged.takeIf { it },
            )
        }

    suspend fun listChargeSessions(
        vehicleId: String,
        tf: TimeframeBounds,
        page: Int = 1,
        perPage: Int = 50,
        sessionDayLocal: String? = null,
        forceRefresh: Boolean = false,
    ): Result<PaginatedChargingResponse> =
        fetchWithOfflineCache("charging_sessions:$vehicleId:${tf.preset}:$page:${sessionDayLocal.orEmpty()}", forceRefresh = forceRefresh) {
            api.listChargeSessions(
                vehicleId = vehicleId,
                from = tf.resolvedFromIso,
                to = tf.resolvedToIso,
                lifetime = tf.lifetime.takeIf { it },
                page = page,
                perPage = perPage,
                sessionDayLocal = sessionDayLocal,
            )
        }

    suspend fun getVehicleHealth(vehicleId: String, forceRefresh: Boolean = false): Result<VehicleHealthResponse> =
        fetchWithOfflineCache("health:$vehicleId", forceRefresh = forceRefresh) { api.getVehicleHealth(vehicleId) }

    suspend fun getOwnership(vehicleId: String, forceRefresh: Boolean = false): Result<OwnershipResponse> =
        fetchWithOfflineCache("ownership:$vehicleId", forceRefresh = forceRefresh) { api.getOwnership(vehicleId) }

    suspend fun getIdleDrain(
        vehicleId: String,
        tf: TimeframeBounds,
        includeExcluded: Boolean = false,
        forceRefresh: Boolean = false,
    ): Result<IdleDrainResponse> =
        fetchWithOfflineCache("idle_drain:$vehicleId:${tf.preset}:$includeExcluded", forceRefresh = forceRefresh) {
            api.getIdleDrain(vehicleId, tf.resolvedFromIso, tf.resolvedToIso, tf.lifetime.takeIf { it }, includeExcluded)
        }

    suspend fun getParkedEnergy(vehicleId: String, tf: TimeframeBounds, forceRefresh: Boolean = false): Result<ParkedEnergyResponse> =
        fetchWithOfflineCache("parked_energy:$vehicleId:${tf.preset}", forceRefresh = forceRefresh) {
            api.getParkedEnergy(vehicleId, tf.resolvedFromIso, tf.resolvedToIso)
        }

    suspend fun getMetricsBatch(
        vehicleId: String,
        tf: TimeframeBounds,
        forceRefresh: Boolean = false,
    ): Result<Map<String, Double?>> =
        fetchWithOfflineCache("metrics_batch:$vehicleId:${tf.preset}", forceRefresh = forceRefresh) {
            api.fetchMetricsBatch(
                MetricsBatchRequest(
                    vehicleId = vehicleId,
                    metrics = listOf(
                        MetricBatchItem("total_miles", includeLatest = true, includeSeries = false),
                        MetricBatchItem("trip_miles", includeLatest = true, includeSeries = false),
                        MetricBatchItem("total_trips", includeLatest = true, includeSeries = false),
                        MetricBatchItem("avg_efficiency", includeLatest = true, includeSeries = false),
                        MetricBatchItem("avg_gross_efficiency", includeLatest = true, includeSeries = false),
                        MetricBatchItem("avg_outside_temp_c", includeLatest = true, includeSeries = false),
                        MetricBatchItem("avg_trip_duration", includeLatest = true, includeSeries = false),
                    ),
                    from = tf.resolvedFromIso,
                    to = tf.resolvedToIso,
                    lifetime = tf.lifetime.takeIf { it },
                ),
            ).values.associate { it.metric to it.value }
        }

    suspend fun getEfficiencyByMode(
        vehicleId: String,
        tf: TimeframeBounds,
        forceRefresh: Boolean = false,
    ): Result<List<EfficiencyByModePoint>> =
        fetchWithOfflineCache("eff_mode:$vehicleId:${tf.preset}", forceRefresh = forceRefresh) {
            api.getEfficiencyByMode(
                vehicleId,
                tf.resolvedFromIso,
                tf.resolvedToIso,
                tf.lifetime.takeIf { it },
            )
        }

    suspend fun getTripsMap(
        vehicleId: String,
        tf: TimeframeBounds,
        forceRefresh: Boolean = false,
    ): Result<TripsMapResponse> =
        fetchWithOfflineCache("trips_map:$vehicleId:${tf.preset}", forceRefresh = forceRefresh) {
            api.getTripsMap(
                vehicleId,
                tf.resolvedFromIso,
                tf.resolvedToIso,
                tf.lifetime.takeIf { it },
            )
        }

    private fun chartCacheKey(chartSlug: String, vehicleId: String, preset: String): String =
        "chart:$chartSlug:$vehicleId:${preset.trim().lowercase().ifBlank { "30d" }}"

    fun peekCachedChart(
        chartSlug: String,
        vehicleId: String,
        preset: String
    ): CachedChartSeriesPayload? =
        peekCached(chartCacheKey(chartSlug, vehicleId, preset))

    fun isChartFresh(chartSlug: String, vehicleId: String, preset: String): Boolean =
        isFresh(chartCacheKey(chartSlug, vehicleId, preset))

    suspend fun putCachedChart(
        chartSlug: String,
        vehicleId: String,
        preset: String,
        payload: CachedChartSeriesPayload,
    ) {
        val uid = currentUserId()
        val key = chartCacheKey(chartSlug, vehicleId, preset)
        val now = System.currentTimeMillis()
        memoryCache["$uid::$key"] = MemoryEntry(payload, now)
        withContext(Dispatchers.IO) {
            runCatching {
                snapshotDao.put(
                    OfflineSnapshotEntity(
                        userId = uid,
                        cacheKey = key,
                        payloadJson = json.encodeToString(payload),
                        cachedAtEpochMs = now,
                    ),
                )
            }
        }
    }

    suspend fun getTripDetailCached(
        tripId: String,
        vehicleId: String,
        forceRefresh: Boolean = false,
    ): Result<TripDetailResponse> =
        fetchWithOfflineCache("trip_detail:$vehicleId:$tripId", forceRefresh = forceRefresh) {
            api.getTripDetail(tripId, vehicleId)
        }

    suspend fun getChargeCurveCached(
        sessionId: String,
        vehicleId: String,
        forceRefresh: Boolean = false,
    ): Result<List<ChargeCurvePoint>> =
        fetchWithOfflineCache("charge_curve:$vehicleId:$sessionId", forceRefresh = forceRefresh) {
            api.getChargeSessionCurve(sessionId, vehicleId)
        }

    private suspend inline fun <reified T : Any> hydrateOneFromDisk(uid: String, cacheKey: String) {
        val memKey = "$uid::$cacheKey"
        if (memoryCache.containsKey(memKey)) return
        val cached = runCatching { snapshotDao.get(uid, cacheKey) }.getOrNull() ?: return
        if (System.currentTimeMillis() - cached.cachedAtEpochMs > RiviamigoOfflineDatabase.OFFLINE_TTL_MS) return
        val decoded = runCatching { json.decodeFromString<T>(cached.payloadJson) }.getOrNull() ?: return
        // Seed with cachedAtMs = 0L so Frame 1 can peek instantly while SWR still refreshes in background.
        memoryCache.putIfAbsent(memKey, MemoryEntry(decoded, 0L))
    }

    /**
     * Pre-hydrates the in-memory cache from Room [OfflineSnapshotDao] on [Dispatchers.IO] during
     * SplashScreen so Vehicle, Battery, Charging, Trips, and default charts render real cached
     * data on Frame 1 with zero skeleton flash, followed by a silent background refresh.
     */
    suspend fun prehydrateDiskCache(vehicleId: String, preset: String) = withContext(Dispatchers.IO) {
        val uid = currentUserId()
        val p = preset.trim().lowercase().ifBlank { "30d" }
        coroutineScope {
            listOf(
                async { hydrateOneFromDisk<DashboardRecord>(uid, "dashboard:dashboard") },
                async { hydrateOneFromDisk<DashboardRecord>(uid, "dashboard:battery") },
                async { hydrateOneFromDisk<DashboardRecord>(uid, "dashboard:charging") },
                async { hydrateOneFromDisk<DashboardRecord>(uid, "dashboard:trips") },
                async { hydrateOneFromDisk<DashboardOverviewResponse>(uid, "overview:$vehicleId") },
                async { hydrateOneFromDisk<BatteryHealthResponse>(uid, "battery_health:$vehicleId:$p") },
                async { hydrateOneFromDisk<ChargingSummaryResponse>(uid, "charging_summary:$vehicleId:$p") },
                async { hydrateOneFromDisk<EfficiencySummaryResponse>(uid, "eff_summary:$vehicleId:$p::false") },
                async { hydrateOneFromDisk<Map<String, Double?>>(uid, "metrics_batch:$vehicleId:$p") },
                async { hydrateOneFromDisk<List<EfficiencyByModePoint>>(uid, "eff_mode:$vehicleId:$p") },
                async { hydrateOneFromDisk<PaginatedChargingResponse>(uid, "charging_sessions:$vehicleId:$p:1:") },
                async { hydrateOneFromDisk<PaginatedTripsResponse>(uid, "trips:$vehicleId:$p:1:::false") },
                async { hydrateOneFromDisk<TripsMapResponse>(uid, "trips_map:$vehicleId:$p") },
                async { hydrateOneFromDisk<IdleDrainResponse>(uid, "idle_drain:$vehicleId:$p:false") },
                async { hydrateOneFromDisk<ParkedEnergyResponse>(uid, "parked_energy:$vehicleId:$p") },
                async {
                    hydrateOneFromDisk<CachedChartSeriesPayload>(
                        uid,
                        "chart:projected-range-mileage:$vehicleId:$p"
                    )
                },
                async {
                    hydrateOneFromDisk<CachedChartSeriesPayload>(
                        uid,
                        "chart:charging-sessions-energy:$vehicleId:$p"
                    )
                },
                async {
                    hydrateOneFromDisk<CachedChartSeriesPayload>(
                        uid,
                        "chart:efficiency-trend:$vehicleId:$p"
                    )
                },
                async {
                    hydrateOneFromDisk<CachedChartSeriesPayload>(
                        uid,
                        "chart:soc-history:$vehicleId:$p"
                    )
                },
            ).awaitAll()
        }
    }

    /**
     * Merges the latest live WebSocket [VehicleStatus] into the persisted `overview:<vehicleId>`
     * snapshot and flushes it to Room on [Dispatchers.IO] when the app enters the background so
     * the next cold start renders the most recent battery %, range, and vehicle state on Frame 1.
     */
    suspend fun persistLiveStatusSnapshot(vehicleId: String, liveStatus: VehicleStatus) =
        withContext(Dispatchers.IO) {
            val uid = currentUserId()
            val cacheKey = "overview:$vehicleId"
            val memKey = "$uid::$cacheKey"
            val now = System.currentTimeMillis()
            val existingOverview = (memoryCache[memKey]?.value as? DashboardOverviewResponse)
                ?: runCatching {
                    snapshotDao.get(uid, cacheKey)?.payloadJson?.let {
                        json.decodeFromString<DashboardOverviewResponse>(it)
                    }
                }.getOrNull()
            val updatedLive = OverviewLiveTile(
                batteryLevel = liveStatus.batteryLevel ?: existingOverview?.live?.batteryLevel,
                distanceToEmptyMi = liveStatus.effectiveRangeMiles
                    ?: existingOverview?.live?.distanceToEmptyMi,
                powerState = liveStatus.powerState ?: existingOverview?.live?.powerState,
                odometerMiles = liveStatus.odometerMiles ?: existingOverview?.live?.odometerMiles,
                outsideTempC = liveStatus.outsideTempC ?: existingOverview?.live?.outsideTempC,
                ts = liveStatus.timestamp ?: existingOverview?.live?.ts,
            )
            val merged =
                (existingOverview ?: DashboardOverviewResponse(vehicleId = vehicleId)).copy(
                    live = updatedLive,
                )
            memoryCache[memKey] = MemoryEntry(merged, now)
            runCatching {
                snapshotDao.put(
                    OfflineSnapshotEntity(
                        userId = uid,
                        cacheKey = cacheKey,
                        payloadJson = json.encodeToString(merged),
                        cachedAtEpochMs = now,
                    ),
                )
        }
    }
}
