package app.odometrix.android

import android.Manifest
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEvent
import androidx.window.core.layout.WindowSizeClass
import app.odometrix.android.navigation.OdometrixKey
import app.odometrix.android.navigation.dashboardScrollSlug
import app.odometrix.android.notifications.VehicleLiveUpdateManager
import app.odometrix.android.notifications.WidgetPublishThrottler
import app.odometrix.android.widgets.WidgetSnapshotStore
import app.odometrix.android.widgets.WidgetSyncWorker
import app.odometrix.core.data.AppBannerKind
import app.odometrix.core.data.AppPreferencesRepository
import app.odometrix.core.data.LocalAppPreferences
import app.odometrix.core.data.OdometrixSessionRepository
import app.odometrix.core.data.TelemetryRepository
import app.odometrix.core.designsystem.AppIcon
import app.odometrix.core.designsystem.AppStatusBanner
import app.odometrix.core.designsystem.CompactHeroStat
import app.odometrix.core.designsystem.ExpressiveEmptyState
import app.odometrix.core.designsystem.ExpressiveLoadingIndicator
import app.odometrix.core.designsystem.ExpressiveSectionHeader
import app.odometrix.core.designsystem.LocalAnimatedVisibilityScope
import app.odometrix.core.designsystem.LocalHazeState
import app.odometrix.core.designsystem.LocalSharedTransitionScope
import app.odometrix.core.designsystem.RiviamigoBrandMark
import app.odometrix.core.designsystem.OdometrixExpressiveTheme
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.designsystem.StatusBarPill
import app.odometrix.core.designsystem.rememberAppHaptics
import app.odometrix.core.designsystem.riviamigoHazeBar
import app.odometrix.core.model.ChartDefinitionV1
import app.odometrix.core.model.VehicleCapabilities
import app.odometrix.core.network.LiveConnectionState
import app.odometrix.core.network.LiveTelemetryClient
import app.odometrix.core.network.LocalNetworkHelper
import app.odometrix.feature.auth.ActivateAccountScreen
import app.odometrix.feature.auth.AuthViewModel
import app.odometrix.feature.auth.LoginScreen
import app.odometrix.feature.auth.ServerSetupScreen
import app.odometrix.feature.battery.PhantomDrainAnalyticsSheetContent
import app.odometrix.feature.battery.PhantomDrainScreen
import app.odometrix.feature.battery.PhantomDrainViewModel
import app.odometrix.feature.battery.buildIdleDrainFastScrollEntries
import app.odometrix.feature.battery.phantomDrainSectionItems
import app.odometrix.feature.charging.ChargeSessionDetailScreen
import app.odometrix.feature.charging.ChargeSessionDetailViewModel
import app.odometrix.feature.charging.ChargingDashboardScreen
import app.odometrix.feature.charging.ChargingViewModel
import app.odometrix.feature.connect.ConnectViewModel
import app.odometrix.feature.connect.ConnectWizardScreen
import app.odometrix.feature.connect.NoVehicleEmptyState
import app.odometrix.feature.dashboards.DashboardPageShell
import app.odometrix.feature.dashboards.DashboardViewModel
import app.odometrix.feature.dashboards.VehicleSpatialStatusScreen
import app.odometrix.feature.efficiency.EfficiencyDashboardScreen
import app.odometrix.feature.health.VehicleHealthScreen
import app.odometrix.feature.health.VehicleHealthViewModel
import app.odometrix.feature.health.vehicleHealthSectionItems
import app.odometrix.feature.ownership.OwnershipScreen
import app.odometrix.feature.ownership.OwnershipViewModel
import app.odometrix.feature.ownership.ownershipSectionItems
import app.odometrix.feature.settings.SettingsScreen
import app.odometrix.feature.settings.SettingsViewModel
import app.odometrix.feature.settings.ThemeStudioScreen
import app.odometrix.feature.trips.TripDetailScreen
import app.odometrix.feature.trips.TripDetailViewModel
import app.odometrix.feature.trips.TripsDashboardScreen
import app.odometrix.feature.trips.TripsViewModel
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import android.graphics.Color as AndroidColor

data class PendingOidcDeepLink(
    val exchangeCode: String?,
    val state: String?,
    val error: String?,
)

@HiltViewModel
class AppShellViewModel @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    val sessionRepo: OdometrixSessionRepository,
    val api: app.odometrix.core.network.OdometrixApiClient,
    val liveClient: LiveTelemetryClient,
    val appPrefs: AppPreferencesRepository,
    val liveUpdateManager: VehicleLiveUpdateManager,
) : ViewModel() {

    val sessionState = sessionRepo.state
    val liveStatus = liveClient.status
    val liveConnection = liveClient.connectionState
    val isActiveLiveSession = liveClient.status
        .map { it?.isCharging == true || it?.isDriving == true }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val localPrefs = appPrefs.preferences.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        LocalAppPreferences(),
    )

    private val widgetThrottler = WidgetPublishThrottler()
    private var lastActiveSessionFlag: Boolean = false

    init {
        viewModelScope.launch {
            sessionRepo.hydrateAndBootstrap()
        }
        viewModelScope.launch {
            combine(
                sessionRepo.state,
                liveClient.status,
                liveClient.navigation,
            ) { session, status, nav ->
                Triple(session, status, nav)
            }.collect { (session, status, nav) ->
                if (session.isAuthenticated) {
                    val vehicle = session.selectedVehicle
                    liveUpdateManager.syncLiveTelemetry(
                        vehicle = vehicle,
                        status = status,
                        navigation = nav,
                        units = session.preferences.units,
                    )
                    val isSessionActive = status?.isCharging == true || status?.isDriving == true
                    if (isSessionActive != lastActiveSessionFlag) {
                        lastActiveSessionFlag = isSessionActive
                        if (isSessionActive) {
                            WidgetSyncWorker.scheduleActiveSessionPoll(appContext)
                        } else {
                            WidgetSyncWorker.cancelActiveSessionPoll(appContext)
                        }
                    }
                    if (vehicle != null && status != null) {
                        val contentSig = buildString {
                            append(vehicle.id).append('|')
                            append(vehicle.model).append('|')
                            append(status.isOnline).append('|')
                            append(status.powerState).append('|')
                            append(status.batteryLevel?.roundToInt()).append('|')
                            append(status.effectiveRangeMiles?.roundToInt()).append('|')
                            append(status.isCharging).append('|')
                            append(status.isDriving).append('|')
                            append(status.isPluggedIn).append('|')
                            append(status.doorsLocked).append('|')
                            append(status.chargePowerKw?.roundToInt()).append('|')
                            append(status.cabinTempC?.roundToInt()).append('|')
                            append(status.tireFlPsi?.roundToInt()).append('|')
                            append(status.tireFrPsi?.roundToInt()).append('|')
                            append(status.tireRlPsi?.roundToInt()).append('|')
                            append(status.tireRrPsi?.roundToInt()).append('|')
                            append(status.doorFrontLeftClosed).append(status.doorFrontRightClosed)
                            append(status.doorRearLeftClosed).append(status.doorRearRightClosed)
                            append(status.closureFrunkClosed).append(status.closureTailgateClosed).append(status.closureLiftgateClosed).append('|')
                            append(status.resolvedLocation?.resolvedLat).append(',').append(status.resolvedLocation?.resolvedLng).append('|')
                            append(session.preferences.units.hashCode())
                        }
                        val stateSig = "${vehicle.id}|${status.isOnline}|${status.powerState}|${status.isCharging}|${status.isDriving}|${status.isPluggedIn}|${status.doorsLocked}|${status.doorFrontLeftClosed}|${status.closureFrunkClosed}"
                        if (widgetThrottler.shouldPublish(contentSig, stateSig, System.currentTimeMillis())) {
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    val existing = WidgetSnapshotStore.read(appContext)
                                    val snap = WidgetSyncWorker.buildSnapshot(
                                        vehicle = vehicle,
                                        status = status,
                                        units = session.preferences.units,
                                        lastTripSummary = existing.lastTripSummary,
                                        lastChargeSummary = existing.lastChargeSummary,
                                    )
                                    WidgetSyncWorker.publishSnapshot(appContext, snap)
                                }
                            }
                        }
                    }
                } else {
                    widgetThrottler.reset()
                    if (lastActiveSessionFlag) {
                        lastActiveSessionFlag = false
                        WidgetSyncWorker.cancelActiveSessionPoll(appContext)
                    }
                    liveUpdateManager.cancelLiveUpdate()
                }
            }
        }
    }

    fun saveChart(
        chartId: String?,
        definition: ChartDefinitionV1,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        viewModelScope.launch {
            runCatching {
                if (chartId.isNullOrBlank()) {
                    api.createChart(definition)
                } else {
                    api.updateChart(chartId, definition)
                }
            }.onSuccess {
                onSuccess()
            }.onFailure { err ->
                onError(err.message ?: "Unable to save chart")
            }
        }
    }
}

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var sessionRepo: OdometrixSessionRepository
    @Inject lateinit var telemetryRepo: TelemetryRepository
    @Inject
    lateinit var liveClient: LiveTelemetryClient
    @Inject lateinit var appPrefs: AppPreferencesRepository

    private val backgroundFlushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var isLocalCacheHydrated: Boolean = false
    private var bootThemeMode by mutableStateOf<String?>(null)
    private var lastAppliedNightMode: String? = null

    private val incomingOidc = MutableStateFlow<PendingOidcDeepLink?>(null)
    private val incomingOidcFlow = incomingOidc.asStateFlow()
    private val incomingInviteToken = MutableStateFlow<String?>(null)
    private val incomingInviteTokenFlow = incomingInviteToken.asStateFlow()
    private val incomingNavTab = MutableStateFlow<String?>(null)
    private val incomingNavTabFlow = incomingNavTab.asStateFlow()

    private fun applyAppNightMode(mode: String) {
        val normalized = mode.trim().lowercase().ifBlank { "system" }
        if (lastAppliedNightMode == normalized) return
        lastAppliedNightMode = normalized
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val uiModeManager = getSystemService(UiModeManager::class.java)
            if (uiModeManager != null) {
                val target = when (normalized) {
                    "light" -> UiModeManager.MODE_NIGHT_NO
                    "dark" -> UiModeManager.MODE_NIGHT_YES
                    else -> UiModeManager.MODE_NIGHT_AUTO
                }
                runCatching { uiModeManager.setApplicationNightMode(target) }
            }
        } else {
            val target = when (normalized) {
                "light" -> AppCompatDelegate.MODE_NIGHT_NO
                "dark" -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
            AppCompatDelegate.setDefaultNightMode(target)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        splashScreen.setKeepOnScreenCondition { !isLocalCacheHydrated }
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        parseIntent(intent)

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                withTimeoutOrNull(650.milliseconds) {
                    val prefs = runCatching { appPrefs.readSnapshot() }.getOrDefault(LocalAppPreferences())
                    withContext(Dispatchers.Main) {
                        bootThemeMode = prefs.savedThemeMode
                        prefs.savedThemeMode?.let { applyAppNightMode(it) }
                    }
                    val hydratedSession = sessionRepo.state.first { it.hydrated }
                    if (hydratedSession.isAuthenticated) {
                        withContext(Dispatchers.Main) {
                            bootThemeMode = hydratedSession.themePreferenceV2.mode
                            applyAppNightMode(hydratedSession.themePreferenceV2.mode)
                        }
                        val vehicleId = hydratedSession.selectedVehicleId
                        if (!vehicleId.isNullOrBlank()) {
                            telemetryRepo.prehydrateDiskCache(vehicleId, prefs.selectedTimeframePreset)
                        }
                    }
                }
            } finally {
                isLocalCacheHydrated = true
            }
        }

        setContent {
            val shellVm: AppShellViewModel = hiltViewModel()
            val session by shellVm.sessionState.collectAsState()
            val localPrefs by shellVm.localPrefs.collectAsState()

            val effectiveThemeMode = when {
                session.isAuthenticated -> session.themePreferenceV2.mode
                !localPrefs.savedThemeMode.isNullOrBlank() -> localPrefs.savedThemeMode!!
                !bootThemeMode.isNullOrBlank() -> bootThemeMode!!
                else -> "system"
            }
            val systemDark = isSystemInDarkTheme()
            val isDark = when (effectiveThemeMode) {
                "light" -> false
                "dark" -> true
                else -> systemDark
            }

            LaunchedEffect(effectiveThemeMode) {
                applyAppNightMode(effectiveThemeMode)
            }

            DisposableEffect(isDark) {
                val style = if (isDark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                }
                onDispose {}
            }

            val activeThemeDef = remember(session.themePreferenceV2, session.themeCatalog, session.previewThemeOverride) {
                session.previewThemeOverride ?: run {
                    val sel = session.themePreferenceV2.selection
                    if (sel.kind == "custom") {
                        session.themeCatalog.custom.firstOrNull { it.id == sel.id }
                    } else {
                        session.themeCatalog.builtins.firstOrNull { it.id == sel.id }
                            ?: if (sel.id == "rad") app.odometrix.core.model.ThemeDefinition(id = "rad", legacyPalette = "rad", name = "RAD") else null
                    }
                }
            }

            OdometrixExpressiveTheme(
                themeMode = effectiveThemeMode,
                activeTheme = if (session.isAuthenticated) activeThemeDef else null,
                dynamicColorEnabled = localPrefs.dynamicColorEnabled,
            ) {
                RiviamigoRootApp(
                    shellVm = shellVm,
                    incomingOidc = incomingOidcFlow,
                    onConsumeOidc = { incomingOidc.value = null },
                    incomingInviteToken = incomingInviteTokenFlow,
                    onConsumeInvite = { incomingInviteToken.value = null },
                    incomingNavTab = incomingNavTabFlow,
                    onConsumeNavTab = { incomingNavTab.value = null },
                )
            }
        }
    }

    override fun onStop() {
        super.onStop()
        val session = sessionRepo.state.value
        val vehicle = session.selectedVehicle
        val vehicleId = vehicle?.id
        val latestStatus = liveClient.status.value
        if (session.isAuthenticated && vehicle != null && !vehicleId.isNullOrBlank()) {
            val units = session.preferences.units
            if (latestStatus != null) {
                backgroundFlushScope.launch {
                    runCatching {
                        telemetryRepo.persistLiveStatusSnapshot(vehicleId, latestStatus)
                    }
                    runCatching {
                        val existing = WidgetSnapshotStore.read(applicationContext)
                        val snap = WidgetSyncWorker.buildSnapshot(
                            vehicle = vehicle,
                            status = latestStatus,
                            units = units,
                            lastTripSummary = existing.lastTripSummary,
                            lastChargeSummary = existing.lastChargeSummary,
                        )
                        WidgetSyncWorker.publishSnapshot(applicationContext, snap)
                    }
                }
                if (latestStatus.isCharging || latestStatus.isDriving) {
                    WidgetSyncWorker.scheduleActiveSessionPoll(applicationContext)
                }
            }
            WidgetSyncWorker.schedulePeriodic(applicationContext)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        parseIntent(intent)
    }

    private fun parseIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "riviamigo" && data.host == "auth" && data.path?.startsWith("/oidc-callback") == true) {
            incomingOidc.value = PendingOidcDeepLink(
                exchangeCode = data.getQueryParameter("exchange_code"),
                state = data.getQueryParameter("state"),
                error = data.getQueryParameter("error"),
            )
        } else if (data.scheme == "riviamigo" && data.host == "activate") {
            val token = data.fragment ?: data.getQueryParameter("token")
            if (!token.isNullOrBlank()) incomingInviteToken.value = token
        } else if (data.scheme == "riviamigo" && data.host == "nav") {
            val tab = data.pathSegments.firstOrNull()?.lowercase()
            if (tab in setOf("overview", "battery", "charging", "trips")) {
                incomingNavTab.value = tab
            }
        }
    }
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalSharedTransitionApi::class,
    ExperimentalMaterial3AdaptiveApi::class,
)
@Composable
private fun RiviamigoRootApp(
    shellVm: AppShellViewModel,
    incomingOidc: kotlinx.coroutines.flow.StateFlow<PendingOidcDeepLink?>,
    onConsumeOidc: () -> Unit,
    incomingInviteToken: kotlinx.coroutines.flow.StateFlow<String?>,
    onConsumeInvite: () -> Unit,
    incomingNavTab: kotlinx.coroutines.flow.StateFlow<String?>,
    onConsumeNavTab: () -> Unit,
) {
    val session by shellVm.sessionState.collectAsState()
    val isActiveLiveSession by shellVm.isActiveLiveSession.collectAsState()
    val pendingOidc by incomingOidc.collectAsState()
    val pendingInvite by incomingInviteToken.collectAsState()
    val pendingNavTab by incomingNavTab.collectAsState()

    val authVm: AuthViewModel = hiltViewModel()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(pendingOidc) {
        val cb = pendingOidc ?: return@LaunchedEffect
        onConsumeOidc()
        authVm.completeNativeOidcCallback(cb.exchangeCode, cb.state, cb.error)
    }

    LaunchedEffect(session.feedHealthNotice) {
        val notice = session.feedHealthNotice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(notice)
        shellVm.sessionRepo.dismissFeedHealthNotice()
    }

    if (!session.hydrated) {
        // Native Android SplashScreen stays visible via setKeepOnScreenCondition while hydrating;
        // render a clean M3 Expressive loading fallback if Compose is briefly shown before hydration.
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ExpressiveLoadingIndicator(compact = false, delayed = true)
            }
        }
        return
    }

    // Unauthenticated flow: Login / Activate (built-in default server)
    if (!session.isAuthenticated) {
        val authBackStack = remember(session.activeServer?.id) {
            mutableStateListOf<OdometrixKey>(OdometrixKey.Login)
        }
        LaunchedEffect(pendingInvite) {
            val tok = pendingInvite ?: return@LaunchedEffect
            onConsumeInvite()
            authBackStack.add(OdometrixKey.Activate(tok))
        }
        NavDisplay(
            backStack = authBackStack,
            onBack = { if (authBackStack.size > 1) authBackStack.removeAt(authBackStack.lastIndex) },
            entryProvider = entryProvider {
                entry<OdometrixKey.Login> {
                    LoginScreen(
                        viewModel = authVm,
                        onChangeServer = if (shellVm.sessionRepo.envConfig.isStaging) {
                            { authBackStack.add(OdometrixKey.ServerConnect) }
                        } else {
                            null
                        },
                        onOpenActivate = { authBackStack.add(OdometrixKey.Activate()) },
                    )
                }
                entry<OdometrixKey.ServerConnect> {
                    ServerSetupScreen(
                        viewModel = authVm,
                        onConnected = {
                            if (authBackStack.size > 1) {
                                authBackStack.removeAt(authBackStack.lastIndex)
                            }
                            authVm.loadLoginMetadata()
                        },
                    )
                }
                entry<OdometrixKey.Activate> { key ->
                    ActivateAccountScreen(
                        initialToken = key.token,
                        viewModel = authVm,
                        onBack = { if (authBackStack.size > 1) authBackStack.removeAt(authBackStack.lastIndex) },
                    )
                }
            },
        )
        return
    }

    // Authenticated App Shell — 4 cohesive Bottom Navigation hubs with independent preserved
    // back-stacks and scroll state (Now in Android multi-tab pattern).
    // Settings, detail screens, and editors hide the bottom navigation and shell TopAppBar.
    var activeTabKey by rememberSaveable { mutableStateOf("tab_home") }
    val activeTab: OdometrixKey = when (activeTabKey) {
        "tab_overview" -> OdometrixKey.Overview
        "tab_battery" -> OdometrixKey.Battery
        "tab_charging" -> OdometrixKey.Charging
        "tab_trips" -> OdometrixKey.Trips
        else -> OdometrixKey.Home
    }
    fun tabKeyFor(dest: OdometrixKey): String = when (dest) {
        OdometrixKey.Home -> "tab_home"
        OdometrixKey.Overview -> "tab_overview"
        OdometrixKey.Battery -> "tab_battery"
        OdometrixKey.Charging -> "tab_charging"
        OdometrixKey.Trips -> "tab_trips"
        else -> "tab_home"
    }
    val tabBackStacks = remember {
        mapOf<OdometrixKey, androidx.compose.runtime.snapshots.SnapshotStateList<OdometrixKey>>(
            OdometrixKey.Home to mutableStateListOf(OdometrixKey.Home),
            OdometrixKey.Overview to mutableStateListOf(OdometrixKey.Overview),
            OdometrixKey.Battery to mutableStateListOf(OdometrixKey.Battery),
            OdometrixKey.Charging to mutableStateListOf(OdometrixKey.Charging),
            OdometrixKey.Trips to mutableStateListOf(OdometrixKey.Trips),
        )
    }
    val activeBackStack = tabBackStacks[activeTab] ?: tabBackStacks.getValue(OdometrixKey.Home)
    val currentKey = activeBackStack.lastOrNull() ?: activeTab
    val saveableStateHolder = rememberSaveableStateHolder()
    val haptics = rememberAppHaptics()

    val vehicle = session.selectedVehicle
    val units = session.preferences.units
    val isPickup = VehicleCapabilities.isPickup(vehicle?.model)

    val dashboardVm: DashboardViewModel = hiltViewModel()
    val controlsVm: app.odometrix.feature.dashboards.VehicleControlsViewModel = hiltViewModel()
    val healthVm: VehicleHealthViewModel = hiltViewModel()
    val ownershipVm: OwnershipViewModel = hiltViewModel()
    val phantomVm: PhantomDrainViewModel = hiltViewModel()
    val chargingVm: ChargingViewModel = hiltViewModel()
    val tripsVm: TripsViewModel = hiltViewModel()

    val hazeState = rememberHazeState()
    val appScope = rememberCoroutineScope()
    val topAppBarScrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(rememberTopAppBarState())
    var showVehicleSwitcher by rememberSaveable { mutableStateOf(false) }

    fun pushRoute(dest: OdometrixKey) {
        activeBackStack.add(dest)
    }

    fun navigateTopLevel(dest: OdometrixKey) {
        haptics.tabSwitch()
        if (dest == activeTab) {
            // Re-tapping the active hub pops back to its root and smoothly scrolls to top
            while (activeBackStack.size > 1) {
                activeBackStack.removeAt(activeBackStack.lastIndex)
            }
            dest.dashboardScrollSlug()?.let { slug ->
                topAppBarScrollBehavior.state.heightOffset = 0f
                topAppBarScrollBehavior.state.contentOffset = 0f
                appScope.launch {
                    dashboardVm.scrollToTop(slug)
                }
            }
        } else if (dest in tabBackStacks) {
            // Switching to an unselected destination preserves its saved scroll position
            activeTabKey = tabKeyFor(dest)
        } else {
            activeBackStack.clear()
            activeBackStack.add(dest)
        }
    }

    fun popBack() {
        when {
            activeBackStack.size > 1 -> activeBackStack.removeAt(activeBackStack.lastIndex)
            activeTab != OdometrixKey.Home -> activeTabKey = "tab_home"
        }
    }

    val topLevelKeys = remember {
        setOf<OdometrixKey>(
            OdometrixKey.Home,
            OdometrixKey.Overview,
            OdometrixKey.Battery,
            OdometrixKey.Charging,
            OdometrixKey.Trips,
        )
    }
    val isTopLevel = currentKey in topLevelKeys

    data class BottomNavSpec(
        val key: OdometrixKey,
        val label: String,
        val iconName: String,
    )

    val primaryNavItems = listOf(
        BottomNavSpec(OdometrixKey.Home, "Home", "home"),
        BottomNavSpec(OdometrixKey.Overview, "Vehicle", if (isPickup) "pickup" else "suv"),
        BottomNavSpec(OdometrixKey.Battery, "Battery", "battery"),
        BottomNavSpec(OdometrixKey.Charging, "Charging", "zap"),
        BottomNavSpec(OdometrixKey.Trips, "Trips", "route"),
    )

    val adaptiveInfo = currentWindowAdaptiveInfo()
    val adaptiveSuiteType = NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(adaptiveInfo)
    val isExpandedScreen = adaptiveInfo.windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
    val layoutType = if (isTopLevel) adaptiveSuiteType else NavigationSuiteType.None

    val context = LocalContext.current
    LaunchedEffect(pendingNavTab) {
        val tab = pendingNavTab ?: return@LaunchedEffect
        val dest = when (tab) {
            "battery" -> OdometrixKey.Battery
            "charging" -> OdometrixKey.Charging
            "trips" -> OdometrixKey.Trips
            else -> OdometrixKey.Overview
        }
        activeTabKey = tabKeyFor(dest)
        tabBackStacks[dest]?.let { stack ->
            while (stack.size > 1) stack.removeAt(stack.lastIndex)
        }
        onConsumeNavTab()
    }

    LaunchedEffect(vehicle?.id, vehicle?.effectiveName) {
        val activeVehicle = vehicle ?: return@LaunchedEffect
        runCatching {
            val chargingShortcut = ShortcutInfoCompat.Builder(context, "dynamic_charging")
                .setShortLabel("Charging")
                .setLongLabel("${activeVehicle.effectiveName} Charging")
                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_charging))
                .setIntent(
                    Intent(Intent.ACTION_VIEW, Uri.parse("riviamigo://nav/charging")).apply {
                        setPackage(context.packageName)
                    },
                )
                .build()
            val tripsShortcut = ShortcutInfoCompat.Builder(context, "dynamic_trips")
                .setShortLabel("Trips")
                .setLongLabel("${activeVehicle.effectiveName} Trips")
                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_trips))
                .setIntent(
                    Intent(Intent.ACTION_VIEW, Uri.parse("riviamigo://nav/trips")).apply {
                        setPackage(context.packageName)
                    },
                )
                .build()
            ShortcutManagerCompat.setDynamicShortcuts(context, listOf(chargingShortcut, tripsShortcut))
        }
    }

    var hasLocalNetPermission by remember {
        mutableStateOf(LocalNetworkHelper.hasLocalNetworkPermission(context))
    }
    val localNetLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasLocalNetPermission = granted || LocalNetworkHelper.hasLocalNetworkPermission(context)
        if (hasLocalNetPermission) {
            shellVm.sessionRepo.retryConnectionNow()
        }
    }
    val needsLocalNetworkGrant = remember(session.activeServer?.baseUrl, hasLocalNetPermission) {
        LocalNetworkHelper.requiresRuntimePermission() &&
            LocalNetworkHelper.isLocalNetworkUrl(session.activeServer?.baseUrl) &&
            !hasLocalNetPermission
    }

    var hasNotificationPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var notifPromptHandled by rememberSaveable { mutableStateOf(false) }
    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotificationPermission = granted
        notifPromptHandled = true
    }
    val shouldPromptLiveUpdates = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        !hasNotificationPermission &&
        !notifPromptHandled &&
            isActiveLiveSession

    LaunchedEffect(activeTab, currentKey) {
        topAppBarScrollBehavior.state.heightOffset = 0f
        topAppBarScrollBehavior.state.contentOffset = 0f
    }

    CompositionLocalProvider(LocalHazeState provides hazeState) {
        NavigationSuiteScaffold(
            layoutType = layoutType,
            navigationSuiteColors = NavigationSuiteDefaults.colors(
                navigationBarContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f),
                navigationRailContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f),
            ),
            navigationSuiteItems = {
                primaryNavItems.forEach { spec ->
                    val selected = activeTab == spec.key
                    item(
                        selected = selected,
                        onClick = { navigateTopLevel(spec.key) },
                        icon = {
                            AppIcon(
                                name = spec.iconName,
                                contentDescription = spec.label,
                                tint = if (selected) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(22.dp),
                            )
                        },
                        label = {
                            Text(
                                text = spec.label,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        },
                    )
                }
            },
        ) {
            val navContent: @Composable (PaddingValues) -> Unit = { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(state = hazeState)
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding),
                ) {
                    if (isTopLevel) {
                        if (needsLocalNetworkGrant) {
                            AppStatusBanner(
                                title = "Local network permission required",
                                message = "Android 17 requires Local Network access to connect to your self-hosted LAN server.",
                                actionLabel = "Allow",
                                isWarning = true,
                                onAction = {
                                    localNetLauncher.launch(LocalNetworkHelper.PERMISSION_ACCESS_LOCAL_NETWORK)
                                },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        } else if (shouldPromptLiveUpdates) {
                            AppStatusBanner(
                                title = "Enable Live Updates",
                                message = "Follow live charging progress and active drive ETA on your lock screen and status bar.",
                                actionLabel = "Enable",
                                isWarning = false,
                                onAction = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }

                        // Priority AppStatusBanner (Gateway > Offline > Update)
                        when (session.bannerKind) {
                            AppBannerKind.GATEWAY_EXPIRED -> AppStatusBanner(
                                title = "Gateway sign-in expired",
                                message = "Re-authenticate with your reverse proxy to resume live telemetry.",
                                actionLabel = "Reload",
                                isWarning = true,
                                onAction = shellVm.sessionRepo::retryConnectionNow,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                            AppBannerKind.OFFLINE_READ_ONLY -> AppStatusBanner(
                                title = "Offline read-only mode",
                                message = "Showing cached telemetry (up to 24h) while reconnecting to your server.",
                                actionLabel = "Retry now",
                                isWarning = true,
                                onAction = shellVm.sessionRepo::retryConnectionNow,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                            AppBannerKind.UPDATE_AVAILABLE -> AppStatusBanner(
                                title = "Update available",
                                message = "A newer Odometrix release is available.",
                                actionLabel = "Settings",
                                isWarning = false,
                                onAction = { pushRoute(OdometrixKey.Settings("appearance")) },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                            AppBannerKind.NONE -> Unit
                        }

                        if (vehicle?.renewalRecommended == true) {
                            AppStatusBanner(
                                title = "Estimated Rivian login renewal recommended",
                                message = "Renew credentials before the estimated 180-day window expires.",
                                actionLabel = "Renew",
                                isWarning = true,
                                onAction = { pushRoute(OdometrixKey.Connect(vehicle.id)) },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    }

                    if (session.vehicles.isEmpty() && isTopLevel) {
                        NoVehicleEmptyState(
                            onConnectClick = { pushRoute(OdometrixKey.Connect(null)) },
                            errorMessage = session.vehiclesError,
                            onRetryClick = { shellVm.viewModelScope.launch { shellVm.sessionRepo.refreshVehicles() } },
                        )
                    } else {
                        saveableStateHolder.SaveableStateProvider(key = activeTabKey) {
                            SharedTransitionLayout {
                                CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                            NavDisplay(
                                backStack = activeBackStack,
                                onBack = ::popBack,
                                transitionSpec = {
                                    if (activeBackStack.size > 1) {
                                        // Gmail-style container-expand transition when opening trips, charging sessions, or settings
                                        (scaleIn(
                                            initialScale = 0.88f,
                                            transformOrigin = TransformOrigin(0.5f, 0.35f),
                                            animationSpec = spring(
                                                dampingRatio = 0.86f,
                                                stiffness = Spring.StiffnessMediumLow,
                                            ),
                                        ) + slideInVertically(
                                            animationSpec = spring(
                                                dampingRatio = 0.88f,
                                                stiffness = Spring.StiffnessMediumLow,
                                            ),
                                        ) { it / 7 } + fadeIn(tween(220))) togetherWith
                                            (scaleOut(targetScale = 0.94f, animationSpec = tween(260)) + fadeOut(tween(180)))
                                    } else {
                                        // Crisp crossfade when switching top-level navigation hubs
                                        (fadeIn(tween(180)) + scaleIn(initialScale = 0.99f, animationSpec = tween(200))) togetherWith
                                            fadeOut(tween(120))
                                    }
                                },
                            popTransitionSpec = {
                                // Gmail-style container-collapse back into list
                                (scaleIn(
                                    initialScale = 0.94f,
                                    animationSpec = spring(dampingRatio = 0.90f, stiffness = Spring.StiffnessMedium),
                                ) + fadeIn(tween(220))) togetherWith
                                    (scaleOut(
                                        targetScale = 0.88f,
                                        transformOrigin = TransformOrigin(0.5f, 0.35f),
                                        animationSpec = tween(220),
                                    ) + slideOutVertically(animationSpec = tween(220)) { it / 7 } + fadeOut(tween(180)))
                            },
                            predictivePopTransitionSpec = { edge ->
                                (scaleIn(initialScale = 0.92f) + fadeIn()) togetherWith
                                    (scaleOut(targetScale = 0.88f) + slideOutHorizontally {
                                        if (edge == NavigationEvent.EDGE_RIGHT) -it / 6 else it / 6
                                    } + fadeOut())
                            },
                            entryProvider = entryProvider {
                                // 0. Home Hub — executive cross-tab summary landing screen
                                entry<OdometrixKey.Home> {
                                    app.odometrix.feature.dashboards.HomeSummaryScreen(
                                        dashboardViewModel = dashboardVm,
                                        controlsViewModel = controlsVm,
                                        onOpenVehicleTab = { navigateTopLevel(OdometrixKey.Overview) },
                                        onOpenBatteryTab = { navigateTopLevel(OdometrixKey.Battery) },
                                        onOpenChargingTab = { navigateTopLevel(OdometrixKey.Charging) },
                                        onOpenTripsTab = { navigateTopLevel(OdometrixKey.Trips) },
                                        onOpenActiveCharge = { sessionId ->
                                            if (sessionId != null) {
                                                pushRoute(OdometrixKey.ChargeSessionDetail(sessionId))
                                            } else {
                                                navigateTopLevel(OdometrixKey.Charging)
                                            }
                                        },
                                        onOpenActiveDrive = { tripId ->
                                            if (tripId != null) {
                                                pushRoute(OdometrixKey.TripDetail(tripId))
                                            } else {
                                                navigateTopLevel(OdometrixKey.Trips)
                                            }
                                        },
                                    )
                                }

                                // 1. Vehicle Hub — detailed status, R2 controls, diagnostics, optional ownership
                                entry<OdometrixKey.Overview> {
                                    val healthUi by healthVm.ui.collectAsState()
                                    val ownershipUi by ownershipVm.ui.collectAsState()
                                    val controlsUi by controlsVm.uiState.collectAsState()
                                    var showFullFirmwareHistory by rememberSaveable { mutableStateOf(false) }
                                    var showPreconditionSheet by remember { mutableStateOf(false) }
                                    var showSendLocationSheet by remember { mutableStateOf(false) }
                                    val canControl = vehicle != null && !vehicle.isDemo && vehicle.membershipRole in setOf("owner", "manager")

                                    LaunchedEffect(vehicle?.id, session.preferences.ownershipEnabled) {
                                        vehicle?.id?.let { vid ->
                                            controlsVm.loadForVehicle(vid)
                                            healthVm.load(vid)
                                            if (session.preferences.ownershipEnabled) {
                                                ownershipVm.load(vid)
                                            }
                                        }
                                    }

                                    if (showPreconditionSheet && vehicle != null) {
                                        app.odometrix.feature.dashboards.PreconditionSheet(
                                            units = units,
                                            isSending = controlsUi.executingAction == "precondition_now",
                                            onDismiss = { showPreconditionSheet = false },
                                            onConfirm = { tempC, defrost -> controlsVm.preconditionNow(vehicle.id, tempC, defrost) },
                                        )
                                    }

                                    if (showSendLocationSheet && vehicle != null) {
                                        app.odometrix.feature.dashboards.SendLocationSheet(
                                            ui = controlsUi,
                                            onSearch = controlsVm::searchPlaces,
                                            onDismiss = { showSendLocationSheet = false },
                                            onSend = { lat, lng, name, address -> controlsVm.sendLocation(vehicle.id, lat, lng, name, address) },
                                        )
                                    }

                                    DashboardPageShell(
                                        slug = "dashboard",
                                        title = "Overview",
                                        viewModel = dashboardVm,
                                        showTitle = false,
                                        showEfficiencyToggle = true,
                                        extraFilterSummary = if (session.preferences.ownershipEnabled && ownershipUi.horizon == "project") {
                                            "Projected TCO"
                                        } else if (session.preferences.ownershipEnabled && ownershipUi.data?.isEffectivelyConfigured == true) {
                                            "To Date"
                                        } else null,
                                        extraFilterVisibleForKeys = { keys ->
                                            keys.any { (it as? String)?.startsWith("ownership-") == true }
                                        },
                                        extraFilterSheetContent = if (session.preferences.ownershipEnabled && ownershipUi.data?.isEffectivelyConfigured == true) {
                                            {
                                                val projYears = ownershipUi.data?.resolvedProjectionYears ?: 5
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Text(
                                                        text = "Ownership Horizon",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                                        listOf("to_date" to "To Date", "project" to "Project (${projYears}y)").forEachIndexed { idx, (k, l) ->
                                                            SegmentedButton(
                                                                selected = ownershipUi.horizon == k,
                                                                onClick = {
                                                                    haptics.toggle(true)
                                                                    ownershipVm.setHorizon(k)
                                                                },
                                                                shape = SegmentedButtonDefaults.itemShape(idx, 2),
                                                            ) { Text(l) }
                                                        }
                                                    }
                                                }
                                            }
                                        } else null,
                                        onRefreshExtra = {
                                            vehicle?.id?.let { vid ->
                                                healthVm.load(vid, isRefresh = true)
                                                if (session.preferences.ownershipEnabled) {
                                                    ownershipVm.load(vid, isRefresh = true)
                                                }
                                            }
                                        },
                                        onOpenVehicleStatus = vehicle?.id?.let { vid ->
                                            { pushRoute(OdometrixKey.VehicleSpatialStatus(vid)) }
                                        },
                                        extraBottomItems = {
                                            if (vehicle != null && canControl) {
                                                item(key = "vehicle-controls-section") {
                                                    app.odometrix.feature.dashboards.VehicleControlsSection(
                                                        vehicleId = vehicle.id,
                                                        ui = controlsUi,
                                                        canControl = canControl,
                                                        onExecute = { d -> controlsVm.executeAction(vehicle.id, d.action, d.label) },
                                                        onOpenPrecondition = { showPreconditionSheet = true },
                                                        onOpenSendLocation = { showSendLocationSheet = true },
                                                        onOpenPhoneKeySettings = { pushRoute(OdometrixKey.Settings("vehicles")) },
                                                    )
                                                }
                                            }
                                            vehicleHealthSectionItems(
                                                ui = healthUi,
                                                vehicle = vehicle,
                                                serverBaseUrl = session.activeServer?.baseUrl,
                                                units = units,
                                                showTitle = false,
                                                showHeroAndTires = false,
                                                showFullHistory = showFullFirmwareHistory,
                                                onToggleFullHistory = { showFullFirmwareHistory = !showFullFirmwareHistory },
                                                onRetry = { vehicle?.id?.let { healthVm.load(it, isRefresh = true) } },
                                            )
                                            if (session.preferences.ownershipEnabled) {
                                                ownershipSectionItems(
                                                    ui = ownershipUi,
                                                    units = units,
                                                    onOpenOwnershipSettings = { pushRoute(OdometrixKey.Settings("ownership")) },
                                                    onSelectHorizon = ownershipVm::setHorizon,
                                                    onToggleNetOfResale = { ownershipVm.setShowNetOfResale(!ownershipUi.showNetOfResale) },
                                                    onRetry = { vehicle?.id?.let { ownershipVm.load(it, isRefresh = true) } },
                                                    showTitle = false,
                                                    embedded = true,
                                                    showInlineHorizonToggle = false,
                                                )
                                            }
                                        },
                                    )
                                }

                                entry<OdometrixKey.VehicleSpatialStatus> { key ->
                                    VehicleSpatialStatusScreen(
                                        vehicleId = key.vehicleId,
                                        dashboardViewModel = dashboardVm,
                                        controlsViewModel = controlsVm,
                                        onOpenPhoneKeySettings = { pushRoute(OdometrixKey.Settings("vehicles")) },
                                        onBack = ::popBack,
                                    )
                                }

                                // 2. Battery Hub — single unified scrollable page (Battery Health & SoC + Phantom Drain)
                                entry<OdometrixKey.Battery> {
                                    val phantomUi by phantomVm.ui.collectAsState()
                                    val localPrefs by dashboardVm.localPrefs.collectAsState()

                                    LaunchedEffect(vehicle?.id, localPrefs.selectedTimeframePreset) {
                                        vehicle?.id?.let { vid ->
                                            phantomVm.load(
                                                vehicleId = vid,
                                                includeExcluded = phantomUi.includeExcluded,
                                                preset = localPrefs.selectedTimeframePreset,
                                            )
                                        }
                                    }

                                    val idleFastScrollEntries = remember(phantomUi.periods, phantomUi.searchQuery) {
                                        buildIdleDrainFastScrollEntries(phantomUi.periods, phantomUi.searchQuery)
                                    }

                                    val tokens = OdometrixTheme.tokens
                                    val avgDrainPerHr = phantomUi.periods.mapNotNull { it.drainPctPerHour }.takeIf { it.isNotEmpty() }?.average()
                                    val drainTone = when {
                                        avgDrainPerHr == null -> null
                                        avgDrainPerHr <= 0.15 -> tokens.statusPositive
                                        avgDrainPerHr <= 0.40 -> tokens.statusWarning
                                        else -> tokens.statusDanger
                                    }

                                    DashboardPageShell(
                                        slug = "battery",
                                        title = "Battery",
                                        viewModel = dashboardVm,
                                        showTitle = false,
                                        fastScrollEntries = idleFastScrollEntries,
                                        heroExtraStats = listOf(
                                            CompactHeroStat(
                                                label = "Drain",
                                                value = avgDrainPerHr?.let { "${"%.2f".format(it)}%/h" } ?: "—",
                                                valueColor = drainTone,
                                            ),
                                        ),
                                        secondaryDetailsLabel = "Drain Details",
                                        secondaryDetailsIcon = Icons.Rounded.BarChart,
                                        secondaryDetailsSheetContent = {
                                            PhantomDrainAnalyticsSheetContent(
                                                ui = phantomUi,
                                                units = units,
                                                onSelectWindow = phantomVm::selectParkedWindow,
                                            )
                                        },
                                        extraFilterSummary = if (phantomUi.includeExcluded) "Excluded shown" else null,
                                        extraFilterVisibleForKeys = { keys ->
                                            keys.any { (it as? String)?.startsWith("phantom-") == true }
                                        },
                                        extraFilterSheetContent = {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "Include excluded idle periods",
                                                        style = MaterialTheme.typography.titleSmall,
                                                    )
                                                    Text(
                                                        text = "Show short or invalidated parked periods in Phantom Drain",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                Switch(
                                                    checked = phantomUi.includeExcluded,
                                                    onCheckedChange = { checked ->
                                                        haptics.toggle(checked)
                                                        vehicle?.id?.let { vid ->
                                                            phantomVm.load(
                                                                vehicleId = vid,
                                                                includeExcluded = checked,
                                                                preset = localPrefs.selectedTimeframePreset,
                                                                userRefresh = true,
                                                            )
                                                        }
                                                    },
                                                )
                                            }
                                        },
                                        onRefreshExtra = {
                                            vehicle?.id?.let { vid ->
                                                phantomVm.load(
                                                    vehicleId = vid,
                                                    includeExcluded = phantomUi.includeExcluded,
                                                    preset = localPrefs.selectedTimeframePreset,
                                                    userRefresh = true,
                                                )
                                                dashboardVm.loadBatteryExtras(
                                                    vid,
                                                    app.odometrix.core.data.TimeframeBounds.fromPreset(localPrefs.selectedTimeframePreset),
                                                )
                                            }
                                        },
                                        onOpenTrip = { tripId -> pushRoute(OdometrixKey.TripDetail(tripId)) },
                                        onOpenCharge = { sessionId -> pushRoute(OdometrixKey.ChargeSessionDetail(sessionId)) },
                                        onOpenDailyTimeline = { pushRoute(OdometrixKey.DailyTimeline) },
                                        extraBottomItems = {
                                            phantomDrainSectionItems(
                                                ui = phantomUi,
                                                units = units,
                                                onSelectWindow = phantomVm::selectParkedWindow,
                                                onUpdateSearch = phantomVm::updateSearch,
                                                onToggleExcluded = null,
                                                onRetry = {
                                                    vehicle?.id?.let { vid ->
                                                        phantomVm.load(
                                                            vehicleId = vid,
                                                            includeExcluded = phantomUi.includeExcluded,
                                                            preset = localPrefs.selectedTimeframePreset,
                                                            userRefresh = true,
                                                        )
                                                    }
                                                },
                                                showSectionHeader = true,
                                                showAnalyticsInline = false,
                                            )
                                        },
                                    )
                                }

                                entry<OdometrixKey.DailyTimeline> {
                                    app.odometrix.feature.battery.DailyTimelineScreen(
                                        onBack = ::popBack,
                                    )
                                }

                                entry<OdometrixKey.PhantomDrain> {
                                    PhantomDrainScreen(
                                        viewModel = phantomVm,
                                        onBack = ::popBack,
                                        embedded = false,
                                    )
                                }

                                // 3. Charging Hub — adaptive ListDetailPaneScaffold on expanded tablets/foldables,
                                //    single-pane SharedTransitionLayout on phones
                                entry<OdometrixKey.Charging> {
                                    CompositionLocalProvider(LocalAnimatedVisibilityScope provides LocalNavAnimatedContentScope.current) {
                                        val ownershipUi by ownershipVm.ui.collectAsState()
                                        LaunchedEffect(vehicle?.id, session.preferences.ownershipEnabled) {
                                            if (session.preferences.ownershipEnabled) {
                                                vehicle?.id?.let { ownershipVm.load(it) }
                                            }
                                        }
                                        if (isExpandedScreen) {
                                            val navigator = rememberListDetailPaneScaffoldNavigator<String>()
                                            val detailScope = rememberCoroutineScope()
                                            ListDetailPaneScaffold(
                                                directive = navigator.scaffoldDirective,
                                                value = navigator.scaffoldValue,
                                                listPane = {
                                                    AnimatedPane {
                                                        ChargingDashboardScreen(
                                                            dashboardViewModel = dashboardVm,
                                                            chargingViewModel = chargingVm,
                                                            onOpenSession = { id ->
                                                                detailScope.launch {
                                                                    navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, id)
                                                                }
                                                            },
                                                            ownershipEnabled = session.preferences.ownershipEnabled,
                                                            ownershipSummary = ownershipUi.data,
                                                            onOpenOwnershipSettings = { pushRoute(OdometrixKey.Settings("ownership")) },
                                                            onOpenOwnershipFull = { pushRoute(OdometrixKey.Ownership) },
                                                        )
                                                    }
                                                },
                                                detailPane = {
                                                    AnimatedPane {
                                                        val selectedId = navigator.currentDestination?.contentKey
                                                        if (selectedId != null) {
                                                            val vm: ChargeSessionDetailViewModel = hiltViewModel()
                                                            ChargeSessionDetailScreen(
                                                                sessionId = selectedId,
                                                                viewModel = vm,
                                                                onBack = { detailScope.launch { navigator.navigateBack() } },
                                                            )
                                                        } else {
                                                            Box(
                                                                modifier = Modifier
                                                                    .fillMaxSize()
                                                                    .padding(32.dp),
                                                                contentAlignment = Alignment.Center,
                                                            ) {
                                                                ExpressiveEmptyState(
                                                                    icon = Icons.Rounded.EvStation,
                                                                    title = "Select a Charge Session",
                                                                    message = "Pick any charging session on the left to inspect its power curve, energy added, cost, and location.",
                                                                )
                                                            }
                                                        }
                                                    }
                                                },
                                            )
                                        } else {
                                            ChargingDashboardScreen(
                                                dashboardViewModel = dashboardVm,
                                                chargingViewModel = chargingVm,
                                                onOpenSession = { id -> pushRoute(OdometrixKey.ChargeSessionDetail(id)) },
                                                ownershipEnabled = session.preferences.ownershipEnabled,
                                                ownershipSummary = ownershipUi.data,
                                                onOpenOwnershipSettings = { pushRoute(OdometrixKey.Settings("ownership")) },
                                                onOpenOwnershipFull = { pushRoute(OdometrixKey.Ownership) },
                                            )
                                        }
                                    }
                                }
                                entry<OdometrixKey.ChargeSessionDetail> { key ->
                                    CompositionLocalProvider(LocalAnimatedVisibilityScope provides LocalNavAnimatedContentScope.current) {
                                        val vm: ChargeSessionDetailViewModel = hiltViewModel()
                                        ChargeSessionDetailScreen(
                                            sessionId = key.sessionId,
                                            viewModel = vm,
                                            onBack = ::popBack,
                                        )
                                    }
                                }

                                // 4. Trips Hub — adaptive ListDetailPaneScaffold on expanded tablets/foldables,
                                //    single-pane SharedTransitionLayout on phones
                                entry<OdometrixKey.Trips> {
                                    CompositionLocalProvider(LocalAnimatedVisibilityScope provides LocalNavAnimatedContentScope.current) {
                                        if (isExpandedScreen) {
                                            val navigator = rememberListDetailPaneScaffoldNavigator<String>()
                                            val detailScope = rememberCoroutineScope()
                                            ListDetailPaneScaffold(
                                                directive = navigator.scaffoldDirective,
                                                value = navigator.scaffoldValue,
                                                listPane = {
                                                    AnimatedPane {
                                                        TripsDashboardScreen(
                                                            dashboardViewModel = dashboardVm,
                                                            tripsViewModel = tripsVm,
                                                            onOpenTrip = { id ->
                                                                detailScope.launch {
                                                                    navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, id)
                                                                }
                                                            },
                                                            onOpenChargeSession = { cid -> pushRoute(OdometrixKey.ChargeSessionDetail(cid)) },
                                                        )
                                                    }
                                                },
                                                detailPane = {
                                                    AnimatedPane {
                                                        val selectedId = navigator.currentDestination?.contentKey
                                                        if (selectedId != null) {
                                                            val vm: TripDetailViewModel = hiltViewModel()
                                                            TripDetailScreen(
                                                                tripId = selectedId,
                                                                viewModel = vm,
                                                                onBack = { detailScope.launch { navigator.navigateBack() } },
                                                            )
                                                        } else {
                                                            Box(
                                                                modifier = Modifier
                                                                    .fillMaxSize()
                                                                    .padding(32.dp),
                                                                contentAlignment = Alignment.Center,
                                                            ) {
                                                                ExpressiveEmptyState(
                                                                    icon = Icons.Rounded.Route,
                                                                    title = "Select a Trip",
                                                                    message = "Pick any recorded trip on the left to explore its route map, elevation, speed, and efficiency breakdown.",
                                                                )
                                                            }
                                                        }
                                                    }
                                                },
                                            )
                                        } else {
                                            TripsDashboardScreen(
                                                dashboardViewModel = dashboardVm,
                                                tripsViewModel = tripsVm,
                                                onOpenTrip = { id -> pushRoute(OdometrixKey.TripDetail(id)) },
                                                onOpenChargeSession = { cid -> pushRoute(OdometrixKey.ChargeSessionDetail(cid)) },
                                            )
                                        }
                                    }
                                }
                                entry<OdometrixKey.TripDetail> { key ->
                                    CompositionLocalProvider(LocalAnimatedVisibilityScope provides LocalNavAnimatedContentScope.current) {
                                        val vm: TripDetailViewModel = hiltViewModel()
                                        TripDetailScreen(
                                            tripId = key.tripId,
                                            viewModel = vm,
                                            onBack = ::popBack,
                                        )
                                    }
                                }

                                // Direct routes (kept for deep-links or internal jumps)
                                entry<OdometrixKey.Efficiency> {
                                    EfficiencyDashboardScreen(dashboardViewModel = dashboardVm, showTitle = true)
                                }
                                entry<OdometrixKey.VehicleHealth> {
                                    VehicleHealthScreen(viewModel = healthVm, showTitle = true)
                                }
                                entry<OdometrixKey.Ownership> {
                                    OwnershipScreen(
                                        viewModel = ownershipVm,
                                        onOpenOwnershipSettings = { pushRoute(OdometrixKey.Settings("ownership")) },
                                        showTitle = true,
                                    )
                                }
                                entry<OdometrixKey.CustomDashboard> { key ->
                                    Scaffold(
                                        containerColor = MaterialTheme.colorScheme.background,
                                        contentWindowInsets = WindowInsets.safeDrawing,
                                        topBar = {
                                            TopAppBar(
                                                title = { Text(key.slug.replaceFirstChar { it.uppercase() }) },
                                                navigationIcon = {
                                                    IconButton(onClick = ::popBack) {
                                                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                                                    }
                                                },
                                            )
                                        },
                                    ) { pad ->
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(pad)
                                                .consumeWindowInsets(pad),
                                        ) {
                                            DashboardPageShell(
                                                slug = key.slug,
                                                title = key.slug.replaceFirstChar { it.uppercase() },
                                                viewModel = dashboardVm,
                                                showTitle = false,
                                            )
                                        }
                                    }
                                }
                                entry<OdometrixKey.Connect> { key ->
                                    val vm: ConnectViewModel = hiltViewModel()
                                    ConnectWizardScreen(
                                        refreshVehicleId = key.refreshVehicleId,
                                        viewModel = vm,
                                        onDone = { navigateTopLevel(OdometrixKey.Overview) },
                                        onBack = ::popBack,
                                    )
                                }
                                entry<OdometrixKey.Settings> { key ->
                                    val vm: SettingsViewModel = hiltViewModel()
                                    SettingsScreen(
                                        initialSectionId = key.sectionId,
                                        viewModel = vm,
                                        onOpenConnect = { vid -> pushRoute(OdometrixKey.Connect(vid)) },
                                        onOpenThemeStudio = { tid -> pushRoute(OdometrixKey.ThemeStudio(tid)) },
                                        onBack = ::popBack,
                                    )
                                }
                                entry<OdometrixKey.ThemeStudio> { key ->
                                    ThemeStudioScreen(
                                        themeId = key.themeId,
                                        onPreviewTheme = shellVm.sessionRepo::setFullAppPreviewTheme,
                                        onBack = ::popBack,
                                    )
                                }
                            },
                        )
                                }
                            }
                        }
                    }
                }
            }

            // Single stable Scaffold slot across top-level & detail routes so SaveableStateProvider,
            // SharedTransitionLayout, and NavDisplay are NEVER torn down on push/pop (preserving exact
            // LazyColumn scroll offsets and smooth shared-element transitions on back navigation).
            Scaffold(
                modifier = if (isTopLevel) {
                    Modifier.nestedScroll(topAppBarScrollBehavior.nestedScrollConnection)
                } else {
                    Modifier
                },
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = if (isTopLevel) {
                    ScaffoldDefaults.contentWindowInsets
                } else {
                    WindowInsets(0, 0, 0, 0)
                },
                snackbarHost = { app.odometrix.core.designsystem.ExpressiveSnackbarHost(snackbarHostState) },
                topBar = {
                    if (isTopLevel) {
                        TopAppBar(
                            scrollBehavior = topAppBarScrollBehavior,
                            modifier = Modifier.riviamigoHazeBar(
                                hazeState = hazeState,
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                blurRadius = 22.dp,
                                tintAlpha = 0.74f,
                            ),
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = Color.Transparent,
                                scrolledContainerColor = Color.Transparent,
                            ),
                            navigationIcon = {
                                RiviamigoBrandMark(
                                    size = 32.dp,
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp),
                                )
                            },
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (vehicle != null) {
                                        Surface(
                                            onClick = {
                                                haptics.click()
                                                showVehicleSwitcher = true
                                            },
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f, fill = false),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = vehicle.effectiveName,
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (vehicle.isDemo) {
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = MaterialTheme.colorScheme.tertiaryContainer,
                                                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                                    ) {
                                                        Text(
                                                            text = "Demo",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                        )
                                                    }
                                                }
                                                Icon(
                                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                                    contentDescription = "Switch vehicle",
                                                    modifier = Modifier.size(16.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                    if (activeTab != OdometrixKey.Home) {
                                        TopBarLiveStatusPill(
                                            shellVm = shellVm,
                                            dashboardVm = dashboardVm,
                                            collectionPaused = vehicle?.collectionPaused == true,
                                        )
                                    }
                                }
                            },
                            actions = {
                                FilledTonalIconButton(
                                    onClick = {
                                        haptics.click()
                                        pushRoute(OdometrixKey.Settings())
                                    },
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                    modifier = Modifier
                                        .padding(end = 8.dp)
                                        .size(38.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = "Settings",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            },
                        )
                    }
                },
            ) { innerPadding ->
                navContent(if (isTopLevel) innerPadding else PaddingValues(0.dp))
            }

            if (showVehicleSwitcher) {
                ModalBottomSheet(
                    onDismissRequest = { showVehicleSwitcher = false },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ExpressiveSectionHeader(
                            title = "Select Vehicle",
                            subtitle = "${session.vehicles.size} connected",
                        )
                        session.vehicles.forEach { v ->
                            val isSelected = v.id == vehicle?.id
                            Surface(
                                onClick = {
                                    haptics.toggle(true)
                                    shellVm.sessionRepo.selectVehicle(v.id)
                                    showVehicleSwitcher = false
                                },
                                shape = MaterialTheme.shapes.large,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = if (VehicleCapabilities.isPickup(v.model)) Icons.Rounded.LocalShipping else Icons.Rounded.DirectionsCar,
                                        contentDescription = null,
                                        tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                                    )
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = v.effectiveName,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                            )
                                            if (v.isDemo) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                                ) {
                                                    Text(
                                                        text = "Demo",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = listOfNotNull(v.year?.toString(), v.model, v.trim)
                                                .joinToString(" · ")
                                                .ifBlank { "Rivian" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    haptics.click()
                                    showVehicleSwitcher = false
                                    pushRoute(OdometrixKey.Settings("vehicles"))
                                },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Manage")
                            }
                            FilledTonalButton(
                                onClick = {
                                    haptics.click()
                                    showVehicleSwitcher = false
                                    pushRoute(OdometrixKey.Connect(null))
                                },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Connect")
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Isolated top-bar live status pill so frequent WebSocket telemetry ticks and background sync pulses
 * only recompose this compact badge rather than the root navigation shell and active screens.
 */
@Composable
private fun TopBarLiveStatusPill(
    shellVm: AppShellViewModel,
    dashboardVm: DashboardViewModel,
    collectionPaused: Boolean,
) {
    val liveStatus by shellVm.liveStatus.collectAsState()
    val liveConn by shellVm.liveConnection.collectAsState()
    val isBackgroundSyncing by dashboardVm.isBackgroundSyncing.collectAsState()
    val tokens = OdometrixTheme.tokens

    val stateLabel = when {
        collectionPaused -> "Paused"
        liveStatus?.needsReauth == true || liveStatus?.workerHealth in setOf(
            "error",
            "stale",
            "degraded"
        ) -> "Feed unhealthy"

        liveConn == LiveConnectionState.CONNECTED -> "Online"
        liveConn == LiveConnectionState.CONNECTING || liveConn == LiveConnectionState.RECONNECTING -> "Connecting"
        else -> "Offline"
    }
    val tone = when (stateLabel) {
        "Online" -> tokens.statusPositive
        "Paused" -> MaterialTheme.colorScheme.onSurfaceVariant
        "Feed unhealthy" -> tokens.statusDanger
        "Connecting" -> tokens.statusWarning
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    StatusBarPill(
        stateLabel = stateLabel,
        tone = tone,
        socText = liveStatus?.batteryLevel?.let { "${it.roundToInt()}%" },
        rangeText = null,
        isCharging = liveStatus?.isCharging == true,
        isPaused = collectionPaused,
        isSyncing = isBackgroundSyncing,
    )
}
