package app.odometrix.android.widgets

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
import app.odometrix.android.notifications.VehicleLiveUpdateManager
import app.odometrix.android.tile.OdometrixQsTileService
import app.odometrix.core.data.OdometrixSessionRepository
import app.odometrix.core.model.TelemetryLabelFormatter
import app.odometrix.core.model.UnitConverter
import app.odometrix.core.model.UnitPreferences
import app.odometrix.core.model.VehicleStatus
import app.odometrix.core.model.VehicleSummary
import app.odometrix.core.network.OdometrixApiClient
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Periodic & on-demand Hilt [CoroutineWorker] that refreshes vehicle telemetry from Odometrix,
 * reconciles the ongoing live notification via [VehicleLiveUpdateManager], persists a lightweight
 * [VehicleWidgetSnapshot], pushes updates to both Jetpack Glance widgets via [updateAppWidgetState]
 * + [updateAll], and requests a Quick Settings Tile refresh.
 */
@HiltWorker
class WidgetSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val sessionRepo: OdometrixSessionRepository,
    private val api: OdometrixApiClient,
    private val liveUpdateManager: VehicleLiveUpdateManager,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val session = sessionRepo.state.value
        if (!session.hydrated) {
            runCatching { sessionRepo.hydrateAndBootstrap() }
        }
        val activeSession = sessionRepo.state.value
        if (!activeSession.isAuthenticated) {
            liveUpdateManager.cancelLiveUpdate()
            cancelActiveSessionPoll(applicationContext)
            return Result.success()
        }

        val vehicle = activeSession.selectedVehicle ?: activeSession.vehicles.firstOrNull()
            ?: run {
                liveUpdateManager.cancelLiveUpdate()
                cancelActiveSessionPoll(applicationContext)
                return Result.success()
            }
        val units = activeSession.preferences.units

        val rawStatus = runCatching { api.getVehicleStatus(vehicle.id) }.getOrNull()
            ?: return Result.retry()

        // Enrich active charging status with live session power/ETA when available
        val liveCharge = if (rawStatus.isCharging || rawStatus.isPluggedIn) {
            runCatching { api.getLiveChargeSession(vehicle.id) }.getOrNull()
        } else null
        val status = if (liveCharge != null) {
            rawStatus.copy(
                chargePowerKw = liveCharge.resolvedPowerKw ?: rawStatus.chargePowerKw,
                timeToEndOfChargeMin = liveCharge.resolvedTimeRemainingMin ?: rawStatus.timeToEndOfChargeMin,
                batteryLevel = liveCharge.resolvedSocPct ?: rawStatus.batteryLevel,
            )
        } else {
            rawStatus
        }

        // Keep live ongoing notification synchronized even when MainActivity is not running
        liveUpdateManager.syncLiveTelemetry(
            vehicle = vehicle,
            status = status,
            navigation = null,
            units = units,
            forceImmediate = true,
        )

        val recentTrip = runCatching {
            api.listTrips(vehicle.id, perPage = 1).data.firstOrNull()
        }.getOrNull()
        val recentCharges = runCatching {
            api.listChargeSessions(vehicle.id, perPage = 3).resolvedSessions
        }.getOrNull().orEmpty()
        val recentCharge = recentCharges.firstOrNull { (it.resolvedEnergyKwh ?: 0.0) > 0.0 }
            ?: recentCharges.firstOrNull()

        val lastTripText = recentTrip?.let { trip ->
            val dist = UnitConverter.formatDistance(trip.distanceMiles, units)
            "Trip: $dist · ${trip.endLabel}"
        } ?: WidgetSnapshotStore.read(applicationContext).lastTripSummary

        val lastChargeText = if (status.isCharging) {
            val liveEnergy = liveCharge?.resolvedEnergyKwh?.takeIf { it > 0.0 }
            val livePower = status.chargePowerKw?.takeIf { it > 0.0 }
            val location = recentCharge?.displayLocation ?: "Active"
            when {
                liveEnergy != null -> "Charging: ${UnitConverter.formatEnergy(liveEnergy)} · $location"
                livePower != null -> "Charging: ${UnitConverter.formatPower(livePower)} · $location"
                else -> "Charging · $location"
            }
        } else {
            recentCharge?.takeIf { (it.resolvedEnergyKwh ?: 0.0) > 0.0 }?.let { charge ->
                val energy = UnitConverter.formatEnergy(charge.resolvedEnergyKwh, fallback = "—")
                "Charge: $energy · ${charge.displayLocation}"
            } ?: WidgetSnapshotStore.read(applicationContext).lastChargeSummary
        }

        val artworkPath = fetchAndCacheVehicleArtwork(
            context = applicationContext,
            serverBaseUrl = activeSession.activeServer?.baseUrl,
            token = sessionRepo.currentAccessToken(),
            vehicleId = vehicle.id,
        ) ?: WidgetSnapshotStore.read(applicationContext).vehicleArtworkPath

        val snapshot = buildSnapshot(
            vehicle = vehicle,
            status = status,
            units = units,
            lastTripSummary = lastTripText,
            lastChargeSummary = lastChargeText,
            vehicleArtworkPath = artworkPath,
        )

        publishSnapshot(applicationContext, snapshot)

        // While actively charging or driving in background, chain a faster follow-up sync so widgets
        // and live notifications never stall for 15+ minutes; stop immediately once the session ends.
        if (status.isCharging || status.isDriving) {
            scheduleActiveSessionPoll(applicationContext)
        } else {
            cancelActiveSessionPoll(applicationContext)
        }

        return Result.success()
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "riviamigo_widget_periodic_sync"
        private const val ONE_TIME_WORK_NAME = "riviamigo_widget_manual_sync"
        private const val ACTIVE_SESSION_WORK_NAME = "riviamigo_active_session_poll"
        private const val ACTIVE_SESSION_POLL_MINUTES = 2L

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

        fun scheduleActiveSessionPoll(context: Context, delayMinutes: Long = ACTIVE_SESSION_POLL_MINUTES) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<WidgetSyncWorker>()
                .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                ACTIVE_SESSION_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }

        fun cancelActiveSessionPoll(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(ACTIVE_SESSION_WORK_NAME)
        }

        fun buildSnapshot(
            vehicle: VehicleSummary,
            status: VehicleStatus,
            units: UnitPreferences,
            lastTripSummary: String? = null,
            lastChargeSummary: String? = null,
            vehicleArtworkPath: String = "",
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
            val modelName = vehicle.model?.takeIf { it.isNotBlank() } ?: "Rivian"
            val isOnline = status.isOnline == true || status.isCharging || status.isDriving
            val connectionStatus = when {
                isOnline -> "Online"
                status.powerState?.equals("sleep", ignoreCase = true) == true ||
                    status.powerState?.equals("standby", ignoreCase = true) == true -> "Asleep"
                else -> "Offline"
            }
            val lastSeen = status.effectiveTimestamp
                ?.let { UnitConverter.formatHumanTime(it) }
                ?.takeIf { it.isNotBlank() && it != UnitConverter.NO_DATA }
                ?: updatedAt

            val loc = status.resolvedLocation
            val locLabel = when {
                loc?.resolvedLat != null && loc.resolvedLng != null ->
                    "%.4f, %.4f".format(loc.resolvedLat, loc.resolvedLng)
                else -> "Location unavailable"
            }
            val movementState = when {
                status.isDriving -> "Driving"
                status.isCharging -> "Charging"
                else -> "Parked"
            }

            val targetPsi = vehicle.targetTirePressurePsi ?: 48.0
            fun formatTire(psi: Double?): String =
                if (psi != null && psi.isFinite() && psi > 0.0) {
                    val v = if (units.pressureUnit == "kpa") psi * UnitConverter.PSI_TO_KPA else psi
                    "%.0f".format(v)
                } else {
                    "—"
                }
            fun isTireWarn(psi: Double?, rawStatus: String?): Boolean {
                val lowStatus = rawStatus?.lowercase()?.let { "low" in it || "warn" in it || "alert" in it } == true
                val lowVal = psi != null && psi.isFinite() && psi > 0.0 && psi < (targetPsi - 5.0)
                return lowStatus || lowVal
            }

            val openParts = buildList {
                if (status.doorFrontLeftClosed == false) add("FL Door")
                if (status.doorFrontRightClosed == false) add("FR Door")
                if (status.doorRearLeftClosed == false) add("RL Door")
                if (status.doorRearRightClosed == false) add("RR Door")
                if (status.closureFrunkClosed == false) add("Frunk")
                if (status.closureTailgateClosed == false) add("Tailgate")
                if (status.closureLiftgateClosed == false) add("Liftgate")
                if (status.windowFlClosed == false || status.windowFrClosed == false ||
                    status.windowRlClosed == false || status.windowRrClosed == false
                ) {
                    add("Window")
                }
            }
            val openClosuresText = if (openParts.isEmpty()) "All Closed" else "Open: ${openParts.joinToString(", ")}"
            val cabinTempText = UnitConverter.formatTemperature(status.cabinTempC, units)
            val climateText = status.resolvedPreconditioningLabel ?: "Climate off"

            return VehicleWidgetSnapshot(
                vehicleName = vehicle.effectiveName,
                vehicleModel = modelName,
                socPct = soc,
                chargeLimitPct = limit,
                rangeLabel = range,
                statusLabel = statusText,
                connectionStatus = connectionStatus,
                isOnline = isOnline,
                lastSeenLabel = lastSeen,
                isCharging = status.isCharging,
                isLocked = isLocked,
                powerLabel = powerText,
                lastTripSummary = lastTripSummary ?: "No recent trips",
                lastChargeSummary = lastChargeSummary ?: "No recent charges",
                updatedAtLabel = updatedAt,
                locationLabel = locLabel,
                movementState = movementState,
                latitude = loc?.resolvedLat?.toString().orEmpty(),
                longitude = loc?.resolvedLng?.toString().orEmpty(),
                tireFlLabel = formatTire(status.tireFlPsi),
                tireFrLabel = formatTire(status.tireFrPsi),
                tireRlLabel = formatTire(status.tireRlPsi),
                tireRrLabel = formatTire(status.tireRrPsi),
                tireFlWarning = isTireWarn(status.tireFlPsi, status.tireFlStatus),
                tireFrWarning = isTireWarn(status.tireFrPsi, status.tireFrStatus),
                tireRlWarning = isTireWarn(status.tireRlPsi, status.tireRlStatus),
                tireRrWarning = isTireWarn(status.tireRrPsi, status.tireRrStatus),
                tireUnitLabel = if (units.pressureUnit == "kpa") "kPa" else "PSI",
                cabinTempLabel = cabinTempText,
                climateLabel = climateText,
                openClosuresAlert = openClosuresText,
                vehicleArtworkPath = vehicleArtworkPath,
            )
        }

        private fun fetchAndCacheVehicleArtwork(
            context: Context,
            serverBaseUrl: String?,
            token: String?,
            vehicleId: String,
        ): String? = runCatching {
            val base = serverBaseUrl?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return@runCatching null
            val outFile = java.io.File(context.filesDir, "widget_art_${vehicleId}.png")
            // Reuse cached file if younger than 24h.
            if (outFile.exists() && outFile.length() > 0L &&
                System.currentTimeMillis() - outFile.lastModified() < 24L * 3600L * 1000L
            ) {
                return@runCatching outFile.absolutePath
            }
            val url = java.net.URL("$base/v1/vehicles/$vehicleId/image?usage=side")
            val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 8000
                if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
            }
            try {
                if (conn.responseCode != 200) return@runCatching null
                val rawBytes = conn.inputStream.use { it.readBytes() }
                if (rawBytes.isEmpty()) return@runCatching null
                val decoded = android.graphics.BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                    ?: return@runCatching null
                val maxW = 360
                val maxH = 160
                val scale = minOf(maxW.toFloat() / decoded.width.coerceAtLeast(1), maxH.toFloat() / decoded.height.coerceAtLeast(1), 1f)
                val targetW = (decoded.width * scale).roundToInt().coerceAtLeast(1)
                val targetH = (decoded.height * scale).roundToInt().coerceAtLeast(1)
                val scaled = if (scale < 1f) {
                    android.graphics.Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
                } else decoded
                outFile.outputStream().use { fos ->
                    scaled.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, fos)
                }
                if (scaled !== decoded) scaled.recycle()
                decoded.recycle()
                outFile.absolutePath
            } finally {
                conn.disconnect()
            }
        }.getOrNull()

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
                            this[WidgetPrefKeys.VEHICLE_MODEL] = snapshot.vehicleModel
                            this[WidgetPrefKeys.SOC_PCT] = snapshot.socPct
                            this[WidgetPrefKeys.CHARGE_LIMIT_PCT] = snapshot.chargeLimitPct
                            this[WidgetPrefKeys.RANGE_LABEL] = snapshot.rangeLabel
                            this[WidgetPrefKeys.STATUS_LABEL] = snapshot.statusLabel
                            this[WidgetPrefKeys.CONNECTION_STATUS] = snapshot.connectionStatus
                            this[WidgetPrefKeys.IS_ONLINE] = snapshot.isOnline
                            this[WidgetPrefKeys.LAST_SEEN_LABEL] = snapshot.lastSeenLabel
                            this[WidgetPrefKeys.IS_CHARGING] = snapshot.isCharging
                            this[WidgetPrefKeys.LOCK_STATE] = lockInt
                            this[WidgetPrefKeys.POWER_LABEL] = snapshot.powerLabel
                            this[WidgetPrefKeys.LAST_TRIP_SUMMARY] = snapshot.lastTripSummary
                            this[WidgetPrefKeys.LAST_CHARGE_SUMMARY] = snapshot.lastChargeSummary
                            this[WidgetPrefKeys.UPDATED_AT_LABEL] = snapshot.updatedAtLabel
                            this[WidgetPrefKeys.LOCATION_LABEL] = snapshot.locationLabel
                            this[WidgetPrefKeys.MOVEMENT_STATE] = snapshot.movementState
                            this[WidgetPrefKeys.LATITUDE] = snapshot.latitude
                            this[WidgetPrefKeys.LONGITUDE] = snapshot.longitude
                            this[WidgetPrefKeys.TIRE_FL_LABEL] = snapshot.tireFlLabel
                            this[WidgetPrefKeys.TIRE_FR_LABEL] = snapshot.tireFrLabel
                            this[WidgetPrefKeys.TIRE_RL_LABEL] = snapshot.tireRlLabel
                            this[WidgetPrefKeys.TIRE_RR_LABEL] = snapshot.tireRrLabel
                            this[WidgetPrefKeys.TIRE_FL_WARN] = snapshot.tireFlWarning
                            this[WidgetPrefKeys.TIRE_FR_WARN] = snapshot.tireFrWarning
                            this[WidgetPrefKeys.TIRE_RL_WARN] = snapshot.tireRlWarning
                            this[WidgetPrefKeys.TIRE_RR_WARN] = snapshot.tireRrWarning
                            this[WidgetPrefKeys.TIRE_UNIT_LABEL] = snapshot.tireUnitLabel
                            this[WidgetPrefKeys.CABIN_TEMP_LABEL] = snapshot.cabinTempLabel
                            this[WidgetPrefKeys.CLIMATE_LABEL] = snapshot.climateLabel
                            this[WidgetPrefKeys.OPEN_CLOSURES_ALERT] = snapshot.openClosuresAlert
                            this[WidgetPrefKeys.VEHICLE_ARTWORK_PATH] = snapshot.vehicleArtworkPath
                        }
                    }
                }
            }

            suspend fun syncWidget(widget: androidx.glance.appwidget.GlanceAppWidget) {
                runCatching {
                    val ids = manager.getGlanceIds(widget::class.java)
                    if (ids.isNotEmpty()) {
                        writeStateToIds(ids)
                        widget.updateAll(context)
                    }
                }
            }
            syncWidget(OdometrixVehicleStatusWidget())
            syncWidget(OdometrixBatteryActivityWidget())
            syncWidget(OdometrixLiveLocationWidget())
            syncWidget(OdometrixTirePressureWidget())
            syncWidget(OdometrixClosuresStatusWidget())

            runCatching {
                TileService.requestListeningState(
                    context,
                    ComponentName(context, OdometrixQsTileService::class.java),
                )
            }
        }
    }
}
