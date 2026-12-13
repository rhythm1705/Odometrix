package app.riviamigo.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import app.riviamigo.android.navigation.RiviamigoKey
import app.riviamigo.core.data.*
import app.riviamigo.core.designsystem.*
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

    fun cycleThemeMode() {
        viewModelScope.launch {
            val next = when (sessionState.value.themePreferenceV2.mode) {
                "dark" -> "light"
                "light" -> "system"
                else -> "dark"
            }
            sessionRepo.updateThemeMode(next)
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
        parseIntent(intent)

        setContent {
            val shellVm: AppShellViewModel = hiltViewModel()
            val session by shellVm.sessionState.collectAsState()
            val localPrefs by shellVm.localPrefs.collectAsState()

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
                themeMode = if (session.isAuthenticated) session.themePreferenceV2.mode else "dark",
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
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AssistantWave(delayed = false)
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

    // Authenticated App Shell (Navigation 3 + Adaptive Material 3 Expressive NavigationSuiteScaffold)
    val backStack = remember { mutableStateListOf<RiviamigoKey>(RiviamigoKey.Overview) }
    val currentKey = backStack.lastOrNull() ?: RiviamigoKey.Overview
    var showFullNavSheet by remember { mutableStateOf(false) }

    val vehicle = session.selectedVehicle
    val units = session.preferences.units
    val isPickup = VehicleCapabilities.isPickup(vehicle?.model)

    fun navigateTopLevel(dest: RiviamigoKey) {
        backStack.clear()
        backStack.add(dest)
    }

    val primaryNavItems = listOf(
        Triple(RiviamigoKey.Overview, "Overview", if (isPickup) "pickup" else "suv"),
        Triple(RiviamigoKey.Battery, "Battery", "battery"),
        Triple(RiviamigoKey.Charging, "Charging", "zap"),
        Triple(RiviamigoKey.Trips, "Trips", "route"),
        Triple(RiviamigoKey.Efficiency, "Efficiency", "gauge"),
    )

    NavigationSuiteScaffold(
        navigationSuiteItems = {
            primaryNavItems.forEach { (key, label, icon) ->
                item(
                    selected = currentKey == key,
                    onClick = { navigateTopLevel(key) },
                    icon = { AppIcon(icon, label, modifier = Modifier.size(22.dp)) },
                    label = { Text(label) },
                )
            }
        },
    ) {
        Scaffold(
            containerColor = tokens.bgPage,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.bgSurface),
                    navigationIcon = {
                        IconButton(onClick = { showFullNavSheet = true }) {
                            Icon(Icons.Rounded.Menu, contentDescription = "Open navigation menu")
                        }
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
                            "Paused" -> tokens.textSecondary
                            "Feed unhealthy" -> tokens.statusDanger
                            "Connecting" -> tokens.statusWarning
                            else -> tokens.textTertiary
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
                        IconButton(onClick = shellVm::cycleThemeMode) {
                            Icon(
                                imageVector = when (session.themePreferenceV2.mode) {
                                    "light" -> Icons.Rounded.LightMode
                                    "dark" -> Icons.Rounded.DarkMode
                                    else -> Icons.Rounded.BrightnessAuto
                                },
                                contentDescription = "Toggle theme mode",
                            )
                        }
                        IconButton(onClick = { backStack.add(RiviamigoKey.Settings()) }) {
                            Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                        }
                    },
                )
            },
        ) { innerPadding ->
            Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                // Priority AppStatusBanner (Gateway > Offline > Update)
                when (session.bannerKind) {
                    AppBannerKind.GATEWAY_EXPIRED -> AppStatusBanner(
                        title = "Gateway sign-in expired",
                        message = "Re-authenticate with your reverse proxy to resume live telemetry.",
                        actionLabel = "Reload",
                        isWarning = true,
                        onAction = shellVm.sessionRepo::retryConnectionNow,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    AppBannerKind.OFFLINE_READ_ONLY -> AppStatusBanner(
                        title = "Offline read-only mode",
                        message = "Showing cached telemetry (up to 24h) while reconnecting to your server.",
                        actionLabel = "Retry now",
                        isWarning = true,
                        onAction = shellVm.sessionRepo::retryConnectionNow,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    AppBannerKind.UPDATE_AVAILABLE -> AppStatusBanner(
                        title = "Update available",
                        message = "A newer Riviamigo release is available.",
                        actionLabel = "Settings",
                        isWarning = false,
                        onAction = { backStack.add(RiviamigoKey.Settings("appearance")) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    AppBannerKind.NONE -> Unit
                }

                // Advisory Rivian credential renewal banner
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

                if (session.vehicles.isEmpty() && currentKey !is RiviamigoKey.Connect && currentKey !is RiviamigoKey.Settings && currentKey !is RiviamigoKey.Users) {
                    NoVehicleEmptyState(
                        onConnectClick = { backStack.add(RiviamigoKey.Connect(null)) },
                        errorMessage = session.vehiclesError,
                        onRetryClick = { shellVm.viewModelScope.launch { shellVm.sessionRepo.refreshVehicles() } },
                    )
                } else {
                    val dashboardVm: DashboardViewModel = hiltViewModel()
                    NavDisplay(
                        backStack = backStack,
                        onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                        entryProvider = entryProvider {
                            entry<RiviamigoKey.Overview> {
                                DashboardPageShell(
                                    slug = "dashboard",
                                    title = "Overview",
                                    viewModel = dashboardVm,
                                    showEfficiencyToggle = true,
                                )
                            }
                            entry<RiviamigoKey.Battery> {
                                DashboardPageShell(
                                    slug = "battery",
                                    title = "Battery",
                                    viewModel = dashboardVm,
                                    onOpenPhantomDrain = { backStack.add(RiviamigoKey.PhantomDrain) },
                                )
                            }
                            entry<RiviamigoKey.PhantomDrain> {
                                val vm: PhantomDrainViewModel = hiltViewModel()
                                PhantomDrainScreen(
                                    viewModel = vm,
                                    onBack = { backStack.removeAt(backStack.lastIndex) },
                                )
                            }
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
                                    onBack = { backStack.removeAt(backStack.lastIndex) },
                                )
                            }
                            entry<RiviamigoKey.Trips> {
                                val vm: TripsViewModel = hiltViewModel()
                                TripsDashboardScreen(
                                    dashboardViewModel = dashboardVm,
                                    tripsViewModel = vm,
                                    onOpenTrip = { id -> backStack.add(RiviamigoKey.TripDetail(id)) },
                                )
                            }
                            entry<RiviamigoKey.TripDetail> { key ->
                                val vm: TripDetailViewModel = hiltViewModel()
                                TripDetailScreen(
                                    tripId = key.tripId,
                                    viewModel = vm,
                                    onBack = { backStack.removeAt(backStack.lastIndex) },
                                )
                            }
                            entry<RiviamigoKey.Efficiency> {
                                EfficiencyDashboardScreen(dashboardViewModel = dashboardVm)
                            }
                            entry<RiviamigoKey.VehicleHealth> {
                                val vm: VehicleHealthViewModel = hiltViewModel()
                                VehicleHealthScreen(viewModel = vm)
                            }
                            entry<RiviamigoKey.Ownership> {
                                val vm: OwnershipViewModel = hiltViewModel()
                                OwnershipScreen(
                                    viewModel = vm,
                                    onOpenOwnershipSettings = { backStack.add(RiviamigoKey.Settings("ownership")) },
                                )
                            }
                            entry<RiviamigoKey.CustomDashboard> { key ->
                                DashboardPageShell(
                                    slug = key.slug,
                                    title = key.slug.replaceFirstChar { it.uppercase() },
                                    viewModel = dashboardVm,
                                )
                            }
                            entry<RiviamigoKey.Connect> { key ->
                                val vm: ConnectViewModel = hiltViewModel()
                                ConnectWizardScreen(
                                    refreshVehicleId = key.refreshVehicleId,
                                    viewModel = vm,
                                    onDone = { navigateTopLevel(RiviamigoKey.Overview) },
                                    onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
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
                                )
                            }
                            entry<RiviamigoKey.ChartEditor> { key ->
                                ChartEditorScreen(
                                    chartId = key.chartId,
                                    onSave = { backStack.removeAt(backStack.lastIndex) },
                                    onBack = { backStack.removeAt(backStack.lastIndex) },
                                )
                            }
                            entry<RiviamigoKey.ThemeStudio> { key ->
                                ThemeStudioScreen(
                                    themeId = key.themeId,
                                    onPreviewTheme = shellVm.sessionRepo::setFullAppPreviewTheme,
                                    onBack = { backStack.removeAt(backStack.lastIndex) },
                                )
                            }
                            entry<RiviamigoKey.Users> {
                                val vm: UsersViewModel = hiltViewModel()
                                UserManagementScreen(viewModel = vm)
                            }
                        },
                    )
                }
            }
        }
    }

    // Full-screen mobile primary navigation sheet (all destinations + utilities per docs/branding.md)
    if (showFullNavSheet) {
        ModalBottomSheet(onDismissRequest = { showFullNavSheet = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("Navigation", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
                val allDestinations = buildList {
                    add(Triple(RiviamigoKey.Overview, "Overview", if (isPickup) "pickup" else "suv"))
                    add(Triple(RiviamigoKey.Battery, "Battery", "battery"))
                    add(Triple(RiviamigoKey.PhantomDrain, "Phantom Drain", "trending-down"))
                    add(Triple(RiviamigoKey.Charging, "Charging", "zap"))
                    add(Triple(RiviamigoKey.Trips, "Trips", "route"))
                    add(Triple(RiviamigoKey.Efficiency, "Efficiency", "gauge"))
                    add(Triple(RiviamigoKey.VehicleHealth, "Vehicle Health", "health"))
                    if (session.preferences.ownershipEnabled) {
                        add(Triple(RiviamigoKey.Ownership, "Ownership (TCO)", "dollar-sign"))
                    }
                    if (session.me?.isAdmin == true) {
                        add(Triple(RiviamigoKey.Users, "Users & Invitations", "users"))
                    }
                    add(Triple(RiviamigoKey.Settings(), "Settings", "settings"))
                }
                allDestinations.forEach { (dest, label, icon) ->
                    NavigationDrawerItem(
                        label = { Text(label) },
                        selected = currentKey == dest,
                        onClick = {
                            showFullNavSheet = false
                            navigateTopLevel(dest)
                        },
                        icon = { AppIcon(icon, null, modifier = Modifier.size(20.dp)) },
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = tokens.borderDefault)
                NavigationDrawerItem(
                    label = { Text("Sign Out (${session.me?.email.orEmpty()})") },
                    selected = false,
                    onClick = {
                        showFullNavSheet = false
                        shellVm.viewModelScope.launch { shellVm.sessionRepo.signOut() }
                    },
                    icon = { Icon(Icons.Rounded.Logout, contentDescription = null) },
                )
            }
        }
    }
}
