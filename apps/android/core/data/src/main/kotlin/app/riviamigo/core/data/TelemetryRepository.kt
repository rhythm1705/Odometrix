package app.riviamigo.core.data

import app.riviamigo.core.data.cache.OfflineSnapshotDao
import app.riviamigo.core.data.cache.OfflineSnapshotEntity
import app.riviamigo.core.data.cache.RiviamigoOfflineDatabase
import app.riviamigo.core.model.*
import app.riviamigo.core.network.AuthSessionStore
import app.riviamigo.core.network.RiviamigoApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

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
    val api: RiviamigoApiClient,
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
}
