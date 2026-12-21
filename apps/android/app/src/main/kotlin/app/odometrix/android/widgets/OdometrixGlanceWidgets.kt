package app.odometrix.android.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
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
    override val sizeMode = SizeMode.Responsive(
        setOf(DpSize(120.dp, 120.dp), DpSize(240.dp, 120.dp)),
    )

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
    override val sizeMode = SizeMode.Responsive(
        setOf(DpSize(240.dp, 120.dp), DpSize(320.dp, 140.dp)),
    )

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
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = snapshot.vehicleName,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = "${snapshot.vehicleModel} · ${snapshot.connectionStatus}",
                    style = TextStyle(
                        color = if (snapshot.isOnline) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
            }
            Box(
                modifier = GlanceModifier
                    .size(48.dp)
                    .cornerRadius(24.dp)
                    .clickable(actionRunCallback<RefreshVehicleWidgetAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = GlanceModifier
                        .size(28.dp)
                        .cornerRadius(14.dp)
                        .background(GlanceTheme.colors.secondaryContainer),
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
            } else if (snapshot.lastSeenLabel.isNotBlank()) {
                append(" · ")
                append(snapshot.lastSeenLabel)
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
                text = "${snapshot.vehicleName} · ${snapshot.vehicleModel}",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Text(
                text = buildString {
                    append(snapshot.connectionStatus)
                    if (snapshot.lastSeenLabel.isNotBlank()) append(" · ${snapshot.lastSeenLabel}")
                },
                style = TextStyle(
                    color = if (snapshot.isOnline) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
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

            // Native Glance LinearProgressIndicator color-coded: green charging, red < 20%, blue otherwise
            val socFraction = if (snapshot.socPct >= 0) {
                (snapshot.socPct / 100f).coerceIn(0f, 1f)
            } else {
                0f
            }
            val barColor = when {
                snapshot.isCharging -> androidx.glance.unit.ColorProvider(androidx.compose.ui.graphics.Color(0xFF22C55E))
                snapshot.socPct in 0..19 -> androidx.glance.unit.ColorProvider(androidx.compose.ui.graphics.Color(0xFFEF4444))
                else -> androidx.glance.unit.ColorProvider(androidx.compose.ui.graphics.Color(0xFF3B82F6))
            }
            LinearProgressIndicator(
                progress = socFraction,
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .cornerRadius(4.dp),
                color = barColor,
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
            Spacer(GlanceModifier.height(4.dp))
            val carBitmap = snapshot.vehicleArtworkPath.takeIf { it.isNotBlank() }?.let { path ->
                runCatching {
                    val file = java.io.File(path)
                    if (file.exists() && file.length() > 0L) {
                        android.graphics.BitmapFactory.decodeFile(file.absolutePath)
                    } else null
                }.getOrNull()
            }
            if (carBitmap != null) {
                Image(
                    provider = ImageProvider(carBitmap),
                    contentDescription = snapshot.vehicleName,
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .height(44.dp),
                )
            } else {
                Image(
                    provider = ImageProvider(R.drawable.ic_stat_odometrix_drive),
                    contentDescription = snapshot.vehicleName,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .height(30.dp),
                )
            }
            Spacer(GlanceModifier.height(4.dp))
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

/**
 * Material 3 Live Location Glance Widget.
 * Shows vehicle name & model, coordinates/address, parked/driving state, and tap-to-open map deep link.
 */
class OdometrixLiveLocationWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Responsive(
        setOf(DpSize(120.dp, 120.dp), DpSize(240.dp, 120.dp)),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val fallback = WidgetSnapshotStore.read(context)
        provideContent {
            val prefs = currentState<Preferences>()
            val snap = if (prefs[WidgetPrefKeys.VEHICLE_NAME] != null) WidgetPrefKeys.fromPreferences(prefs) else fallback
            GlanceTheme {
                LiveLocationWidgetContent(context = context, snapshot = snap)
            }
        }
    }
}

class OdometrixLiveLocationWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OdometrixLiveLocationWidget()
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetSyncWorker.schedulePeriodic(context)
        WidgetSyncWorker.enqueueOneTime(context)
    }
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetSyncWorker.enqueueOneTime(context)
    }
}

@Composable
private fun LiveLocationWidgetContent(context: Context, snapshot: VehicleWidgetSnapshot) {
    val openOverviewIntent = Intent(Intent.ACTION_VIEW, Uri.parse("riviamigo://nav/overview"), context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val mapIntent = if (snapshot.latitude.isNotBlank() && snapshot.longitude.isNotBlank()) {
        Intent(Intent.ACTION_VIEW, Uri.parse("geo:${snapshot.latitude},${snapshot.longitude}?q=${snapshot.latitude},${snapshot.longitude}(${Uri.encode(snapshot.vehicleName)})")).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    } else {
        openOverviewIntent
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(24.dp)
            .background(GlanceTheme.colors.widgetBackground)
            .clickable(actionStartActivity(mapIntent))
            .padding(14.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Vertical.CenterVertically) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = "${snapshot.vehicleName} · ${snapshot.vehicleModel}",
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Text(
                    text = snapshot.movementState,
                    style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
            Box(
                modifier = GlanceModifier
                    .size(48.dp)
                    .cornerRadius(24.dp)
                    .clickable(actionRunCallback<RefreshVehicleWidgetAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = GlanceModifier.size(28.dp).cornerRadius(14.dp).background(GlanceTheme.colors.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_refresh),
                        contentDescription = "Refresh location",
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
                        modifier = GlanceModifier.size(16.dp),
                    )
                }
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        Text(
            text = snapshot.locationLabel,
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium),
            maxLines = 2,
        )
        Spacer(GlanceModifier.height(6.dp))
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .cornerRadius(12.dp)
                .background(GlanceTheme.colors.primaryContainer)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(
                text = "Tap to open map · ${snapshot.lastSeenLabel.ifBlank { snapshot.updatedAtLabel }}",
                style = TextStyle(color = GlanceTheme.colors.onPrimaryContainer, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        }
    }
}

/**
 * Material 3 4-Wheel Tire Pressure Glance Widget.
 */
class OdometrixTirePressureWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Responsive(
        setOf(DpSize(120.dp, 120.dp), DpSize(240.dp, 120.dp)),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val fallback = WidgetSnapshotStore.read(context)
        provideContent {
            val prefs = currentState<Preferences>()
            val snap = if (prefs[WidgetPrefKeys.VEHICLE_NAME] != null) WidgetPrefKeys.fromPreferences(prefs) else fallback
            GlanceTheme {
                TirePressureWidgetContent(context = context, snapshot = snap)
            }
        }
    }
}

class OdometrixTirePressureWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OdometrixTirePressureWidget()
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetSyncWorker.schedulePeriodic(context)
        WidgetSyncWorker.enqueueOneTime(context)
    }
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetSyncWorker.enqueueOneTime(context)
    }
}

@Composable
private fun TirePressureWidgetContent(context: Context, snapshot: VehicleWidgetSnapshot) {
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
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Vertical.CenterVertically) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = "${snapshot.vehicleName} · ${snapshot.vehicleModel}",
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Text(
                    text = "Tires (${snapshot.tireUnitLabel})",
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp),
                    maxLines = 1,
                )
            }
            Box(
                modifier = GlanceModifier
                    .size(48.dp)
                    .cornerRadius(24.dp)
                    .clickable(actionRunCallback<RefreshVehicleWidgetAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = GlanceModifier.size(28.dp).cornerRadius(14.dp).background(GlanceTheme.colors.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_refresh),
                        contentDescription = "Refresh tires",
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
                        modifier = GlanceModifier.size(16.dp),
                    )
                }
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            TireCell(label = "FL", value = snapshot.tireFlLabel, warning = snapshot.tireFlWarning, modifier = GlanceModifier.defaultWeight())
            Spacer(GlanceModifier.width(6.dp))
            TireCell(label = "FR", value = snapshot.tireFrLabel, warning = snapshot.tireFrWarning, modifier = GlanceModifier.defaultWeight())
        }
        Spacer(GlanceModifier.height(6.dp))
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            TireCell(label = "RL", value = snapshot.tireRlLabel, warning = snapshot.tireRlWarning, modifier = GlanceModifier.defaultWeight())
            Spacer(GlanceModifier.width(6.dp))
            TireCell(label = "RR", value = snapshot.tireRrLabel, warning = snapshot.tireRrWarning, modifier = GlanceModifier.defaultWeight())
        }
    }
}

@Composable
private fun TireCell(
    label: String,
    value: String,
    warning: Boolean,
    modifier: GlanceModifier = GlanceModifier,
) {
    Box(
        modifier = modifier
            .cornerRadius(12.dp)
            .background(if (warning) GlanceTheme.colors.errorContainer else GlanceTheme.colors.secondaryContainer)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Vertical.CenterVertically) {
            Text(
                text = label,
                style = TextStyle(
                    color = if (warning) GlanceTheme.colors.onErrorContainer else GlanceTheme.colors.onSecondaryContainer,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                ),
                modifier = GlanceModifier.defaultWeight(),
            )
            Text(
                text = value,
                style = TextStyle(
                    color = if (warning) GlanceTheme.colors.onErrorContainer else GlanceTheme.colors.onSecondaryContainer,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }
    }
}

/**
 * Material 3 Quick Status / Closures Glance Widget.
 * Shows vehicle model, lock state, cabin temp/climate, and any open doors/windows/frunk/trunk alert.
 */
class OdometrixClosuresStatusWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Responsive(
        setOf(DpSize(120.dp, 120.dp), DpSize(240.dp, 120.dp)),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val fallback = WidgetSnapshotStore.read(context)
        provideContent {
            val prefs = currentState<Preferences>()
            val snap = if (prefs[WidgetPrefKeys.VEHICLE_NAME] != null) WidgetPrefKeys.fromPreferences(prefs) else fallback
            GlanceTheme {
                ClosuresStatusWidgetContent(context = context, snapshot = snap)
            }
        }
    }
}

class OdometrixClosuresStatusWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OdometrixClosuresStatusWidget()
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetSyncWorker.schedulePeriodic(context)
        WidgetSyncWorker.enqueueOneTime(context)
    }
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetSyncWorker.enqueueOneTime(context)
    }
}

@Composable
private fun ClosuresStatusWidgetContent(context: Context, snapshot: VehicleWidgetSnapshot) {
    val openOverviewIntent = Intent(Intent.ACTION_VIEW, Uri.parse("riviamigo://nav/overview"), context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val hasOpenAlert = snapshot.openClosuresAlert != "All Closed"
    val lockText = when (snapshot.isLocked) {
        true -> "Locked"
        false -> "Unlocked"
        null -> "Lock unknown"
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
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Vertical.CenterVertically) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = "${snapshot.vehicleName} · ${snapshot.vehicleModel}",
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Text(
                    text = "$lockText · Cabin ${snapshot.cabinTempLabel}",
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp),
                    maxLines = 1,
                )
            }
            Box(
                modifier = GlanceModifier
                    .size(48.dp)
                    .cornerRadius(24.dp)
                    .clickable(actionRunCallback<RefreshVehicleWidgetAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = GlanceModifier.size(28.dp).cornerRadius(14.dp).background(GlanceTheme.colors.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_refresh),
                        contentDescription = "Refresh closures",
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
                        modifier = GlanceModifier.size(16.dp),
                    )
                }
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        Text(
            text = snapshot.climateLabel,
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp),
            maxLines = 1,
        )
        Spacer(GlanceModifier.height(6.dp))
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .cornerRadius(12.dp)
                .background(if (hasOpenAlert) GlanceTheme.colors.errorContainer else GlanceTheme.colors.secondaryContainer)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(
                text = snapshot.openClosuresAlert,
                style = TextStyle(
                    color = if (hasOpenAlert) GlanceTheme.colors.onErrorContainer else GlanceTheme.colors.onSecondaryContainer,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }
    }
}
