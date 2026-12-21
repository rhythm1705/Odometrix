package app.odometrix.core.network

import app.odometrix.core.model.*
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.isSuccess
import kotlinx.serialization.encodeToString
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class OdometrixApiException(
    val statusCode: Int,
    val errorCode: String?,
    override val message: String,
) : Exception(message)

class OdometrixApiClient(
    private val httpClientProvider: () -> HttpClient,
    private val sessionStore: AuthSessionStore,
    private val json: Json,
) {
    private fun baseUrl(overrideBaseUrl: String? = null): String {
        val raw = overrideBaseUrl ?: sessionStore.state.value.activeServer?.baseUrl
            ?: throw OdometrixApiException(0, "NO_SERVER", "No Odometrix server configured")
        return raw.trimEnd('/')
    }

    private suspend inline fun <reified T> HttpResponse.unwrap(): T {
        if (!status.isSuccess()) {
            val raw = runCatching { bodyAsText() }.getOrDefault("")
            val parsed = runCatching { json.decodeFromString<ApiErrorEnvelope>(raw) }.getOrNull()
            throw OdometrixApiException(
                statusCode = status.value,
                errorCode = parsed?.error?.code,
                message = UserFriendlyErrorFormatter.formatHttpError(status.value, parsed?.error?.message ?: raw),
            )
        }
        return body()
    }

    private suspend fun HttpResponse.ensureSuccess() {
        if (!status.isSuccess()) {
            val raw = runCatching { bodyAsText() }.getOrDefault("")
            val parsed = runCatching { json.decodeFromString<ApiErrorEnvelope>(raw) }.getOrNull()
            throw OdometrixApiException(
                statusCode = status.value,
                errorCode = parsed?.error?.code,
                message = UserFriendlyErrorFormatter.formatHttpError(status.value, parsed?.error?.message ?: raw),
            )
        }
    }

    // --- Discovery & Auth ---

    suspend fun health(serverUrl: String? = null): Boolean =
        runCatching {
            httpClientProvider().get("${baseUrl(serverUrl)}/health").status.isSuccess()
        }.getOrDefault(false)

    suspend fun getSetupStatus(serverUrl: String? = null): SetupStatusResponse =
        httpClientProvider().get("${baseUrl(serverUrl)}/v1/auth/setup").unwrap()

    suspend fun getAuthConfig(serverUrl: String? = null): AuthConfigResponse =
        httpClientProvider().get("${baseUrl(serverUrl)}/v1/auth/config").unwrap()

    suspend fun register(request: RegisterRequest): AccessTokenResponse =
        httpClientProvider().post("${baseUrl()}/v1/auth/register") {
            header(NATIVE_AUTH_MODE_HEADER, NATIVE_AUTH_MODE_VALUE)
            setBody(request)
        }.unwrap()

    suspend fun login(request: LoginRequest): AccessTokenResponse =
        httpClientProvider().post("${baseUrl()}/v1/auth/login") {
            header(NATIVE_AUTH_MODE_HEADER, NATIVE_AUTH_MODE_VALUE)
            setBody(request)
        }.unwrap()

    suspend fun logout(refreshToken: String? = null) {
        httpClientProvider().post("${baseUrl()}/v1/auth/logout") {
            header(NATIVE_AUTH_MODE_HEADER, NATIVE_AUTH_MODE_VALUE)
            if (!refreshToken.isNullOrBlank()) {
                setBody(NativeRefreshRequest(refreshToken))
            }
        }
    }

    suspend fun startOidc(request: OidcStartRequest): OidcStartResponse =
        httpClientProvider().post("${baseUrl()}/v1/auth/oidc/start") { setBody(request) }.unwrap()

    suspend fun startOidcInvitation(request: OidcInvitationStartRequest): OidcStartResponse =
        httpClientProvider().post("${baseUrl()}/v1/auth/account-invitations/oidc/start") {
            setBody(request)
        }.unwrap()

    suspend fun startOidcLink(request: OidcStartRequest): OidcStartResponse =
        httpClientProvider().post("${baseUrl()}/v1/auth/oidc/link/start") { setBody(request) }.unwrap()

    suspend fun startOidcPassword(request: OidcPasswordStartRequest): OidcStartResponse =
        httpClientProvider().post("${baseUrl()}/v1/auth/password/oidc/start") { setBody(request) }.unwrap()

    suspend fun exchangeOidc(request: OidcExchangeRequest): OidcExchangeResponse =
        httpClientProvider().post("${baseUrl()}/v1/auth/oidc/exchange") { setBody(request) }.unwrap()

    suspend fun previewInvitation(token: String): InvitationPreviewResponse =
        httpClientProvider().post("${baseUrl()}/v1/auth/account-invitations/preview") {
            setBody(InvitationPreviewRequest(token))
        }.unwrap()

    suspend fun acceptInvitation(request: AcceptInvitationRequest): AccessTokenResponse =
        httpClientProvider().post("${baseUrl()}/v1/auth/account-invitations/accept") {
            header(NATIVE_AUTH_MODE_HEADER, NATIVE_AUTH_MODE_VALUE)
            setBody(request)
        }.unwrap()

    // --- Account, Preferences & App Info ---

    suspend fun getAppVersion(): AppVersionResponse =
        httpClientProvider().get("${baseUrl()}/v1/app/version").unwrap()

    suspend fun getMe(): UserMeResponse =
        httpClientProvider().get("${baseUrl()}/v1/auth/me").unwrap()

    suspend fun getIdentities(): AuthIdentitiesResponse =
        httpClientProvider().get("${baseUrl()}/v1/auth/identities").unwrap()

    suspend fun getPreferences(): UserPreferencesResponse =
        httpClientProvider().get("${baseUrl()}/v1/auth/preferences").unwrap()

    suspend fun updatePreferences(units: UnitPreferences? = null, theme: ThemeLegacyPayload? = null): UserPreferencesResponse =
        httpClientProvider().put("${baseUrl()}/v1/auth/preferences") {
            setBody(
                buildJsonObject {
                    units?.let { put("units", json.encodeToJsonElement(UnitPreferences.serializer(), it)) }
                    theme?.let { put("theme", json.encodeToJsonElement(ThemeLegacyPayload.serializer(), it)) }
                },
            )
        }.unwrap()

    suspend fun updateMapStyle(mapStyle: String) {
        httpClientProvider().put("${baseUrl()}/v1/auth/preferences/map-style") {
            setBody(buildJsonObject { put("map_style", mapStyle) })
        }.ensureSuccess()
    }

    suspend fun updateOwnershipEnabled(enabled: Boolean) {
        httpClientProvider().put("${baseUrl()}/v1/auth/preferences/ownership") {
            setBody(buildJsonObject { put("ownership_enabled", enabled) })
        }.ensureSuccess()
    }

    suspend fun updateOverviewView(view: String) {
        httpClientProvider().put("${baseUrl()}/v1/auth/preferences/overview-view") {
            setBody(buildJsonObject { put("overview_view", view) })
        }.ensureSuccess()
    }

    suspend fun updateOverviewMapExpanded(expanded: Boolean) {
        httpClientProvider().put("${baseUrl()}/v1/auth/preferences/overview-map-expanded") {
            setBody(buildJsonObject { put("overview_map_expanded", expanded) })
        }.ensureSuccess()
    }

    suspend fun getChartFavorites(): ChartFavoritesResponse =
        httpClientProvider().get("${baseUrl()}/v1/auth/preferences/chart-favorites").unwrap()

    suspend fun updateChartFavorite(key: String, chartId: String) {
        httpClientProvider().put("${baseUrl()}/v1/auth/preferences/chart-favorites") {
            setBody(ChartFavoriteUpdateRequest(key, chartId))
        }.ensureSuccess()
    }

    suspend fun changePassword(request: ChangePasswordRequest) {
        httpClientProvider().post("${baseUrl()}/v1/auth/password") { setBody(request) }.ensureSuccess()
    }

    suspend fun deleteOwnAccount(password: String? = null, confirmEmail: String? = null) {
        httpClientProvider().delete("${baseUrl()}/v1/auth/account") {
            setBody(
                buildJsonObject {
                    password?.takeIf { it.isNotEmpty() }?.let { put("password", it) }
                    confirmEmail?.takeIf { it.isNotBlank() }?.let { put("confirm_email", it.trim()) }
                },
            )
        }.ensureSuccess()
    }

    suspend fun unlinkOidc(currentPassword: String) {
        httpClientProvider().post("${baseUrl()}/v1/auth/oidc/unlink") {
            setBody(UnlinkOidcRequest(currentPassword))
        }.ensureSuccess()
    }

    suspend fun getTimezone(): TimezonePayload =
        httpClientProvider().get("${baseUrl()}/v1/settings/timezone").unwrap()

    suspend fun updateTimezone(timezone: String) {
        httpClientProvider().put("${baseUrl()}/v1/settings/timezone") {
            setBody(TimezonePayload(timezone))
        }.ensureSuccess()
    }

    suspend fun getUpdateCheckSettings(): UpdateCheckSettings =
        httpClientProvider().get("${baseUrl()}/v1/settings/update-check").unwrap()

    suspend fun updateUpdateCheckSettings(settings: UpdateCheckSettings) {
        httpClientProvider().put("${baseUrl()}/v1/settings/update-check") {
            setBody(settings)
        }.ensureSuccess()
    }

    // --- Vehicles & Onboarding ---

    suspend fun listVehicles(): VehiclesListResponse =
        httpClientProvider().get("${baseUrl()}/v1/vehicles").unwrap()

    suspend fun setDefaultVehicle(vehicleId: String) {
        httpClientProvider().post("${baseUrl()}/v1/vehicles/$vehicleId/default").ensureSuccess()
    }

    suspend fun deleteVehicle(vehicleId: String) {
        httpClientProvider().delete("${baseUrl()}/v1/vehicles/$vehicleId").ensureSuccess()
    }

    suspend fun connectRivian(request: RivianConnectRequest): RivianConnectResponse =
        httpClientProvider().post("${baseUrl()}/v1/vehicles/connect") { setBody(request) }.unwrap()

    suspend fun connectRivianOtp(request: RivianConnectOtpRequest): RivianConnectResponse =
        httpClientProvider().post("${baseUrl()}/v1/vehicles/connect/otp") { setBody(request) }.unwrap()

    suspend fun addVehicle(request: AddVehicleRequest): VehicleSummary =
        httpClientProvider().post("${baseUrl()}/v1/vehicles") { setBody(request) }.unwrap()

    suspend fun refreshVehicleCredentials(
        vehicleId: String,
        request: RefreshVehicleCredentialsRequest = RefreshVehicleCredentialsRequest(),
    ): RivianConnectResponse =
        httpClientProvider().put("${baseUrl()}/v1/vehicles/$vehicleId/credentials") {
            setBody(request)
        }.unwrap()

    suspend fun createDemoVehicle(model: String): VehicleSummary =
        httpClientProvider().post("${baseUrl()}/v1/vehicles/demo") {
            setBody(buildJsonObject { put("model", model) })
        }.unwrap()

    suspend fun refreshDemoVehicle(vehicleId: String) {
        httpClientProvider().post("${baseUrl()}/v1/vehicles/$vehicleId/demo/refresh").ensureSuccess()
    }

    suspend fun getVehicleStatus(vehicleId: String): VehicleStatus =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/status").unwrap()

    suspend fun getVehicleImages(vehicleId: String): VehicleImagesResponse =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/images").unwrap()

    suspend fun updateVehicleName(vehicleId: String, name: String) {
        httpClientProvider().put("${baseUrl()}/v1/vehicles/$vehicleId/name") {
            setBody(buildJsonObject { put("name", name) })
        }.ensureSuccess()
    }

    suspend fun updateVehicleCollection(vehicleId: String, paused: Boolean) {
        httpClientProvider().put("${baseUrl()}/v1/vehicles/$vehicleId/collection") {
            setBody(buildJsonObject { put("paused", paused) })
        }.ensureSuccess()
    }

    suspend fun updateVehicleSettings(vehicleId: String, payload: JsonObject) {
        httpClientProvider().put("${baseUrl()}/v1/vehicles/$vehicleId/settings") {
            setBody(payload)
        }.ensureSuccess()
    }

    suspend fun updateVehicleBatteryConfig(vehicleId: String, payload: JsonObject) {
        httpClientProvider().put("${baseUrl()}/v1/vehicles/$vehicleId/battery-config") {
            setBody(payload)
        }.ensureSuccess()
    }

    suspend fun getVehicleMembers(vehicleId: String): List<VehicleMemberRecord> =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/members").unwrap()

    suspend fun addVehicleMember(vehicleId: String, email: String, role: String) {
        httpClientProvider().post("${baseUrl()}/v1/vehicles/$vehicleId/members") {
            setBody(buildJsonObject { put("email", email); put("role", role) })
        }.ensureSuccess()
    }

    suspend fun removeVehicleMember(vehicleId: String, userId: String) {
        httpClientProvider().delete("${baseUrl()}/v1/vehicles/$vehicleId/members/$userId").ensureSuccess()
    }

    suspend fun remirrorVehicleImages(vehicleId: String) {
        httpClientProvider().post("${baseUrl()}/v1/admin/vehicles/$vehicleId/images/remirror").ensureSuccess()
    }

    suspend fun purgeVehicleImagesCache(vehicleId: String) {
        httpClientProvider().post("${baseUrl()}/v1/admin/vehicles/$vehicleId/images/cache/purge").ensureSuccess()
    }

    // --- Overview, Battery, Phantom Drain, Parked Energy, Efficiency, Health ---

    suspend fun getDashboardOverview(vehicleId: String): DashboardOverviewResponse =
        httpClientProvider().get("${baseUrl()}/v1/dashboard/overview/$vehicleId").unwrap()

    suspend fun getBatteryHealth(vehicleId: String, from: String? = null, to: String? = null, lifetime: Boolean? = null): BatteryHealthResponse =
        httpClientProvider().get("${baseUrl()}/v1/battery/health") {
            parameter("vehicle_id", vehicleId)
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
            lifetime?.let { parameter("lifetime", it) }
        }.unwrap()

    suspend fun getBatterySeries(endpoint: String, vehicleId: String, from: String? = null, to: String? = null, lifetime: Boolean? = null): List<TimeSeriesPoint> =
        httpClientProvider().get("${baseUrl()}/v1/battery/$endpoint") {
            parameter("vehicle_id", vehicleId)
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
            lifetime?.let { parameter("lifetime", it) }
        }.unwrap()

    suspend fun getIdleDrain(vehicleId: String, from: String? = null, to: String? = null, lifetime: Boolean? = null, includeExcluded: Boolean = false): IdleDrainResponse =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/idle-drain") {
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
            lifetime?.let { parameter("lifetime", it) }
            parameter("include_excluded", includeExcluded)
        }.unwrap()

    suspend fun getParkedEnergy(vehicleId: String, from: String? = null, to: String? = null): ParkedEnergyResponse =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/parked-energy") {
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
        }.unwrap()

    suspend fun getVehicleHealth(vehicleId: String): VehicleHealthResponse =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/health").unwrap()

    suspend fun getEfficiencySummary(
        vehicleId: String,
        from: String? = null,
        to: String? = null,
        lifetime: Boolean? = null,
        tagIds: List<String>? = null,
        tagMatch: String? = null,
        untagged: Boolean? = null,
    ): EfficiencySummaryResponse =
        httpClientProvider().get("${baseUrl()}/v1/efficiency/summary") {
            parameter("vehicle_id", vehicleId)
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
            lifetime?.let { parameter("lifetime", it) }
            if (!tagIds.isNullOrEmpty()) parameter("tag_ids", tagIds.joinToString(","))
            tagMatch?.let { parameter("tag_match", it) }
            untagged?.let { parameter("untagged", it) }
        }.unwrap()

    suspend fun getEfficiencyByMode(vehicleId: String, from: String? = null, to: String? = null, lifetime: Boolean? = null): List<EfficiencyByModePoint> =
        httpClientProvider().get("${baseUrl()}/v1/efficiency/by-mode") {
            parameter("vehicle_id", vehicleId)
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
            lifetime?.let { parameter("lifetime", it) }
        }.unwrap()

    suspend fun getEfficiencyByTag(vehicleId: String, from: String? = null, to: String? = null, lifetime: Boolean? = null): List<EfficiencyByTagPoint> =
        httpClientProvider().get("${baseUrl()}/v1/efficiency/by-tag") {
            parameter("vehicle_id", vehicleId)
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
            lifetime?.let { parameter("lifetime", it) }
        }.unwrap()

    suspend fun getEfficiencyTrend(vehicleId: String, from: String? = null, to: String? = null, lifetime: Boolean? = null): List<TimeSeriesPoint> =
        httpClientProvider().get("${baseUrl()}/v1/efficiency/trend") {
            parameter("vehicle_id", vehicleId)
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
            lifetime?.let { parameter("lifetime", it) }
        }.unwrap()

    suspend fun getEfficiencyVsTemp(vehicleId: String, from: String? = null, to: String? = null, lifetime: Boolean? = null): List<TimeSeriesPoint> =
        httpClientProvider().get("${baseUrl()}/v1/efficiency/vs-temp") {
            parameter("vehicle_id", vehicleId)
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
            lifetime?.let { parameter("lifetime", it) }
        }.unwrap()

    // --- Trips & Tags ---

    suspend fun listTrips(
        vehicleId: String,
        from: String? = null,
        to: String? = null,
        lifetime: Boolean? = null,
        page: Int = 1,
        perPage: Int = 50,
        search: String? = null,
        tagIds: List<String>? = null,
        tagMatch: String? = null,
        untagged: Boolean? = null,
    ): PaginatedTripsResponse =
        httpClientProvider().get("${baseUrl()}/v1/trips") {
            parameter("vehicle_id", vehicleId)
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
            lifetime?.let { parameter("lifetime", it) }
            parameter("page", page)
            parameter("per_page", perPage)
            search?.takeIf { it.isNotBlank() }?.let { parameter("search", it) }
            if (!tagIds.isNullOrEmpty()) parameter("tag_ids", tagIds.joinToString(","))
            tagMatch?.let { parameter("tag_match", it) }
            untagged?.let { parameter("untagged", it) }
        }.unwrap()

    suspend fun getTripsMap(vehicleId: String, from: String? = null, to: String? = null, lifetime: Boolean? = null): TripsMapResponse =
        httpClientProvider().get("${baseUrl()}/v1/trips/map") {
            parameter("vehicle_id", vehicleId)
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
            lifetime?.let { parameter("lifetime", it) }
        }.unwrap()

    suspend fun getTripDetail(tripId: String, vehicleId: String): TripDetailResponse =
        httpClientProvider().get("${baseUrl()}/v1/trips/$tripId/detail") {
            parameter("vehicle_id", vehicleId)
        }.unwrap()

    suspend fun listTripTags(vehicleId: String): TripTagListResponse =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/trip-tags").unwrap()

    suspend fun createTripTag(vehicleId: String, request: TripTagCreateRequest): TripTag =
        httpClientProvider().post("${baseUrl()}/v1/vehicles/$vehicleId/trip-tags") {
            setBody(request)
        }.unwrap()

    suspend fun assignTripTags(vehicleId: String, request: TripTagBatchAssignRequest) {
        httpClientProvider().post("${baseUrl()}/v1/vehicles/$vehicleId/trip-tags/assignments") {
            setBody(request)
        }.ensureSuccess()
    }

    // --- Charging, Curves, Schedules & Networks ---

    suspend fun listChargeSessions(
        vehicleId: String,
        from: String? = null,
        to: String? = null,
        lifetime: Boolean? = null,
        page: Int = 1,
        perPage: Int = 50,
        sessionDayLocal: String? = null,
    ): PaginatedChargingResponse =
        httpClientProvider().get("${baseUrl()}/v1/charging/sessions") {
            parameter("vehicle_id", vehicleId)
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
            lifetime?.let { parameter("lifetime", it) }
            parameter("page", page)
            parameter("per_page", perPage)
            sessionDayLocal?.let { parameter("session_day_local", it) }
        }.unwrap()

    suspend fun getChargingSummary(vehicleId: String, from: String? = null, to: String? = null, lifetime: Boolean? = null): ChargingSummaryResponse =
        httpClientProvider().get("${baseUrl()}/v1/charging/summary") {
            parameter("vehicle_id", vehicleId)
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
            lifetime?.let { parameter("lifetime", it) }
        }.unwrap()

    suspend fun getChargingChartSeries(vehicleId: String, from: String? = null, to: String? = null, lifetime: Boolean? = null): ChargingChartSeriesResponse =
        httpClientProvider().get("${baseUrl()}/v1/charging/chart-series") {
            parameter("vehicle_id", vehicleId)
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
            lifetime?.let { parameter("lifetime", it) }
        }.unwrap()

    suspend fun getChargingCurveAnalysis(vehicleId: String, from: String? = null, to: String? = null, lifetime: Boolean? = null): List<ChargeCurvePoint> =
        httpClientProvider().get("${baseUrl()}/v1/charging/curve-analysis") {
            parameter("vehicle_id", vehicleId)
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
            lifetime?.let { parameter("lifetime", it) }
        }.unwrap()

    suspend fun getChargeSessionDetail(sessionId: String, vehicleId: String): ChargeSessionDetailResponse =
        httpClientProvider().get("${baseUrl()}/v1/charging/sessions/$sessionId") {
            parameter("vehicle_id", vehicleId)
        }.unwrap()

    suspend fun getChargeSession(sessionId: String, vehicleId: String): ChargeSessionSummary =
        getChargeSessionDetail(sessionId, vehicleId).session

    suspend fun patchChargeSession(
        sessionId: String,
        vehicleId: String,
        request: ChargeSessionCorrectionRequest,
    ): ChargeSessionSummary =
        httpClientProvider().patch("${baseUrl()}/v1/charging/$sessionId") {
            parameter("vehicle_id", vehicleId)
            setBody(request)
        }.unwrap<ChargeSessionDetailResponse>().session

    suspend fun getChargeSessionCurve(sessionId: String, vehicleId: String): List<ChargeCurvePoint> =
        httpClientProvider().get("${baseUrl()}/v1/charging/sessions/$sessionId/curve") {
            parameter("vehicle_id", vehicleId)
        }.unwrap()

    suspend fun getChargeSessionReadings(sessionId: String, vehicleId: String): ChargeSessionReadingsResponse =
        httpClientProvider().get("${baseUrl()}/v1/charging/sessions/$sessionId/readings") {
            parameter("vehicle_id", vehicleId)
        }.unwrap()

    suspend fun getLiveChargeSession(vehicleId: String): LiveChargeSessionResponse? {
        val response = httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/live-session")
        if (response.status.value == 204 || response.status.value == 404) return null
        if (!response.status.isSuccess()) return null
        val raw = runCatching { response.bodyAsText().trim() }.getOrDefault("")
        if (raw.isEmpty() || raw == "null" || raw == "{}") return null
        return json.decodeFromString<LiveChargeSessionResponse>(raw)
    }

    suspend fun getChargingNetworks(vehicleId: String): List<ChargingNetworkStat> =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/charging-networks").unwrap()

    suspend fun updateChargingNetworkCostMode(vehicleId: String, vendor: String, costMode: String) {
        httpClientProvider().patch("${baseUrl()}/v1/vehicles/$vehicleId/charging-networks/$vendor") {
            setBody(buildJsonObject { put("cost_mode", costMode) })
        }.ensureSuccess()
    }

    suspend fun getChargingSchedule(vehicleId: String): ChargingSchedulePayload =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/charging-schedule").unwrap()

    suspend fun updateChargingSchedule(vehicleId: String, schedule: ChargingSchedulePayload) {
        httpClientProvider().put("${baseUrl()}/v1/vehicles/$vehicleId/charging-schedule") {
            setBody(schedule)
        }.ensureSuccess()
    }

    suspend fun listDepartureSchedules(vehicleId: String): List<DepartureSchedule> =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/departure-schedules").unwrap()

    suspend fun createDepartureSchedule(vehicleId: String, schedule: DepartureSchedule): DepartureSchedule =
        httpClientProvider().post("${baseUrl()}/v1/vehicles/$vehicleId/departure-schedules") {
            setBody(schedule)
        }.unwrap()

    suspend fun deleteDepartureSchedule(vehicleId: String, scheduleId: String) {
        httpClientProvider().delete("${baseUrl()}/v1/vehicles/$vehicleId/departure-schedules/$scheduleId").ensureSuccess()
    }

    // --- Metrics, Dashboards, Charts, Themes, Basemap ---

    suspend fun fetchMetricsBatch(request: MetricsBatchRequest): MetricsBatchResponse =
        httpClientProvider().post("${baseUrl()}/v1/metrics/batch") { setBody(request) }.unwrap()

    suspend fun listDashboards(): List<DashboardRecord> =
        httpClientProvider().get("${baseUrl()}/v1/dashboards").unwrap()

    suspend fun getDashboardBySlug(slug: String): DashboardRecord =
        httpClientProvider().get("${baseUrl()}/v1/dashboards/by-slug/$slug").unwrap()

    suspend fun saveDashboard(record: DashboardRecord): DashboardRecord =
        httpClientProvider().post("${baseUrl()}/v1/dashboards") { setBody(record) }.unwrap()

    suspend fun updateDashboard(id: String, record: DashboardRecord): DashboardRecord =
        httpClientProvider().put("${baseUrl()}/v1/dashboards/$id") { setBody(record) }.unwrap()

    suspend fun deleteDashboard(id: String) {
        httpClientProvider().delete("${baseUrl()}/v1/dashboards/$id").ensureSuccess()
    }

    suspend fun cloneDashboard(id: String): DashboardRecord =
        httpClientProvider().post("${baseUrl()}/v1/dashboards/$id/clone").unwrap()

    suspend fun lockDashboard(id: String, locked: Boolean) {
        httpClientProvider().post("${baseUrl()}/v1/admin/dashboards/$id/lock") {
            setBody(buildJsonObject { put("locked", locked) })
        }.ensureSuccess()
    }

    suspend fun restoreDefaultDashboard(id: String) {
        httpClientProvider().post("${baseUrl()}/v1/admin/dashboards/$id/restore-default").ensureSuccess()
    }

    suspend fun listCharts(): List<ChartRecord> =
        httpClientProvider().get("${baseUrl()}/v1/charts")
            .unwrap<List<ChartManagerEntry>>()
            .map { it.toChartRecord() }

    suspend fun createChart(definition: ChartDefinitionV1): ChartRecord {
        val configEl = json.encodeToJsonElement(ChartDefinitionV1.serializer(), definition)
        return httpClientProvider().post("${baseUrl()}/v1/charts") {
            setBody(
                buildJsonObject {
                    put("slug", definition.slug.ifBlank { "custom-chart" })
                    put("name", definition.title.ifBlank { "Custom Chart" })
                    definition.description?.let { put("description", it) }
                    put("isEnabled", true)
                    put("config", configEl)
                },
            )
        }.unwrap<ChartApiRecord>().toChartRecord()
    }

    suspend fun updateChart(id: String, definition: ChartDefinitionV1): ChartRecord {
        val configEl = json.encodeToJsonElement(ChartDefinitionV1.serializer(), definition)
        return httpClientProvider().put("${baseUrl()}/v1/charts/$id") {
            setBody(
                buildJsonObject {
                    put("name", definition.title.ifBlank { "Custom Chart" })
                    definition.description?.let { put("description", it) }
                    put("config", configEl)
                },
            )
        }.unwrap<ChartApiRecord>().toChartRecord()
    }

    suspend fun updateChartPlacements(id: String, placements: List<String>) {
        httpClientProvider().patch("${baseUrl()}/v1/charts/$id/placements") {
            setBody(
                buildJsonObject {
                    put(
                        "placements",
                        kotlinx.serialization.json.JsonArray(
                            placements.map { slug ->
                                buildJsonObject { put("dashboardSlug", slug) }
                            },
                        ),
                    )
                },
            )
        }.ensureSuccess()
    }

    suspend fun deleteChart(id: String) {
        httpClientProvider().delete("${baseUrl()}/v1/charts/$id").ensureSuccess()
    }

    suspend fun getThemeCatalog(): ThemeCatalogResponse =
        httpClientProvider().get("${baseUrl()}/v2/themes/catalog").unwrap()

    suspend fun getThemePreferenceV2(): Pair<ThemePreferenceV2, String?> {
        val response = httpClientProvider().get("${baseUrl()}/v2/auth/preferences/theme")
        val etag = response.headers["ETag"]
        return response.unwrap<ThemePreferenceV2>() to etag
    }

    suspend fun updateThemePreferenceV2(pref: ThemePreferenceV2, ifMatch: String?): Pair<ThemePreferenceV2, String?> {
        val response = httpClientProvider().put("${baseUrl()}/v2/auth/preferences/theme") {
            ifMatch?.let { header("x-theme-preferences-if-match", it) }
            setBody(pref)
        }
        return response.unwrap<ThemePreferenceV2>() to response.headers["ETag"]
    }

    suspend fun createCustomTheme(name: String, basePalette: String): ThemeDefinition =
        httpClientProvider().post("${baseUrl()}/v2/themes") {
            setBody(buildJsonObject { put("name", name); put("baseTheme", basePalette) })
        }.unwrap()

    suspend fun createThemeRevision(themeId: String, overrideJson: JsonObject): ThemeRevisionRecord =
        httpClientProvider().post("${baseUrl()}/v2/themes/$themeId/revisions") {
            setBody(overrideJson)
        }.unwrap()

    suspend fun publishThemeRevision(themeId: String, revision: Int) {
        httpClientProvider().post("${baseUrl()}/v2/themes/$themeId/revisions/$revision/publish").ensureSuccess()
    }

    suspend fun retireTheme(themeId: String) {
        httpClientProvider().delete("${baseUrl()}/v2/themes/$themeId").ensureSuccess()
    }

    suspend fun getBasemapConfig(): BasemapConfigResponse =
        httpClientProvider().get("${baseUrl()}/v1/external/basemap/config").unwrap()

    // --- Ownership, Places, Cost Profiles, Settings, Admin, Backups, Jobs, Raw ---

    suspend fun getOwnership(vehicleId: String): OwnershipResponse =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/ownership").unwrap()

    suspend fun updateOwnership(vehicleId: String, payload: JsonObject): OwnershipResponse =
        httpClientProvider().put("${baseUrl()}/v1/vehicles/$vehicleId/ownership") {
            setBody(payload)
        }.unwrap()

    suspend fun listPlaces(): SavedPlacesResponse =
        httpClientProvider().get("${baseUrl()}/v1/places").unwrap()

    suspend fun searchPlaces(query: String): List<PlaceSearchResult> =
        httpClientProvider().get("${baseUrl()}/v1/places/search") { parameter("q", query) }.unwrap()

    suspend fun createPlace(place: SavedPlace): SavedPlace =
        httpClientProvider().post("${baseUrl()}/v1/places") {
            setBody(
                CreatePlaceRequest(
                    name = place.name,
                    radiusMeters = place.radiusMeters,
                    isHome = place.isHome,
                    isWork = place.isWork,
                    address = PlaceAddressInput(
                        displayName = place.name,
                        latitude = place.latitude,
                        longitude = place.longitude,
                    ),
                ),
            )
        }.unwrap()

    suspend fun deletePlace(placeId: String) {
        httpClientProvider().delete("${baseUrl()}/v1/places/$placeId").ensureSuccess()
    }

    suspend fun listCostProfiles(): CostProfilesResponse =
        httpClientProvider().get("${baseUrl()}/v1/cost-profiles").unwrap()

    suspend fun createCostProfile(profile: CostProfile): CostProfile =
        httpClientProvider().post("${baseUrl()}/v1/cost-profiles") { setBody(profile) }.unwrap()

    suspend fun getAuthAdminSettings(): AuthenticationAdminSettings =
        httpClientProvider().get("${baseUrl()}/v1/settings/authentication")
            .unwrap<AuthenticationAdminResponse>()
            .toSettings()

    suspend fun updateAuthAdminSettings(settings: AuthenticationAdminSettings) {
        httpClientProvider().put("${baseUrl()}/v1/settings/authentication") {
            setBody(
                buildJsonObject {
                    put("oidc_enabled", settings.oidcEnabled)
                    put("password_login_enabled", settings.passwordLoginEnabled)
                    put("oidc_auto_login", settings.oidcAutoLogin)
                    put("button_label", settings.buttonLabel)
                    put("issuer_url", settings.issuerUrl.ifBlank { null })
                    put("public_base_url", settings.publicBaseUrl.ifBlank { null })
                    put("client_id", settings.clientId.ifBlank { null })
                    put("scopes", settings.scopes)
                    put("token_auth_method", settings.tokenAuthMethod)
                    put("auto_signup", settings.autoSignup)
                    put("auto_link_verified_email", settings.autoLinkVerifiedEmail)
                    put(
                        "allowed_email_domains",
                        kotlinx.serialization.json.JsonArray(
                            settings.allowedEmailDomains.map { kotlinx.serialization.json.JsonPrimitive(it) },
                        ),
                    )
                    settings.requiredClaimName?.let { put("required_claim_name", it) }
                    settings.requiredClaimValue?.let { put("required_claim_value", it) }
                    if (settings.removeClientSecret) {
                        put("client_secret", kotlinx.serialization.json.JsonNull)
                    } else if (!settings.clientSecret.isNullOrBlank()) {
                        put("client_secret", settings.clientSecret)
                    }
                },
            )
        }.ensureSuccess()
    }

    suspend fun testAuthProvider() {
        httpClientProvider().post("${baseUrl()}/v1/settings/authentication/test").ensureSuccess()
    }

    suspend fun getExternalConnections(): ExternalConnectionsResponse =
        httpClientProvider().get("${baseUrl()}/v1/settings/external-connections").unwrap()

    suspend fun disableOptionalConnections() {
        httpClientProvider().post("${baseUrl()}/v1/settings/external-connections/disable-optional").ensureSuccess()
    }

    suspend fun listApiKeys(): List<ApiKeyRecord> =
        httpClientProvider().get("${baseUrl()}/v1/api-keys").unwrap()

    suspend fun createApiKey(name: String, vehicleId: String): CreatedApiKeyResponse =
        httpClientProvider().post("${baseUrl()}/v1/api-keys") {
            setBody(buildJsonObject { put("name", name); put("vehicle_id", vehicleId) })
        }.unwrap()

    suspend fun deleteApiKey(id: String) {
        httpClientProvider().delete("${baseUrl()}/v1/api-keys/$id").ensureSuccess()
    }

    suspend fun listMaintenanceJobs(): List<MaintenanceJobRecord> =
        httpClientProvider().get("${baseUrl()}/v1/maintenance-jobs").unwrap()

    suspend fun runMaintenanceJob(kind: String) {
        httpClientProvider().post("${baseUrl()}/v1/maintenance-jobs/$kind").ensureSuccess()
    }

    suspend fun listVehicleMaintenanceJobs(vehicleId: String): List<MaintenanceJobRecord> =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/maintenance-jobs").unwrap()

    suspend fun runVehicleMaintenanceJob(vehicleId: String, kind: String) {
        httpClientProvider().post("${baseUrl()}/v1/vehicles/$vehicleId/maintenance-jobs/$kind").ensureSuccess()
    }

    suspend fun triggerChargingBackfill(vehicleId: String) {
        httpClientProvider().post("${baseUrl()}/v1/vehicles/$vehicleId/charging-backfill").ensureSuccess()
    }

    suspend fun getBackupsStatus(): BackupStatusResponse =
        httpClientProvider().get("${baseUrl()}/v1/admin/backups").unwrap()

    suspend fun runBackupNow() {
        httpClientProvider().post("${baseUrl()}/v1/admin/backups/run").ensureSuccess()
    }

    suspend fun testBackupS3() {
        httpClientProvider().post("${baseUrl()}/v1/admin/backups/s3/test").ensureSuccess()
    }

    suspend fun preflightRestore(artifactId: String): RestorePreflightResponse =
        httpClientProvider().post("${baseUrl()}/v1/admin/backups/restores/preflight") {
            setBody(buildJsonObject { put("artifact_id", artifactId) })
        }.unwrap()

    suspend fun startRestore(artifactId: String, planId: String = "", packageChecksumSha256: String = "") {
        httpClientProvider().post("${baseUrl()}/v1/admin/backups/restores") {
            setBody(
                buildJsonObject {
                    put("artifact_id", artifactId)
                    put("confirmation_phrase", "RESTORE")
                    put("plan_id", planId)
                    put("package_checksum_sha256", packageChecksumSha256)
                },
            )
        }.ensureSuccess()
    }

    suspend fun listAdminUsers(): List<AdminUserSummary> =
        httpClientProvider().get("${baseUrl()}/v1/admin/users")
            .unwrap<AdminUsersListResponse>()
            .users

    suspend fun listAccountInvitations(): List<AccountInvitationRecord> =
        httpClientProvider().get("${baseUrl()}/v1/admin/account-invitations")
            .unwrap<AccountInvitationsListResponse>()
            .invitations

    suspend fun createAccountInvitation(email: String, authMethods: String, vehicleIds: List<String>): AccountInvitationRecord =
        httpClientProvider().post("${baseUrl()}/v1/admin/account-invitations") {
            setBody(
                buildJsonObject {
                    put("email", email)
                    put("auth_methods", authMethods)
                    put("vehicle_ids", kotlinx.serialization.json.JsonArray(vehicleIds.map { kotlinx.serialization.json.JsonPrimitive(it) }))
                },
            )
        }.unwrap()

    suspend fun revokeAccountInvitation(id: String) {
        httpClientProvider().delete("${baseUrl()}/v1/admin/account-invitations/$id").ensureSuccess()
    }

    suspend fun getIngestionDiagnostics(vehicleId: String): IngestionCaptureStatus =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/ingestion-diagnostics").unwrap()

    suspend fun startIngestionCapture(vehicleId: String) {
        httpClientProvider().post("${baseUrl()}/v1/vehicles/$vehicleId/ingestion-diagnostics/start").ensureSuccess()
    }

    suspend fun stopIngestionCapture(vehicleId: String) {
        httpClientProvider().post("${baseUrl()}/v1/vehicles/$vehicleId/ingestion-diagnostics/stop").ensureSuccess()
    }

    suspend fun getRawTelemetry(vehicleId: String, page: Int = 1, perPage: Int = 50, search: String? = null, populatedOnly: Boolean = true): JsonElement =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/raw-data") {
            parameter("page", page)
            parameter("per_page", perPage)
            parameter("populated_only", populatedOnly)
            search?.takeIf { it.isNotBlank() }?.let { parameter("search", it) }
        }.unwrap()

    // --- Odometrix /api/v1 Multi-Vehicle, Energy Sessions & Client-Push Telemetry ---

    suspend fun listOdometrixVehicles(): List<OdometrixVehicleDto> =
        httpClientProvider().get("${baseUrl()}/api/v1/vehicles").unwrap()

    suspend fun createOdometrixVehicle(request: CreateOdometrixVehicleRequest): OdometrixVehicleDto =
        httpClientProvider().post("${baseUrl()}/api/v1/vehicles") {
            setBody(request)
        }.unwrap()

    suspend fun listEnergySessions(
        vehicleId: String,
        sessionKind: String? = null,
        limit: Int? = null,
        units: String? = null,
    ): List<EnergySessionDto> =
        httpClientProvider().get("${baseUrl()}/api/v1/vehicles/$vehicleId/energy-sessions") {
            sessionKind?.let { parameter("session_kind", it) }
            limit?.let { parameter("limit", it) }
            units?.let { parameter("units", it) }
        }.unwrap()

    suspend fun createEnergySession(
        vehicleId: String,
        request: CreateEnergySessionRequest,
    ): EnergySessionDto {
        request.validate().getOrThrow()
        return httpClientProvider().post("${baseUrl()}/api/v1/vehicles/$vehicleId/energy-sessions") {
            setBody(request)
        }.unwrap()
    }

    suspend fun ingestTelemetryBatch(
        vehicleId: String,
        frames: List<CanonicalTelemetryFrame>,
        compressGzip: Boolean = true,
    ): TelemetryBatchResponse {
        val rawJson = json.encodeToString(TelemetryBatchRequest(frames)).encodeToByteArray()
        val payload = if (compressGzip) {
            ByteArrayOutputStream().use { out ->
                GZIPOutputStream(out).use { gzip -> gzip.write(rawJson) }
                out.toByteArray()
            }
        } else {
            rawJson
        }
        return httpClientProvider().post("${baseUrl()}/api/v1/vehicles/$vehicleId/telemetry/batch") {
            if (compressGzip) {
                header(HttpHeaders.ContentEncoding, "gzip")
            }
            setBody(ByteArrayContent(payload, ContentType.Application.Json))
        }.unwrap()
    }

    // --- Vehicle Actions & Rivian Phone Key ---

    suspend fun getVehicleActions(vehicleId: String): VehicleActionCapabilities =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/actions").unwrap()

    suspend fun executeVehicleAction(
        vehicleId: String,
        request: ExecuteVehicleActionRequest,
    ): VehicleCommandExecution =
        httpClientProvider().post("${baseUrl()}/v1/vehicles/$vehicleId/actions") {
            setBody(request)
        }.unwrap()

    suspend fun getVehicleActionExecution(
        vehicleId: String,
        executionId: String,
    ): VehicleCommandExecution =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/actions/$executionId").unwrap()

    suspend fun getVehicleActionHistory(vehicleId: String): List<VehicleCommandExecution> =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/actions/history").unwrap()

    suspend fun getRivianPhoneKeyStatus(vehicleId: String): RivianPhoneKeyStatus =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/rivian/phone-key").unwrap()

    suspend fun enrollRivianPhoneKey(
        vehicleId: String,
        deviceName: String = "Odometrix Android",
    ): RivianPhoneKeyStatus =
        httpClientProvider().post("${baseUrl()}/v1/vehicles/$vehicleId/rivian/phone-key/enroll") {
            setBody(buildJsonObject { put("device_name", deviceName) })
        }.unwrap()

    suspend fun deleteRivianPhoneKey(vehicleId: String) {
        httpClientProvider().delete("${baseUrl()}/v1/vehicles/$vehicleId/rivian/phone-key").ensureSuccess()
    }

    suspend fun getEvInsights(vehicleId: String): EvInsightsResponse =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/ev-insights").unwrap()

    suspend fun getChargeLevelHistory(
        vehicleId: String,
        from: String? = null,
        to: String? = null,
        lifetime: Boolean? = null,
    ): ChargeLevelHistoryResponse =
        httpClientProvider().get("${baseUrl()}/v1/battery/charge-level-history") {
            parameter("vehicle_id", vehicleId)
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
            lifetime?.let { parameter("lifetime", it) }
        }.unwrap()

    suspend fun getVehicleRecords(vehicleId: String): VehicleRecordsResponse =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/records").unwrap()

    suspend fun getDailyTimeline(
        vehicleId: String,
        from: String? = null,
        to: String? = null,
        bucket: String? = null,
    ): DailyTimelineResponse =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/daily-timeline") {
            from?.let { parameter("from", it) }
            to?.let { parameter("to", it) }
            bucket?.let { parameter("bucket", it) }
        }.unwrap()

    suspend fun updateTrip(tripId: String, request: TripUpdateRequest) {
        httpClientProvider().patch("${baseUrl()}/v1/trips/$tripId") {
            setBody(request)
        }.ensureSuccess()
    }

    suspend fun deleteTrip(tripId: String) {
        httpClientProvider().delete("${baseUrl()}/v1/trips/$tripId").ensureSuccess()
    }

    // --- Road Trips ---

    suspend fun listRoadTrips(vehicleId: String): List<RoadTripSummary> =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/road-trips").unwrap()

    suspend fun createRoadTrip(vehicleId: String, request: CreateRoadTripRequest): RoadTripDetail =
        httpClientProvider().post("${baseUrl()}/v1/vehicles/$vehicleId/road-trips") {
            setBody(request)
        }.unwrap()

    suspend fun getRoadTrip(vehicleId: String, roadTripId: String): RoadTripDetail =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/road-trips/$roadTripId").unwrap()

    suspend fun deleteRoadTrip(vehicleId: String, roadTripId: String) {
        httpClientProvider().delete("${baseUrl()}/v1/vehicles/$vehicleId/road-trips/$roadTripId").ensureSuccess()
    }

    // --- Wheels & Tires ---

    suspend fun getTiresOverview(vehicleId: String): TiresOverviewResponse =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/tires").unwrap()

    suspend fun createTireSet(vehicleId: String, request: CreateTireSetRequest) {
        httpClientProvider().post("${baseUrl()}/v1/vehicles/$vehicleId/tires") {
            setBody(request)
        }.ensureSuccess()
    }

    suspend fun logTireRotation(vehicleId: String, setId: String) {
        httpClientProvider().post("${baseUrl()}/v1/vehicles/$vehicleId/tires/$setId/rotate").ensureSuccess()
    }

    suspend fun getTirePressureHistory(vehicleId: String, days: Int = 30): List<TirePressureDayPoint> =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/tires/pressure-history") {
            parameter("days", days)
        }.unwrap()

    // --- Mileage & Lease Goals ---

    suspend fun getMileageGoal(vehicleId: String): MileageGoalResponse? =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/mileage-goal").unwrap()

    suspend fun upsertMileageGoal(vehicleId: String, request: UpsertMileageGoalRequest): MileageGoalResponse =
        httpClientProvider().put("${baseUrl()}/v1/vehicles/$vehicleId/mileage-goal") {
            setBody(request)
        }.unwrap()

    // --- Notifications & Push Tokens ---

    suspend fun listNotifications(): NotificationsResponse =
        httpClientProvider().get("${baseUrl()}/v1/notifications").unwrap()

    suspend fun markNotificationRead(notificationId: String) {
        httpClientProvider().post("${baseUrl()}/v1/notifications/$notificationId/read").ensureSuccess()
    }

    suspend fun markAllNotificationsRead() {
        httpClientProvider().post("${baseUrl()}/v1/notifications/read-all").ensureSuccess()
    }

    suspend fun listNotificationRules(vehicleId: String): List<NotificationRuleItem> =
        httpClientProvider().get("${baseUrl()}/v1/vehicles/$vehicleId/notification-rules").unwrap()

    suspend fun upsertNotificationRules(vehicleId: String, request: UpsertRulesRequest): List<NotificationRuleItem> =
        httpClientProvider().put("${baseUrl()}/v1/vehicles/$vehicleId/notification-rules") {
            setBody(request)
        }.unwrap()

    suspend fun registerPushToken(request: PushTokenRequest) {
        httpClientProvider().post("${baseUrl()}/v1/push-tokens") {
            setBody(request)
        }.ensureSuccess()
    }
}
