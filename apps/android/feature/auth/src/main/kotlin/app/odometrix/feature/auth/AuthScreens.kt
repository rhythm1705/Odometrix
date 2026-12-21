package app.odometrix.feature.auth

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.odometrix.core.data.OdometrixSessionRepository
import app.odometrix.core.designsystem.ExpressiveCard
import app.odometrix.core.designsystem.ExpressiveIconBadge
import app.odometrix.core.designsystem.PasswordRequirementsIndicator
import app.odometrix.core.designsystem.RiviamigoBrandMark
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.designsystem.OdometrixWordmark
import app.odometrix.core.model.AcceptInvitationRequest
import app.odometrix.core.model.AuthConfigResponse
import app.odometrix.core.model.InvitationPreviewResponse
import app.odometrix.core.model.LoginRequest
import app.odometrix.core.model.OidcExchangeRequest
import app.odometrix.core.model.OidcInvitationStartRequest
import app.odometrix.core.model.OidcStartRequest
import app.odometrix.core.model.RegisterRequest
import app.odometrix.core.model.SetupStatusResponse
import app.odometrix.core.network.LocalNetworkHelper
import app.odometrix.core.network.PkcePair
import app.odometrix.core.network.PkceUtil
import app.odometrix.core.network.OdometrixApiClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUiState(
    val loading: Boolean = false,
    val error: String? = null,
    val statusMessage: String? = null,
    val setupStatus: SetupStatusResponse? = null,
    val authConfig: AuthConfigResponse? = null,
    val invitationPreview: InvitationPreviewResponse? = null,
    val pendingOidcUrl: String? = null,
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val api: OdometrixApiClient,
    private val sessionRepo: OdometrixSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(AuthUiState())
    val ui: StateFlow<AuthUiState> = _ui.asStateFlow()

    val sessionState = sessionRepo.state

    private var pendingPkce: PkcePair? = null
    private var pendingOidcState: String? = null

    fun probeAndSaveServer(
        rawUrl: String,
        label: String,
        customCaPem: String?,
        pinnedSha256: String?,
        hasLocalNetworkPermission: Boolean = true,
        onSuccess: () -> Unit,
    ) {
        val cleaned = rawUrl.trim().trimEnd('/').let {
            if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it"
        }
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null, statusMessage = null) }
            sessionRepo.saveServerProfile(cleaned, label, customCaPem, pinnedSha256)
            val result = runCatching {
                val healthy = api.health(cleaned)
                if (!healthy) error("Server health check at $cleaned/health failed")
                val setup = api.getSetupStatus(cleaned)
                val cfg = api.getAuthConfig(cleaned)
                setup to cfg
            }
            result.fold(
                onSuccess = { (setup, cfg) ->
                    _ui.update { it.copy(loading = false, setupStatus = setup, authConfig = cfg) }
                    onSuccess()
                },
                onFailure = { e ->
                    val diagnosed = LocalNetworkHelper.diagnoseConnectionError(
                        baseUrl = cleaned,
                        hasLocalPermission = hasLocalNetworkPermission,
                        error = e,
                    )
                    _ui.update {
                        it.copy(
                            loading = false,
                            error = diagnosed,
                        )
                    }
                },
            )
        }
    }

    fun loadLoginMetadata() {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            runCatching {
                val setup = api.getSetupStatus()
                val cfg = api.getAuthConfig()
                setup to cfg
            }.fold(
                onSuccess = { (setup, cfg) ->
                    _ui.update { it.copy(loading = false, setupStatus = setup, authConfig = cfg) }
                },
                onFailure = { e ->
                    _ui.update { it.copy(loading = false, error = e.message ?: "Unable to reach server") }
                },
            )
        }
    }

    fun loginWithPassword(email: String, password: String) {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            runCatching {
                val res = api.login(LoginRequest(email.trim(), password))
                sessionRepo.onAuthenticated(res)
            }.fold(
                onSuccess = { _ui.update { it.copy(loading = false) } },
                onFailure = { e -> _ui.update { it.copy(loading = false, error = e.message ?: "Sign in failed") } },
            )
        }
    }

    fun registerFirstOwner(email: String, password: String, setupToken: String?) {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            runCatching {
                val res = api.register(RegisterRequest(email.trim(), password, setupToken?.takeIf { it.isNotBlank() }))
                sessionRepo.onAuthenticated(res)
            }.fold(
                onSuccess = { _ui.update { it.copy(loading = false) } },
                onFailure = { e -> _ui.update { it.copy(loading = false, error = e.message ?: "Setup failed") } },
            )
        }
    }

    fun startNativeOidcLogin() {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            val pkce = PkceUtil.generate()
            pendingPkce = pkce
            runCatching {
                api.startOidc(
                    OidcStartRequest(
                        returnTo = "/",
                        clientMode = "native",
                        codeChallenge = pkce.challenge,
                    ),
                )
            }.fold(
                onSuccess = { res ->
                    pendingOidcState = res.state
                    _ui.update { it.copy(loading = false, pendingOidcUrl = res.authorizationUrl) }
                },
                onFailure = { e ->
                    _ui.update { it.copy(loading = false, error = e.message ?: "Could not start SSO") }
                },
            )
        }
    }

    fun consumePendingOidcUrl() {
        _ui.update { it.copy(pendingOidcUrl = null) }
    }

    fun completeNativeOidcCallback(exchangeCode: String?, state: String?, error: String?) {
        if (!error.isNullOrBlank()) {
            _ui.update { it.copy(error = "SSO sign-in failed ($error)") }
            return
        }
        val pkce = pendingPkce
        if (exchangeCode.isNullOrBlank() || state.isNullOrBlank() || pkce == null) {
            _ui.update { it.copy(error = "Invalid or expired SSO callback state") }
            return
        }
        if (pendingOidcState != null && pendingOidcState != state) {
            _ui.update { it.copy(error = "SSO state mismatch") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            runCatching {
                val res = api.exchangeOidc(
                    OidcExchangeRequest(
                        exchangeCode = exchangeCode,
                        codeVerifier = pkce.verifier,
                        state = state,
                    ),
                )
                sessionRepo.onOidcExchanged(res)
            }.fold(
                onSuccess = {
                    pendingPkce = null
                    pendingOidcState = null
                    _ui.update { it.copy(loading = false) }
                },
                onFailure = { e ->
                    _ui.update { it.copy(loading = false, error = e.message ?: "SSO exchange failed") }
                },
            )
        }
    }

    fun switchToSavedAccount(accountId: String) {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            val ok = sessionRepo.switchAccount(accountId)
            _ui.update {
                it.copy(
                    loading = false,
                    error = if (ok) null else "Saved account session is no longer available",
                )
            }
        }
    }

    fun previewInvitation(token: String) {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            runCatching { api.previewInvitation(token.trim()) }.fold(
                onSuccess = { preview -> _ui.update { it.copy(loading = false, invitationPreview = preview) } },
                onFailure = { e -> _ui.update { it.copy(loading = false, error = e.message ?: "Invalid invitation") } },
            )
        }
    }

    fun acceptInvitationWithPassword(token: String, password: String) {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            runCatching {
                val res = api.acceptInvitation(AcceptInvitationRequest(token.trim(), password))
                sessionRepo.onAuthenticated(res)
            }.fold(
                onSuccess = { _ui.update { it.copy(loading = false) } },
                onFailure = { e -> _ui.update { it.copy(loading = false, error = e.message ?: "Activation failed") } },
            )
        }
    }

    fun acceptInvitationWithOidc(token: String) {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            val pkce = PkceUtil.generate()
            pendingPkce = pkce
            runCatching {
                api.startOidcInvitation(
                    OidcInvitationStartRequest(
                        token = token.trim(),
                        clientMode = "native",
                        codeChallenge = pkce.challenge,
                    ),
                )
            }.fold(
                onSuccess = { res ->
                    pendingOidcState = res.state
                    _ui.update { it.copy(loading = false, pendingOidcUrl = res.authorizationUrl) }
                },
                onFailure = { e ->
                    _ui.update { it.copy(loading = false, error = e.message ?: "SSO activation failed") }
                },
            )
        }
    }
}

@Composable
private fun AuthErrorBanner(message: String) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Error, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(text = message, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun ServerSetupScreen(
    viewModel: AuthViewModel,
    onConnected: () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current

    var serverUrl by remember(session.activeServer) {
        mutableStateOf(session.activeServer?.baseUrl ?: "https://pi5.local")
    }
    var serverLabel by remember(session.activeServer) {
        mutableStateOf(session.activeServer?.label ?: "My Odometrix")
    }
    var showAdvancedTls by remember { mutableStateOf(false) }
    var customCaPem by remember(session.activeServer) {
        mutableStateOf(session.activeServer?.customCaPem.orEmpty())
    }
    var pinnedSha256 by remember(session.activeServer) {
        mutableStateOf(session.activeServer?.pinnedCertSha256.orEmpty())
    }
    var hasLocalNetPermission by remember {
        mutableStateOf(LocalNetworkHelper.hasLocalNetworkPermission(context))
    }
    var pendingSubmitAfterPermission by remember { mutableStateOf(false) }

    val isLanTarget = remember(serverUrl) { LocalNetworkHelper.isLocalNetworkUrl(serverUrl) }
    val needsLocalNetGrant = LocalNetworkHelper.requiresRuntimePermission() && isLanTarget && !hasLocalNetPermission

    fun runProbe(granted: Boolean) {
        viewModel.probeAndSaveServer(
            rawUrl = serverUrl,
            label = serverLabel,
            customCaPem = customCaPem.takeIf { it.isNotBlank() },
            pinnedSha256 = pinnedSha256.takeIf { it.isNotBlank() },
            hasLocalNetworkPermission = granted,
            onSuccess = onConnected,
        )
    }

    val localNetLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasLocalNetPermission = granted || LocalNetworkHelper.hasLocalNetworkPermission(context)
        if (pendingSubmitAfterPermission) {
            pendingSubmitAfterPermission = false
            runProbe(hasLocalNetPermission)
        }
    }

    val submit = {
        focusManager.clearFocus()
        if (!ui.loading && serverUrl.isNotBlank()) {
            val currentGranted = LocalNetworkHelper.hasLocalNetworkPermission(context)
            hasLocalNetPermission = currentGranted
            if (LocalNetworkHelper.requiresRuntimePermission() && isLanTarget && !currentGranted) {
                pendingSubmitAfterPermission = true
                localNetLauncher.launch(LocalNetworkHelper.PERMISSION_ACCESS_LOCAL_NETWORK)
            } else {
                runProbe(currentGranted)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RiviamigoBrandMark(size = 56.dp)
                OdometrixWordmark(height = 24.dp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Connect to Odometrix",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Enter your self-hosted Odometrix server URL. Multi-vehicle telemetry, deeply understood.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            ExpressiveCard {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text("Server URL") },
                        placeholder = { Text("https://riviamigo.example.com") },
                        leadingIcon = { Icon(Icons.Rounded.Dns, contentDescription = null) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Next,
                            autoCorrectEnabled = false,
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = serverLabel,
                        onValueChange = { serverLabel = it },
                        label = { Text("Server Label (optional)") },
                        leadingIcon = { Icon(Icons.Rounded.BookmarkBorder, contentDescription = null) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    TextButton(
                        onClick = { showAdvancedTls = !showAdvancedTls },
                        shape = MaterialTheme.shapes.small,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (showAdvancedTls) "Hide Private / Caddy CA Options" else "Private / Caddy Local CA Options")
                    }

                    AnimatedVisibility(visible = showAdvancedTls) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "Android trusts user-installed CAs automatically. You can also paste a Caddy/homelab Root CA PEM or pin a SHA-256 certificate fingerprint.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = customCaPem,
                                onValueChange = { customCaPem = it },
                                label = { Text("Custom Root CA PEM (optional)") },
                                minLines = 3,
                                maxLines = 5,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = pinnedSha256,
                                onValueChange = { pinnedSha256 = it },
                                label = { Text("Pinned Certificate SHA-256 (optional)") },
                                singleLine = true,
                                shape = MaterialTheme.shapes.medium,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Ascii,
                                    imeAction = ImeAction.Done,
                                    autoCorrectEnabled = false,
                                ),
                                keyboardActions = KeyboardActions(onDone = { submit() }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    if (needsLocalNetGrant) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Rounded.WifiFind, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "Android 17 Local Network Access",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                }
                                Text(
                                    text = "This URL targets a local LAN or VPN host. Grant Local Network permission so Odometrix can reach your self-hosted server.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = {
                                            pendingSubmitAfterPermission = false
                                            localNetLauncher.launch(LocalNetworkHelper.PERMISSION_ACCESS_LOCAL_NETWORK)
                                        },
                                    ) {
                                        Text("Allow Local Network")
                                    }
                                    TextButton(
                                        onClick = {
                                            val intent = Intent(
                                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                Uri.fromParts("package", context.packageName, null),
                                            )
                                            context.startActivity(intent)
                                        },
                                    ) {
                                        Text("App Settings")
                                    }
                                }
                            }
                        }
                    }

                    ui.error?.let { AuthErrorBanner(it) }

                    Button(
                        onClick = submit,
                        enabled = !ui.loading && serverUrl.isNotBlank(),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                    ) {
                        if (ui.loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        Text("Connect & Continue", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            if (session.servers.isNotEmpty()) {
                Text(
                    text = "Saved Servers",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                session.servers.forEach { profile ->
                    ExpressiveCard(
                        onClick = {
                            serverUrl = profile.baseUrl
                            serverLabel = profile.label
                            customCaPem = profile.customCaPem.orEmpty()
                            pinnedSha256 = profile.pinnedCertSha256.orEmpty()
                        },
                    ) {
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            headlineContent = { Text(profile.label) },
                            supportingContent = { Text(profile.baseUrl) },
                            leadingContent = {
                                ExpressiveIconBadge(
                                    icon = Icons.Rounded.Cloud,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            },
                            trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    viewModel: AuthViewModel,
    onChangeServer: (() -> Unit)? = null,
    onOpenActivate: () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val tokens = OdometrixTheme.tokens
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) { viewModel.loadLoginMetadata() }

    LaunchedEffect(ui.pendingOidcUrl) {
        val url = ui.pendingOidcUrl ?: return@LaunchedEffect
        viewModel.consumePendingOidcUrl()
        CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url))
    }

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var setupToken by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    val setupRequired = ui.setupStatus?.setupRequired == true
    val authCfg = ui.authConfig ?: AuthConfigResponse()
    val serverUrl = session.activeServer?.baseUrl.orEmpty()
    val canSubmit = !ui.loading && email.isNotBlank() && password.isNotBlank() &&
        (!setupRequired || (password.length >= 12 && password == confirmPassword))

    val submit = {
        focusManager.clearFocus()
        if (canSubmit) {
            if (setupRequired) {
                viewModel.registerFirstOwner(email, password, setupToken)
            } else {
                viewModel.loginWithPassword(email, password)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RiviamigoBrandMark(size = 52.dp)
                OdometrixWordmark(height = 22.dp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Step 1 of 3 · Account Sign-In",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { 0.33f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (setupRequired) "Create Your Account" else "Welcome to Odometrix",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = "Sign in to manage your vehicles, telemetry, and connected services.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (onChangeServer != null) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Staging Backend",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = serverUrl.ifBlank { "Not configured" },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                            )
                        }
                        TextButton(onClick = onChangeServer) {
                            Text("Change")
                        }
                    }
                }
            }

            if (ui.setupStatus?.secureSessionCookies == true && serverUrl.startsWith("http://")) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = tokens.statusWarning.copy(alpha = 0.16f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = tokens.statusWarning)
                        Text(
                            text = "This server requires HTTPS for cookie sessions. Use an https:// URL so sessions stay active past 15 minutes.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            ExpressiveCard {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (!setupRequired && authCfg.oidcEnabled && authCfg.oidcReady) {
                        FilledTonalButton(
                            onClick = { viewModel.startNativeOidcLogin() },
                            enabled = !ui.loading,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(authCfg.buttonLabel)
                        }
                        if (authCfg.passwordLoginEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                                Text("or", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }

                    if (setupRequired || authCfg.passwordLoginEnabled) {
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Email") },
                            leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null) },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Next,
                                autoCorrectEnabled = false,
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) },
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle password visibility",
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = if (setupRequired) ImeAction.Next else ImeAction.Done,
                                autoCorrectEnabled = false,
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) },
                                onDone = { submit() },
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (setupRequired) {
                            OutlinedTextField(
                                value = confirmPassword,
                                onValueChange = { confirmPassword = it },
                                label = { Text("Confirm password") },
                                leadingIcon = { Icon(Icons.Rounded.LockReset, contentDescription = null) },
                                singleLine = true,
                                shape = MaterialTheme.shapes.medium,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = if (ui.setupStatus?.setupProofRequired == true) ImeAction.Next else ImeAction.Done,
                                    autoCorrectEnabled = false,
                                ),
                                keyboardActions = KeyboardActions(
                                    onNext = { focusManager.moveFocus(FocusDirection.Down) },
                                    onDone = { submit() },
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            PasswordRequirementsIndicator(password = password, confirmPassword = confirmPassword)
                            if (ui.setupStatus?.setupProofRequired == true) {
                                OutlinedTextField(
                                    value = setupToken,
                                    onValueChange = { setupToken = it },
                                    label = { Text("One-time Setup Token") },
                                    placeholder = { Text("Enter setup token") },
                                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                                    singleLine = true,
                                    shape = MaterialTheme.shapes.medium,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Ascii,
                                        imeAction = ImeAction.Done,
                                        autoCorrectEnabled = false,
                                    ),
                                    keyboardActions = KeyboardActions(onDone = { submit() }),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        ui.error?.let { AuthErrorBanner(it) }

                        Button(
                            onClick = submit,
                            enabled = canSubmit,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                        ) {
                            if (ui.loading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(Modifier.width(10.dp))
                            }
                            Text(
                                text = if (setupRequired) "Create Owner Account" else "Sign in",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }

            if (session.savedAccounts.isNotEmpty() && !setupRequired) {
                Text(
                    text = "Saved Accounts",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                session.savedAccounts.forEach { acct ->
                    ExpressiveCard(
                        onClick = {
                            if (!ui.loading) viewModel.switchToSavedAccount(acct.id)
                        },
                    ) {
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            headlineContent = { Text(acct.email) },
                            supportingContent = { Text(acct.role.replace('_', ' ')) },
                            leadingContent = {
                                ExpressiveIconBadge(
                                    icon = Icons.Rounded.Key,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            },
                            trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                        )
                    }
                }
            }

            if (!setupRequired) {
                TextButton(
                    onClick = onOpenActivate,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Text("Have an invitation token? Activate account")
                }
            }
            val legalContext = androidx.compose.ui.platform.LocalContext.current
            val legalBaseUrl = serverUrl.trimEnd('/')
            if (legalBaseUrl.startsWith("https://") || legalBaseUrl.startsWith("http://")) {
                Row(
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            runCatching {
                                legalContext.startActivity(
                                    android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse("$legalBaseUrl/privacy"),
                                    ),
                                )
                            }
                        },
                    ) {
                        Text("Privacy Policy", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(
                        onClick = {
                            runCatching {
                                legalContext.startActivity(
                                    android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse("$legalBaseUrl/terms"),
                                    ),
                                )
                            }
                        },
                    ) {
                        Text("Terms of Service", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivateAccountScreen(
    initialToken: String?,
    viewModel: AuthViewModel,
    onBack: () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    val focusManager = LocalFocusManager.current
    var tokenInput by remember(initialToken) { mutableStateOf(initialToken.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    LaunchedEffect(initialToken) {
        if (!initialToken.isNullOrBlank()) viewModel.previewInvitation(initialToken)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Activate Account") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ExpressiveCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it.substringAfter("#", it) },
                        label = { Text("Invitation token or /activate# link") },
                        leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Done,
                            autoCorrectEnabled = false,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                if (tokenInput.isNotBlank()) viewModel.previewInvitation(tokenInput)
                            },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FilledTonalButton(
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.previewInvitation(tokenInput)
                        },
                        enabled = tokenInput.isNotBlank() && !ui.loading,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Verify Invitation")
                    }
                }
            }

            ui.invitationPreview?.let { preview ->
                ExpressiveCard(emphasized = true) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Invited: ${preview.email}", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Allowed sign-in methods: ${preview.authMethods}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (preview.ssoAvailable) {
                            FilledTonalButton(
                                onClick = { viewModel.acceptInvitationWithOidc(tokenInput) },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                            ) {
                                Text(preview.buttonLabel)
                            }
                        }
                        if (preview.passwordAvailable) {
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("New Password") },
                                leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                                trailingIcon = {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(
                                            if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = "Toggle password",
                                        )
                                    }
                                },
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                singleLine = true,
                                shape = MaterialTheme.shapes.medium,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Next,
                                    autoCorrectEnabled = false,
                                ),
                                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = confirm,
                                onValueChange = { confirm = it },
                                label = { Text("Confirm Password") },
                                leadingIcon = { Icon(Icons.Rounded.LockReset, contentDescription = null) },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                shape = MaterialTheme.shapes.medium,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done,
                                    autoCorrectEnabled = false,
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        focusManager.clearFocus()
                                        if (password.length >= 12 && password == confirm && !ui.loading) {
                                            viewModel.acceptInvitationWithPassword(tokenInput, password)
                                        }
                                    },
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            PasswordRequirementsIndicator(password, confirm)
                            Button(
                                onClick = {
                                    focusManager.clearFocus()
                                    viewModel.acceptInvitationWithPassword(tokenInput, password)
                                },
                                enabled = password.length >= 12 && password == confirm && !ui.loading,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                            ) {
                                Text("Activate Account")
                            }
                        }
                    }
                }
            }
            ui.error?.let { AuthErrorBanner(it) }
            Spacer(Modifier.height(12.dp))
        }
    }
}
