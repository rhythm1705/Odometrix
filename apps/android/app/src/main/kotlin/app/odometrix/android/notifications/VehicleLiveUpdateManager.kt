package app.odometrix.android.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.odometrix.android.MainActivity
import app.odometrix.android.R
import app.odometrix.android.wear.WearAuthSyncManager
import app.odometrix.core.model.LiveNavigationState
import app.odometrix.core.model.WearLiveActivityPayload
import app.odometrix.core.model.TelemetryLabelFormatter
import app.odometrix.core.model.UnitConverter
import app.odometrix.core.model.UnitPreferences
import app.odometrix.core.model.VehicleStatus
import app.odometrix.core.model.VehicleSummary
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Manages Android 16/17 Live Update notifications (`Notification.ProgressStyle` with
 * `setRequestPromotedOngoing(true)` and `setShortCriticalText`) for active charging sessions
 * and active drives/navigation, with graceful `NotificationCompat` fallback on API 29-35.
 */
@Singleton
class VehicleLiveUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val wearAuthSyncManager: WearAuthSyncManager,
) {
    private val notificationManager: NotificationManager =
        context.getSystemService(NotificationManager::class.java)

    @Volatile
    private var dismissedSessionKey: String? = null

    private val coalescer = LiveUpdateCoalescer()
    private val syncLock = Any()

    init {
        ensureChannel()
        LiveUpdateDismissBridge.onDismissed = ::markDismissed
    }

    fun ensureChannel() {
        val existing = notificationManager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Live Charging & Drive Updates",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Live progress chips for active Rivian charging sessions and drives"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun canPostPromotedNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            notificationManager.canPostPromotedNotifications()
        } else {
            false
        }
    }

    fun markDismissed(sessionKey: String) {
        dismissedSessionKey = sessionKey
    }

    /**
     * Reconciles current live vehicle telemetry with the active Live Update notification.
     * Shows a Charging Live Update when actively charging, a Drive Live Update when actively
     * driving, or unconditionally cancels when parked/idle (including after process restart).
     */
    @SuppressLint("MissingPermission")
    fun syncLiveTelemetry(
        vehicle: VehicleSummary?,
        status: VehicleStatus?,
        navigation: LiveNavigationState?,
        units: UnitPreferences,
        forceImmediate: Boolean = false,
    ) {
        if (vehicle == null || status == null) {
            cancelLiveUpdate()
            return
        }

        val isCharging = status.isCharging
        val isActiveDrive = status.isDriving

        val modeKey = when {
            isCharging -> "charge:${vehicle.id}"
            isActiveDrive -> "drive:${vehicle.id}"
            else -> null
        }

        if (modeKey == null) {
            synchronized(syncLock) {
                dismissedSessionKey = null
                coalescer.evaluate(modeKey = null, signature = null, nowMs = System.currentTimeMillis())
            }
            cancelLiveUpdate()
            return
        }

        if (!canPostNotifications()) return
        if (dismissedSessionKey == modeKey) return

        val signature = buildString {
            append(modeKey).append('|')
            append(status.batteryLevel?.roundToInt()).append('|')
            append(status.batteryLimit?.roundToInt()).append('|')
            append(status.chargePowerKw?.let { (it * 2.0).roundToInt() }).append('|')
            append(status.timeToEndOfChargeMin?.roundToInt()).append('|')
            append(status.effectiveRangeMiles?.roundToInt()).append('|')
            append(status.effectiveGear).append('|')
            append(status.effectiveSpeedMph?.roundToInt()).append('|')
            append(navigation?.destinationEta).append('|')
            append(units.hashCode())
        }

        val action = synchronized(syncLock) {
            coalescer.evaluate(
                modeKey = modeKey,
                signature = signature,
                nowMs = System.currentTimeMillis(),
                forceImmediate = forceImmediate,
            )
        }
        if (action != LiveUpdateAction.POST) return

        ensureChannel()
        val notification = if (isCharging) {
            buildChargingNotification(vehicle, status, units, modeKey)
        } else {
            buildDriveNotification(vehicle, status, navigation, units, modeKey)
        }

        notificationManager.notify(LIVE_NOTIFICATION_ID, notification)

        // Sync native watch Live Activity so tapping it on Pixel Watch opens the watch app directly.
        val socPct = status.batteryLevel?.roundToInt()?.coerceIn(0, 100)
        wearAuthSyncManager.pushLiveActivity(
            WearLiveActivityPayload(
                active = true,
                mode = if (isCharging) "charging" else "driving",
                title = if (isCharging) "Charging ${vehicle.effectiveName}" else "Driving ${vehicle.effectiveName}",
                subtitle = buildList {
                    socPct?.let { add("$it%") }
                    status.effectiveRangeMiles?.let { add(UnitConverter.formatDistance(it, units, 0)) }
                    if (isCharging) status.chargePowerKw?.takeIf { it > 0.1 }?.let { add("${"%.1f".format(it)} kW") }
                }.joinToString(" · "),
                progressPct = if (isCharging) socPct else null,
                vehicleId = vehicle.id,
            ),
        )
    }

    fun cancelLiveUpdate() {
        synchronized(syncLock) {
            coalescer.reset()
        }
        notificationManager.cancel(LIVE_NOTIFICATION_ID)
        wearAuthSyncManager.pushLiveActivity(WearLiveActivityPayload(active = false))
    }

    private fun buildChargingNotification(
        vehicle: VehicleSummary,
        status: VehicleStatus,
        units: UnitPreferences,
        sessionKey: String,
    ): Notification {
        val socInt = (status.batteryLevel ?: 0.0).roundToInt().coerceIn(0, 100)
        val limitInt = (status.batteryLimit ?: 80.0).roundToInt().coerceIn(20, 100)
        val powerKw = status.chargePowerKw?.takeIf { it > 0.1 }
        val powerText = powerKw?.let {
            if (it >= 10.0) "${it.roundToInt()} kW" else "${"%.1f".format(it)} kW"
        }
        val remainingMin = status.timeToEndOfChargeMin?.toInt()?.takeIf { it > 0 }
        val rangeText = status.effectiveRangeMiles?.let { UnitConverter.formatDistance(it, units, 0) }
        val etaMillis = remainingMin?.let { System.currentTimeMillis() + it * 60_000L }

        val title = "Charging ${vehicle.effectiveName} · $socInt%"
        val body = buildList {
            if (powerText != null) add(powerText)
            add("Target $limitInt%")
            if (rangeText != null) add(rangeText)
            if (remainingMin != null) {
                add(if (remainingMin >= 60) "${remainingMin / 60}h ${remainingMin % 60}m left" else "${remainingMin}m left")
            }
        }.joinToString(" · ")

        val shortChip = if (powerText != null) "$socInt% · ${powerText.replace(" ", "")}" else "$socInt%"
        val contentIntent = launchDeepLinkPendingIntent("riviamigo://nav/charging", REQUEST_CODE_CHARGING)
        val dismissIntent = dismissPendingIntent(sessionKey)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            val activeSegLen = limitInt.coerceAtLeast(1)
            val reserveSegLen = (100 - activeSegLen).coerceAtLeast(0)
            val style = Notification.ProgressStyle()
                .setProgress(socInt)
                .setProgressTrackerIcon(Icon.createWithResource(context, R.drawable.ic_stat_odometrix_bolt))
                .addProgressSegment(
                    Notification.ProgressStyle.Segment(activeSegLen)
                        .setColor(COLOR_CHARGE_ACTIVE),
                )
            if (reserveSegLen > 0) {
                style.addProgressSegment(
                    Notification.ProgressStyle.Segment(reserveSegLen)
                        .setColor(COLOR_CHARGE_RESERVE),
                )
            }
            if (limitInt in 1..99) {
                style.addProgressPoint(
                    Notification.ProgressStyle.Point(limitInt)
                        .setColor(COLOR_TARGET_LIMIT),
                )
            }

            val builder = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_odometrix_bolt)
                .setContentTitle(title)
                .setContentText(body)
                .setSubText("Charging")
                .setContentIntent(contentIntent)
                .setDeleteIntent(dismissIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setColor(COLOR_CHARGE_ACTIVE)
                .setStyle(style)
                .setShortCriticalText(shortChip)
                .setRequestPromotedOngoing(true)
                .setLocalOnly(true)

            if (etaMillis != null) {
                builder
                    .setWhen(etaMillis)
                    .setShowWhen(true)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
            }
            return builder.build()
        }

        // Graceful fallback on API 29-35
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_odometrix_bolt)
            .setContentTitle(title)
            .setContentText(body)
            .setColor(COLOR_CHARGE_ACTIVE)
            .setContentIntent(contentIntent)
            .setDeleteIntent(dismissIntent)
            .setLocalOnly(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, socInt, false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    private fun buildDriveNotification(
        vehicle: VehicleSummary,
        status: VehicleStatus,
        navigation: LiveNavigationState?,
        units: UnitPreferences,
        sessionKey: String,
    ): Notification {
        val gearShort = TelemetryLabelFormatter.formatGearShort(status.effectiveGear)
        val speedParts = UnitConverter.formatSpeedParts(status.effectiveSpeedMph, units)
        val socInt = (status.batteryLevel ?: 0.0).roundToInt().coerceIn(0, 100)
        val destName = navigation?.route?.stops?.lastOrNull()?.name?.takeIf { it.isNotBlank() }
        val etaMillis = navigation?.destinationEta?.let { raw ->
            runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }.getOrNull()
        }
        val etaLabel = navigation?.destinationEta?.let { raw ->
            runCatching {
                val instant = OffsetDateTime.parse(raw).toInstant()
                DateTimeFormatter.ofPattern("h:mm a")
                    .withZone(ZoneId.systemDefault())
                    .format(instant)
            }.getOrNull()
        }

        val title = if (destName != null) "Driving to $destName" else "Driving ${vehicle.effectiveName}"
        val body = buildList {
            add("Gear $gearShort · ${speedParts.value} ${speedParts.unit}")
            add("Battery $socInt%")
            if (etaLabel != null) add("ETA $etaLabel")
        }.joinToString(" · ")

        val shortChip = etaLabel?.let { "ETA $it" } ?: "$gearShort · ${speedParts.value}${speedParts.unit}"
        val contentIntent = launchDeepLinkPendingIntent("riviamigo://nav/overview", REQUEST_CODE_DRIVE)
        val dismissIntent = dismissPendingIntent(sessionKey)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            val style = Notification.ProgressStyle()
                .setProgress(socInt)
                .setProgressTrackerIcon(Icon.createWithResource(context, R.drawable.ic_stat_odometrix_drive))
                .addProgressSegment(
                    Notification.ProgressStyle.Segment(100)
                        .setColor(COLOR_DRIVE_ACTIVE),
                )

            val builder = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_odometrix_drive)
                .setContentTitle(title)
                .setContentText(body)
                .setSubText("Active Drive")
                .setContentIntent(contentIntent)
                .setDeleteIntent(dismissIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_NAVIGATION)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setColor(COLOR_CHARGE_ACTIVE)
                .setStyle(style)
                .setShortCriticalText(shortChip)
                .setRequestPromotedOngoing(true)
                .setLocalOnly(true)

            if (etaMillis != null && etaMillis > System.currentTimeMillis()) {
                builder
                    .setWhen(etaMillis)
                    .setShowWhen(true)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
            }
            return builder.build()
        }

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_odometrix_drive)
            .setContentTitle(title)
            .setContentText(body)
            .setColor(COLOR_DRIVE_ACTIVE)
            .setProgress(100, socInt, false)
            .setContentIntent(contentIntent)
            .setDeleteIntent(dismissIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    private fun launchDeepLinkPendingIntent(uriString: String, requestCode: Int): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriString), context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun dismissPendingIntent(sessionKey: String): PendingIntent {
        val intent = Intent(context, LiveUpdateDismissReceiver::class.java).apply {
            action = ACTION_DISMISS_LIVE_UPDATE
            putExtra(EXTRA_SESSION_KEY, sessionKey)
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_DISMISS,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_ID = "riviamigo_live_updates"
        const val LIVE_NOTIFICATION_ID = 4201
        const val ACTION_DISMISS_LIVE_UPDATE = "app.odometrix.android.ACTION_DISMISS_LIVE_UPDATE"
        const val EXTRA_SESSION_KEY = "session_key"
        private const val REQUEST_CODE_CHARGING = 4202
        private const val REQUEST_CODE_DRIVE = 4203
        private const val REQUEST_CODE_DISMISS = 4204

        private val COLOR_CHARGE_ACTIVE = Color.parseColor("#22C55E")
        private val COLOR_CHARGE_RESERVE = Color.parseColor("#54625D")
        private val COLOR_TARGET_LIMIT = Color.parseColor("#E8A317")
        private val COLOR_DRIVE_ACTIVE = Color.parseColor("#EAB308")
    }
}

class LiveUpdateDismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != VehicleLiveUpdateManager.ACTION_DISMISS_LIVE_UPDATE) return
        val key = intent.getStringExtra(VehicleLiveUpdateManager.EXTRA_SESSION_KEY) ?: return
        LiveUpdateDismissBridge.onDismissed?.invoke(key)
    }
}

internal object LiveUpdateDismissBridge {
    @Volatile
    var onDismissed: ((String) -> Unit)? = null
}
