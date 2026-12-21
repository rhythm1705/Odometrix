package app.odometrix.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class ApiErrorEnvelope(
    val error: ApiErrorBody,
)

@Serializable
data class ApiErrorBody(
    val code: String,
    val message: String,
)

@Serializable
data class SetupStatusResponse(
    @SerialName("setup_required") val setupRequired: Boolean = false,
    @SerialName("setup_proof_required") val setupProofRequired: Boolean = false,
    @SerialName("setup_proof_available") val setupProofAvailable: Boolean = false,
    @SerialName("secure_session_cookies") val secureSessionCookies: Boolean = true,
)

@Serializable
data class AuthConfigResponse(
    @SerialName("oidc_enabled") val oidcEnabled: Boolean = false,
    @SerialName("password_login_enabled") val passwordLoginEnabled: Boolean = true,
    @SerialName("oidc_ready") val oidcReady: Boolean = false,
    @SerialName("oidc_auto_login") val oidcAutoLogin: Boolean = false,
    @SerialName("button_label") val buttonLabel: String = "Sign in with SSO",
)

@Serializable
data class LoginRequest(
    val email: String,
    val password: String,
)

@Serializable
data class RegisterRequest(
    val email: String,
    val password: String,
    @SerialName("setup_token") val setupToken: String? = null,
)

@Serializable
data class AccessTokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresIn: Long = 900,
    @SerialName("default_vehicle_id") val defaultVehicleId: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
)

@Serializable
data class NativeRefreshRequest(
    @SerialName("refresh_token") val refreshToken: String,
)

@Serializable
data class OidcStartRequest(
    @SerialName("return_to") val returnTo: String? = "/",
    @SerialName("client_mode") val clientMode: String = "native",
    @SerialName("code_challenge") val codeChallenge: String? = null,
    @SerialName("native_redirect_uri") val nativeRedirectUri: String? = "riviamigo://auth/oidc-callback",
)

@Serializable
data class OidcInvitationStartRequest(
    val token: String,
    @SerialName("client_mode") val clientMode: String = "native",
    @SerialName("code_challenge") val codeChallenge: String? = null,
    @SerialName("native_redirect_uri") val nativeRedirectUri: String? = "riviamigo://auth/oidc-callback",
)

@Serializable
data class OidcPasswordStartRequest(
    @SerialName("new_password") val newPassword: String,
    @SerialName("client_mode") val clientMode: String = "native",
    @SerialName("code_challenge") val codeChallenge: String? = null,
    @SerialName("native_redirect_uri") val nativeRedirectUri: String? = "riviamigo://auth/oidc-callback",
)

@Serializable
data class OidcStartResponse(
    @SerialName("authorization_url") val authorizationUrl: String,
    val state: String? = null,
)

@Serializable
data class OidcExchangeRequest(
    @SerialName("exchange_code") val exchangeCode: String,
    @SerialName("code_verifier") val codeVerifier: String,
    val state: String,
)

@Serializable
data class OidcExchangeResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresIn: Long = 900,
    @SerialName("default_vehicle_id") val defaultVehicleId: String? = null,
    @SerialName("refresh_token") val refreshToken: String,
    val link: Boolean = false,
    @SerialName("password_set") val passwordSet: Boolean = false,
)

@Serializable
data class InvitationPreviewRequest(
    val token: String,
)

@Serializable
data class InvitationPreviewResponse(
    val email: String,
    @SerialName("expires_at") val expiresAt: String,
    @SerialName("auth_methods") val authMethods: String = "both",
    @SerialName("password_available") val passwordAvailable: Boolean = true,
    @SerialName("sso_available") val ssoAvailable: Boolean = false,
    @SerialName("button_label") val buttonLabel: String = "Sign in with SSO",
)

@Serializable
data class AcceptInvitationRequest(
    val token: String,
    val password: String,
)

@Serializable
data class UserMeResponse(
    @SerialName("user_id") val userId: String,
    val email: String,
    val role: String,
    @SerialName("default_vehicle_id") val defaultVehicleId: String? = null,
    @SerialName("password_configured") val passwordConfigured: Boolean = true,
    @SerialName("oidc_linked") val oidcLinked: Boolean = false,
) {
    val isAdmin: Boolean get() = role == "admin" || role == "super_user"
    val isSuperUser: Boolean get() = role == "super_user"
}

@Serializable
data class AuthIdentitiesResponse(
    @SerialName("password_configured") val passwordConfigured: Boolean = false,
    @SerialName("oidc_linked") val oidcLinked: Boolean = false,
    @SerialName("password_setup_allowed") val passwordSetupAllowed: Boolean = false,
    @SerialName("oidc_link_allowed") val oidcLinkAllowed: Boolean = false,
    @SerialName("oidc_link_available") val oidcLinkAvailable: Boolean = false,
    @SerialName("button_label") val buttonLabel: String = "Sign in with SSO",
)

@Serializable
data class ThemeLegacyPayload(
    val mode: String = "dark",
    val palette: String = "classic",
)

@Serializable
data class UserPreferencesResponse(
    val units: UnitPreferences = UnitPreferences.Imperial,
    val theme: ThemeLegacyPayload = ThemeLegacyPayload(),
    @SerialName("map_style") val mapStyle: String = "follow-theme",
    @SerialName("ownership_enabled") val ownershipEnabled: Boolean = true,
    @SerialName("overview_view") val overviewView: String = "cluster",
    @SerialName("overview_map_expanded") val overviewMapExpanded: Boolean = false,
)

@Serializable
data class AppVersionResponse(
    val version: String = "unknown",
)

@Serializable
data class ChangePasswordRequest(
    @SerialName("current_password") val currentPassword: String,
    @SerialName("new_password") val newPassword: String,
)

@Serializable
data class UnlinkOidcRequest(
    @SerialName("current_password") val currentPassword: String,
)

@Serializable
data class ChartFavoritesResponse(
    @SerialName("chart_favorites") val chartFavorites: Map<String, String> = emptyMap(),
)

@Serializable
data class ChartFavoriteUpdateRequest(
    val key: String,
    @SerialName("chart_id") val chartId: String,
)

@Serializable
data class TimezonePayload(
    val timezone: String,
)

@Serializable
data class UpdateCheckSettings(
    val enabled: Boolean = true,
    val frequency: String = "daily",
)

@Serializable
data class ServerProfile(
    val id: String,
    val baseUrl: String,
    val label: String = baseUrl,
    val customCaPem: String? = null,
    val pinnedCertSha256: String? = null,
    val lastUsedEpochMs: Long = 0L,
)

@Serializable
data class SavedAccountSummary(
    val id: String,
    val serverId: String,
    val userId: String,
    val email: String,
    val role: String = "user",
    val lastUsedEpochMs: Long = 0L,
)

@Serializable
data class DynamicJsonWrapper(
    val data: JsonElement? = null,
)
