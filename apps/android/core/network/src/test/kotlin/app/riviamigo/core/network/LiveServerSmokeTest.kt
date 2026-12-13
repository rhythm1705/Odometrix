package app.riviamigo.core.network

import app.riviamigo.core.model.ServerProfile
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.URI
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import java.security.cert.X509Certificate

/**
 * Opt-in live integration smoke test against a running self-hosted Riviamigo server
 * (e.g. `-Driviamigo.liveServer=https://pi5.local`). Skipped during normal offline test runs.
 */
class LiveServerSmokeTest {

    @Test
    fun `probes live Riviamigo server health, setup, and auth config using CustomCaTrustManager`() = runTest {
        val serverUrl = System.getProperty("riviamigo.liveServer")?.trim()?.takeIf { it.isNotBlank() }
        assumeTrue("Set -Driviamigo.liveServer=https://pi5.local to run live server test", serverUrl != null)

        val uri = URI(serverUrl!!)
        val host = uri.host
        val port = if (uri.port > 0) uri.port else 443

        // Capture server leaf SHA-256 fingerprint to exercise CustomCaTrustManager pinning
        // (proving homelab Caddy Local Authority certificates work cleanly even when not in JDK cacerts).
        var leafSha256: String? = null
        val probeTm = object : X509TrustManager {
            override fun checkClientTrusted(c: Array<out X509Certificate>?, a: String?) = Unit
            override fun checkServerTrusted(c: Array<out X509Certificate>?, a: String?) {
                leafSha256 = c?.firstOrNull()?.let { CustomCaTrustManager.sha256Hex(it.encoded) }
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val probeCtx = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(probeTm), null) }
        (probeCtx.socketFactory.createSocket(host, port) as SSLSocket).use { sock ->
            sock.startHandshake()
        }

        val json = Json { ignoreUnknownKeys = true; isLenient = true }
        val store = InMemoryAuthSessionStore(
            StoredAuthState(
                activeServerId = "live",
                servers = listOf(
                    ServerProfile(
                        id = "live",
                        baseUrl = serverUrl,
                        label = "Live Server",
                        pinnedCertSha256 = leafSha256,
                    ),
                ),
            ),
        )
        val factory = RiviamigoHttpClientFactory(store, json)
        val api = RiviamigoApiClient({ factory.buildKtorClient() }, store, json)

        assertTrue("Expected /health 200 on $serverUrl", api.health(serverUrl))
        val setup = api.getSetupStatus(serverUrl)
        val config = api.getAuthConfig(serverUrl)
        assertTrue(
            "Expected either password login or OIDC enabled on $serverUrl",
            config.passwordLoginEnabled || config.oidcEnabled || setup.setupRequired,
        )
    }
}
