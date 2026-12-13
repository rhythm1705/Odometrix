package app.riviamigo.android.widgets

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.riviamigo.android.tile.RiviamigoQsTileService
import app.riviamigo.core.data.RiviamigoSessionRepository
import app.riviamigo.core.model.TelemetryLabelFormatter
import app.riviamigo.core.model.UnitConverter
import app.riviamigo.core.model.UnitPreferences
import app.riviamigo.core.model.VehicleStatus
import app.riviamigo.core.model.VehicleSummary
import app.riviamigo.core.network.RiviamigoApiClient
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Periodic & on-demand Hilt [CoroutineWorker] that refreshes vehicle telemetry from Riviamigo,
 * persists a lightweight [VehicleWidgetSnapshot], pushes updates to both Jetpack Glance widgets
 * via [updateAppWidgetState] + [updateAll], and requests a Quick Settings Tile refresh.
 */
@HiltWorker
class WidgetSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val sessionRepo: RiviamigoSessionRepository,
    private val api: RiviamigoApiClient,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val session = sessionRepo.state.value
        if (!session.hydrated) {
            runCatching { sessionRepo.hydrateAndBootstrap() }
        }
        val activeSession = sessionRepo.state.value
        if (!activeSession.isAuthenticated) return Result.success()

        val vehicle = activeSession.selectedVehicle ?: activeSession.vehicles.firstOrNull()
            ?: return Result.success()
        val units = activeSession.preferences.units

        val status = runCatching { api.getVehicleStatus(vehicle.id) }.getOrNull()
            ?: return Result.retry()
        val recentTrip = runCatching {
            api.listTrips(vehicle.id, perPage = 1).data.firstOrNull()
        }.getOrNull()
        val recentCharge = runCatching {
            api.listChargeSessions(vehicle.id, perPage = 1).data.firstOrNull()
        }.getOrNull()

        val lastTripText = recentTrip?.let { trip ->
            val dist = UnitConverter.formatDistance(trip.distanceMiles, units)
            "Trip: $dist · ${trip.endLabel}"
        } ?: WidgetSnapshotStore.read(applicationContext).lastTripSummary

        val lastChargeText = recentCharge?.let { charge ->
            val energy = UnitConverter.formatEnergy(charge.resolvedEnergyKwh)
            "Charge: $energy · ${charge.displayLocation}"
        } ?: WidgetSnapshotStore.read(applicationContext).lastChargeSummary

        val snapshot = buildSnapshot(
            vehicle = vehicle,
            status = status,
            units = units,
            lastTripSummary = lastTripText,
            lastChargeSummary = lastChargeText,
        )

        publishSnapshot(applicationContext, snapshot)
        return Result.success()
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "riviamigo_widget_periodic_sync"
        private const val ONE_TIME_WORK_NAME = "riviamigo_widget_manual_sync"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<WidgetSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun enqueueOneTime(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<WidgetSyncWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                ONE_TIME_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }

        fun buildSnapshot(
            vehicle: VehicleSummary,
            status: VehicleStatus,
            units: UnitPreferences,
            lastTripSummary: String? = null,
            lastChargeSummary: String? = null,
        ): VehicleWidgetSnapshot {
            val soc = (status.batteryLevel ?: -1.0).roundToInt()
            val limit = (status.batteryLimit ?: 80.0).roundToInt().coerceIn(20, 100)
            val range = status.effectiveRangeMiles?.let { UnitConverter.formatDistance(it, units, 0) } ?: "Range unavailable"
            val statusText = when {
                status.isCharging -> "Charging"
                status.isDriving -> "Driving (${TelemetryLabelFormatter.formatGearShort(status.effectiveGear)})"
                status.isPluggedIn -> "Plugged In"
                else -> "Parked"
            }
            val powerText = status.chargePowerKw?.takeIf { it > 0.1 }?.let { UnitConverter.formatPower(it) }.orEmpty()
            val locks = listOfNotNull(
                status.doorFrontLeftLocked,
                status.doorFrontRightLocked,
                status.doorRearLeftLocked,
                status.doorRearRightLocked,
            )
            val isLocked = when {
                status.doorsLocked != null -> status.doorsLocked
                locks.isNotEmpty() -> locks.all { it }
                else -> null
            }
            val updatedAt = LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a"))
            return VehicleWidgetSnapshot(
                vehicleName = vehicle.effectiveName,
                socPct = soc,
                chargeLimitPct = limit,
                rangeLabel = range,
                statusLabel = statusText,
                isCharging = status.isCharging,
                isLocked = isLocked,
                powerLabel = powerText,
                lastTripSummary = lastTripSummary ?: "No recent trips",
                lastChargeSummary = lastChargeSummary ?: "No recent charges",
                updatedAtLabel = updatedAt,
            )
        }

        suspend fun publishSnapshot(context: Context, snapshot: VehicleWidgetSnapshot) {
            WidgetSnapshotStore.save(context, snapshot)
            val manager = GlanceAppWidgetManager(context)
            val lockInt = when (snapshot.isLocked) {
                true -> 1
                false -> 0
                null -> -1
            }

            suspend fun writeStateToIds(glanceIds: List<androidx.glance.GlanceId>) {
                glanceIds.forEach { glanceId ->
                    updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
                        prefs.toMutablePreferences().apply {
                            this[WidgetPrefKeys.VEHICLE_NAME] = snapshot.vehicleName
                            this[WidgetPrefKeys.SOC_PCT] = snapshot.socPct
                            this[WidgetPrefKeys.CHARGE_LIMIT_PCT] = snapshot.chargeLimitPct
                            this[WidgetPrefKeys.RANGE_LABEL] = snapshot.rangeLabel
                            this[WidgetPrefKeys.STATUS_LABEL] = snapshot.statusLabel
                            this[WidgetPrefKeys.IS_CHARGING] = snapshot.isCharging
                            this[WidgetPrefKeys.LOCK_STATE] = lockInt
                            this[WidgetPrefKeys.POWER_LABEL] = snapshot.powerLabel
                            this[WidgetPrefKeys.LAST_TRIP_SUMMARY] = snapshot.lastTripSummary
                            this[WidgetPrefKeys.LAST_CHARGE_SUMMARY] = snapshot.lastChargeSummary
                            this[WidgetPrefKeys.UPDATED_AT_LABEL] = snapshot.updatedAtLabel
                        }
                    }
                }
            }

            runCatching {
                val compactIds = manager.getGlanceIds(RiviamigoVehicleStatusWidget::class.java)
                if (compactIds.isNotEmpty()) {
                    writeStateToIds(compactIds)
                    RiviamigoVehicleStatusWidget().updateAll(context)
                }
                val wideIds = manager.getGlanceIds(RiviamigoBatteryActivityWidget::class.java)
                if (wideIds.isNotEmpty()) {
                    writeStateToIds(wideIds)
                    RiviamigoBatteryActivityWidget().updateAll(context)
                }
            }

            runCatching {
                TileService.requestListeningState(
                    context,
                    ComponentName(context, RiviamigoQsTileService::class.java),
                )
            }
        }
    }
}
