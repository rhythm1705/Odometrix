package app.riviamigo.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// --- Places & Cost Profiles (TOU) ---

@Serializable
data class SavedPlace(
    val id: String,
    val name: String,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    @SerialName("radius_m") val radiusMeters: Double = 150.0,
    @SerialName("is_home") val isHome: Boolean = false,
    @SerialName("is_work") val isWork: Boolean = false,
    @SerialName("place_type") val placeType: String? = null, // home | work | poi
    @SerialName("cost_profile_id") val costProfileId: String? = null,
    val address: JsonElement? = null,
    val charging: JsonElement? = null,
) {
    val effectivePlaceType: String
        get() = placeType ?: when {
            isHome -> "home"
            isWork -> "work"
            else -> "poi"
        }
}

@Serializable
data class SavedPlacesResponse(
    val places: List<SavedPlace> = emptyList(),
)

@Serializable
data class PlaceSearchResult(
    @SerialName("display_name") val displayName: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    @SerialName("osm_id") val osmId: Long? = null,
    val road: String? = null,
    val city: String? = null,
    val state: String? = null,
    val postcode: String? = null,
    val country: String? = null,
) {
    val resolvedLat: Double get() = latitude ?: lat ?: 0.0
    val resolvedLng: Double get() = longitude ?: lon ?: 0.0
}

@Serializable
data class PlaceAddressInput(
    @SerialName("display_name") val displayName: String,
    val latitude: Double,
    val longitude: Double,
)

@Serializable
data class CreatePlaceRequest(
    val name: String,
    @SerialName("radius_m") val radiusMeters: Double = 150.0,
    @SerialName("is_home") val isHome: Boolean = false,
    @SerialName("is_work") val isWork: Boolean = false,
    val address: PlaceAddressInput,
)

@Serializable
data class TouPeriod(
    @SerialName("start_hour") val startHour: Int = 0,
    @SerialName("end_hour") val endHour: Int = 0,
    @SerialName("rate_per_kwh") val ratePerKwh: Double = 0.0,
    val label: String? = null,
)

@Serializable
data class CostProfile(
    val id: String,
    val name: String,
    @SerialName("billing_type") val billingType: String? = null,
    val mode: String = "flat", // flat | tou | per_kwh
    val rate: Double? = null,
    @SerialName("rate_per_kwh") val ratePerKwh: Double = 0.15,
    @SerialName("session_fee") val sessionFee: Double? = null,
    @SerialName("session_fee_usd") val sessionFeeUsd: Double = 0.0,
    val currency: String = "USD",
    val timezone: String? = "America/Los_Angeles",
    @SerialName("tou_periods") val touPeriods: JsonElement? = null,
) {
    val resolvedMode: String get() = billingType ?: mode
    val resolvedRate: Double get() = rate ?: ratePerKwh
    val resolvedSessionFee: Double get() = sessionFee ?: sessionFeeUsd
}

@Serializable
data class CostProfilesResponse(
    @SerialName("cost_profiles") val costProfiles: List<CostProfile> = emptyList(),
)

// --- Ownership / TCO ---

@Serializable
data class MaintenanceItem(
    val id: String,
    val name: String,
    val category: String = "service", // rotation | inspection | fluid | filter | coolant | plugs | gears | pads | tires | service
    @SerialName("interval_miles") val intervalMiles: Double? = null,
    @SerialName("interval_months") val intervalMonths: Int? = null,
    @SerialName("cost_usd") val costUsd: Double = 0.0,
)

@Serializable
data class OwnershipComparisonVehicle(
    val id: String,
    val name: String,
    val powertrain: String = "gas", // ev | hybrid | gas
    @SerialName("purchase_price_usd") val purchasePriceUsd: Double = 0.0,
    @SerialName("resale_value_usd") val resaleValueUsd: Double = 0.0,
    @SerialName("mpg_combined") val mpgCombined: Double? = null,
    @SerialName("wh_per_mi") val whPerMi: Double? = null,
    @SerialName("annual_insurance_usd") val annualInsuranceUsd: Double = 0.0,
    @SerialName("tire_set_cost_usd") val tireSetCostUsd: Double = 0.0,
    @SerialName("is_custom") val isCustom: Boolean = false,
    val enabled: Boolean = true,
    @SerialName("maintenance_schedule") val maintenanceSchedule: List<MaintenanceItem> = emptyList(),
)

@Serializable
data class OwnershipTimelinePoint(
    val month: Int,
    val date: String,
    val projected: Boolean = false,
    val totals: Map<String, Double> = emptyMap(),
    val netTotals: Map<String, Double> = emptyMap(),
)

@Serializable
data class OwnershipCostBreakdown(
    val vehicleId: String,
    val name: String,
    val depreciationUsd: Double = 0.0,
    val fuelEnergyUsd: Double = 0.0,
    val maintenanceUsd: Double = 0.0,
    val tiresUsd: Double = 0.0,
    val insuranceUsd: Double = 0.0,
    val totalSpentUsd: Double = 0.0,
    val netCostUsd: Double = 0.0,
    val netPerMileUsd: Double = 0.0,
)

@Serializable
data class OwnershipSettingsPayload(
    @SerialName("purchase_price_usd") val purchasePriceUsd: Double? = null,
    @SerialName("purchase_date") val purchaseDate: String? = null,
    @SerialName("purchase_odometer_mi") val purchaseOdometerMi: Double? = null,
    @SerialName("resale_value_usd") val resaleValueUsd: Double? = null,
    @SerialName("insurance_monthly_usd") val insuranceMonthlyUsd: Double? = null,
    @SerialName("tire_set_cost_usd") val tireSetCostUsd: Double? = null,
    @SerialName("gas_price_usd_per_gallon") val gasPriceUsdPerGallon: Double? = null,
    @SerialName("projection_years") val projectionYears: Int? = null,
)

@Serializable
data class OwnershipUsageMonth(
    val month: String = "",
    val miles: Double = 0.0,
    @SerialName("drive_energy_kwh") val driveEnergyKwh: Double = 0.0,
    @SerialName("charged_kwh") val chargedKwh: Double = 0.0,
    @SerialName("charging_cost_usd") val chargingCostUsd: Double = 0.0,
    @SerialName("fast_kwh") val fastKwh: Double = 0.0,
    @SerialName("fast_cost_usd") val fastCostUsd: Double = 0.0,
)

@Serializable
data class OwnershipUsagePayload(
    val months: List<OwnershipUsageMonth> = emptyList(),
    @SerialName("tracked_from") val trackedFrom: String? = null,
    @SerialName("tracked_to") val trackedTo: String? = null,
    @SerialName("odometer_mi") val odometerMi: Double? = null,
)

@Serializable
data class OwnershipResponse(
    @SerialName("vehicle_id") val vehicleId: String? = null,
    @SerialName("can_edit") val canEdit: Boolean = false,
    val settings: OwnershipSettingsPayload? = null,
    val usage: OwnershipUsagePayload? = null,
    val configured: Boolean = false,
    @SerialName("purchase_price_usd") val purchasePriceUsd: Double? = null,
    @SerialName("current_resale_usd") val currentResaleUsd: Double? = null,
    @SerialName("annual_insurance_usd") val annualInsuranceUsd: Double = 2400.0,
    @SerialName("tire_set_cost_usd") val tireSetCostUsd: Double = 1600.0,
    @SerialName("gas_price_usd") val gasPriceUsd: Double = 3.50,
    @SerialName("projection_years") val projectionYears: Int = 5,
    val odometer: Double = 0.0,
    @SerialName("projected_odometer") val projectedOdometer: Double = 0.0,
    val comparisons: List<OwnershipComparisonVehicle> = emptyList(),
    val timeline: List<OwnershipTimelinePoint> = emptyList(),
    val breakdowns: List<OwnershipCostBreakdown> = emptyList(),
    val raw: JsonElement? = null,
) {
    val resolvedPurchasePrice: Double? get() = settings?.purchasePriceUsd ?: purchasePriceUsd
    val resolvedResaleValue: Double? get() = settings?.resaleValueUsd ?: currentResaleUsd
    val resolvedProjectionYears: Int get() = settings?.projectionYears ?: projectionYears
    val resolvedOdometer: Double get() = usage?.odometerMi ?: odometer
    val isEffectivelyConfigured: Boolean get() = configured || resolvedPurchasePrice != null || (usage?.months?.isNotEmpty() == true)
}

// --- Settings: Auth OIDC, External Connections, Backups, Jobs, API Keys, Users, Raw Telemetry ---

@Serializable
data class EffectiveSetting<T>(
    val value: T,
    val source: String = "default",
    val locked: Boolean = false,
)

@Serializable
data class SecretStatusDto(
    val configured: Boolean = false,
    val source: String = "default",
)

@Serializable
data class AuthenticationAdminResponse(
    @SerialName("oidc_enabled") val oidcEnabled: EffectiveSetting<Boolean> = EffectiveSetting(false),
    @SerialName("password_login_enabled") val passwordLoginEnabled: EffectiveSetting<Boolean> = EffectiveSetting(true),
    @SerialName("oidc_auto_login") val oidcAutoLogin: EffectiveSetting<Boolean> = EffectiveSetting(false),
    @SerialName("button_label") val buttonLabel: EffectiveSetting<String> = EffectiveSetting("Sign in with SSO"),
    @SerialName("issuer_url") val issuerUrl: EffectiveSetting<String?> = EffectiveSetting(null),
    @SerialName("public_base_url") val publicBaseUrl: EffectiveSetting<String?> = EffectiveSetting(null),
    @SerialName("client_id") val clientId: EffectiveSetting<String?> = EffectiveSetting(null),
    @SerialName("client_secret") val clientSecret: SecretStatusDto = SecretStatusDto(),
    @SerialName("callback_url") val callbackUrl: String? = null,
    @SerialName("auto_signup") val autoSignup: EffectiveSetting<Boolean> = EffectiveSetting(false),
    @SerialName("auto_link_verified_email") val autoLinkVerifiedEmail: EffectiveSetting<Boolean> = EffectiveSetting(false),
    @SerialName("allowed_email_domains") val allowedEmailDomains: EffectiveSetting<List<String>> = EffectiveSetting(emptyList()),
    @SerialName("required_claim_name") val requiredClaimName: EffectiveSetting<String?> = EffectiveSetting(null),
    @SerialName("required_claim_value") val requiredClaimValue: EffectiveSetting<String?> = EffectiveSetting(null),
    val scopes: EffectiveSetting<String> = EffectiveSetting("openid email profile"),
    @SerialName("token_auth_method") val tokenAuthMethod: EffectiveSetting<String> = EffectiveSetting("auto"),
    @SerialName("last_validation_at") val lastValidationAt: String? = null,
) {
    fun toSettings(): AuthenticationAdminSettings = AuthenticationAdminSettings(
        oidcEnabled = oidcEnabled.value,
        passwordLoginEnabled = passwordLoginEnabled.value,
        oidcAutoLogin = oidcAutoLogin.value,
        buttonLabel = buttonLabel.value,
        issuerUrl = issuerUrl.value.orEmpty(),
        publicBaseUrl = publicBaseUrl.value.orEmpty(),
        clientId = clientId.value.orEmpty(),
        clientSecretConfigured = clientSecret.configured,
        callbackUrl = callbackUrl.orEmpty(),
        autoSignup = autoSignup.value,
        autoLinkVerifiedEmail = autoLinkVerifiedEmail.value,
        allowedEmailDomains = allowedEmailDomains.value,
        requiredClaimName = requiredClaimName.value,
        requiredClaimValue = requiredClaimValue.value,
        scopes = scopes.value,
        tokenAuthMethod = tokenAuthMethod.value,
    )
}

@Serializable
data class AuthenticationAdminSettings(
    @SerialName("oidc_enabled") val oidcEnabled: Boolean = false,
    @SerialName("password_login_enabled") val passwordLoginEnabled: Boolean = true,
    @SerialName("oidc_auto_login") val oidcAutoLogin: Boolean = false,
    @SerialName("button_label") val buttonLabel: String = "Sign in with SSO",
    @SerialName("issuer_url") val issuerUrl: String = "",
    @SerialName("public_base_url") val publicBaseUrl: String = "",
    @SerialName("client_id") val clientId: String = "",
    @SerialName("client_secret_configured") val clientSecretConfigured: Boolean = false,
    @SerialName("client_secret") val clientSecret: String? = null,
    @SerialName("remove_client_secret") val removeClientSecret: Boolean = false,
    @SerialName("callback_url") val callbackUrl: String = "",
    @SerialName("auto_signup") val autoSignup: Boolean = false,
    @SerialName("auto_link_verified_email") val autoLinkVerifiedEmail: Boolean = false,
    @SerialName("allowed_email_domains") val allowedEmailDomains: List<String> = emptyList(),
    @SerialName("required_claim_name") val requiredClaimName: String? = null,
    @SerialName("required_claim_value") val requiredClaimValue: String? = null,
    val scopes: String = "openid email profile",
    @SerialName("token_auth_method") val tokenAuthMethod: String = "auto",
)

@Serializable
data class ConnectionCacheInfo(
    val entries: Long = 0,
    val bytes: Long = 0,
    val persistent: Boolean = false,
    val purgeable: Boolean = false,
    val description: String? = null,
)

@Serializable
data class ExternalConnectionItem(
    val id: String,
    val name: String,
    val mode: String = "remote", // remote | custom | disabled
    val enabled: Boolean = true,
    val editable: Boolean = true,
    val optional: Boolean = true,
    val purpose: String? = null,
    val endpoint: String? = null,
    @SerialName("custom_url") val customUrl: String? = null,
    @SerialName("request_count_today") val requestCountToday: Long = 0,
    @SerialName("request_count") val requestCountLegacy: Long? = null,
    @SerialName("cache_bytes") val cacheBytesLegacy: Long? = null,
    val cache: ConnectionCacheInfo? = null,
    val description: String? = null,
    @SerialName("data_shared") val dataShared: List<String> = emptyList(),
    @SerialName("observed_health") val observedHealth: String? = null,
    @SerialName("observed_error") val observedError: String? = null,
    @SerialName("last_error") val lastError: String? = null,
    val config: JsonElement? = null,
) {
    val requestCount: Long get() = requestCountLegacy ?: requestCountToday
    val cacheBytes: Long get() = cache?.bytes ?: cacheBytesLegacy ?: 0L
}

@Serializable
data class ExternalConnectionsResponse(
    @SerialName("can_manage") val canManage: Boolean = false,
    @SerialName("egress_mode") val egressMode: String = "standard",
    val connections: List<ExternalConnectionItem> = emptyList(),
)

@Serializable
data class MaintenanceJobRecord(
    val id: String? = null,
    val kind: String,
    val title: String,
    val description: String? = null,
    val automatic: Boolean = false,
    val schedule: String? = null,
    @SerialName("can_run") val canRun: Boolean = true,
    val status: String? = null, // running | done | error | paused | null
    val trigger: String? = null,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("finished_at") val finishedAt: String? = null,
    @SerialName("last_run_at") val lastRunAtLegacy: String? = null,
    val summary: String? = null,
    @SerialName("last_result") val lastResultLegacy: String? = null,
    val error: String? = null,
    @SerialName("last_error") val lastErrorLegacy: String? = null,
    val manual: Boolean = false,
) {
    val resolvedStatus: String get() = status ?: "idle"
    val resolvedLastRunAt: String? get() = finishedAt ?: startedAt ?: lastRunAtLegacy
    val resolvedSummary: String? get() = summary ?: lastResultLegacy
    val resolvedError: String? get() = error ?: lastErrorLegacy
}

@Serializable
data class ApiKeyRecord(
    val id: String,
    val name: String,
    @SerialName("vehicle_id") val vehicleId: String,
    val prefix: String? = null,
    @SerialName("access_level") val accessLevel: String = "read",
    @SerialName("access_level_state") val accessLevelState: String = "supported",
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("last_used_at") val lastUsedAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("revoked_at") val revokedAt: String? = null,
    @SerialName("expiry_state") val expiryState: String = "active",
    @SerialName("rotated_from_id") val rotatedFromId: String? = null,
) {
    val isRevoked: Boolean get() = revokedAt != null || expiryState == "revoked"
}

@Serializable
data class CreatedApiKeyResponse(
    val key: String,
    val record: ApiKeyRecord,
) {
    val secret: String get() = key
}

@Serializable
data class BackupSettingsDto(
    val enabled: Boolean = false,
    val frequency: String = "daily",
    @SerialName("run_at") val runAt: String = "03:00",
    val timezone: String = "UTC",
    @SerialName("retention_count") val retentionCount: Int = 7,
    @SerialName("local_enabled") val localEnabled: Boolean = true,
    @SerialName("s3_enabled") val s3Enabled: Boolean = false,
    @SerialName("target_type") val targetType: String = "s3",
    val endpoint: String = "",
    val region: String? = null,
    val bucket: String = "",
    val prefix: String = "",
    @SerialName("has_secret_key") val hasSecretKey: Boolean = false,
)

@Serializable
data class BackupRunDto(
    val id: String,
    val trigger: String = "manual",
    val status: String = "pending",
    val phase: String = "",
    @SerialName("progress_percent") val progressPercent: Int = 0,
    @SerialName("artifact_key") val artifactKey: String? = null,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("completed_at") val completedAt: String? = null,
    @SerialName("error_message") val errorMessage: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class BackupRuntimeReadinessDto(
    @SerialName("pg_dump_available") val pgDumpAvailable: Boolean = true,
    @SerialName("run_now_allowed") val runNowAllowed: Boolean = true,
    @SerialName("restore_automation_available") val restoreAutomationAvailable: Boolean = false,
    @SerialName("restore_automation_reason") val restoreAutomationReason: String? = null,
    val reason: String? = null,
)

@Serializable
data class BackupArtifact(
    val id: String,
    @SerialName("run_id") val runId: String? = null,
    @SerialName("storage_type") val storageType: String? = null,
    val location: String = "local",
    @SerialName("file_name") val fileName: String? = null,
    val filename: String = "",
    @SerialName("storage_path") val storagePath: String? = null,
    @SerialName("size_bytes") val sizeBytes: Long = 0,
    @SerialName("checksum_sha256") val checksumSha256: String? = null,
    val sha256: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val scope: String? = null,
) {
    val resolvedFilename: String get() = fileName?.takeIf { it.isNotBlank() } ?: filename.ifBlank { id }
    val resolvedLocation: String get() = storageType?.takeIf { it.isNotBlank() } ?: location
    val resolvedSha256: String? get() = checksumSha256 ?: sha256
}

@Serializable
data class BackupStatusResponse(
    val settings: BackupSettingsDto? = null,
    @SerialName("recent_runs") val recentRuns: List<BackupRunDto> = emptyList(),
    @SerialName("latest_successful_run") val latestSuccessfulRun: BackupRunDto? = null,
    @SerialName("next_run_at") val nextRunAt: String? = null,
    @SerialName("runtime_readiness") val runtimeReadiness: BackupRuntimeReadinessDto? = null,
    @SerialName("s3_catalog_error") val s3CatalogError: String? = null,
    @SerialName("scheduled_enabled") val scheduledEnabledLegacy: Boolean = false,
    @SerialName("schedule") val scheduleLegacy: String = "daily",
    @SerialName("run_time") val runTimeLegacy: String = "03:00",
    @SerialName("retention_count") val retentionCountLegacy: Int = 7,
    @SerialName("s3_enabled") val s3EnabledLegacy: Boolean = false,
    @SerialName("s3_endpoint") val s3EndpointLegacy: String? = null,
    @SerialName("s3_region") val s3RegionLegacy: String? = null,
    @SerialName("s3_bucket") val s3BucketLegacy: String? = null,
    @SerialName("s3_prefix") val s3PrefixLegacy: String? = null,
    @SerialName("active_job_status") val activeJobStatusLegacy: String? = null,
    @SerialName("active_job_progress") val activeJobProgressLegacy: Double? = null,
    val artifacts: List<BackupArtifact> = emptyList(),
) {
    val scheduledEnabled: Boolean get() = settings?.enabled ?: scheduledEnabledLegacy
    val schedule: String get() = settings?.frequency ?: scheduleLegacy
    val runTime: String get() = settings?.runAt ?: runTimeLegacy
    val retentionCount: Int get() = settings?.retentionCount ?: retentionCountLegacy
    val s3Enabled: Boolean get() = settings?.s3Enabled ?: s3EnabledLegacy
    val activeRun: BackupRunDto? get() = recentRuns.firstOrNull { it.status == "running" || it.status == "pending" }
    val activeJobStatus: String? get() = activeRun?.let { "${it.status} (${it.phase.ifBlank { "${it.progressPercent}%" }})" } ?: activeJobStatusLegacy
}

@Serializable
data class RestoreBlockingErrorDto(
    val code: String = "",
    val message: String = "",
)

@Serializable
data class RestorePlanDto(
    @SerialName("plan_id") val planId: String = "",
    @SerialName("package_checksum_sha256") val packageChecksumSha256: String = "",
    @SerialName("package_format") val packageFormat: String = "",
    val compatible: Boolean = false,
    @SerialName("pending_migrations") val pendingMigrations: List<Long> = emptyList(),
    val warnings: List<String> = emptyList(),
    @SerialName("blocking_errors") val blockingErrors: List<RestoreBlockingErrorDto> = emptyList(),
)

@Serializable
data class RestorePreflightResponse(
    val plan: RestorePlanDto? = null,
    @SerialName("compatible") val compatibleLegacy: Boolean = false,
    val blockers: List<String> = emptyList(),
    @SerialName("warnings") val warningsLegacy: List<String> = emptyList(),
    val migrations: List<String> = emptyList(),
) {
    val isCompatible: Boolean get() = plan?.compatible ?: compatibleLegacy
    val resolvedPlanId: String get() = plan?.planId.orEmpty()
    val resolvedChecksum: String get() = plan?.packageChecksumSha256.orEmpty()
    val resolvedWarnings: List<String> get() = plan?.warnings ?: warningsLegacy
    val resolvedBlockers: List<String> get() = plan?.blockingErrors?.map { it.message.ifBlank { it.code } } ?: blockers
}

@Serializable
data class AdminUserSummary(
    val id: String,
    val email: String,
    val role: String = "user",
    @SerialName("is_disabled") val isDisabled: Boolean = false,
    @SerialName("vehicle_count") val vehicleCount: Int = 0,
    @SerialName("password_configured") val passwordConfigured: Boolean = true,
    @SerialName("oidc_linked") val oidcLinked: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class AdminUsersListResponse(
    val users: List<AdminUserSummary> = emptyList(),
)

@Serializable
data class AccountInvitationRecord(
    val id: String,
    @SerialName("invitee_email") val inviteeEmail: String,
    @SerialName("auth_methods") val authMethods: String = "both",
    @SerialName("expires_at") val expiresAt: String,
    @SerialName("accepted_at") val acceptedAt: String? = null,
    @SerialName("revoked_at") val revokedAt: String? = null,
    @SerialName("vehicle_names") val vehicleNames: List<String> = emptyList(),
    val url: String? = null,
    val token: String? = null,
    @SerialName("activation_token") val activationToken: String? = null,
) {
    val resolvedToken: String? get() = activationToken ?: token
}

@Serializable
data class AccountInvitationsListResponse(
    val invitations: List<AccountInvitationRecord> = emptyList(),
)

@Serializable
data class VehicleMemberRecord(
    @SerialName("user_id") val userId: String,
    val email: String,
    val role: String = "viewer",
)

@Serializable
data class RawTelemetryRecord(
    val id: String? = null,
    val ts: String,
    val fields: Map<String, JsonElement> = emptyMap(),
)

@Serializable
data class IngestionCaptureStatus(
    val state: String = "idle", // idle | capturing | stopped
    @SerialName("active") val activeLegacy: Boolean? = null,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("ends_at") val endsAt: String? = null,
    @SerialName("expires_at") val expiresAtLegacy: String? = null,
    @SerialName("stopped_at") val stoppedAt: String? = null,
    @SerialName("stop_reason") val stopReason: String? = null,
    @SerialName("event_count") val eventCount: Long = 0,
    @SerialName("last_event_at") val lastEventAt: String? = null,
    val truncated: Boolean = false,
) {
    val active: Boolean get() = activeLegacy ?: (state == "capturing")
    val expiresAt: String? get() = endsAt ?: expiresAtLegacy
}
