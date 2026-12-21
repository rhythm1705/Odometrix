package app.odometrix.feature.connect

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.odometrix.core.data.OdometrixSessionRepository
import app.odometrix.core.designsystem.*
import app.odometrix.core.model.*
import app.odometrix.core.network.OdometrixApiClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class ExternalVehicleProvider(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val supportedModels: List<String>,
    val isAvailable: Boolean,
) {
    RIVIAN(
        id = "rivian",
        displayName = "Rivian",
        subtitle = "Live telemetry, trips, charging curves & remote status",
        supportedModels = listOf("R1T", "R1S", "R2"),
        isAvailable = true,
    ),
    COMING_SOON(
        id = "more",
        displayName = "More EV Providers",
        subtitle = "Additional vehicle integrations coming soon",
        supportedModels = emptyList(),
        isAvailable = false,
    ),
}

enum class ConnectStep {
    VEHICLE_SETUP,
    EXTERNAL_SERVICES,
    CREDENTIALS,
    OTP,
    VEHICLE_PICKER,
    SUCCESS,
}

data class ConnectUiState(
    val step: ConnectStep = ConnectStep.VEHICLE_SETUP,
    val selectedModelHint: String = "R1S",
    val selectedProvider: ExternalVehicleProvider = ExternalVehicleProvider.RIVIAN,
    val loading: Boolean = false,
    val error: String? = null,
    val challengeId: String? = null,
    val email: String = "",
    val discoveredVehicles: List<RivianDiscoveredVehicle> = emptyList(),
    val connectedVehicleId: String? = null,
    val connectedWorkerHealth: String? = null,
)

@HiltViewModel
class ConnectViewModel @Inject constructor(
    private val api: OdometrixApiClient,
    private val sessionRepo: OdometrixSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(ConnectUiState())
    val ui: StateFlow<ConnectUiState> = _ui.asStateFlow()
    val sessionState = sessionRepo.state

    fun initMode(refreshVehicleId: String?) {
        _ui.value = if (refreshVehicleId != null) {
            ConnectUiState(step = ConnectStep.CREDENTIALS)
        } else {
            ConnectUiState(step = ConnectStep.VEHICLE_SETUP)
        }
    }

    fun selectModelHint(model: String) {
        _ui.update { it.copy(selectedModelHint = model, error = null) }
    }

    fun proceedToExternalServices() {
        _ui.update { it.copy(step = ConnectStep.EXTERNAL_SERVICES, error = null) }
    }

    fun startProviderAuth(provider: ExternalVehicleProvider) {
        if (!provider.isAvailable) return
        _ui.update { it.copy(selectedProvider = provider, step = ConnectStep.CREDENTIALS, error = null) }
    }

    fun selectExistingVehicle(vehicleId: String, onDone: () -> Unit) {
        viewModelScope.launch {
            sessionRepo.selectVehicle(vehicleId)
            onDone()
        }
    }

    fun goBackStep(onExit: () -> Unit) {
        when (_ui.value.step) {
            ConnectStep.EXTERNAL_SERVICES -> _ui.update { it.copy(step = ConnectStep.VEHICLE_SETUP, error = null) }
            ConnectStep.CREDENTIALS -> _ui.update { it.copy(step = ConnectStep.EXTERNAL_SERVICES, error = null) }
            ConnectStep.OTP -> _ui.update { it.copy(step = ConnectStep.CREDENTIALS, error = null) }
            ConnectStep.VEHICLE_PICKER -> _ui.update { it.copy(step = ConnectStep.EXTERNAL_SERVICES, error = null) }
            ConnectStep.VEHICLE_SETUP, ConnectStep.SUCCESS -> onExit()
        }
    }

    fun submitCredentials(email: String, password: String, refreshVehicleId: String?) {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null, email = email.trim()) }
            runCatching {
                api.connectRivian(RivianConnectRequest(email.trim(), password))
            }.fold(
                onSuccess = { res -> handleConnectResponse(res, refreshVehicleId) },
                onFailure = { e -> _ui.update { it.copy(loading = false, error = e.message ?: "Rivian login failed") } },
            )
        }
    }

    fun submitOtp(otp: String, refreshVehicleId: String?) {
        val challenge = _ui.value.challengeId ?: return
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            runCatching {
                api.connectRivianOtp(RivianConnectOtpRequest(challenge, otp.trim()))
            }.fold(
                onSuccess = { res -> handleConnectResponse(res, refreshVehicleId) },
                onFailure = { e -> _ui.update { it.copy(loading = false, error = e.message ?: "Invalid verification code") } },
            )
        }
    }

    fun selectVehicle(vehicle: RivianDiscoveredVehicle) {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            runCatching {
                api.addVehicle(AddVehicleRequest(vehicle.resolvedRivianId, vehicle.name, vehicle.trim))
            }.fold(
                onSuccess = { added -> enterSuccess(added.id) },
                onFailure = { e -> _ui.update { it.copy(loading = false, error = e.message ?: "Failed to save vehicle") } },
            )
        }
    }

    fun reset() {
        _ui.value = ConnectUiState()
    }

    fun finishAndOpenDashboard(onDone: () -> Unit) {
        viewModelScope.launch {
            sessionRepo.refreshVehicles()
            _ui.value.connectedVehicleId?.let { sessionRepo.selectVehicle(it) }
            _ui.value = ConnectUiState()
            onDone()
        }
    }

    private suspend fun handleConnectResponse(res: RivianConnectResponse, refreshVehicleId: String?) {
        when {
            res.needsOtp && !res.challengeId.isNullOrBlank() -> {
                _ui.update { it.copy(loading = false, step = ConnectStep.OTP, challengeId = res.challengeId) }
            }
            refreshVehicleId != null -> {
                runCatching {
                    api.refreshVehicleCredentials(refreshVehicleId, RefreshVehicleCredentialsRequest())
                }.fold(
                    onSuccess = { enterSuccess(refreshVehicleId) },
                    onFailure = { e ->
                        _ui.update {
                            it.copy(
                                loading = false,
                                error = e.message ?: "Failed to refresh Rivian credentials",
                            )
                        }
                    },
                )
            }
            !res.vehicleId.isNullOrBlank() -> enterSuccess(res.vehicleId!!)
            res.vehicles.size == 1 -> {
                val v = res.vehicles.first()
                runCatching { api.addVehicle(AddVehicleRequest(v.resolvedRivianId, v.name, v.trim)) }
                    .onSuccess { enterSuccess(it.id) }
                    .onFailure { e -> _ui.update { it.copy(loading = false, error = e.message) } }
            }
            res.vehicles.size > 1 -> {
                _ui.update { it.copy(loading = false, step = ConnectStep.VEHICLE_PICKER, discoveredVehicles = res.vehicles) }
            }
            else -> {
                sessionRepo.refreshVehicles()
                _ui.update { it.copy(loading = false, step = ConnectStep.SUCCESS) }
            }
        }
    }

    private suspend fun enterSuccess(vehicleId: String) {
        sessionRepo.refreshVehicles()
        sessionRepo.selectVehicle(vehicleId)
        _ui.update { it.copy(loading = false, step = ConnectStep.SUCCESS, connectedVehicleId = vehicleId) }
        viewModelScope.launch {
            repeat(10) {
                val status = runCatching { api.getVehicleStatus(vehicleId) }.getOrNull()
                if (status != null) {
                    val health = status.workerHealth ?: if (status.isOnline == true) "connected" else "ready"
                    _ui.update { it.copy(connectedWorkerHealth = health) }
                    if (health in setOf("connected", "ok", "ready") || status.batteryLevel != null) return@launch
                }
                delay(3_000L)
            }
        }
    }
}

@Composable
fun NoVehicleEmptyState(
    onConnectClick: () -> Unit,
    errorMessage: String? = null,
    onRetryClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        ExpressiveCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExpressiveIconBadge(
                    icon = Icons.Rounded.ElectricCar,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(56.dp),
                )
                Text(
                    text = if (errorMessage != null) "Could Not Load Vehicles" else "No Rivian Connected Yet",
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = errorMessage
                        ?: "Link your Rivian account to start collecting live telemetry, trips, charging curves, and battery health.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (onRetryClick != null) {
                        OutlinedButton(onClick = onRetryClick) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry")
                        }
                    }
                    Button(onClick = onConnectClick) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Connect Rivian")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectWizardScreen(
    refreshVehicleId: String?,
    viewModel: ConnectViewModel,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val tokens = OdometrixTheme.tokens
    val focusManager = LocalFocusManager.current
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var otp by remember { mutableStateOf("") }

    LaunchedEffect(refreshVehicleId) {
        viewModel.initMode(refreshVehicleId)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            refreshVehicleId != null -> "Refresh Rivian Login"
                            ui.step == ConnectStep.VEHICLE_SETUP -> "Select Your Vehicle"
                            ui.step == ConnectStep.EXTERNAL_SERVICES -> "Connect Services"
                            else -> "Link Rivian Account"
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { viewModel.goBackStep(onBack) }) {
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Native 3-step onboarding progress
            val stepIndex = when (ui.step) {
                ConnectStep.VEHICLE_SETUP -> 0
                ConnectStep.EXTERNAL_SERVICES, ConnectStep.CREDENTIALS, ConnectStep.OTP, ConnectStep.VEHICLE_PICKER -> 1
                ConnectStep.SUCCESS -> 2
            }
            val stepProgress = when (ui.step) {
                ConnectStep.VEHICLE_SETUP -> 0.50f
                ConnectStep.EXTERNAL_SERVICES -> 0.72f
                ConnectStep.CREDENTIALS -> 0.80f
                ConnectStep.OTP -> 0.90f
                ConnectStep.VEHICLE_PICKER -> 0.95f
                ConnectStep.SUCCESS -> 1f
            }
            LinearProgressIndicator(
                progress = { stepProgress },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("1. Sign In", "2. Vehicle", "3. Connect").forEachIndexed { idx, label ->
                    val active = (idx == 0) || (idx <= stepIndex + 1)
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            when (ui.step) {
                ConnectStep.VEHICLE_SETUP -> {
                    if (session.vehicles.isNotEmpty()) {
                        Text(
                            text = "Your Vehicles",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        session.vehicles.forEach { v ->
                            ExpressiveCard(
                                onClick = { viewModel.selectExistingVehicle(v.id, onDone) },
                            ) {
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                    leadingContent = {
                                        ExpressiveIconBadge(
                                            icon = Icons.Rounded.DirectionsCar,
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    },
                                    headlineContent = { Text(v.effectiveName) },
                                    supportingContent = {
                                        Text(listOfNotNull(v.model, v.year?.toString(), v.trim).joinToString(" · ").ifBlank { "Connected vehicle" })
                                    },
                                    trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }

                    Text(
                        text = if (session.vehicles.isEmpty()) "Add Your Vehicle" else "Or Add Another Vehicle",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Choose your Rivian model to configure telemetry, range estimation, and closure alerts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val models = listOf(
                        Triple("R1S", "3-Row Adventure SUV", Icons.Rounded.DirectionsCar),
                        Triple("R1T", "All-Electric Pickup", Icons.Rounded.LocalShipping),
                        Triple("R2", "Midsize Electric SUV", Icons.Rounded.ElectricCar),
                    )
                    models.forEach { (model, desc, icon) ->
                        val selected = ui.selectedModelHint == model
                        ExpressiveCard(
                            emphasized = selected,
                            onClick = { viewModel.selectModelHint(model) },
                        ) {
                            ListItem(
                                colors = ListItemDefaults.colors(
                                    containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceContainerLow,
                                ),
                                leadingContent = {
                                    ExpressiveIconBadge(
                                        icon = icon,
                                        containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                },
                                headlineContent = { Text("Rivian $model") },
                                supportingContent = { Text(desc) },
                                trailingContent = {
                                    if (selected) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                                    }
                                },
                            )
                        }
                    }
                    Button(
                        onClick = { viewModel.proceedToExternalServices() },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                    ) {
                        Text("Continue to External Services")
                    }
                }
                ConnectStep.EXTERNAL_SERVICES -> {
                    Text(
                        text = "Connect External Services",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Link your vehicle account to stream live telemetry, trips, charging curves, and battery health.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ExternalVehicleProvider.entries.forEach { provider ->
                        ExpressiveCard(
                            emphasized = provider.isAvailable,
                            onClick = if (provider.isAvailable) {
                                { viewModel.startProviderAuth(provider) }
                            } else null,
                        ) {
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                leadingContent = {
                                    ExpressiveIconBadge(
                                        icon = if (provider.isAvailable) Icons.Rounded.ElectricCar else Icons.Rounded.Extension,
                                        containerColor = if (provider.isAvailable) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = if (provider.isAvailable) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                },
                                headlineContent = { Text(provider.displayName) },
                                supportingContent = { Text(provider.subtitle) },
                                trailingContent = {
                                    if (provider.isAvailable) {
                                        FilledTonalButton(onClick = { viewModel.startProviderAuth(provider) }) {
                                            Text("Connect")
                                        }
                                    } else {
                                        SuggestionChip(onClick = {}, label = { Text("Soon") })
                                    }
                                },
                            )
                        }
                    }
                }
                ConnectStep.CREDENTIALS -> {
                    val submitCreds = {
                        focusManager.clearFocus()
                        if (email.isNotBlank() && password.isNotBlank() && !ui.loading) {
                            viewModel.submitCredentials(email, password, refreshVehicleId)
                        }
                    }
                    ExpressiveCard {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("Rivian Account Credentials", style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = "Credentials are encrypted at rest on your Riviamigo server and used only to stream vehicle telemetry.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it },
                                label = { Text("Rivian Email") },
                                leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null) },
                                singleLine = true,
                                shape = MaterialTheme.shapes.medium,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Next,
                                    autoCorrectEnabled = false,
                                ),
                                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("Rivian Password") },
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
                                    imeAction = ImeAction.Done,
                                    autoCorrectEnabled = false,
                                ),
                                keyboardActions = KeyboardActions(onDone = { submitCreds() }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            ui.error?.let {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                ) {
                                    Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().padding(12.dp))
                                }
                            }
                            Button(
                                onClick = submitCreds,
                                enabled = email.isNotBlank() && password.isNotBlank() && !ui.loading,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                            ) {
                                if (ui.loading) {
                                    CircularProgressIndicator(
                                        Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                } else {
                                    Text("Continue")
                                }
                            }
                        }
                    }
                }
                ConnectStep.OTP -> {
                    val submitCode = {
                        focusManager.clearFocus()
                        if (otp.length == 6 && !ui.loading) {
                            viewModel.submitOtp(otp, refreshVehicleId)
                        }
                    }
                    ExpressiveCard {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("Two-Factor Verification", style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = "Enter the 6-digit verification code sent by Rivian for ${ui.email}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = otp,
                                onValueChange = { otp = it.filter(Char::isDigit).take(6) },
                                label = { Text("6-Digit OTP Code") },
                                leadingIcon = { Icon(Icons.Rounded.Pin, contentDescription = null) },
                                singleLine = true,
                                shape = MaterialTheme.shapes.medium,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.NumberPassword,
                                    imeAction = ImeAction.Done,
                                    autoCorrectEnabled = false,
                                ),
                                keyboardActions = KeyboardActions(onDone = { submitCode() }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            ui.error?.let {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                ) {
                                    Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().padding(12.dp))
                                }
                            }
                            Button(
                                onClick = submitCode,
                                enabled = otp.length == 6 && !ui.loading,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                            ) {
                                if (ui.loading) {
                                    CircularProgressIndicator(
                                        Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                } else {
                                    Text("Verify & Connect")
                                }
                            }
                        }
                    }
                }
                ConnectStep.VEHICLE_PICKER -> {
                    Text("Select a Vehicle", style = MaterialTheme.typography.titleLarge)
                    ui.discoveredVehicles.forEach { v ->
                        ExpressiveCard(onClick = { viewModel.selectVehicle(v) }) {
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                leadingContent = {
                                    ExpressiveIconBadge(
                                        icon = Icons.Rounded.DirectionsCar,
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                },
                                headlineContent = { Text(v.name ?: "${v.resolvedYear ?: ""} ${v.model ?: "Rivian"}".trim()) },
                                supportingContent = { Text(listOfNotNull(v.model, v.trim, v.vin).joinToString(" · ")) },
                                trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                            )
                        }
                    }
                }
                ConnectStep.SUCCESS -> {
                    ExpressiveCard(emphasized = true) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = tokens.statusPositive,
                                modifier = Modifier.size(56.dp),
                            )
                            Text("Vehicle Connected", style = MaterialTheme.typography.headlineMedium)
                            ExpressiveLoadingIndicator(compact = false, delayed = false)
                            Text(
                                text = "Collector status: ${ui.connectedWorkerHealth?.humanizeTelemetry() ?: "Connecting…"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = { viewModel.finishAndOpenDashboard(onDone) },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                            ) {
                                Text("Open Dashboard")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
