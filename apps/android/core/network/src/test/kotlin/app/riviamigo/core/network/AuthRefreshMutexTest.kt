package app.riviamigo.core.network

import app.riviamigo.core.model.ServerProfile
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class AuthRefreshMutexTest {

    private lateinit var server: MockWebServer
    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `concurrent refresh requests execute single-flight without replaying consumed refresh token`() = runTest {
        val refreshCount = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path == "/v1/auth/refresh") {
                    val count = refreshCount.incrementAndGet()
                    Thread.sleep(50)
                    return MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "application/json")
                        .addHeader("Set-Cookie", "refresh_token=cookie-rotated-$count; HttpOnly; Path=/v1/auth")
                        .setBody("""{"access_token":"new-jwt-$count","expires_in":900,"refresh_token":"native-rotated-$count"}""")
                }
                return MockResponse().setResponseCode(404)
            }
        }

        val store = InMemoryAuthSessionStore(
            StoredAuthState(
                activeServerId = "s1",
                servers = listOf(ServerProfile(id = "s1", baseUrl = server.url("/").toString().trimEnd('/'))),
                accessToken = "expired-jwt",
                accessTokenExpiresAtMs = 0L,
                refreshToken = "initial-refresh",
            ),
        )
        val factory = RiviamigoHttpClientFactory(store, json)

        val results = (1..6).map {
            async { factory.refreshCoordinator.refreshAccessToken(failedAccessToken = "expired-jwt") }
        }.awaitAll()

        assertEquals(1, refreshCount.get())
        results.forEach { assertEquals("new-jwt-1", it) }
        assertEquals("native-rotated-1", store.state.value.refreshToken)
        assertEquals("cookie-rotated-1", store.state.value.cookieRefreshToken)
    }

    @Test
    fun `cookie fallback works cleanly against unmodified servers without native refresh_token in body`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .addHeader("Set-Cookie", "refresh_token=cookie-only-rotated; HttpOnly; Secure; Path=/v1/auth")
                .setBody("""{"access_token":"jwt-from-pi","expires_in":900}"""),
        )

        val store = InMemoryAuthSessionStore(
            StoredAuthState(
                activeServerId = "pi",
                servers = listOf(ServerProfile(id = "pi", baseUrl = server.url("/").toString().trimEnd('/'))),
                accessToken = "old",
                cookieRefreshToken = "initial-cookie",
            ),
        )
        val factory = RiviamigoHttpClientFactory(store, json)
        val token = factory.refreshCoordinator.refreshAccessToken("old")

        assertEquals("jwt-from-pi", token)
        assertEquals("cookie-only-rotated", store.state.value.cookieRefreshToken)
        val recorded = server.takeRequest()
        assertEquals("refresh_token=initial-cookie", recorded.getHeader("Cookie"))
        assertNotNull(recorded.getHeader(NATIVE_AUTH_MODE_HEADER))
    }

    @Test
    fun `pkce generator produces valid URL-safe S256 verifier and challenge`() {
        val pair = PkceUtil.generate()
        assertEquals(64, pair.verifier.length)
        assertEquals(43, pair.challenge.length)
    }
}
