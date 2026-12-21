package app.odometrix.wear.sync

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import app.odometrix.core.model.WearLiveActivityPayload
import app.odometrix.wear.R
import app.odometrix.wear.WearMainActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts a native Wear OS Live Activity notification synced from the paired phone.
 * Tapping it launches [WearMainActivity] directly on the watch.
 */
@Singleton
class WearLiveActivityNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val manager: NotificationManager =
        context.getSystemService(NotificationManager::class.java)

    private fun ensureChannel() {
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Live Vehicle Activity",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Active charging and drive status synced from your phone"
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    @SuppressLint("MissingPermission")
    fun update(payload: WearLiveActivityPayload) {
        if (!payload.active) {
            manager.cancel(NOTIFICATION_ID)
            return
        }
        ensureChannel()
        val intent = Intent(context, WearMainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val icon = if (payload.mode == "charging") {
            R.drawable.ic_stat_odometrix_bolt
        } else {
            R.drawable.ic_stat_odometrix_drive
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(icon)
            .setContentTitle(payload.title.ifBlank { "Odometrix" })
            .setContentText(payload.subtitle)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setLocalOnly(true)

        payload.progressPct?.let { pct ->
            builder.setProgress(100, pct.coerceIn(0, 100), false)
        }

        runCatching { manager.notify(NOTIFICATION_ID, builder.build()) }
    }

    companion object {
        private const val CHANNEL_ID = "odometrix_wear_live_activity"
        private const val NOTIFICATION_ID = 4201
    }
}
