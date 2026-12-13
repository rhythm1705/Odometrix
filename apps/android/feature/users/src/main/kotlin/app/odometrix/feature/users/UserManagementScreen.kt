package app.odometrix.feature.users

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.odometrix.core.data.OdometrixSessionRepository
import app.odometrix.core.data.TelemetryRepository
import app.odometrix.core.designsystem.ExpressiveCard
import app.odometrix.core.designsystem.ExpressiveEmptyState
import app.odometrix.core.designsystem.ExpressiveErrorCard
import app.odometrix.core.designsystem.ExpressiveIconBadge
import app.odometrix.core.designsystem.ExpressivePullToRefreshBox
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.model.AccountInvitationRecord
import app.odometrix.core.model.AdminUserSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class UsersUiState(
    val loading: Boolean = false,
    val isRefreshing: Boolean = false,
    val users: List<AdminUserSummary> = emptyList(),
    val invitations: List<AccountInvitationRecord> = emptyList(),
    val createdInviteUrl: String? = null,
    val search: String = "",
    val error: String? = null,
)

@HiltViewModel
class UsersViewModel @Inject constructor(
    private val telemetryRepo: TelemetryRepository,
    val sessionRepo: OdometrixSessionRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(UsersUiState())
    val ui: StateFlow<UsersUiState> = _ui.asStateFlow()
    val sessionState = sessionRepo.state

    fun load(userRefresh: Boolean = false) {
        viewModelScope.launch {
            _ui.update { it.copy(loading = !userRefresh, isRefreshing = userRefresh, error = null) }
            runCatching {
                val users = telemetryRepo.api.listAdminUsers()
                val invites = telemetryRepo.api.listAccountInvitations()
                users to invites
            }.fold(
                onSuccess = { (u, inv) -> _ui.update { it.copy(loading = false, isRefreshing = false, users = u, invitations = inv, error = null) } },
                onFailure = { e -> _ui.update { it.copy(loading = false, isRefreshing = false, error = e.message ?: "Unable to load users") } },
            )
        }
    }

    fun updateSearch(q: String) = _ui.update { it.copy(search = q) }

    fun inviteUser(email: String, authMethods: String, vehicleIds: List<String>) {
        viewModelScope.launch {
            runCatching { telemetryRepo.api.createAccountInvitation(email.trim(), authMethods, vehicleIds) }
                .onSuccess { rec ->
                    val link = rec.url ?: rec.resolvedToken?.let { "/activate#$it" }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserManagementScreen(
    viewModel: UsersViewModel,
    onBack: () -> Unit = {},
) {
    val ui by viewModel.ui.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val scope = rememberCoroutineScope()
    var showInviteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.load() }

    val filteredUsers = remember(ui.users, ui.search) {
        if (ui.search.isBlank()) ui.users
        else ui.users.filter { it.email.contains(ui.search, true) || it.role.contains(ui.search, true) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Users & Invitations") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showInviteDialog = true },
                icon = { Icon(Icons.Rounded.PersonAdd, contentDescription = null) },
                text = { Text("Invite") },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),
        ) {
            PrimaryTabRow(selectedTabIndex = pagerState.currentPage) {
                Tab(
                    selected = pagerState.currentPage == 0,
                    onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                    text = { Text("Users (${ui.users.size})") },
                )
                Tab(
                    selected = pagerState.currentPage == 1,
                    onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                    text = { Text("Invitations (${ui.invitations.size})") },
                )
            }
            Box(modifier = Modifier.fillMaxSize()) {
                ExpressivePullToRefreshBox(
                    isRefreshing = ui.isRefreshing,
                    onRefresh = { viewModel.load(userRefresh = true) },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                    ) { page ->
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ui.error?.let { err ->
                                item(key = "error") {
                                    ExpressiveErrorCard(
                                        title = "Couldn't load users",
                                        message = err,
                                        onRetry = { viewModel.load() },
                                    )
                                }
                            }
                            ui.createdInviteUrl?.let { url ->
                                item(key = "invite-url") {
                                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
                                        Text(
                                            text = "One-time invite link: $url",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                        )
                                    }
                                }
                            }
                            if (page == 0) {
                                item(key = "search") {
                                    OutlinedTextField(
                                        value = ui.search,
                                        onValueChange = viewModel::updateSearch,
                                        placeholder = { Text("Search users") },
                                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                        trailingIcon = if (ui.search.isNotEmpty()) {
                                            {
                                                IconButton(onClick = { viewModel.updateSearch("") }) {
                                                    Icon(Icons.Rounded.Close, contentDescription = "Clear")
                                                }
                                            }
                                        } else null,
                                        singleLine = true,
                                        shape = RoundedCornerShape(999.dp),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                items(
                                    items = filteredUsers,
                                    key = { it.id },
                                    contentType = { "user-row" },
                                ) { u ->
                                    val tokens = OdometrixTheme.tokens
                                    val statusColor = if (u.isDisabled) tokens.statusDanger else tokens.statusPositive
                                    ExpressiveCard(modifier = Modifier.animateItem()) {
                                        ListItem(
                                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                            headlineContent = { Text(u.email) },
                                            supportingContent = {
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Text(
                                                        text = if (u.isDisabled) "Disabled" else "Active",
                                                        color = statusColor,
                                                        style = MaterialTheme.typography.labelSmall,
                                                    )
                                                    Text(
                                                        text = "· ${u.role} · ${u.vehicleCount} vehicle${if (u.vehicleCount == 1) "" else "s"}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            },
                                            leadingContent = {
                                                ExpressiveIconBadge(
                                                    icon = Icons.Rounded.Person,
                                                    containerColor = statusColor.copy(alpha = 0.16f),
                                                    contentColor = statusColor,
                                                )
                                            },
                                        )
                                    }
                                }
                            } else {
                                if (ui.invitations.isEmpty() && !ui.loading) {
                                    item(key = "empty-invites") {
                                        ExpressiveEmptyState(
                                            icon = Icons.Rounded.MarkEmailUnread,
                                            title = "No invitations",
                                    message = "Tap Invite to generate a one-time onboarding link for a family member or driver.",
                                )
                            }
                        }
                                items(
                                    items = ui.invitations,
                                    key = { it.id },
                                    contentType = { "invitation-row" },
                                ) { inv ->
                            ExpressiveCard(modifier = Modifier.animateItem()) {
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    headlineContent = { Text(inv.inviteeEmail) },
                                    supportingContent = { Text("Methods: ${inv.authMethods} · Expires: ${inv.expiresAt.take(10)}") },
                                    trailingContent = {
                                        if (inv.acceptedAt == null && inv.revokedAt == null) {
                                            TextButton(onClick = { viewModel.revokeInvitation(inv.id) }) {
                                                Text("Revoke", color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    },
                                )
                            }
                                }
                            }
                        }
                    }
                }
                if (ui.loading) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter),
                    )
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
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                    )
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf("both" to "Both", "password" to "Pass", "sso" to "SSO").forEachIndexed { idx, (k, l) ->
                            SegmentedButton(
                                selected = authMethods == k,
                                onClick = { authMethods = k },
                                shape = SegmentedButtonDefaults.itemShape(idx, 3),
                            ) { Text(l) }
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
                ) { Text("Create Invite") }
            },
            dismissButton = { TextButton(onClick = { showInviteDialog = false }) { Text("Cancel") } },
        )
    }
}
