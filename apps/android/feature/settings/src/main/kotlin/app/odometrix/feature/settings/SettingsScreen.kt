package app.odometrix.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ElectricCar
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.odometrix.core.designsystem.AuthenticatedVehicleArtwork
import app.odometrix.core.designsystem.DestructiveTypedConfirmDialog
import app.odometrix.core.designsystem.ExpressiveCard
import app.odometrix.core.designsystem.ExpressiveEmptyState
import app.odometrix.core.designsystem.ExpressiveIconBadge
import app.odometrix.core.designsystem.ExpressivePullToRefreshBox
import app.odometrix.core.designsystem.LocalHazeState
import app.odometrix.core.designsystem.PasswordRequirementsIndicator
import app.odometrix.core.designsystem.OdometrixTheme
import app.odometrix.core.designsystem.UnsavedChangesBar
import app.odometrix.core.designsystem.riviamigoHazeBar
import app.odometrix.core.model.SavedPlace
import app.odometrix.core.model.ThemeSelectionV2
import app.odometrix.core.model.UnitPreferences
import app.odometrix.core.model.VehicleSummary
import app.odometrix.core.model.humanizeTelemetry
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.launch

private data class SettingsMenuEntry(
    val section: SettingsSection?,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accentSlot: String = "series-01",
    val isUsersRoute: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun SettingsScreen(
    initialSectionId: String? = null,
    viewModel: SettingsViewModel,
    onOpenConnect: (refreshVehicleId: String?) -> Unit,
    onOpenChartEditor: (chartId: String?) -> Unit = {},
    onOpenThemeStudio: (themeId: String) -> Unit,
    onOpenUsers: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val ui by viewModel.ui.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val localPrefs by viewModel.localPrefs.collectAsState()
    val tokens = OdometrixTheme.tokens
    val vehicle = session.selectedVehicle
    val scope = rememberCoroutineScope()
    val settingsHazeState = rememberHazeState()

    val initialTarget = remember(initialSectionId) {
        SettingsSection.entries.firstOrNull { it.id == initialSectionId }
    }
    val navigator = rememberListDetailPaneScaffoldNavigator<String>()
    var pendingExitAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    LaunchedEffect(initialTarget) {
        if (initialTarget != null) {
            navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, initialTarget.id)
        }
    }

    val currentSectionId = navigator.currentDestination?.contentKey
    val currentSection = remember(currentSectionId) {
        SettingsSection.entries.firstOrNull { it.id == currentSectionId }
    }
    val isDualPane = navigator.scaffoldValue[ListDetailPaneScaffoldRole.List] == PaneAdaptedValue.Expanded &&
        navigator.scaffoldValue[ListDetailPaneScaffoldRole.Detail] == PaneAdaptedValue.Expanded
    val effectiveDetailSection = currentSection ?: if (isDualPane) SettingsSection.APPEARANCE else null
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(effectiveDetailSection) {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        effectiveDetailSection?.let { viewModel.selectSection(it) }
        // Re-clear after AnimatedPane finishes laying out form text fields so IME never auto-opens
        withFrameNanos { }
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }

    val handleBack: () -> Unit = {
        val navigateBack: () -> Unit = {
            if (!isDualPane && navigator.canNavigateBack() && initialTarget == null) {
                scope.launch { navigator.navigateBack() }
            } else {
                onBack()
            }
        }
        if (ui.dirty) {
            pendingExitAction = navigateBack
        } else {
            navigateBack()
        }
    }

    // Predictive Back gesture via androidx.navigationevent (SDK 36+ native)
    val shouldInterceptBack = ui.dirty || (!isDualPane && navigator.canNavigateBack() && initialTarget == null)
    val backEventState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backEventState,
        isBackEnabled = shouldInterceptBack,
        onBackCompleted = handleBack,
    )
    val backProgress = (backEventState.transitionState as? NavigationEventTransitionState.InProgress)
        ?.latestEvent?.progress ?: 0f

    CompositionLocalProvider(LocalHazeState provides settingsHazeState) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                val snackState = remember { androidx.compose.material3.SnackbarHostState() }
                LaunchedEffect(ui.error, ui.message) {
                    val msg = ui.error?.takeIf { it.isNotBlank() }
                        ?: ui.message?.takeIf { it.isNotBlank() }
                    if (msg != null) {
                        snackState.showSnackbar(msg)
                        viewModel.clearFeedback()
                    }
                }
                app.odometrix.core.designsystem.ExpressiveSnackbarHost(snackState)
            },
            topBar = {
                TopAppBar(
                    modifier = Modifier.riviamigoHazeBar(
                        hazeState = settingsHazeState,
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        blurRadius = 22.dp,
                        tintAlpha = 0.78f,
                    ),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
                    title = {
                        Column {
                            Text(
                                text = when {
                                    isDualPane -> "Settings"
                                    currentSection != null -> currentSection.title
                                    else -> "Settings"
                                },
                            )
                            if (currentSection == null || isDualPane) {
                                Text(
                                    text = session.me?.email ?: "Vehicle & account preferences",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = handleBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                )
            },
            bottomBar = {
                if (effectiveDetailSection != null) {
                    UnsavedChangesBar(
                        visible = ui.dirty,
                        saving = ui.saving,
                        errorMessage = null,
                        onSave = viewModel::saveStagedDraft,
                        onDiscard = viewModel::discardStagedDraft,
                    )
                }
            },
        ) { padding ->
            ListDetailPaneScaffold(
                directive = navigator.scaffoldDirective,
                value = navigator.scaffoldValue,
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(state = settingsHazeState)
                    .padding(padding)
                    .consumeWindowInsets(padding),
                listPane = {
                    AnimatedPane {
                        SettingsHubList(
                            session = session,
                            selectedSection = if (isDualPane) effectiveDetailSection else null,
                            onSelectSection = { sec ->
                                val openSection = {
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                    scope.launch {
                                        navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, sec.id)
                                    }
                                    Unit
                                }
                                if (ui.dirty && effectiveDetailSection != sec) {
                                    pendingExitAction = openSection
                                } else {
                                    openSection()
                                }
                            },
                            onOpenUsers = onOpenUsers,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                },
                detailPane = {
                    AnimatedPane {
                        val section = effectiveDetailSection
                        if (section == null) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                ExpressiveEmptyState(
                                    icon = Icons.Rounded.Settings,
                                    title = "Choose a settings section",
                                    message = "Select any category from the list to inspect or update configuration.",
                                    modifier = Modifier.padding(24.dp),
                                )
                            }
                        } else {
                            val detailListState = rememberLazyListState()
                            val detailFocusSink = remember(section) { FocusRequester() }
                            LaunchedEffect(section) {
                                // Claim focus on the non-editable container so AnimatedPane's
                                // exit/enter focus restoration never jumps into an OutlinedTextField.
                                runCatching { detailFocusSink.requestFocus() }
                                keyboardController?.hide()
                                withFrameNanos { }
                                runCatching { detailFocusSink.requestFocus() }
                                keyboardController?.hide()
                            }
                            LaunchedEffect(detailListState.isScrollInProgress) {
                                if (detailListState.isScrollInProgress) {
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .focusRequester(detailFocusSink)
                                    .focusable()
                                    .pointerInput(section) {
                                        detectTapGestures(
                                            onTap = {
                                                focusManager.clearFocus(force = true)
                                                keyboardController?.hide()
                                            },
                                        )
                                    },
                            ) {
                                ExpressivePullToRefreshBox(
                                    isRefreshing = ui.isRefreshing,
                                    onRefresh = viewModel::refreshCurrentSection,
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    LazyColumn(
                                        state = detailListState,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                val s = 1f - backProgress * 0.05f
                                                scaleX = s
                                                scaleY = s
                                                translationX = backProgress * 48f
                                            },
                                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        if (isDualPane) {
                                            item(
                                                key = "pane-title",
                                                contentType = "settings-pane-title"
                                            ) {
                                                Text(
                                                    text = section.title,
                                                    style = MaterialTheme.typography.headlineSmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.padding(bottom = 4.dp),
                                                )
                                            }
                                        }

                                        item(key = section.id, contentType = "settings-section") {
                                            when (section) {
                                                SettingsSection.ACCOUNT -> AccountSectionContent(ui, session, viewModel)
                                                SettingsSection.APPEARANCE -> AppearanceSectionContent(ui, session, localPrefs, viewModel, onOpenThemeStudio)
                                                SettingsSection.CHARGING -> ChargingPolicySectionContent(ui, vehicle, viewModel)
                                                SettingsSection.OWNERSHIP -> OwnershipSettingsContent(ui, viewModel)
                                                SettingsSection.PLACES -> PlacesSectionContent(ui, viewModel)
                                                SettingsSection.UNITS -> UnitsSectionContent(ui, session, viewModel)
                                                SettingsSection.VEHICLES -> VehiclesSectionContent(session, viewModel, onOpenConnect)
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
                },
            )
        }
    }

    pendingExitAction?.let { proceed ->
        AlertDialog(
            onDismissRequest = { pendingExitAction = null },
            title = { Text("Unsaved changes") },
            text = { Text("Save or discard your staged settings changes before leaving?") },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveStagedDraft()
                    pendingExitAction = null
                    proceed()
                }) { Text("Save") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        viewModel.discardStagedDraft()
                        pendingExitAction = null
                        proceed()
                    }) { Text("Discard") }
                    TextButton(onClick = { pendingExitAction = null }) { Text("Stay") }
                }
            },
        )
    }
}

@Composable
private fun SettingsHubList(
    session: app.odometrix.core.data.SessionUiState,
    selectedSection: SettingsSection?,
    onSelectSection: (SettingsSection) -> Unit,
    onOpenUsers: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = OdometrixTheme.tokens
    val groups = remember(session.me?.email, session.vehicles.size, session.preferences.units.mode) {
        buildList {
            add(
                "Personalization & Account" to listOf(
                    SettingsMenuEntry(
                        section = SettingsSection.ACCOUNT,
                        title = "Account & Notifications",
                        subtitle = session.me?.email ?: "Identity, password & sign out",
                        icon = Icons.Rounded.Person,
                        accentSlot = "series-03",
                    ),
                    SettingsMenuEntry(
                        section = SettingsSection.APPEARANCE,
                        title = "Appearance & Themes",
                        subtitle = "${session.themePreferenceV2.mode.replaceFirstChar { it.uppercase() }} · ${session.themePreferenceV2.selection.id.uppercase()}",
                        icon = Icons.Rounded.Palette,
                        accentSlot = "series-01",
                    ),
                    SettingsMenuEntry(
                        section = SettingsSection.UNITS,
                        title = "Units & Timezone",
                        subtitle = "${session.preferences.units.mode.replaceFirstChar { it.uppercase() }} · ${session.timezone}",
                        icon = Icons.Rounded.Straighten,
                        accentSlot = "series-05",
                    ),
                ),
            )
            add(
                "Vehicle & Energy" to listOf(
                    SettingsMenuEntry(
                        section = SettingsSection.VEHICLES,
                        title = "Vehicles & Connections",
                        subtitle = "${session.vehicles.size} connected vehicle${if (session.vehicles.size == 1) "" else "s"}",
                        icon = Icons.Rounded.ElectricCar,
                        accentSlot = "series-02",
                    ),
                    SettingsMenuEntry(
                        section = SettingsSection.CHARGING,
                        title = "Charging Policies",
                        subtitle = "Network pricing & free charging rules",
                        icon = Icons.Rounded.EvStation,
                        accentSlot = "series-04",
                    ),
                    SettingsMenuEntry(
                        section = SettingsSection.PLACES,
                        title = "Places & Geofences",
                        subtitle = "Home, work & favorite charging stops",
                        icon = Icons.Rounded.Place,
                        accentSlot = "series-08",
                    ),
                    SettingsMenuEntry(
                        section = SettingsSection.OWNERSHIP,
                        title = "Ownership (TCO)",
                        subtitle = "Enable or configure total cost tracking",
                        icon = Icons.Rounded.AccountBalanceWallet,
                        accentSlot = "series-09",
                    ),
                ),
            )
        }
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        groups.forEach { (groupTitle, items) ->
            item(key = groupTitle, contentType = "settings-group") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = groupTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    ExpressiveCard {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            items.forEachIndexed { idx, entry ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 72.dp, end = 16.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                    )
                                }
                                val isSelected = selectedSection != null && entry.section == selectedSection
                                ListItem(
                                    modifier = Modifier.clickable {
                                        if (entry.isUsersRoute) {
                                            onOpenUsers()
                                        } else {
                                            entry.section?.let(onSelectSection)
                                        }
                                    },
                                    colors = ListItemDefaults.colors(
                                        containerColor = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                        } else {
                                            Color.Transparent
                                        },
                                    ),
                                    leadingContent = {
                                        ExpressiveIconBadge(
                                            icon = entry.icon,
                                            containerColor = if (isSelected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            },
                                            contentColor = if (isSelected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSecondaryContainer
                                            },
                                        )
                                    },
                                    headlineContent = {
                                        Text(entry.title, style = MaterialTheme.typography.titleSmall)
                                    },
                                    supportingContent = {
                                        Text(
                                            text = entry.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    },
                                    trailingContent = {
                                        Icon(
                                            Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        item(key = "bottom-spacer") { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    ExpressiveCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            content()
        }
    }
}

@Composable
private fun AccountSectionContent(ui: SettingsUiState, session: app.odometrix.core.data.SessionUiState, vm: SettingsViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val focusManager = LocalFocusManager.current
    var currentPw by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var confirmPw by remember { mutableStateOf("") }
    var showCurrent by remember { mutableStateOf(false) }
    var showNew by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var deletePassword by remember { mutableStateOf("") }
    var deleteConfirmEmail by remember { mutableStateOf("") }
    val baseUrl = session.activeServer?.baseUrl?.trimEnd('/').orEmpty()
    val hasPasswordAuth = ui.identities.passwordConfigured
    val accountEmail = session.me?.email.orEmpty()

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { if (!ui.saving) showDeleteDialog = false },
            title = { Text("Delete Account?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "This permanently deletes your Odometrix account, preferences, custom themes, and revokes all active sessions. This cannot be undone.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (hasPasswordAuth) {
                        OutlinedTextField(
                            value = deletePassword,
                            onValueChange = { deletePassword = it },
                            label = { Text("Confirm password") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        OutlinedTextField(
                            value = deleteConfirmEmail,
                            onValueChange = { deleteConfirmEmail = it },
                            label = { Text("Type $accountEmail to confirm") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.deleteAccount(
                            password = if (hasPasswordAuth) deletePassword else null,
                            confirmEmail = if (!hasPasswordAuth) deleteConfirmEmail else null,
                        )
                    },
                    enabled = !ui.saving && if (hasPasswordAuth) {
                        deletePassword.isNotEmpty()
                    } else {
                        deleteConfirmEmail.trim().equals(accountEmail, ignoreCase = true)
                    },
                ) {
                    Text("Delete Permanently")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }, enabled = !ui.saving) {
                    Text("Cancel")
                }
            },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard("Identity") {
            Text("Email: ${session.me?.email ?: "Unavailable"}", style = MaterialTheme.typography.bodyMedium)
            Text(
                "Role: ${(session.me?.role ?: "user").humanizeTelemetry()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("OIDC SSO linked: ${if (ui.identities.oidcLinked) "Yes" else "No"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(
                onClick = vm::signOut,
                shape = RoundedCornerShape(999.dp),
            ) {
                Text("Sign Out")
            }
        }
        SectionCard("Accounts") {
            if (session.savedAccounts.isEmpty()) {
                Text(
                    "Sign in with another account to switch between them without retyping credentials.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                session.savedAccounts.forEach { acct ->
                    val isActive = acct.id == session.activeAccountId
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = if (isActive) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Person,
                                contentDescription = null,
                                tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(acct.email, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                Text(
                                    text = if (isActive) "Active · ${acct.role.humanizeTelemetry()}" else acct.role.humanizeTelemetry(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!isActive) {
                                TextButton(
                                    onClick = { vm.switchAccount(acct.id) },
                                    enabled = !ui.saving,
                                ) {
                                    Text("Switch")
                                }
                                IconButton(
                                    onClick = { vm.removeSavedAccount(acct.id) },
                                    enabled = !ui.saving,
                                ) {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = "Remove saved account",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = vm::addAccount,
                enabled = !ui.saving,
                shape = RoundedCornerShape(999.dp),
            ) {
                Icon(Icons.Rounded.People, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text("Add Account")
            }
        }
        if (vm.isStagingEnvironment) {
            var endpointInput by remember(session.activeServer?.baseUrl) {
                mutableStateOf(session.activeServer?.baseUrl ?: vm.defaultStagingUrl)
            }
            var endpointLabel by remember(session.activeServer?.label) {
                mutableStateOf(session.activeServer?.label.orEmpty())
            }
            SectionCard("Staging Backend Endpoint") {
                Text(
                    text = "Active: ${session.activeServer?.baseUrl ?: vm.defaultStagingUrl}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = endpointInput,
                    onValueChange = { endpointInput = it },
                    label = { Text("Backend URL") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = endpointLabel,
                    onValueChange = { endpointLabel = it },
                    label = { Text("Label (optional)") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (session.servers.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        session.servers.forEach { profile ->
                            FilterChip(
                                selected = endpointInput.trimEnd('/') == profile.baseUrl.trimEnd('/'),
                                onClick = {
                                    endpointInput = profile.baseUrl
                                    endpointLabel = profile.label
                                },
                                label = { Text(profile.label.ifBlank { profile.baseUrl }) },
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { vm.switchBackendEndpoint(endpointInput, endpointLabel) },
                        enabled = !ui.saving && endpointInput.isNotBlank(),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text("Test & Switch")
                    }
                    OutlinedButton(
                        onClick = vm::resetBackendEndpoint,
                        enabled = !ui.saving,
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text("Reset Default")
                    }
                }
            }
        }
        SectionCard("Change Password") {
            OutlinedTextField(
                value = currentPw,
                onValueChange = { currentPw = it },
                label = { Text("Current password") },
                visualTransformation = if (showCurrent) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showCurrent = !showCurrent }) {
                        Icon(if (showCurrent) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = "Toggle password")
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = newPw,
                onValueChange = { newPw = it },
                label = { Text("New password") },
                visualTransformation = if (showNew) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showNew = !showNew }) {
                        Icon(if (showNew) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = "Toggle password")
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = confirmPw,
                onValueChange = { confirmPw = it },
                label = { Text("Confirm new password") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(
                    onDone = {
                        focusManager.clearFocus()
                        if (currentPw.isNotBlank() && newPw.length >= 12 && newPw == confirmPw) {
                            vm.changePassword(currentPw, newPw)
                        }
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            PasswordRequirementsIndicator(newPw, confirmPw)
            Button(
                onClick = {
                    focusManager.clearFocus()
                    vm.changePassword(currentPw, newPw)
                },
                enabled = currentPw.isNotBlank() && newPw.length >= 12 && newPw == confirmPw,
                shape = RoundedCornerShape(999.dp),
            ) { Text("Update Password") }
        }
        SectionCard("Legal & Privacy") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        if (baseUrl.isNotBlank()) {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse("$baseUrl/privacy"),
                                    ),
                                )
                            }
                        }
                    },
                    shape = RoundedCornerShape(999.dp),
                ) { Text("Privacy Policy") }
                OutlinedButton(
                    onClick = {
                        if (baseUrl.isNotBlank()) {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse("$baseUrl/terms"),
                                    ),
                                )
                            }
                        }
                    },
                    shape = RoundedCornerShape(999.dp),
                ) { Text("Terms of Service") }
            }
        }
        SectionCard("Danger Zone") {
            Text(
                "Permanently delete your account and associated data.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = {
                    deletePassword = ""
                    deleteConfirmEmail = ""
                    showDeleteDialog = true
                },
                shape = RoundedCornerShape(999.dp),
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = null)
                Text("Delete Account")
            }
        }
    }
}

@Composable
private fun AppearanceSectionContent(
    ui: SettingsUiState,
    session: app.odometrix.core.data.SessionUiState,
    localPrefs: app.odometrix.core.data.LocalAppPreferences,
    vm: SettingsViewModel,
    onOpenThemeStudio: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val activeMode = session.themePreferenceV2.mode
    val activeThemeId = session.themePreferenceV2.selection.id
    val mapStyle = ui.stagedMapStyle ?: session.preferences.mapStyle
    var newThemeName by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard("Appearance Mode") {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("dark" to "Dark", "light" to "Light", "system" to "System").forEachIndexed { idx, (k, l) ->
                    SegmentedButton(
                        selected = activeMode == k,
                        onClick = { vm.setThemeMode(k) },
                        shape = SegmentedButtonDefaults.itemShape(idx, 3),
                    ) { Text(l) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Material You Dynamic Color", style = MaterialTheme.typography.bodyMedium)
                    Text("Adapt surfaces & accent to device wallpaper", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = localPrefs.dynamicColorEnabled, onCheckedChange = vm::setDynamicColor)
            }
        }
        SectionCard("Theme Gallery (Classic · RAD · Custom)") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("classic" to "Classic", "rad" to "RAD").forEach { (id, name) ->
                    FilterChip(
                        selected = activeThemeId == id,
                        onClick = { vm.selectTheme(ThemeSelectionV2(kind = "builtin", id = id)) },
                        label = { Text(name) },
                    )
                }
                session.themeCatalog.custom.forEach { custom ->
                    FilterChip(
                        selected = activeThemeId == custom.id,
                        onClick = { vm.selectTheme(ThemeSelectionV2(kind = "custom", id = custom.id, revision = custom.activeRevision)) },
                        label = { Text(custom.name) },
                        trailingIcon = {
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = "Edit in Theme Studio",
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onOpenThemeStudio(custom.id) },
                            )
                        },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newThemeName,
                    onValueChange = { newThemeName = it },
                    label = { Text("New custom theme name") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            if (newThemeName.isNotBlank()) vm.createCustomTheme(newThemeName, "classic", onOpenThemeStudio)
                        },
                    ),
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = {
                        focusManager.clearFocus()
                        if (newThemeName.isNotBlank()) vm.createCustomTheme(newThemeName, "classic", onOpenThemeStudio)
                    },
                ) { Text("Studio") }
            }
        }
        SectionCard("OpenFreeMap Basemap Style") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("follow-theme" to "Follow appearance", "positron" to "Positron", "bright" to "Bright", "liberty" to "Liberty", "dark" to "Dark", "fiord" to "Fiord", "3d" to "3D").forEach { (k, l) ->
                    FilterChip(selected = mapStyle == k, onClick = { vm.stageMapStyle(k) }, label = { Text(l) })
                }
            }
        }
    }
}

@Composable
private fun ChargingPolicySectionContent(ui: SettingsUiState, vehicle: VehicleSummary?, vm: SettingsViewModel) {
    SectionCard("Observed Charging Network Policies") {
        if (ui.chargingNetworks.isEmpty()) {
            Text("No networks observed yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ui.chargingNetworks.forEach { net ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(net.label ?: net.vendor, style = MaterialTheme.typography.bodyMedium)
                    Text("${net.sessionCount} sessions", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FilterChip(
                    selected = net.costMode == "free",
                    onClick = {
                        if (vehicle != null) vm.updateNetworkPolicy(vehicle.id, net.vendor, if (net.costMode == "free") "automatic" else "free")
                    },
                    label = { Text(if (net.costMode == "free") "Free" else "Automatic") },
                )
            }
        }
    }
}

@Composable
private fun OwnershipSettingsContent(ui: SettingsUiState, vm: SettingsViewModel) {
    val enabled = ui.stagedOwnershipEnabled ?: true
    SectionCard("Ownership Preview") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Show Ownership tab in Vehicle hub", modifier = Modifier.weight(1f))
            Switch(checked = enabled, onCheckedChange = vm::stageOwnershipEnabled)
        }
    }
}

@Composable
private fun PlacesSectionContent(ui: SettingsUiState, vm: SettingsViewModel) {
    val focusManager = LocalFocusManager.current
    var name by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var lat by remember { mutableStateOf("37.3861") }
    var lng by remember { mutableStateOf("-122.0839") }
    var radius by remember { mutableStateOf("150") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard("Add Saved Place / Geofence") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search address") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            focusManager.clearFocus()
                            vm.searchPlaces(search)
                        },
                    ),
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = {
                    focusManager.clearFocus()
                    vm.searchPlaces(search)
                }) { Text("Find") }
            }
            ui.placeSearchResults.take(3).forEach { r ->
                TextButton(onClick = { lat = r.resolvedLat.toString(); lng = r.resolvedLng.toString(); if (name.isBlank()) name = r.displayName.take(24) }) {
                    Text(r.displayName)
                }
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Place name (e.g. Home)") },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = lat,
                    onValueChange = { lat = it },
                    label = { Text("Lat") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = lng,
                    onValueChange = { lng = it },
                    label = { Text("Lng") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Next) }),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = radius,
                    onValueChange = { radius = it },
                    label = { Text("Radius m") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    modifier = Modifier.weight(1f),
                )
            }
            Button(
                onClick = {
                    focusManager.clearFocus()
                    if (name.isNotBlank()) {
                        vm.createPlace(SavedPlace("", name, lat.toDoubleOrNull() ?: 0.0, lng.toDoubleOrNull() ?: 0.0, radius.toDoubleOrNull() ?: 150.0))
                        name = ""
                    }
                },
                shape = RoundedCornerShape(999.dp),
            ) { Text("Save Place") }
        }
        SectionCard("Saved Places (${ui.places.size})") {
            if (ui.places.isEmpty()) {
                Text("No saved places yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ui.places.forEach { p ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.bodyMedium)
                        Text("${p.effectivePlaceType} · ${p.radiusMeters.toInt()}m", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { vm.deletePlace(p.id) }) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = "Delete place"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UnitsSectionContent(ui: SettingsUiState, session: app.odometrix.core.data.SessionUiState, vm: SettingsViewModel) {
    val focusManager = LocalFocusManager.current
    val units = ui.stagedUnits ?: session.preferences.units
    val tz = ui.stagedTimezone ?: session.timezone
    SectionCard("Measurement Units & Timezone") {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("imperial" to "Imperial", "metric" to "Metric", "custom" to "Custom").forEachIndexed { idx, (k, l) ->
                SegmentedButton(
                    selected = units.mode == k,
                    onClick = {
                        vm.stageUnits(
                            when (k) {
                                "imperial" -> UnitPreferences.Imperial
                                "metric" -> UnitPreferences.Metric
                                else -> units.copy(mode = "custom")
                            },
                        )
                    },
                    shape = SegmentedButtonDefaults.itemShape(idx, 3),
                ) { Text(l) }
            }
        }
        if (units.mode == "custom") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Distance (${units.distanceUnit})")
                Switch(checked = units.distanceUnit == "kilometers", onCheckedChange = { vm.stageUnits(units.copy(distanceUnit = if (it) "kilometers" else "miles")) })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Speed (${units.speedUnit})")
                Switch(checked = units.speedUnit == "kmh", onCheckedChange = { vm.stageUnits(units.copy(speedUnit = if (it) "kmh" else "mph")) })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Temperature (${units.temperatureUnit})")
                Switch(checked = units.temperatureUnit == "celsius", onCheckedChange = { vm.stageUnits(units.copy(temperatureUnit = if (it) "celsius" else "fahrenheit")) })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Pressure (${units.pressureUnit})")
                Switch(checked = units.pressureUnit == "kpa", onCheckedChange = { vm.stageUnits(units.copy(pressureUnit = if (it) "kpa" else "psi")) })
            }
        }
        OutlinedTextField(
            value = tz,
            onValueChange = vm::stageTimezone,
            label = { Text("Application Time Zone (IANA)") },
            enabled = session.me?.isAdmin == true,
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    val localPrefs by vm.localPrefs.collectAsState()
    SectionCard("Trip Grouping Gap") {
        Text(
            text = "Merge consecutive drives separated by a stop shorter than this gap into one multi-leg trip.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            app.odometrix.core.model.TripGrouper.PRESET_GAP_MINUTES.forEach { gapMinutes ->
                val selected = localPrefs.tripGroupGapMinutes == gapMinutes
                FilterChip(
                    selected = selected,
                    onClick = { vm.setTripGroupGapMinutes(gapMinutes) },
                    label = { Text("${gapMinutes / 60}h") },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VehiclesSectionContent(
    session: app.odometrix.core.data.SessionUiState,
    vm: SettingsViewModel,
    onOpenConnect: (String?) -> Unit,
) {
    var deleteCandidate by remember { mutableStateOf<VehicleSummary?>(null) }
    val settingsUi by vm.ui.collectAsState()
    val activeVehicle = session.selectedVehicle
    LaunchedEffect(activeVehicle?.id) {
        activeVehicle?.id?.let { vm.loadPhoneKeyStatus(it) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (activeVehicle != null && !activeVehicle.isDemo) {
            SectionCard("Rivian Phone Key") {
                val keyStatus = settingsUi.phoneKeyStatus
                val statusLabel = when {
                    keyStatus?.paired == true -> "Paired — direct vehicle controls unlocked"
                    keyStatus?.enrolled == true -> "Enrolled — finish pairing on your vehicle's touchscreen"
                    else -> "Not enrolled — pair to unlock Lock, Frunk, Liftgate & Charging"
                }
                Text(
                    text = "${activeVehicle.effectiveName} · $statusLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!keyStatus?.phoneId.isNullOrBlank()) {
                    Text(
                        text = "Phone ID: ${keyStatus.phoneId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { vm.enrollPhoneKey(activeVehicle.id) },
                        enabled = !settingsUi.phoneKeyBusy,
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(if (keyStatus?.enrolled == true) "Re-enroll Key" else "Enroll Phone Key")
                    }
                    if (keyStatus?.enrolled == true) {
                        OutlinedButton(
                            onClick = { vm.removePhoneKey(activeVehicle.id) },
                            enabled = !settingsUi.phoneKeyBusy,
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text("Remove")
                        }
                    }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onOpenConnect(null) }, shape = RoundedCornerShape(999.dp)) { Text("Add Vehicle") }
            if (session.me?.isAdmin == true) {
                OutlinedButton(onClick = { vm.createDemoVehicle("R1S") }, shape = RoundedCornerShape(999.dp)) { Text("+ Demo R1S") }
                OutlinedButton(onClick = { vm.createDemoVehicle("R1T") }, shape = RoundedCornerShape(999.dp)) { Text("+ Demo R1T") }
            }
        }
        session.vehicles.forEach { v ->
            SectionCard(v.effectiveName) {
                AuthenticatedVehicleArtwork(
                    vehicle = v,
                    serverBaseUrl = session.activeServer?.baseUrl,
                    usage = "side",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(90.dp),
                    compactWave = true,
                )
                Text(
                    text = listOfNotNull(v.model, v.trim, v.membershipRole.humanizeTelemetry(), if (v.isDemo) "Demo" else null, if (v.isDefault) "Default" else null)
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!v.isDefault) {
                        OutlinedButton(onClick = { vm.setDefaultVehicle(v.id) }) { Text("Set Default") }
                    }
                    if (v.canManage) {
                        OutlinedButton(onClick = { vm.toggleCollectionPaused(v.id, !v.collectionPaused) }) {
                            Text(if (v.collectionPaused) "Resume" else "Pause")
                        }
                    }
                    if (v.isOwner && !v.isDemo) {
                        OutlinedButton(onClick = { onOpenConnect(v.id) }) { Text("Refresh Login") }
                        TextButton(onClick = { deleteCandidate = v }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }

    deleteCandidate?.let { target ->
        DestructiveTypedConfirmDialog(
            title = "Delete ${target.effectiveName}",
            impactSummary = "This permanently removes ${target.effectiveName} and its stored telemetry from Riviamigo.",
            requiredPhrase = "DELETE",
            confirmLabel = "Delete Vehicle",
            onConfirm = {
                vm.deleteVehicle(target.id)
                deleteCandidate = null
            },
            onDismiss = { deleteCandidate = null },
        )
    }
}
