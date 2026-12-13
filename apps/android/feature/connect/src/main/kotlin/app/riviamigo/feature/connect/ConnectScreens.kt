package app.riviamigo.feature.connect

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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.riviamigo.core.data.RiviamigoSessionRepository
import app.riviamigo.core.designsystem.AssistantWave
import app.riviamigo.core.designsystem.RiviamigoTheme
import app.riviamigo.core.model.*
import app.riviamigo.core.network.RiviamigoApiClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class ConnectStep {
    CREDENTIALS,
    OTP,
    VEHICLE_PICKER,
    SUCCESS,
}

data class ConnectUiState(
    val step: ConnectStep = ConnectStep.CREDENTIALS,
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
    private val api: RiviamigoApiClient,
    private val sessionRepo: RiviamigoSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(ConnectUiState())
    val ui: StateFlow<ConnectUiState> = _ui.asStateFlow()

    fun submitCredentials(email: String, password: String, refreshVehicleId: String?) {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null, email = email.trim()) }
            runCatching {
                if (refreshVehicleId != null) {
                    api.refreshVehicleCredentials(refreshVehicleId, RivianConnectRequest(email.trim(), password))
                } else {
                    api.connectRivian(RivianConnectRequest(email.trim(), password))
                }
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
            refreshVehicleId != null -> enterSuccess(refreshVehicleId)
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
        // Poll first telemetry status in background so UI never blocks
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
    val tokens = RiviamigoTheme.tokens
    Box(modifier = modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = tokens.bgSurface,
            border = BorderStroke(1.dp, tokens.borderDefault),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Rounded.ElectricCar, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(48.dp))
                Text(
                    if (errorMessage != null) "Could Not Load Vehicles" else "No Rivian Connected Yet",
                    style = MaterialTheme.typography.headlineMedium,
                    color = tokens.textPrimary,
                )
                Text(
                    errorMessage
                        ?: "Link your Rivian account to start collecting live telemetry, trips, charging curves, and battery health.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (errorMessage != null) tokens.statusDanger else tokens.textSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (onRetryClick != null) {
                        OutlinedButton(onClick = onRetryClick) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Retry")
                        }
                    }
                    Button(onClick = onConnectClick) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Connect Rivian Account")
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
    val tokens = RiviamigoTheme.tokens
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }

    LaunchedEffect(refreshVehicleId) {
        viewModel.reset()
    }

    Scaffold(
        containerColor = tokens.bgPage,
        topBar = {
            TopAppBar(
                title = { Text(if (refreshVehicleId != null) "Refresh Rivian Login" else "Connect Rivian Account") },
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 3-step stepper indicator
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("1. Credentials", "2. Verification", "3. Saved").forEachIndexed { idx, label ->
                    val active = ui.step.ordinal >= idx
                    AssistChip(
                        onClick = {},
                        label = { Text(label) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = if (active) tokens.accentMuted else tokens.bgSurface,
                            labelColor = if (active) tokens.accent else tokens.textTertiary,
                        ),
                    )
                }
            }

            when (ui.step) {
                ConnectStep.CREDENTIALS -> {
                    Surface(shape = MaterialTheme.shapes.large, color = tokens.bgSurface, border = BorderStroke(1.dp, tokens.borderDefault)) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("Rivian Account Credentials", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Credentials are encrypted at rest on your Riviamigo server and used only to stream vehicle telemetry.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                            )
                            OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Rivian Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Rivian Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                            ui.error?.let { Text(it, color = tokens.statusDanger, style = MaterialTheme.typography.bodySmall) }
                            Button(
                                onClick = { viewModel.submitCredentials(email, password, refreshVehicleId) },
                                enabled = email.isNotBlank() && password.isNotBlank() && !ui.loading,
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                            ) {
                                if (ui.loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Continue")
                            }
                        }
                    }
                }
                ConnectStep.OTP -> {
                    Surface(shape = MaterialTheme.shapes.large, color = tokens.bgSurface, border = BorderStroke(1.dp, tokens.borderDefault)) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("Two-Factor Verification", style = MaterialTheme.typography.titleLarge)
                            Text("Enter the 6-digit verification code sent by Rivian for ${ui.email}.", style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
                            OutlinedTextField(value = otp, onValueChange = { otp = it.filter(Char::isDigit).take(6) }, label = { Text("6-Digit OTP Code") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            ui.error?.let { Text(it, color = tokens.statusDanger, style = MaterialTheme.typography.bodySmall) }
                            Button(
                                onClick = { viewModel.submitOtp(otp, refreshVehicleId) },
                                enabled = otp.length == 6 && !ui.loading,
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                            ) {
                                if (ui.loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Verify & Connect")
                            }
                        }
                    }
                }
                ConnectStep.VEHICLE_PICKER -> {
                    Text("Select a Vehicle", style = MaterialTheme.typography.titleLarge)
                    ui.discoveredVehicles.forEach { v ->
                        Surface(
                            onClick = { viewModel.selectVehicle(v) },
                            shape = MaterialTheme.shapes.medium,
                            color = tokens.bgSurface,
                            border = BorderStroke(1.dp, tokens.borderDefault),
                        ) {
                            ListItem(
                                headlineContent = { Text(v.name ?: "${v.resolvedYear ?: ""} ${v.model ?: "Rivian"}".trim()) },
                                supportingContent = { Text(listOfNotNull(v.model, v.trim, v.vin).joinToString(" · ")) },
                                trailingContent = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                            )
                        }
                    }
                }
                ConnectStep.SUCCESS -> {
                    Surface(shape = MaterialTheme.shapes.large, color = tokens.bgSurface, border = BorderStroke(1.dp, tokens.borderAccent)) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = tokens.statusPositive, modifier = Modifier.size(56.dp))
                            Text("Vehicle Connected", style = MaterialTheme.typography.headlineMedium)
                            AssistantWave(compact = false, delayed = false)
                            Text(
                                text = "Collector status: ${ui.connectedWorkerHealth ?: "connecting…"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.textSecondary,
                            )
                            Button(
                                onClick = { viewModel.finishAndOpenDashboard(onDone) },
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                            ) {
                                Text("Open Dashboard")
                            }
                        }
                    }
                }
            }
        }
    }
}
