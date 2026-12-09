package app.riviamigo.android.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.net.toUri
import app.riviamigo.android.MainActivity
import app.riviamigo.android.R
import app.riviamigo.android.widgets.WidgetSnapshotStore
import app.riviamigo.android.widgets.WidgetSyncWorker

/**
 * Android Quick Settings Tile displaying live Rivian SoC %, range, vehicle name, and charging state.
 * Tapping launches Riviamigo directly into the Vehicle Overview (or Charging when actively charging).
 */
class RiviamigoQsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        renderTile()
        WidgetSyncWorker.enqueueOneTime(applicationContext)
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val snap = WidgetSnapshotStore.read(applicationContext)
        val uri = if (snap.isCharging) "riviamigo://nav/charging" else "riviamigo://nav/overview"
        val intent = Intent(Intent.ACTION_VIEW, uri.toUri(), applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                applicationContext,
                4301,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun renderTile() {
        val tile = qsTile ?: return
        val snap = WidgetSnapshotStore.read(applicationContext)
        val hasSoc = snap.socPct >= 0

        tile.label = if (hasSoc) {
            "${snap.socPct}% · ${snap.rangeLabel}"
        } else {
            getString(R.string.qs_tile_label)
        }

        tile.subtitle = if (hasSoc) {
            if (snap.isCharging && snap.powerLabel.isNotBlank()) {
                "${snap.vehicleName} · ${snap.powerLabel}"
            } else {
                "${snap.vehicleName} · ${snap.statusLabel}"
            }
        } else {
            "Open Riviamigo"
        }

        tile.icon = Icon.createWithResource(
            applicationContext,
            if (snap.isCharging) R.drawable.ic_stat_riviamigo_bolt else R.drawable.ic_stat_riviamigo_drive,
        )

        tile.state = when {
            snap.isCharging -> Tile.STATE_ACTIVE
            hasSoc -> Tile.STATE_INACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.updateTile()
    }
}
