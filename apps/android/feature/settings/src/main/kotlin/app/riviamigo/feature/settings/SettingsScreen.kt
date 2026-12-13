package app.riviamigo.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.riviamigo.core.designsystem.*
import app.riviamigo.core.model.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    initialSectionId: String? = null,
    viewModel: SettingsViewModel,
    onOpenConnect: (refreshVehicleId: String?) -> Unit,
    onOpenChartEditor: (chartId: String?) -> Unit,
    onOpenThemeStudio: (themeId: String) -> Unit,
    onOpenDashboard: (slug: String) -> Unit,
) {
    val ui by viewModel.ui.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val localPrefs by viewModel.localPrefs.collectAsState()
    val tokens = RiviamigoTheme.tokens
    val me = session.me
    val vehicle = session.selectedVehicle

    val visibleSections = remember(me) {
        SettingsSection.entries
            .filter { (!it.adminOnly || me?.isAdmin == true) && (!it.superUserOnly || me?.isSuperUser == true) }
            .sortedBy { it.title }
    }

    LaunchedEffect(initialSectionId) {
        val target = SettingsSection.entries.firstOrNull { it.id == initialSectionId }
            ?: SettingsSection.APPEARANCE
        viewModel.selectSection(target)
    }

    var pendingSectionSwitch by remember { mutableStateOf<SettingsSection?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header with running server version
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Settings", style = MaterialTheme.typography.headlineMedium)
                Column(horizontalAlignment = Alignment.End) {
                    Text(session.appVersion, style = MaterialTheme.typography.labelSmall, color = tokens.textPrimary)
                    Text(
                        text = if (session.latestReleaseVersion != null) "Update ${session.latestReleaseVersion}" else "Up to date",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (session.latestReleaseVersion != null) tokens.statusWarning else tokens.textTertiary,
                    )
                }
            }

            // Horizontal section picker chips (all 15 sections alphabetically)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                visibleSections.forEach { sec ->
                    FilterChip(
                        selected = ui.selectedSection == sec,
                        onClick = {
                            if (ui.dirty && sec != ui.selectedSection) {
                                pendingSectionSwitch = sec
                            } else {
                                viewModel.selectSection(sec)
                            }
                        },
                        label = { Text(sec.title) },
                        leadingIcon = { AppIcon(sec.icon, null, modifier = Modifier.size(16.dp)) },
                    )
                }
            }

            if (ui.loading) LinearProgressIndicator(Modifier.fillMaxWidth())

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ui.message?.let { msg ->
                    item {
                        Surface(shape = MaterialTheme.shapes.small, color = tokens.statusPositive.copy(alpha = 0.14f)) {
                            Text(msg, color = tokens.statusPositive, modifier = Modifier.fillMaxWidth().padding(12.dp))
                        }
                    }
                }
                ui.error?.let { err ->
                    item {
                        Surface(shape = MaterialTheme.shapes.small, color = tokens.statusDanger.copy(alpha = 0.14f)) {
                            Text(err, color = tokens.statusDanger, modifier = Modifier.fillMaxWidth().padding(12.dp))
                        }
                    }
                }

                item {
                    when (ui.selectedSection) {
                        SettingsSection.ACCOUNT -> AccountSectionContent(ui, session, viewModel)
                        SettingsSection.API -> ApiAccessSectionContent(ui, vehicle, viewModel)
                        SettingsSection.APPEARANCE -> AppearanceSectionContent(ui, session, localPrefs, viewModel, onOpenThemeStudio)
                        SettingsSection.AUTHENTICATION -> AuthenticationSectionContent(ui, viewModel)
                        SettingsSection.BACKUP -> BackupSectionContent(ui, viewModel)
                        SettingsSection.CHARGING -> ChargingPolicySectionContent(ui, vehicle, viewModel)
                        SettingsSection.CHARTS -> ChartsManagerSectionContent(ui, onOpenChartEditor)
                        SettingsSection.DASHBOARDS -> DashboardsManagerSectionContent(ui, localPrefs, viewModel, onOpenDashboard)
                        SettingsSection.EXTERNAL -> ExternalConnectionsSectionContent(ui, viewModel)
                        SettingsSection.JOBS -> JobsSectionContent(ui, vehicle, viewModel)
                        SettingsSection.OWNERSHIP -> OwnershipSettingsContent(ui, viewModel)
                        SettingsSection.PLACES -> PlacesSectionContent(ui, viewModel)
                        SettingsSection.RAW -> RawTelemetrySectionContent(ui, vehicle, viewModel)
                        SettingsSection.UNITS -> UnitsSectionContent(ui, session, viewModel)
                        SettingsSection.VEHICLES -> VehiclesSectionContent(session, viewModel, onOpenConnect)
                    }
                }
            }
        }

        // Shared sticky UnsavedChangesBar
        UnsavedChangesBar(
            visible = ui.dirty,
            saving = ui.saving,
            errorMessage = ui.error,
            onSave = viewModel::saveStagedDraft,
            onDiscard = viewModel::discardStagedDraft,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

    // 3-choice unsaved-changes leave dialog (Stay / Discard / Save)
    pendingSectionSwitch?.let { nextSec ->
        AlertDialog(
            onDismissRequest = { pendingSectionSwitch = null },
            title = { Text("Unsaved changes") },
            text = { Text("Save or discard your staged settings changes before switching to ${nextSec.title}?") },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveStagedDraft()
                    viewModel.selectSection(nextSec)
                    pendingSectionSwitch = null
                }) { Text("Save") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        viewModel.discardStagedDraft()
                        viewModel.selectSection(nextSec)
                        pendingSectionSwitch = null
                    }) { Text("Discard") }
                    TextButton(onClick = { pendingSectionSwitch = null }) { Text("Stay") }
                }
            },
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val tokens = RiviamigoTheme.tokens
    Surface(
        shape = MaterialTheme.shapes.large,
        color = tokens.bgSurface,
        border = BorderStroke(1.dp, tokens.borderDefault),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
            content()
        }
    }
}

@Composable
private fun AccountSectionContent(ui: SettingsUiState, session: app.riviamigo.core.data.SessionUiState, vm: SettingsViewModel) {
    var currentPw by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var confirmPw by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard("Identity") {
            Text("Email: ${session.me?.email ?: "—"}", style = MaterialTheme.typography.bodyMedium)
            Text("Role: ${session.me?.role ?: "user"}", style = MaterialTheme.typography.bodySmall)
            Text("OIDC SSO linked: ${if (ui.identities.oidcLinked) "Yes" else "No"}", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = vm::signOut) { Text("Sign Out") }
        }
        SectionCard("Change Password") {
            OutlinedTextField(value = currentPw, onValueChange = { currentPw = it }, label = { Text("Current password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = newPw, onValueChange = { newPw = it }, label = { Text("New password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = confirmPw, onValueChange = { confirmPw = it }, label = { Text("Confirm new password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
            PasswordRequirementsIndicator(newPw, confirmPw)
            Button(
                onClick = { vm.changePassword(currentPw, newPw) },
                enabled = currentPw.isNotBlank() && newPw.length >= 12 && newPw == confirmPw,
            ) { Text("Update Password") }
        }
    }
}

@Composable
private fun ApiAccessSectionContent(ui: SettingsUiState, vehicle: VehicleSummary?, vm: SettingsViewModel) {
    var keyName by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard("Issue Read-Only API Key") {
            OutlinedTextField(value = keyName, onValueChange = { keyName = it }, label = { Text("Key name (e.g. Home Assistant)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(onClick = { if (vehicle != null && keyName.isNotBlank()) vm.createApiKey(keyName, vehicle.id) }, enabled = vehicle != null && keyName.isNotBlank()) {
                Text("Create Key")
            }
            ui.newlyCreatedApiKeySecret?.let { secret ->
                Surface(shape = MaterialTheme.shapes.small, color = RiviamigoTheme.tokens.accentMuted) {
                    Text("One-time secret (copy now): $secret", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(10.dp))
                }
            }
        }
        SectionCard("Active Keys (${ui.apiKeys.size})") {
            ui.apiKeys.forEach { k ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(k.name, style = MaterialTheme.typography.bodyMedium)
                        Text(k.prefix ?: k.id.take(8), style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = { vm.deleteApiKey(k.id) }) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "Revoke") }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceSectionContent(
    ui: SettingsUiState,
    session: app.riviamigo.core.data.SessionUiState,
    localPrefs: app.riviamigo.core.data.LocalAppPreferences,
    vm: SettingsViewModel,
    onOpenThemeStudio: (String) -> Unit,
) {
    val activeMode = session.themePreferenceV2.mode
    val activeThemeId = session.themePreferenceV2.selection.id
    val mapStyle = ui.stagedMapStyle ?: session.preferences.mapStyle
    var newThemeName by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard("Appearance Mode") {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("dark" to "Dark", "light" to "Light", "system" to "System").forEachIndexed { idx, (k, l) ->
                    SegmentedButton(selected = activeMode == k, onClick = { vm.setThemeMode(k) }, shape = SegmentedButtonDefaults.itemShape(idx, 3)) { Text(l) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Material You Dynamic Color (Android)", style = MaterialTheme.typography.bodyMedium)
                    Text("Adapt surfaces & primary accent to device wallpaper", style = MaterialTheme.typography.bodySmall, color = RiviamigoTheme.tokens.textSecondary)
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
                                modifier = Modifier.size(16.dp).clickable { onOpenThemeStudio(custom.id) },
                            )
                        },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = newThemeName, onValueChange = { newThemeName = it }, label = { Text("New custom theme name") }, singleLine = true, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { if (newThemeName.isNotBlank()) vm.createCustomTheme(newThemeName, "classic", onOpenThemeStudio) }) { Text("Studio") }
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
private fun AuthenticationSectionContent(ui: SettingsUiState, vm: SettingsViewModel) {
    val cfg = ui.stagedAuthAdmin ?: ui.authAdmin
    SectionCard("Sign-In & OIDC SSO (Super User)") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Enable OIDC SSO")
            Switch(checked = cfg.oidcEnabled, onCheckedChange = { vm.stageAuthAdmin(cfg.copy(oidcEnabled = it)) })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Allow Password Login")
            Switch(checked = cfg.passwordLoginEnabled, onCheckedChange = { vm.stageAuthAdmin(cfg.copy(passwordLoginEnabled = it)) })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Automatic SSO Login")
            Switch(checked = cfg.oidcAutoLogin, onCheckedChange = { vm.stageAuthAdmin(cfg.copy(oidcAutoLogin = it)) })
        }
        OutlinedTextField(value = cfg.issuerUrl, onValueChange = { vm.stageAuthAdmin(cfg.copy(issuerUrl = it)) }, label = { Text("Issuer URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = cfg.publicBaseUrl, onValueChange = { vm.stageAuthAdmin(cfg.copy(publicBaseUrl = it)) }, label = { Text("Public Base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = cfg.clientId, onValueChange = { vm.stageAuthAdmin(cfg.copy(clientId = it)) }, label = { Text("Client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = cfg.scopes, onValueChange = { vm.stageAuthAdmin(cfg.copy(scopes = it)) }, label = { Text("Scopes") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        if (cfg.callbackUrl.isNotBlank()) {
            Text("Callback URL: ${cfg.callbackUrl}", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun BackupSectionContent(ui: SettingsUiState, vm: SettingsViewModel) {
    var restoreCandidateId by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard("Backup Actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = vm::runBackupNow) { Text("Run Backup Now") }
                OutlinedButton(onClick = vm::testS3) { Text("Test S3") }
            }
            Text("Schedule: ${ui.backupStatus.schedule} at ${ui.backupStatus.runTime} · Retention ${ui.backupStatus.retentionCount}", style = MaterialTheme.typography.bodySmall)
            ui.backupStatus.activeJobStatus?.let { st ->
                Text("Active backup job: $st", style = MaterialTheme.typography.labelLarge, color = RiviamigoTheme.tokens.accent)
            }
        }
        SectionCard("Recovery Packages (${ui.backupStatus.artifacts.size})") {
            ui.backupStatus.artifacts.forEach { art ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(art.filename, style = MaterialTheme.typography.bodyMedium)
                        Text("${art.location} · ${art.sizeBytes / 1024} KB", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = {
                        vm.preflightRestore(art.id)
                        restoreCandidateId = art.id
                    }) { Text("Restore") }
                }
            }
        }
    }
    restoreCandidateId?.let { artId ->
        DestructiveTypedConfirmDialog(
            title = "Restore Backup Package",
            impactSummary = "This replaces live database state with the selected package and restarts the Riviamigo API. Preflight compatible: ${ui.restorePreflight?.compatible ?: "checking…"}",
            requiredPhrase = "RESTORE",
            confirmLabel = "Restore Now",
            onConfirm = {
                vm.executeRestore(artId)
                restoreCandidateId = null
            },
            onDismiss = { restoreCandidateId = null },
        )
    }
}

@Composable
private fun ChargingPolicySectionContent(ui: SettingsUiState, vehicle: VehicleSummary?, vm: SettingsViewModel) {
    SectionCard("Observed Charging Network Policies") {
        if (ui.chargingNetworks.isEmpty()) Text("No networks observed yet.", style = MaterialTheme.typography.bodySmall)
        ui.chargingNetworks.forEach { net ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(net.label ?: net.vendor, style = MaterialTheme.typography.bodyMedium)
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
private fun ChartsManagerSectionContent(ui: SettingsUiState, onOpenChartEditor: (String?) -> Unit) {
    SectionCard("Charts (${ui.charts.size})") {
        Button(onClick = { onOpenChartEditor(null) }) { Text("Create Custom Chart") }
        ui.charts.forEach { c ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(c.name, style = MaterialTheme.typography.bodyMedium)
                    Text("${c.slug} · ${c.placements.joinToString(", ").ifBlank { "Unassigned" }}", style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = { onOpenChartEditor(c.id) }) { Text("Edit") }
            }
        }
    }
}

@Composable
private fun DashboardsManagerSectionContent(
    ui: SettingsUiState,
    localPrefs: app.riviamigo.core.data.LocalAppPreferences,
    vm: SettingsViewModel,
    onOpenDashboard: (String) -> Unit,
) {
    SectionCard("Dashboards (${ui.dashboards.size})") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Show edit button on dashboard pages")
            Switch(checked = localPrefs.showDashboardEditButton, onCheckedChange = vm::setShowDashboardEdit)
        }
        ui.dashboards.forEach { d ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(d.name, style = MaterialTheme.typography.bodyMedium)
                    Text("/d/${d.slug} ${if (d.isLocked) "· Locked" else ""}", style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = { onOpenDashboard(d.slug) }) { Text("Open") }
            }
        }
    }
}

@Composable
private fun ExternalConnectionsSectionContent(ui: SettingsUiState, vm: SettingsViewModel) {
    SectionCard("External Connections (Egress: ${ui.externalConnections.egressMode})") {
        OutlinedButton(onClick = vm::disableOptionalConnections) { Text("Disable All Optional Services") }
        ui.externalConnections.connections.forEach { conn ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(conn.name, style = MaterialTheme.typography.bodyMedium)
                    Text("${conn.mode} · ${conn.requestCount} requests", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun JobsSectionContent(ui: SettingsUiState, vehicle: VehicleSummary?, vm: SettingsViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (vehicle != null) {
            SectionCard("Vehicle Jobs (${vehicle.effectiveName})") {
                Button(onClick = { vm.triggerBackfill(vehicle.id) }) { Text("Run Charging History Backfill") }
                ui.vehicleJobs.forEach { j ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(j.title, style = MaterialTheme.typography.bodyMedium)
                            Text("${j.status} · Last run: ${j.lastRunAt ?: "Not run yet"}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        SectionCard("Site-Wide Maintenance Jobs") {
            ui.jobs.forEach { j ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(j.title, style = MaterialTheme.typography.bodyMedium)
                        Text("${j.status} · ${j.schedule ?: "Manual"}", style = MaterialTheme.typography.labelSmall)
                    }
                    FilledTonalButton(onClick = { vm.runJob(j.kind) }) { Text("Run") }
                }
            }
        }
    }
}

@Composable
private fun OwnershipSettingsContent(ui: SettingsUiState, vm: SettingsViewModel) {
    val enabled = ui.stagedOwnershipEnabled ?: true
    SectionCard("Ownership Preview") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Show Ownership tab in navigation")
            Switch(checked = enabled, onCheckedChange = vm::stageOwnershipEnabled)
        }
    }
}

@Composable
private fun PlacesSectionContent(ui: SettingsUiState, vm: SettingsViewModel) {
    var name by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var lat by remember { mutableStateOf("37.3861") }
    var lng by remember { mutableStateOf("-122.0839") }
    var radius by remember { mutableStateOf("150") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard("Add Saved Place / Geofence") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = search, onValueChange = { search = it }, label = { Text("Search address") }, singleLine = true, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { vm.searchPlaces(search) }) { Text("Find") }
            }
            ui.placeSearchResults.take(3).forEach { r ->
                TextButton(onClick = { lat = r.lat.toString(); lng = r.lon.toString(); if (name.isBlank()) name = r.displayName.take(24) }) {
                    Text(r.displayName)
                }
            }
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Place name (e.g. Home)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = lat, onValueChange = { lat = it }, label = { Text("Lat") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = lng, onValueChange = { lng = it }, label = { Text("Lng") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = radius, onValueChange = { radius = it }, label = { Text("Radius m") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Button(onClick = {
                if (name.isNotBlank()) {
                    vm.createPlace(SavedPlace("", name, lat.toDoubleOrNull() ?: 0.0, lng.toDoubleOrNull() ?: 0.0, radius.toDoubleOrNull() ?: 150.0))
                    name = ""
                }
            }) { Text("Save Place") }
        }
        SectionCard("Saved Places (${ui.places.size})") {
            ui.places.forEach { p ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.bodyMedium)
                        Text("${p.effectivePlaceType} · ${p.radiusMeters.toInt()}m", style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = { vm.deletePlace(p.id) }) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete place") }
                }
            }
        }
    }
}

@Composable
private fun RawTelemetrySectionContent(ui: SettingsUiState, vehicle: VehicleSummary?, vm: SettingsViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard("Diagnostic Ingestion Capture") {
            Text(if (ui.captureStatus.active) "Capture active (${ui.captureStatus.eventCount} events)" else "Not capturing")
            if (vehicle != null && !vehicle.isDemo) {
                Button(onClick = { vm.toggleIngestionCapture(vehicle.id, ui.captureStatus.active) }) {
                    Text(if (ui.captureStatus.active) "Stop Capture" else "Start 1-Hour Redacted Capture")
                }
            }
        }
        SectionCard("Raw Telemetry Explorer") {
            Text(
                text = ui.rawTelemetryJson.take(1200).ifBlank { "No raw telemetry loaded" },
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
private fun UnitsSectionContent(ui: SettingsUiState, session: app.riviamigo.core.data.SessionUiState, vm: SettingsViewModel) {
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
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun VehiclesSectionContent(
    session: app.riviamigo.core.data.SessionUiState,
    vm: SettingsViewModel,
    onOpenConnect: (String?) -> Unit,
) {
    var deleteCandidate by remember { mutableStateOf<VehicleSummary?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onOpenConnect(null) }) { Text("Add Vehicle") }
            if (session.me?.isAdmin == true) {
                OutlinedButton(onClick = { vm.createDemoVehicle("R1S") }) { Text("+ Demo R1S") }
                OutlinedButton(onClick = { vm.createDemoVehicle("R1T") }) { Text("+ Demo R1T") }
            }
        }
        session.vehicles.forEach { v ->
            SectionCard(v.effectiveName) {
                AuthenticatedVehicleArtwork(
                    vehicle = v,
                    serverBaseUrl = session.activeServer?.baseUrl,
                    usage = "side",
                    modifier = Modifier.fillMaxWidth().height(90.dp),
                    compactWave = true,
                )
                Text(
                    listOfNotNull(v.model, v.trim, v.membershipRole, if (v.isDemo) "Demo" else null, if (v.isDefault) "Default" else null)
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        TextButton(onClick = { deleteCandidate = v }) { Text("Delete", color = RiviamigoTheme.tokens.statusDanger) }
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
