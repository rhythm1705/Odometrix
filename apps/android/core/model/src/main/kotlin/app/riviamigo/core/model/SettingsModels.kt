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
    val lat: Double,
    val lon: Double,
)

@Serializable
data class TouPeriod(
    @SerialName("start_hour") val startHour: Int,
    @SerialName("end_hour") val endHour: Int,
    @SerialName("rate_per_kwh") val ratePerKwh: Double,
    val label: String? = null,
)

@Serializable
data class CostProfile(
    val id: String,
    val name: String,
    val mode: String = "flat", // flat | tou
    @SerialName("rate_per_kwh") val ratePerKwh: Double = 0.15,
    @SerialName("session_fee_usd") val sessionFeeUsd: Double = 0.0,
    val timezone: String = "America/Los_Angeles",
    @SerialName("tou_periods") val touPeriods: List<TouPeriod> = emptyList(),
)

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
data class OwnershipResponse(
    @SerialName("vehicle_id") val vehicleId: String? = null,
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
)

// --- Settings: Auth OIDC, External Connections, Backups, Jobs, API Keys, Users, Raw Telemetry ---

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
data class ExternalConnectionItem(
    val id: String,
    val name: String,
    val mode: String = "remote", // remote | custom | disabled
    val optional: Boolean = true,
    @SerialName("custom_url") val customUrl: String? = null,
    @SerialName("request_count") val requestCount: Long = 0,
    @SerialName("cache_bytes") val cacheBytes: Long = 0,
    val description: String? = null,
    @SerialName("data_shared") val dataShared: String? = null,
    val config: JsonElement? = null,
)

@Serializable
data class ExternalConnectionsResponse(
    @SerialName("egress_mode") val egressMode: String = "standard",
    val connections: List<ExternalConnectionItem> = emptyList(),
)

@Serializable
data class MaintenanceJobRecord(
    val id: String? = null,
    val kind: String,
    val title: String,
    val description: String? = null,
    val schedule: String? = null,
    val status: String = "idle", // idle | running | done | failed | paused
    @SerialName("last_run_at") val lastRunAt: String? = null,
    @SerialName("last_result") val lastResult: String? = null,
    @SerialName("last_error") val lastError: String? = null,
    val manual: Boolean = false,
)

@Serializable
data class ApiKeyRecord(
    val id: String,
    val name: String,
    @SerialName("vehicle_id") val vehicleId: String,
    val prefix: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("last_used_at") val lastUsedAt: String? = null,
)

@Serializable
data class CreatedApiKeyResponse(
    val key: ApiKeyRecord,
    val secret: String,
)

@Serializable
data class BackupArtifact(
    val id: String,
    val location: String = "local", // local | s3
    val filename: String,
    @SerialName("size_bytes") val sizeBytes: Long = 0,
    val sha256: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val scope: String? = null,
)

@Serializable
data class BackupStatusResponse(
    @SerialName("scheduled_enabled") val scheduledEnabled: Boolean = false,
    val schedule: String = "daily",
    @SerialName("run_time") val runTime: String = "03:00",
    @SerialName("retention_count") val retentionCount: Int = 7,
    @SerialName("s3_enabled") val s3Enabled: Boolean = false,
    @SerialName("s3_endpoint") val s3Endpoint: String? = null,
    @SerialName("s3_region") val s3Region: String? = null,
    @SerialName("s3_bucket") val s3Bucket: String? = null,
    @SerialName("s3_prefix") val s3Prefix: String? = null,
    @SerialName("active_job_status") val activeJobStatus: String? = null,
    @SerialName("active_job_progress") val activeJobProgress: Double? = null,
    val artifacts: List<BackupArtifact> = emptyList(),
)

@Serializable
data class RestorePreflightResponse(
    val compatible: Boolean = false,
    val blockers: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val migrations: List<String> = emptyList(),
)

@Serializable
data class AdminUserSummary(
    val id: String,
    val email: String,
    val role: String = "user",
    @SerialName("is_disabled") val isDisabled: Boolean = false,
    @SerialName("password_configured") val passwordConfigured: Boolean = true,
    @SerialName("oidc_linked") val oidcLinked: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class AccountInvitationRecord(
    val id: String,
    @SerialName("invitee_email") val inviteeEmail: String,
    @SerialName("auth_methods") val authMethods: String = "both",
    @SerialName("expires_at") val expiresAt: String,
    @SerialName("accepted_at") val acceptedAt: String? = null,
    @SerialName("revoked_at") val revokedAt: String? = null,
    val url: String? = null,
    val token: String? = null,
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
    val active: Boolean = false,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("event_count") val eventCount: Long = 0,
)
