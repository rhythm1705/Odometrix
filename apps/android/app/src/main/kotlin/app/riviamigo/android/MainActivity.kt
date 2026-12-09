package app.riviamigo.android

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEvent
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import app.riviamigo.android.navigation.RiviamigoKey
import app.riviamigo.core.data.*
import app.riviamigo.core.designsystem.*
import app.riviamigo.core.model.ChartDefinitionV1
import app.riviamigo.core.model.UnitConverter
import app.riviamigo.core.model.VehicleCapabilities
import app.riviamigo.core.network.LiveConnectionState
import app.riviamigo.core.network.LiveTelemetryClient
import app.riviamigo.feature.auth.*
import app.riviamigo.feature.battery.PhantomDrainScreen
import app.riviamigo.feature.battery.PhantomDrainViewModel
import app.riviamigo.feature.charging.*
import app.riviamigo.feature.connect.*
import app.riviamigo.feature.dashboards.DashboardPageShell
import app.riviamigo.feature.dashboards.DashboardViewModel
import app.riviamigo.feature.efficiency.EfficiencyDashboardScreen
import app.riviamigo.feature.health.VehicleHealthScreen
import app.riviamigo.feature.health.VehicleHealthViewModel
import app.riviamigo.feature.ownership.OwnershipScreen
import app.riviamigo.feature.ownership.OwnershipViewModel
import app.riviamigo.feature.settings.*
import app.riviamigo.feature.trips.*
import app.riviamigo.feature.users.UserManagementScreen
import app.riviamigo.feature.users.UsersViewModel
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

data class PendingOidcDeepLink(
    val exchangeCode: String?,
    val state: String?,
    val error: String?,
)

@HiltViewModel
class AppShellViewModel @Inject constructor(
    val sessionRepo: RiviamigoSessionRepository,
    val api: app.riviamigo.core.network.RiviamigoApiClient,
    val liveClient: LiveTelemetryClient,
    val appPrefs: AppPreferencesRepository,
) : ViewModel() {

    val sessionState = sessionRepo.state
    val liveStatus = liveClient.status
    val liveConnection = liveClient.connectionState
    val localPrefs = appPrefs.preferences.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        LocalAppPreferences(),
    )

    init {
        viewModelScope.launch {
            sessionRepo.hydrateAndBootstrap()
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
class MainActivity : ComponentActivity() {

    private val incomingOidc = MutableStateFlow<PendingOidcDeepLink?>(null)
    private val incomingInviteToken = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        parseIntent(intent)

        setContent {
            val shellVm: AppShellViewModel = hiltViewModel()
            val session by shellVm.sessionState.collectAsState()
            val localPrefs by shellVm.localPrefs.collectAsState()

            val effectiveThemeMode = if (session.isAuthenticated) session.themePreferenceV2.mode else "dark"
            val systemDark = isSystemInDarkTheme()
            val isDark = when (effectiveThemeMode) {
                "light" -> false
                "dark" -> true
                else -> systemDark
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
                            ?: if (sel.id == "rad") app.riviamigo.core.model.ThemeDefinition(id = "rad", legacyPalette = "rad", name = "RAD") else null
                    }
                }
            }

            RiviamigoExpressiveTheme(
                themeMode = effectiveThemeMode,
                activeTheme = if (session.isAuthenticated) activeThemeDef else null,
                dynamicColorEnabled = localPrefs.dynamicColorEnabled,
            ) {
                RiviamigoRootApp(
                    shellVm = shellVm,
                    incomingOidc = incomingOidc.asStateFlow(),
                    onConsumeOidc = { incomingOidc.value = null },
                    incomingInviteToken = incomingInviteToken.asStateFlow(),
                    onConsumeInvite = { incomingInviteToken.value = null },
                )
            }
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
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RiviamigoRootApp(
    shellVm: AppShellViewModel,
    incomingOidc: kotlinx.coroutines.flow.StateFlow<PendingOidcDeepLink?>,
    onConsumeOidc: () -> Unit,
    incomingInviteToken: kotlinx.coroutines.flow.StateFlow<String?>,
    onConsumeInvite: () -> Unit,
) {
    val session by shellVm.sessionState.collectAsState()
    val liveStatus by shellVm.liveStatus.collectAsState()
    val liveConn by shellVm.liveConnection.collectAsState()
    val pendingOidc by incomingOidc.collectAsState()
    val pendingInvite by incomingInviteToken.collectAsState()
    val tokens = RiviamigoTheme.tokens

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
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                AssistantWave(delayed = false)
            }
        }
        return
    }

    // Unauthenticated flow: Server Setup -> Login / Activate
    if (!session.isAuthenticated) {
        val authBackStack = remember(session.activeServer?.id) {
            mutableStateListOf<RiviamigoKey>(
                if (session.activeServer == null) RiviamigoKey.ServerSetup else RiviamigoKey.Login,
            )
        }
        LaunchedEffect(pendingInvite) {
            val tok = pendingInvite ?: return@LaunchedEffect
            onConsumeInvite()
            authBackStack.add(RiviamigoKey.Activate(tok))
        }
        NavDisplay(
            backStack = authBackStack,
            onBack = { if (authBackStack.size > 1) authBackStack.removeAt(authBackStack.lastIndex) },
            entryProvider = entryProvider {
                entry<RiviamigoKey.ServerSetup> {
                    ServerSetupScreen(
                        viewModel = authVm,
                        onConnected = {
                            authBackStack.clear()
                            authBackStack.add(RiviamigoKey.Login)
                        },
                    )
                }
                entry<RiviamigoKey.Login> {
                    LoginScreen(
                        viewModel = authVm,
                        onChangeServer = { authBackStack.add(RiviamigoKey.ServerSetup) },
                        onOpenActivate = { authBackStack.add(RiviamigoKey.Activate()) },
                    )
                }
                entry<RiviamigoKey.Activate> { key ->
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

    // Authenticated App Shell — 4 cohesive Bottom Navigation hubs (no hamburger menu).
    // Settings, detail screens, and editors hide the bottom navigation and shell TopAppBar.
    val backStack = remember { mutableStateListOf<RiviamigoKey>(RiviamigoKey.Overview) }
    val currentKey = backStack.lastOrNull() ?: RiviamigoKey.Overview

    var vehicleSubTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Overview, 1 = Health, 2 = Ownership
    var batterySubTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Battery, 1 = Phantom Drain
    var tripsSubTab by rememberSaveable { mutableIntStateOf(0) }   // 0 = Trips, 1 = Efficiency

    val vehicle = session.selectedVehicle
    val units = session.preferences.units
    val isPickup = VehicleCapabilities.isPickup(vehicle?.model)

    fun navigateTopLevel(dest: RiviamigoKey) {
        backStack.clear()
        backStack.add(dest)
    }

    fun popBack() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    val topLevelKeys = remember {
        setOf<RiviamigoKey>(
            RiviamigoKey.Overview,
            RiviamigoKey.Battery,
            RiviamigoKey.Charging,
            RiviamigoKey.Trips,
        )
    }
    val isTopLevel = currentKey in topLevelKeys

    data class BottomNavSpec(
        val key: RiviamigoKey,
        val label: String,
        val iconName: String,
        val accentColor: Color,
    )

    val primaryNavItems = listOf(
        BottomNavSpec(RiviamigoKey.Overview, "Vehicle", if (isPickup) "pickup" else "suv", tokens.accent),
        BottomNavSpec(RiviamigoKey.Battery, "Battery", "battery", tokens.statusPositive),
        BottomNavSpec(RiviamigoKey.Charging, "Charging", "zap", tokens.statusInfo),
        BottomNavSpec(RiviamigoKey.Trips, "Trips", "route", tokens.seriesColor("series-05")),
    )

    val adaptiveSuiteType = NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(currentWindowAdaptiveInfo())
    val layoutType = if (isTopLevel) adaptiveSuiteType else NavigationSuiteType.None

    val dashboardVm: DashboardViewModel = hiltViewModel()
    val hazeState = rememberHazeState()
    val appScope = rememberCoroutineScope()
    val topAppBarScrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(rememberTopAppBarState())

    LaunchedEffect(currentKey) {
        topAppBarScrollBehavior.state.heightOffset = 0f
        topAppBarScrollBehavior.state.contentOffset = 0f
    }

    CompositionLocalProvider(LocalHazeState provides hazeState) {
        NavigationSuiteScaffold(
            layoutType = layoutType,
            navigationSuiteColors = NavigationSuiteDefaults.colors(
                navigationBarContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.90f),
                navigationRailContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
            ),
            navigationSuiteItems = {
                primaryNavItems.forEach { spec ->
                    val selected = currentKey == spec.key
                    item(
                        selected = selected,
                        onClick = { navigateTopLevel(spec.key) },
                        icon = {
                            AppIcon(
                                name = spec.iconName,
                                contentDescription = spec.label,
                                tint = if (selected) spec.accentColor else spec.accentColor.copy(alpha = 0.68f),
                                modifier = Modifier.size(22.dp),
                            )
                        },
                        label = {
                            Text(
                                text = spec.label,
                                color = if (selected) spec.accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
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
                                message = "A newer Riviamigo release is available.",
                                actionLabel = "Settings",
                                isWarning = false,
                                onAction = { backStack.add(RiviamigoKey.Settings("appearance")) },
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
                                onAction = { backStack.add(RiviamigoKey.Connect(vehicle.id)) },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    }

                    if (session.vehicles.isEmpty() && isTopLevel) {
                        NoVehicleEmptyState(
                            onConnectClick = { backStack.add(RiviamigoKey.Connect(null)) },
                            errorMessage = session.vehiclesError,
                            onRetryClick = { shellVm.viewModelScope.launch { shellVm.sessionRepo.refreshVehicles() } },
                        )
                    } else {
                        NavDisplay(
                            backStack = backStack,
                            onBack = ::popBack,
                            transitionSpec = {
                                if (backStack.size > 1) {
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
                                    (fadeIn(tween(200)) + scaleIn(initialScale = 0.985f, animationSpec = tween(220))) togetherWith
                                        fadeOut(tween(150))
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
                                // 1. Vehicle Hub (Overview | Health | Ownership) — horizontally swipeable
                                entry<RiviamigoKey.Overview> {
                                    val healthVm: VehicleHealthViewModel = hiltViewModel()
                                    val ownershipVm: OwnershipViewModel = hiltViewModel()
                                    val subTabs = remember(session.preferences.ownershipEnabled) {
                                        buildList {
                                            add("Overview")
                                            add("Health")
                                            if (session.preferences.ownershipEnabled) add("Ownership")
                                        }
                                    }
                                    val pagerState = rememberPagerState(
                                        initialPage = vehicleSubTab.coerceIn(0, subTabs.lastIndex),
                                        pageCount = { subTabs.size },
                                    )
                                    val scope = rememberCoroutineScope()
                                    LaunchedEffect(pagerState.currentPage) {
                                        vehicleSubTab = pagerState.currentPage
                                    }
                                    Column(Modifier.fillMaxSize()) {
                                        CollapsingTabHeader(scrollBehavior = topAppBarScrollBehavior) {
                                            PrimaryTabRow(
                                                selectedTabIndex = pagerState.currentPage,
                                                containerColor = Color.Transparent,
                                                modifier = Modifier.riviamigoHazeBar(
                                                    hazeState = hazeState,
                                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                                    blurRadius = 20.dp,
                                                    tintAlpha = 0.78f,
                                                ),
                                            ) {
                                                subTabs.forEachIndexed { idx, label ->
                                                    Tab(
                                                        selected = pagerState.currentPage == idx,
                                                        onClick = { scope.launch { pagerState.animateScrollToPage(idx) } },
                                                        text = { Text(label) },
                                                    )
                                                }
                                            }
                                        }
                                        HorizontalPager(
                                            state = pagerState,
                                            modifier = Modifier.fillMaxSize(),
                                        ) { page ->
                                            when (page) {
                                                0 -> DashboardPageShell(
                                                    slug = "dashboard",
                                                    title = "Overview",
                                                    viewModel = dashboardVm,
                                                    showTitle = false,
                                                    showEfficiencyToggle = true,
                                                )
                                                1 -> VehicleHealthScreen(
                                                    viewModel = healthVm,
                                                    showTitle = false,
                                                )
                                                else -> OwnershipScreen(
                                                    viewModel = ownershipVm,
                                                    onOpenOwnershipSettings = { backStack.add(RiviamigoKey.Settings("ownership")) },
                                                    showTitle = false,
                                                )
                                            }
                                        }
                                    }
                                }

                                // 2. Battery Hub (Health & SoC | Phantom Drain) — horizontally swipeable
                                entry<RiviamigoKey.Battery> {
                                    val phantomVm: PhantomDrainViewModel = hiltViewModel()
                                    val pagerState = rememberPagerState(
                                        initialPage = batterySubTab.coerceIn(0, 1),
                                        pageCount = { 2 },
                                    )
                                    val scope = rememberCoroutineScope()
                                    LaunchedEffect(pagerState.currentPage) {
                                        batterySubTab = pagerState.currentPage
                                    }
                                    Column(Modifier.fillMaxSize()) {
                                        CollapsingTabHeader(scrollBehavior = topAppBarScrollBehavior) {
                                            PrimaryTabRow(
                                                selectedTabIndex = pagerState.currentPage,
                                                containerColor = Color.Transparent,
                                                modifier = Modifier.riviamigoHazeBar(
                                                    hazeState = hazeState,
                                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                                    blurRadius = 20.dp,
                                                    tintAlpha = 0.78f,
                                                ),
                                            ) {
                                                Tab(
                                                    selected = pagerState.currentPage == 0,
                                                    onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                                                    text = { Text("Health & SoC") },
                                                )
                                                Tab(
                                                    selected = pagerState.currentPage == 1,
                                                    onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                                                    text = { Text("Phantom Drain") },
                                                )
                                            }
                                        }
                                        HorizontalPager(
                                            state = pagerState,
                                            modifier = Modifier.fillMaxSize(),
                                        ) { page ->
                                            if (page == 0) {
                                                DashboardPageShell(
                                                    slug = "battery",
                                                    title = "Battery",
                                                    viewModel = dashboardVm,
                                                    showTitle = false,
                                                )
                                            } else {
                                                PhantomDrainScreen(
                                                    viewModel = phantomVm,
                                                    embedded = true,
                                                )
                                            }
                                        }
                                    }
                                }

                                entry<RiviamigoKey.PhantomDrain> {
                                    val vm: PhantomDrainViewModel = hiltViewModel()
                                    PhantomDrainScreen(
                                        viewModel = vm,
                                        onBack = ::popBack,
                                        embedded = false,
                                    )
                                }

                                // 3. Charging Hub (Analytics + Charge Sessions -> ChargeSessionDetail)
                                entry<RiviamigoKey.Charging> {
                                    val vm: ChargingViewModel = hiltViewModel()
                                    ChargingDashboardScreen(
                                        dashboardViewModel = dashboardVm,
                                        chargingViewModel = vm,
                                        onOpenSession = { id -> backStack.add(RiviamigoKey.ChargeSessionDetail(id)) },
                                    )
                                }
                                entry<RiviamigoKey.ChargeSessionDetail> { key ->
                                    val vm: ChargeSessionDetailViewModel = hiltViewModel()
                                    ChargeSessionDetailScreen(
                                        sessionId = key.sessionId,
                                        viewModel = vm,
                                        onBack = ::popBack,
                                    )
                                }

                                // 4. Trips Hub (Trips | Efficiency -> TripDetail) — horizontally swipeable
                                entry<RiviamigoKey.Trips> {
                                    val tripsVm: TripsViewModel = hiltViewModel()
                                    val pagerState = rememberPagerState(
                                        initialPage = tripsSubTab.coerceIn(0, 1),
                                        pageCount = { 2 },
                                    )
                                    val scope = rememberCoroutineScope()
                                    LaunchedEffect(pagerState.currentPage) {
                                        tripsSubTab = pagerState.currentPage
                                    }
                                    Column(Modifier.fillMaxSize()) {
                                        CollapsingTabHeader(scrollBehavior = topAppBarScrollBehavior) {
                                            PrimaryTabRow(
                                                selectedTabIndex = pagerState.currentPage,
                                                containerColor = Color.Transparent,
                                                modifier = Modifier.riviamigoHazeBar(
                                                    hazeState = hazeState,
                                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                                    blurRadius = 20.dp,
                                                    tintAlpha = 0.78f,
                                                ),
                                            ) {
                                                Tab(
                                                    selected = pagerState.currentPage == 0,
                                                    onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                                                    text = { Text("Trips") },
                                                )
                                                Tab(
                                                    selected = pagerState.currentPage == 1,
                                                    onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                                                    text = { Text("Efficiency") },
                                                )
                                            }
                                        }
                                        HorizontalPager(
                                            state = pagerState,
                                            modifier = Modifier.fillMaxSize(),
                                        ) { page ->
                                            if (page == 0) {
                                                TripsDashboardScreen(
                                                    dashboardViewModel = dashboardVm,
                                                    tripsViewModel = tripsVm,
                                                    onOpenTrip = { id -> backStack.add(RiviamigoKey.TripDetail(id)) },
                                                )
                                            } else {
                                                EfficiencyDashboardScreen(
                                                    dashboardViewModel = dashboardVm,
                                                    showTitle = false,
                                                )
                                            }
                                        }
                                    }
                                }
                                entry<RiviamigoKey.TripDetail> { key ->
                                    val vm: TripDetailViewModel = hiltViewModel()
                                    TripDetailScreen(
                                        tripId = key.tripId,
                                        viewModel = vm,
                                        onBack = ::popBack,
                                    )
                                }

                                // Direct routes (kept for deep-links or internal jumps)
                                entry<RiviamigoKey.Efficiency> {
                                    EfficiencyDashboardScreen(dashboardViewModel = dashboardVm, showTitle = true)
                                }
                                entry<RiviamigoKey.VehicleHealth> {
                                    val vm: VehicleHealthViewModel = hiltViewModel()
                                    VehicleHealthScreen(viewModel = vm, showTitle = true)
                                }
                                entry<RiviamigoKey.Ownership> {
                                    val vm: OwnershipViewModel = hiltViewModel()
                                    OwnershipScreen(
                                        viewModel = vm,
                                        onOpenOwnershipSettings = { backStack.add(RiviamigoKey.Settings("ownership")) },
                                        showTitle = true,
                                    )
                                }
                                entry<RiviamigoKey.CustomDashboard> { key ->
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
                                entry<RiviamigoKey.Connect> { key ->
                                    val vm: ConnectViewModel = hiltViewModel()
                                    ConnectWizardScreen(
                                        refreshVehicleId = key.refreshVehicleId,
                                        viewModel = vm,
                                        onDone = { navigateTopLevel(RiviamigoKey.Overview) },
                                        onBack = ::popBack,
                                    )
                                }
                                entry<RiviamigoKey.Settings> { key ->
                                    val vm: SettingsViewModel = hiltViewModel()
                                    SettingsScreen(
                                        initialSectionId = key.sectionId,
                                        viewModel = vm,
                                        onOpenConnect = { vid -> backStack.add(RiviamigoKey.Connect(vid)) },
                                        onOpenChartEditor = { cid -> backStack.add(RiviamigoKey.ChartEditor(cid)) },
                                        onOpenThemeStudio = { tid -> backStack.add(RiviamigoKey.ThemeStudio(tid)) },
                                        onOpenDashboard = { slug -> backStack.add(RiviamigoKey.CustomDashboard(slug)) },
                                        onOpenUsers = { backStack.add(RiviamigoKey.Users) },
                                        onBack = ::popBack,
                                    )
                                }
                                entry<RiviamigoKey.ChartEditor> { key ->
                                    ChartEditorScreen(
                                        chartId = key.chartId,
                                        onSave = { definition ->
                                            shellVm.saveChart(
                                                chartId = key.chartId,
                                                definition = definition,
                                                onSuccess = { popBack() },
                                                onError = { msg ->
                                                    appScope.launch { snackbarHostState.showSnackbar(msg) }
                                                },
                                            )
                                        },
                                        onBack = ::popBack,
                                    )
                                }
                                entry<RiviamigoKey.ThemeStudio> { key ->
                                    ThemeStudioScreen(
                                        themeId = key.themeId,
                                        onPreviewTheme = shellVm.sessionRepo::setFullAppPreviewTheme,
                                        onBack = ::popBack,
                                    )
                                }
                                entry<RiviamigoKey.Users> {
                                    val vm: UsersViewModel = hiltViewModel()
                                    UserManagementScreen(
                                        viewModel = vm,
                                        onBack = ::popBack,
                                    )
                                }
                            },
                        )
                    }
                }
            }

            if (isTopLevel) {
                Scaffold(
                    modifier = Modifier.nestedScroll(topAppBarScrollBehavior.nestedScrollConnection),
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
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
                                val stateLabel = when {
                                    vehicle?.collectionPaused == true -> "Paused"
                                    liveStatus?.needsReauth == true || liveStatus?.workerHealth in setOf("error", "stale", "degraded") -> "Feed unhealthy"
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
                                    rangeText = liveStatus?.effectiveRangeMiles?.let { UnitConverter.formatDistance(it, units, 0) },
                                    isCharging = liveStatus?.isCharging == true,
                                    isPaused = vehicle?.collectionPaused == true,
                                )
                            },
                            actions = {
                                IconButton(onClick = { backStack.add(RiviamigoKey.Settings()) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = "Settings",
                                        tint = tokens.accent,
                                    )
                                }
                            },
                        )
                    },
                ) { innerPadding ->
                    navContent(innerPadding)
                }
            } else {
                // Detail screens, Settings, Connect, Editors provide their own full-screen Scaffold & TopAppBar
                // with WindowInsets.safeDrawing so keyboard & edge-to-edge work natively with no double-bars.
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    navContent(PaddingValues(0.dp))
                }
            }
        }
    }
}

/**
 * Smoothly collapses the sub-tab header in lockstep with `TopAppBarScrollBehavior` so both the
 * title bar and tab bar scroll out of view together when reading content, maximizing screen space.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CollapsingTabHeader(
    scrollBehavior: TopAppBarScrollBehavior,
    content: @Composable () -> Unit,
) {
    val fraction = scrollBehavior.state.collapsedFraction.coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clipToBounds()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val visibleHeight = (placeable.height * (1f - fraction)).roundToInt().coerceAtLeast(0)
                layout(placeable.width, visibleHeight) {
                    placeable.placeRelative(0, -(placeable.height - visibleHeight))
                }
            }
            .graphicsLayer {
                alpha = (1f - fraction * 1.35f).coerceIn(0f, 1f)
            },
    ) {
        content()
    }
}
