package app.odometrix.android.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.odometrix.android.MainActivity
import app.odometrix.android.R

/**
 * Compact 2×2 Material 3 Expressive Vehicle Status Glance Widget.
 * Renders purely with Glance M3 primitives and lightweight vector drawables
 * to stay well beneath Android 17 RemoteViews bitmap memory limits.
 */
class OdometrixVehicleStatusWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val fallback = WidgetSnapshotStore.read(context)
        provideContent {
            val prefs = currentState<Preferences>()
            val snap = if (prefs[WidgetPrefKeys.VEHICLE_NAME] != null) {
                WidgetPrefKeys.fromPreferences(prefs)
            } else {
                fallback
            }
            GlanceTheme {
                CompactVehicleStatusContent(context = context, snapshot = snap)
            }
        }
    }
}

class OdometrixVehicleStatusWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OdometrixVehicleStatusWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetSyncWorker.schedulePeriodic(context)
        WidgetSyncWorker.enqueueOneTime(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetSyncWorker.schedulePeriodic(context)
        WidgetSyncWorker.enqueueOneTime(context)
    }
}

/**
 * Wide 4×2 Material 3 Expressive Battery & Recent Activity Glance Widget.
 * Surfaces SoC progress bar, target charge limit, range, recent trip/charge summaries,
 * and direct deep-link buttons to Charging & Trips.
 */
class OdometrixBatteryActivityWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val fallback = WidgetSnapshotStore.read(context)
        provideContent {
            val prefs = currentState<Preferences>()
            val snap = if (prefs[WidgetPrefKeys.VEHICLE_NAME] != null) {
                WidgetPrefKeys.fromPreferences(prefs)
            } else {
                fallback
            }
            GlanceTheme {
                WideBatteryActivityContent(context = context, snapshot = snap)
            }
        }
    }
}

class OdometrixBatteryActivityWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OdometrixBatteryActivityWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetSyncWorker.schedulePeriodic(context)
        WidgetSyncWorker.enqueueOneTime(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetSyncWorker.schedulePeriodic(context)
        WidgetSyncWorker.enqueueOneTime(context)
    }
}

/**
 * Zero-argument Glance [ActionCallback] that triggers a WorkManager telemetry sync
 * to refresh all active Glance widgets and the Quick Settings Tile.
 */
class RefreshVehicleWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        WidgetSyncWorker.enqueueOneTime(context)
    }
}

@Composable
private fun CompactVehicleStatusContent(
    context: Context,
    snapshot: VehicleWidgetSnapshot,
) {
    val openOverviewIntent = Intent(Intent.ACTION_VIEW, Uri.parse("riviamigo://nav/overview"), context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(24.dp)
            .background(GlanceTheme.colors.widgetBackground)
            .clickable(actionStartActivity(openOverviewIntent))
            .padding(14.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = snapshot.vehicleName,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
            Box(
                modifier = GlanceModifier
                    .size(28.dp)
                    .cornerRadius(14.dp)
                    .background(GlanceTheme.colors.secondaryContainer)
                    .clickable(actionRunCallback<RefreshVehicleWidgetAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_refresh),
                    contentDescription = "Refresh status",
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
                    modifier = GlanceModifier.size(16.dp),
                )
            }
        }

        Spacer(GlanceModifier.height(6.dp))

        Text(
            text = if (snapshot.socPct >= 0) "${snapshot.socPct}%" else "—%",
            style = TextStyle(
                color = if (snapshot.isCharging) GlanceTheme.colors.primary else GlanceTheme.colors.onSurface,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        Text(
            text = snapshot.rangeLabel,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )

        Spacer(GlanceModifier.defaultWeight())

        val pillText = buildString {
            append(snapshot.statusLabel)
            if (snapshot.isCharging && snapshot.powerLabel.isNotBlank()) {
                append(" · ")
                append(snapshot.powerLabel)
            } else if (snapshot.isLocked != null) {
                append(" · ")
                append(if (snapshot.isLocked) "Locked" else "Unlocked")
            }
        }
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .cornerRadius(12.dp)
                .background(
                    if (snapshot.isCharging) GlanceTheme.colors.primaryContainer
                    else GlanceTheme.colors.secondaryContainer,
                )
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(
                text = pillText,
                style = TextStyle(
                    color = if (snapshot.isCharging) GlanceTheme.colors.onPrimaryContainer
                    else GlanceTheme.colors.onSecondaryContainer,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun WideBatteryActivityContent(
    context: Context,
    snapshot: VehicleWidgetSnapshot,
) {
    val openOverviewIntent = Intent(Intent.ACTION_VIEW, Uri.parse("riviamigo://nav/overview"), context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val openChargingIntent = Intent(Intent.ACTION_VIEW, Uri.parse("riviamigo://nav/charging"), context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val openTripsIntent = Intent(Intent.ACTION_VIEW, Uri.parse("riviamigo://nav/trips"), context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(24.dp)
            .background(GlanceTheme.colors.widgetBackground)
            .clickable(actionStartActivity(openOverviewIntent))
            .padding(14.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        // Left pane: Battery SoC, segmented bar & range
        Column(
            modifier = GlanceModifier
                .defaultWeight()
                .fillMaxHeight()
                .padding(end = 10.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = snapshot.vehicleName,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Spacer(GlanceModifier.height(4.dp))
            Row(verticalAlignment = Alignment.Vertical.Bottom) {
                Text(
                    text = if (snapshot.socPct >= 0) "${snapshot.socPct}%" else "—%",
                    style = TextStyle(
                        color = if (snapshot.isCharging) GlanceTheme.colors.primary else GlanceTheme.colors.onSurface,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    text = snapshot.rangeLabel,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
            }
            Spacer(GlanceModifier.height(6.dp))

            // Native Glance LinearProgressIndicator — exact 0..100% proportion, zero bitmaps
            val socFraction = if (snapshot.socPct >= 0) {
                (snapshot.socPct / 100f).coerceIn(0f, 1f)
            } else {
                0f
            }
            LinearProgressIndicator(
                progress = socFraction,
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .cornerRadius(4.dp),
                color = GlanceTheme.colors.primary,
                backgroundColor = GlanceTheme.colors.surfaceVariant,
            )

            Spacer(GlanceModifier.height(6.dp))
            val statusSub = buildList {
                add(snapshot.statusLabel)
                if (snapshot.isCharging && snapshot.powerLabel.isNotBlank()) add(snapshot.powerLabel)
                add("Limit ${snapshot.chargeLimitPct}%")
            }.joinToString(" · ")
            Text(
                text = statusSub,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 11.sp,
                ),
                maxLines = 1,
            )
        }

        // Right pane: Recent Activity & Quick Actions
        Column(
            modifier = GlanceModifier
                .defaultWeight()
                .fillMaxHeight(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                Text(
                    text = "Recent Activity",
                    style = TextStyle(
                        color = GlanceTheme.colors.primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
                Box(
                    modifier = GlanceModifier
                        .size(26.dp)
                        .cornerRadius(13.dp)
                        .background(GlanceTheme.colors.secondaryContainer)
                        .clickable(actionRunCallback<RefreshVehicleWidgetAction>()),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_refresh),
                        contentDescription = "Refresh widget",
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
                        modifier = GlanceModifier.size(14.dp),
                    )
                }
            }
            Spacer(GlanceModifier.height(6.dp))
            Text(
                text = snapshot.lastTripSummary,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 11.sp,
                ),
                maxLines = 1,
            )
            Spacer(GlanceModifier.height(3.dp))
            Text(
                text = snapshot.lastChargeSummary,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 11.sp,
                ),
                maxLines = 1,
            )
            Spacer(GlanceModifier.defaultWeight())
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                Box(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .cornerRadius(14.dp)
                        .background(GlanceTheme.colors.primaryContainer)
                        .clickable(actionStartActivity(openChargingIntent))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Charging",
                        style = TextStyle(
                            color = GlanceTheme.colors.onPrimaryContainer,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                }
                Spacer(GlanceModifier.width(6.dp))
                Box(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .cornerRadius(14.dp)
                        .background(GlanceTheme.colors.secondaryContainer)
                        .clickable(actionStartActivity(openTripsIntent))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Trips",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSecondaryContainer,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
