package app.riviamigo.feature.users

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.riviamigo.core.data.RiviamigoSessionRepository
import app.riviamigo.core.data.TelemetryRepository
import app.riviamigo.core.designsystem.RiviamigoTheme
import app.riviamigo.core.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UsersUiState(
    val loading: Boolean = false,
    val users: List<AdminUserSummary> = emptyList(),
    val invitations: List<AccountInvitationRecord> = emptyList(),
    val createdInviteUrl: String? = null,
    val search: String = "",
    val error: String? = null,
)

@HiltViewModel
class UsersViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: RiviamigoSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(UsersUiState())
    val ui: StateFlow<UsersUiState> = _ui.asStateFlow()
    val sessionState = sessionRepo.state

    fun load() {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            runCatching {
                val users = telemetryRepo.api.listAdminUsers()
                val invites = telemetryRepo.api.listAccountInvitations()
                users to invites
            }.fold(
                onSuccess = { (u, inv) -> _ui.update { it.copy(loading = false, users = u, invitations = inv) } },
                onFailure = { e -> _ui.update { it.copy(loading = false, error = e.message) } },
            )
        }
    }

    fun updateSearch(q: String) = _ui.update { it.copy(search = q) }

    fun inviteUser(email: String, authMethods: String, vehicleIds: List<String>) {
        viewModelScope.launch {
            runCatching { telemetryRepo.api.createAccountInvitation(email.trim(), authMethods, vehicleIds) }
                .onSuccess { rec ->
                    val link = rec.url ?: rec.token?.let { "/activate#$it" }
                    _ui.update { it.copy(createdInviteUrl = link) }
                    load()
                }
                .onFailure { e -> _ui.update { it.copy(error = e.message) } }
        }
    }

    fun revokeInvitation(id: String) {
        viewModelScope.launch {
            runCatching { telemetryRepo.api.revokeAccountInvitation(id) }
            load()
        }
    }
}

@Composable
fun UserManagementScreen(viewModel: UsersViewModel) {
    val ui by viewModel.ui.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val tokens = RiviamigoTheme.tokens
    var tab by remember { mutableIntStateOf(0) }
    var showInviteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.load() }

    val filteredUsers = remember(ui.users, ui.search) {
        if (ui.search.isBlank()) ui.users
        else ui.users.filter { it.email.contains(ui.search, true) || it.role.contains(ui.search, true) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Users & Invitations", style = MaterialTheme.typography.headlineMedium)
            Button(onClick = { showInviteDialog = true }) {
                Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Invite")
            }
        }
        PrimaryTabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Users (${ui.users.size})") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Invitations (${ui.invitations.size})") })
        }
        if (ui.loading) LinearProgressIndicator(Modifier.fillMaxWidth())

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ui.createdInviteUrl?.let { url ->
                item {
                    Surface(shape = MaterialTheme.shapes.medium, color = tokens.accentMuted) {
                        Text("One-time invite link: $url", style = MaterialTheme.typography.labelSmall, modifier = Modifier.fillMaxWidth().padding(12.dp))
                    }
                }
            }
            if (tab == 0) {
                item {
                    OutlinedTextField(
                        value = ui.search,
                        onValueChange = viewModel::updateSearch,
                        placeholder = { Text("Search users…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                items(filteredUsers, key = { it.id }) { u ->
                    Surface(shape = MaterialTheme.shapes.medium, color = tokens.bgSurface, border = BorderStroke(1.dp, tokens.borderDefault)) {
                        ListItem(
                            headlineContent = { Text(u.email) },
                            supportingContent = { Text("${u.role} · ${if (u.isDisabled) "Disabled" else "Active"} · ${if (u.oidcLinked) "SSO linked" else "Password"}") },
                            leadingContent = { Icon(Icons.Rounded.Person, contentDescription = null, tint = tokens.accent) },
                        )
                    }
                }
            } else {
                items(ui.invitations, key = { it.id }) { inv ->
                    Surface(shape = MaterialTheme.shapes.medium, color = tokens.bgSurface, border = BorderStroke(1.dp, tokens.borderDefault)) {
                        ListItem(
                            headlineContent = { Text(inv.inviteeEmail) },
                            supportingContent = { Text("Methods: ${inv.authMethods} · Expires: ${inv.expiresAt.take(10)}") },
                            trailingContent = {
                                if (inv.acceptedAt == null && inv.revokedAt == null) {
                                    TextButton(onClick = { viewModel.revokeInvitation(inv.id) }) { Text("Revoke", color = tokens.statusDanger) }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (showInviteDialog) {
        var email by remember { mutableStateOf("") }
        var authMethods by remember { mutableStateOf("both") }
        var pickedVehicles by remember { mutableStateOf(emptySet<String>()) }
        AlertDialog(
            onDismissRequest = { showInviteDialog = false },
            title = { Text("Invite User") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf("both" to "Both", "password" to "Pass", "sso" to "SSO").forEachIndexed { idx, (k, l) ->
                            SegmentedButton(selected = authMethods == k, onClick = { authMethods = k }, shape = SegmentedButtonDefaults.itemShape(idx, 3)) { Text(l) }
                        }
                    }
                    session.vehicles.forEach { v ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = v.id in pickedVehicles,
                                onCheckedChange = { pickedVehicles = if (v.id in pickedVehicles) pickedVehicles - v.id else pickedVehicles + v.id },
                            )
                            Text(v.effectiveName)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.inviteUser(email, authMethods, pickedVehicles.toList())
                        showInviteDialog = false
                    },
                    enabled = email.contains('@'),
                ) { Text("Create Invite Link") }
            },
            dismissButton = { TextButton(onClick = { showInviteDialog = false }) { Text("Cancel") } },
        )
    }
}
