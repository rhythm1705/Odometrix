package app.riviamigo.feature.auth

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.riviamigo.core.data.RiviamigoSessionRepository
import app.riviamigo.core.designsystem.PasswordRequirementsIndicator
import app.riviamigo.core.designsystem.RiviamigoTheme
import app.riviamigo.core.model.*
import app.riviamigo.core.network.PkcePair
import app.riviamigo.core.network.PkceUtil
import app.riviamigo.core.network.RiviamigoApiClient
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
    private val api: RiviamigoApiClient,
    private val sessionRepo: RiviamigoSessionRepository,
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
                    _ui.update {
                        it.copy(
                            loading = false,
                            error = e.message ?: "Could not connect to Riviamigo server",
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
fun ServerSetupScreen(
    viewModel: AuthViewModel,
    onConnected: () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val tokens = RiviamigoTheme.tokens

    var serverUrl by remember(session.activeServer) {
        mutableStateOf(session.activeServer?.baseUrl ?: "https://pi5.local")
    }
    var serverLabel by remember(session.activeServer) {
        mutableStateOf(session.activeServer?.label ?: "My Riviamigo")
    }
    var showAdvancedTls by remember { mutableStateOf(false) }
    var customCaPem by remember(session.activeServer) {
        mutableStateOf(session.activeServer?.customCaPem.orEmpty())
    }
    var pinnedSha256 by remember(session.activeServer) {
        mutableStateOf(session.activeServer?.pinnedCertSha256.orEmpty())
    }

    Scaffold(containerColor = tokens.bgPage) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Spacer(Modifier.height(16.dp))
            Icon(
                Icons.Rounded.ElectricCar,
                contentDescription = null,
                tint = tokens.accent,
                modifier = Modifier.size(44.dp),
            )
            Text("Connect to Riviamigo", style = MaterialTheme.typography.headlineLarge, color = tokens.textPrimary)
            Text(
                "Enter your self-hosted Riviamigo server URL. Your Rivian, deeply understood.",
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.textSecondary,
            )

            Surface(
                shape = MaterialTheme.shapes.large,
                color = tokens.bgSurface,
                border = BorderStroke(1.dp, tokens.borderDefault),
            ) {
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
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = serverLabel,
                        onValueChange = { serverLabel = it },
                        label = { Text("Label (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    TextButton(onClick = { showAdvancedTls = !showAdvancedTls }) {
                        Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (showAdvancedTls) "Hide Private / Caddy CA Options" else "Private / Caddy Local CA Options")
                    }

                    if (showAdvancedTls) {
                        Text(
                            "Android trusts user-installed CAs automatically. You can also paste a Caddy/homelab Root CA PEM or pin a SHA-256 cert fingerprint for this host.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary,
                        )
                        OutlinedTextField(
                            value = customCaPem,
                            onValueChange = { customCaPem = it },
                            label = { Text("Custom Root CA PEM (optional)") },
                            minLines = 3,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = pinnedSha256,
                            onValueChange = { pinnedSha256 = it },
                            label = { Text("Pinned Certificate SHA-256 (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    if (ui.error != null) {
                        Text(ui.error!!, style = MaterialTheme.typography.bodySmall, color = tokens.statusDanger)
                    }

                    Button(
                        onClick = {
                            viewModel.probeAndSaveServer(
                                rawUrl = serverUrl,
                                label = serverLabel,
                                customCaPem = customCaPem.takeIf { it.isNotBlank() },
                                pinnedSha256 = pinnedSha256.takeIf { it.isNotBlank() },
                                onSuccess = onConnected,
                            )
                        },
                        enabled = !ui.loading && serverUrl.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                    ) {
                        if (ui.loading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Connect & Continue")
                    }
                }
            }

            if (session.servers.isNotEmpty()) {
                Text("Saved Servers", style = MaterialTheme.typography.labelLarge, color = tokens.textTertiary)
                session.servers.forEach { profile ->
                    Surface(
                        onClick = {
                            serverUrl = profile.baseUrl
                            serverLabel = profile.label
                            customCaPem = profile.customCaPem.orEmpty()
                            pinnedSha256 = profile.pinnedCertSha256.orEmpty()
                        },
                        shape = MaterialTheme.shapes.medium,
                        color = tokens.bgSurface,
                        border = BorderStroke(1.dp, tokens.borderDefault),
                    ) {
                        ListItem(
                            headlineContent = { Text(profile.label) },
                            supportingContent = { Text(profile.baseUrl) },
                            leadingContent = { Icon(Icons.Rounded.Cloud, contentDescription = null, tint = tokens.accent) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LoginScreen(
    viewModel: AuthViewModel,
    onChangeServer: () -> Unit,
    onOpenActivate: () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val tokens = RiviamigoTheme.tokens
    val context = LocalContext.current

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

    Scaffold(containerColor = tokens.bgPage) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (setupRequired) "Initial Owner Setup" else "Sign in",
                    style = MaterialTheme.typography.headlineLarge,
                    color = tokens.textPrimary,
                )
                TextButton(onClick = onChangeServer) { Text("Change server") }
            }
            Text(serverUrl, style = MaterialTheme.typography.labelSmall, color = tokens.textTertiary)

            if (ui.setupStatus?.secureSessionCookies == true && serverUrl.startsWith("http://")) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = tokens.statusWarning.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, tokens.statusWarning.copy(alpha = 0.4f)),
                ) {
                    Text(
                        text = "This server requires HTTPS for cookie sessions. Use an https:// URL so sessions stay active past 15 minutes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.statusWarning,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            Surface(
                shape = MaterialTheme.shapes.large,
                color = tokens.bgSurface,
                border = BorderStroke(1.dp, tokens.borderDefault),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (!setupRequired && authCfg.oidcEnabled && authCfg.oidcReady) {
                        Button(
                            onClick = { viewModel.startNativeOidcLogin() },
                            enabled = !ui.loading,
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                        ) {
                            Icon(Icons.Rounded.Login, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(authCfg.buttonLabel)
                        }
                        if (authCfg.passwordLoginEnabled) {
                            HorizontalDivider(color = tokens.borderDefault)
                        }
                    }

                    if (setupRequired || authCfg.passwordLoginEnabled) {
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Email") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            singleLine = true,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle password visibility",
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (setupRequired) {
                            OutlinedTextField(
                                value = confirmPassword,
                                onValueChange = { confirmPassword = it },
                                label = { Text("Confirm password") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            PasswordRequirementsIndicator(password = password, confirmPassword = confirmPassword)
                            if (ui.setupStatus?.setupProofRequired == true) {
                                OutlinedTextField(
                                    value = setupToken,
                                    onValueChange = { setupToken = it },
                                    label = { Text("One-time Setup Token (RIVIAMIGO_SETUP_TOKEN)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        if (ui.error != null) {
                            Text(ui.error!!, style = MaterialTheme.typography.bodySmall, color = tokens.statusDanger)
                        }

                        Button(
                            onClick = {
                                if (setupRequired) {
                                    viewModel.registerFirstOwner(email, password, setupToken)
                                } else {
                                    viewModel.loginWithPassword(email, password)
                                }
                            },
                            enabled = !ui.loading && email.isNotBlank() && password.isNotBlank() &&
                                (!setupRequired || (password.length >= 12 && password == confirmPassword)),
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                        ) {
                            if (ui.loading) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (setupRequired) "Create Owner Account" else "Sign in")
                        }
                    }
                }
            }

            if (!setupRequired) {
                TextButton(onClick = onOpenActivate, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Have an invitation link or token? Activate account")
                }
            }
        }
    }
}

@Composable
fun ActivateAccountScreen(
    initialToken: String?,
    viewModel: AuthViewModel,
    onBack: () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    val tokens = RiviamigoTheme.tokens
    var tokenInput by remember(initialToken) { mutableStateOf(initialToken.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }

    LaunchedEffect(initialToken) {
        if (!initialToken.isNullOrBlank()) viewModel.previewInvitation(initialToken)
    }

    Scaffold(
        containerColor = tokens.bgPage,
        topBar = {
            @OptIn(ExperimentalMaterial3Api::class)
            TopAppBar(
                title = { Text("Activate Account") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OutlinedTextField(
                value = tokenInput,
                onValueChange = { tokenInput = it.substringAfter("#", it) },
                label = { Text("Invitation token or /activate#<token> link") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FilledTonalButton(
                onClick = { viewModel.previewInvitation(tokenInput) },
                enabled = tokenInput.isNotBlank() && !ui.loading,
            ) {
                Text("Verify Invitation")
            }

            ui.invitationPreview?.let { preview ->
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = tokens.bgSurface,
                    border = BorderStroke(1.dp, tokens.borderDefault),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Invited: ${preview.email}", style = MaterialTheme.typography.titleMedium)
                        Text("Allowed sign-in methods: ${preview.authMethods}", style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
                        if (preview.ssoAvailable) {
                            Button(
                                onClick = { viewModel.acceptInvitationWithOidc(tokenInput) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(preview.buttonLabel)
                            }
                        }
                        if (preview.passwordAvailable) {
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("New Password") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = confirm,
                                onValueChange = { confirm = it },
                                label = { Text("Confirm Password") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            PasswordRequirementsIndicator(password, confirm)
                            Button(
                                onClick = { viewModel.acceptInvitationWithPassword(tokenInput, password) },
                                enabled = password.length >= 12 && password == confirm && !ui.loading,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Activate Account")
                            }
                        }
                    }
                }
            }
            ui.error?.let { Text(it, color = tokens.statusDanger, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
