package app.riviamigo.core.data

import app.riviamigo.core.data.cache.OfflineSnapshotDao
import app.riviamigo.core.data.cache.OfflineSnapshotEntity
import app.riviamigo.core.data.cache.RiviamigoOfflineDatabase
import app.riviamigo.core.model.*
import app.riviamigo.core.network.AuthSessionStore
import app.riviamigo.core.network.RiviamigoApiClient
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class TimeframeBounds(
    val preset: String = "30d",
    val fromIso: String? = null,
    val toIso: String? = null,
    val lifetime: Boolean = false,
)

class TelemetryRepository(
    val api: RiviamigoApiClient,
    private val sessionStore: AuthSessionStore,
    private val snapshotDao: OfflineSnapshotDao,
    private val json: Json,
) {
    private fun currentUserId(): String = sessionStore.state.value.userId ?: "anonymous"

    private suspend inline fun <reified T> fetchWithOfflineCache(
        cacheKey: String,
        crossinline remote: suspend () -> T,
    ): Result<T> {
        val uid = currentUserId()
        return runCatching {
            val value = remote()
            runCatching {
                snapshotDao.put(
                    OfflineSnapshotEntity(
                        userId = uid,
                        cacheKey = cacheKey,
                        payloadJson = json.encodeToString(value),
                        cachedAtEpochMs = System.currentTimeMillis(),
                    ),
                )
            }
            value
        }.recoverCatching { err ->
            val cached = snapshotDao.get(uid, cacheKey)
            if (cached != null && System.currentTimeMillis() - cached.cachedAtEpochMs <= RiviamigoOfflineDatabase.OFFLINE_TTL_MS) {
                json.decodeFromString<T>(cached.payloadJson)
            } else {
                throw err
            }
        }
    }

    suspend fun getDashboardBySlug(slug: String): DashboardRecord =
        fetchWithOfflineCache("dashboard:$slug") { api.getDashboardBySlug(slug) }
            .getOrElse { BundledCatalogs.defaultDashboardForSlug(slug) }

    suspend fun getOverview(vehicleId: String): Result<DashboardOverviewResponse> =
        fetchWithOfflineCache("overview:$vehicleId") { api.getDashboardOverview(vehicleId) }

    suspend fun getBatteryHealth(vehicleId: String, tf: TimeframeBounds): Result<BatteryHealthResponse> =
        fetchWithOfflineCache("battery_health:$vehicleId:${tf.preset}") {
            api.getBatteryHealth(vehicleId, tf.fromIso, tf.toIso, tf.lifetime.takeIf { it })
        }

    suspend fun getChargingSummary(vehicleId: String, tf: TimeframeBounds): Result<ChargingSummaryResponse> =
        fetchWithOfflineCache("charging_summary:$vehicleId:${tf.preset}") {
            api.getChargingSummary(vehicleId, tf.fromIso, tf.toIso, tf.lifetime.takeIf { it })
        }

    suspend fun getEfficiencySummary(
        vehicleId: String,
        tf: TimeframeBounds,
        tagIds: List<String> = emptyList(),
        tagMatch: String = "all",
        untagged: Boolean = false,
    ): Result<EfficiencySummaryResponse> =
        fetchWithOfflineCache("eff_summary:$vehicleId:${tf.preset}:${tagIds.joinToString(",")}:$untagged") {
            api.getEfficiencySummary(
                vehicleId = vehicleId,
                from = tf.fromIso,
                to = tf.toIso,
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
    ): Result<PaginatedTripsResponse> =
        fetchWithOfflineCache("trips:$vehicleId:${tf.preset}:$page:${search.orEmpty()}:${tagIds.joinToString(",")}:$untagged") {
            api.listTrips(
                vehicleId = vehicleId,
                from = tf.fromIso,
                to = tf.toIso,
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
    ): Result<PaginatedChargingResponse> =
        fetchWithOfflineCache("charging_sessions:$vehicleId:${tf.preset}:$page:${sessionDayLocal.orEmpty()}") {
            api.listChargeSessions(
                vehicleId = vehicleId,
                from = tf.fromIso,
                to = tf.toIso,
                lifetime = tf.lifetime.takeIf { it },
                page = page,
                perPage = perPage,
                sessionDayLocal = sessionDayLocal,
            )
        }

    suspend fun getVehicleHealth(vehicleId: String): Result<VehicleHealthResponse> =
        fetchWithOfflineCache("health:$vehicleId") { api.getVehicleHealth(vehicleId) }

    suspend fun getOwnership(vehicleId: String): Result<OwnershipResponse> =
        fetchWithOfflineCache("ownership:$vehicleId") { api.getOwnership(vehicleId) }

    suspend fun getIdleDrain(vehicleId: String, tf: TimeframeBounds, includeExcluded: Boolean = false): Result<IdleDrainResponse> =
        fetchWithOfflineCache("idle_drain:$vehicleId:${tf.preset}:$includeExcluded") {
            api.getIdleDrain(vehicleId, tf.fromIso, tf.toIso, tf.lifetime.takeIf { it }, includeExcluded)
        }

    suspend fun getParkedEnergy(vehicleId: String, tf: TimeframeBounds): Result<ParkedEnergyResponse> =
        fetchWithOfflineCache("parked_energy:$vehicleId:${tf.preset}") {
            api.getParkedEnergy(vehicleId, tf.fromIso, tf.toIso)
        }
}
