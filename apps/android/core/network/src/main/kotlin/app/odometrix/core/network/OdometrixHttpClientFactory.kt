package app.odometrix.core.network

import app.odometrix.core.model.AccessTokenResponse
import app.odometrix.core.model.NativeRefreshRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Authenticator
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import java.util.concurrent.TimeUnit

const val NATIVE_AUTH_MODE_HEADER = "X-Odometrix-Auth-Mode"
const val NATIVE_AUTH_MODE_VALUE = "native-token"
const val BASEMAP_SENTINEL_HOST = "riviamigo.invalid"

class RiviamigoRefreshCoordinator(
    private val sessionStore: AuthSessionStore,
    private val json: Json,
    private val bareClientProvider: () -> OkHttpClient,
) {
    private val refreshMutex = Mutex()

    /**
     * Single-flight token refresh. Concurrent 401s or WebSocket 4401 closures wait on [refreshMutex];
     * if another caller already rotated the token while waiting, returns the fresh access token
     * without replaying the consumed refresh token (which would revoke the entire session family).
     */
    suspend fun refreshAccessToken(failedAccessToken: String? = null): String? = refreshMutex.withLock {
        val current = sessionStore.state.value
        val existingAccess = current.accessToken
        if (
            failedAccessToken != null &&
            existingAccess != null &&
            existingAccess != failedAccessToken &&
            current.accessTokenExpiresAtMs > System.currentTimeMillis() + 10_000L
        ) {
            return@withLock existingAccess
        }

        val server = current.activeServer ?: return@withLock null
        val refreshTok = current.refreshToken ?: current.cookieRefreshToken ?: return@withLock null
        val baseUrl = server.baseUrl.trimEnd('/')
        val bodyJson = json.encodeToString(NativeRefreshRequest(refreshTok))

        val reqBuilder = Request.Builder()
            .url("$baseUrl/v1/auth/refresh")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .header(NATIVE_AUTH_MODE_HEADER, NATIVE_AUTH_MODE_VALUE)
            .header("Cookie", "refresh_token=$refreshTok")

        val response = runCatching { bareClientProvider().newCall(reqBuilder.build()).execute() }
            .getOrNull() ?: return@withLock null

        response.use { res ->
            if (!res.isSuccessful) {
                if (res.code == 401 || res.code == 403) {
                    sessionStore.clearSession(explicitLogout = false)
                }
                return@withLock null
            }

            val rawBody = res.body.string()
            val parsed = runCatching { json.decodeFromString<AccessTokenResponse>(rawBody) }
                .getOrNull() ?: return@withLock null

            val rotatedCookie = res.headers("Set-Cookie")
                .asSequence()
                .mapNotNull { parseRefreshCookieValue(it) }
                .lastOrNull()

            val nextRefresh = parsed.refreshToken ?: rotatedCookie ?: refreshTok
            val expiresAt = System.currentTimeMillis() + parsed.expiresIn * 1000L

            sessionStore.update { state ->
                state.copy(
                    accessToken = parsed.accessToken,
                    accessTokenExpiresAtMs = expiresAt,
                    refreshToken = parsed.refreshToken ?: state.refreshToken,
                    cookieRefreshToken = rotatedCookie ?: nextRefresh,
                    defaultVehicleId = parsed.defaultVehicleId ?: state.defaultVehicleId,
                )
            }
            return@withLock parsed.accessToken
        }
    }

    companion object {
        fun parseRefreshCookieValue(setCookieHeader: String): String? {
            val firstPart = setCookieHeader.substringBefore(';').trim()
            if (!firstPart.startsWith("refresh_token=")) return null
            val value = firstPart.removePrefix("refresh_token=").trim()
            return value.takeIf { it.isNotEmpty() }
        }
    }
}

class OdometrixHttpClientFactory(
    private val sessionStore: AuthSessionStore,
    private val json: Json,
) {
    val refreshCoordinator: RiviamigoRefreshCoordinator = RiviamigoRefreshCoordinator(
        sessionStore = sessionStore,
        json = json,
        bareClientProvider = { buildBareOkHttpClient() },
    )

    private val persistentCookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val refresh = cookies.firstOrNull { it.name == "refresh_token" && it.value.isNotBlank() }
            if (refresh != null) {
                runBlocking {
                    sessionStore.update { it.copy(cookieRefreshToken = refresh.value) }
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            if (!url.encodedPath.startsWith("/v1/auth")) return emptyList()
            val tok = sessionStore.state.value.let { it.cookieRefreshToken ?: it.refreshToken }
                ?: return emptyList()
            val builder = Cookie.Builder()
                .name("refresh_token")
                .value(tok)
                .domain(url.host)
                .path("/v1/auth")
                .httpOnly()
            if (url.isHttps) builder.secure()
            return listOf(builder.build())
        }
    }

    /**
     * Rewrites `https://riviamigo.invalid/...` (emitted by OpenFreeMap style proxy) to the active
     * Riviamigo server base URL, and attaches `Authorization: Bearer <jwt>` + native auth header.
     */
    private val rewriteAndAuthInterceptor = Interceptor { chain ->
        val original = chain.request()
        val state = sessionStore.state.value
        val serverBase = state.activeServer?.baseUrl?.trimEnd('/')?.toHttpUrlOrNull()

        var requestBuilder = original.newBuilder()

        var targetUrl = original.url
        if (original.url.host.equals(BASEMAP_SENTINEL_HOST, ignoreCase = true) && serverBase != null) {
            val rewrittenUrl = original.url.newBuilder()
                .scheme(serverBase.scheme)
                .host(serverBase.host)
                .port(serverBase.port)
                .build()
            targetUrl = rewrittenUrl
            requestBuilder = requestBuilder.url(rewrittenUrl)
        }

        val isActiveServerHost = serverBase != null &&
            targetUrl.host.equals(serverBase.host, ignoreCase = true) &&
            targetUrl.port == serverBase.port &&
            targetUrl.scheme.equals(serverBase.scheme, ignoreCase = true)

        val path = targetUrl.encodedPath
        val isPublicAuth = path.startsWith("/health") ||
            path == "/v1/auth/setup" ||
            path == "/v1/auth/config" ||
            path == "/v1/auth/login" ||
            path == "/v1/auth/register" ||
            path == "/v1/auth/refresh" ||
            path == "/v1/auth/bootstrap" ||
            path == "/v1/auth/verify-email" ||
            path == "/v1/auth/verify-email/resend" ||
            path.startsWith("/v1/auth/password-reset/") ||
            path == "/v1/auth/oidc/exchange"

        if (isActiveServerHost && !isPublicAuth && original.header("Authorization") == null) {
            val token = state.accessToken
            if (!token.isNullOrBlank()) {
                requestBuilder = requestBuilder.header("Authorization", "Bearer $token")
            }
        }

        if (isActiveServerHost && path.startsWith("/v1/auth/") && original.header(NATIVE_AUTH_MODE_HEADER) == null) {
            requestBuilder = requestBuilder.header(NATIVE_AUTH_MODE_HEADER, NATIVE_AUTH_MODE_VALUE)
        }

        chain.proceed(requestBuilder.build())
    }

    private val tokenAuthenticator = Authenticator { _: Route?, response: Response ->
        if (responseCount(response) >= 2) return@Authenticator null
        val path = response.request.url.encodedPath
        if (path.startsWith("/v1/auth/login") || path.startsWith("/v1/auth/refresh")) {
            return@Authenticator null
        }
        val failedToken = response.request.header("Authorization")?.removePrefix("Bearer ")?.trim()
        val refreshed = runBlocking { refreshCoordinator.refreshAccessToken(failedToken) }
            ?: return@Authenticator null
        response.request.newBuilder()
            .header("Authorization", "Bearer $refreshed")
            .build()
    }

    fun buildBareOkHttpClient(
        customCaPem: String? = sessionStore.state.value.activeServer?.customCaPem,
        pinnedSha256: String? = sessionStore.state.value.activeServer?.pinnedCertSha256,
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
        if (!customCaPem.isNullOrBlank() || !pinnedSha256.isNullOrBlank()) {
            val ssl = CustomCaTrustManager.build(customCaPem, pinnedSha256)
            builder.sslSocketFactory(ssl.socketFactory, ssl.trustManager)
        }
        return builder.build()
    }

    private data class TlsKey(
        val customCaPem: String?,
        val pinnedSha256: String?,
    )

    private val clientLock = Any()
    private var cachedTlsKey: TlsKey? = null
    private var cachedOkHttpClient: OkHttpClient? = null
    private var cachedKtorClient: HttpClient? = null

    fun getAuthenticatedOkHttpClient(): OkHttpClient = synchronized(clientLock) {
        val active = sessionStore.state.value.activeServer
        val key = TlsKey(
            customCaPem = active?.customCaPem?.takeIf { it.isNotBlank() },
            pinnedSha256 = active?.pinnedCertSha256?.takeIf { it.isNotBlank() },
        )
        val existing = cachedOkHttpClient
        if (existing != null && cachedTlsKey == key) {
            return existing
        }
        val rebuilt = buildAuthenticatedOkHttpClient(key.customCaPem, key.pinnedSha256)
        cachedKtorClient?.close()
        cachedKtorClient = null
        cachedTlsKey = key
        cachedOkHttpClient = rebuilt
        rebuilt
    }

    fun getKtorClient(): HttpClient = synchronized(clientLock) {
        val okHttp = getAuthenticatedOkHttpClient()
        val existing = cachedKtorClient
        if (existing != null) {
            return existing
        }
        val rebuilt = buildKtorClient(okHttp)
        cachedKtorClient = rebuilt
        rebuilt
    }

    fun buildAuthenticatedOkHttpClient(
        customCaPem: String? = sessionStore.state.value.activeServer?.customCaPem,
        pinnedSha256: String? = sessionStore.state.value.activeServer?.pinnedCertSha256,
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .pingInterval(30, TimeUnit.SECONDS)
            .cookieJar(persistentCookieJar)
            .addInterceptor(rewriteAndAuthInterceptor)
            .authenticator(tokenAuthenticator)
        if (!customCaPem.isNullOrBlank() || !pinnedSha256.isNullOrBlank()) {
            val ssl = CustomCaTrustManager.build(customCaPem, pinnedSha256)
            builder.sslSocketFactory(ssl.socketFactory, ssl.trustManager)
        }
        return builder.build()
    }

    fun buildKtorClient(okHttpClient: OkHttpClient = getAuthenticatedOkHttpClient()): HttpClient =
        HttpClient(OkHttp) {
            engine {
                preconfigured = okHttpClient
            }
            install(ContentNegotiation) {
                json(this@OdometrixHttpClientFactory.json)
            }
            install(WebSockets)
            defaultRequest {
                contentType(ContentType.Application.Json)
            }
        }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }
}
