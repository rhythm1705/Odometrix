package app.riviamigo.core.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class LocalNetworkHelperTest {

    @Test
    fun `identifies LAN, mDNS, CGNAT, Tailscale, ULA and single-label hosts as local network`() {
        val localUrls = listOf(
            "http://192.168.1.50:8080",
            "https://10.0.0.5",
            "https://172.20.0.1:443",
            "https://100.80.1.2:8080",
            "http://pi5.local:8080",
            "https://riviamigo.lan",
            "https://riviamigo.home.arpa",
            "http://riviamigo:8080",
            "http://localhost:8080",
            "http://[fd12:3456::1]:8080",
            "http://[fe80::1]:8080",
        )
        localUrls.forEach { url ->
            assertTrue("Expected $url to be classified as local network", LocalNetworkHelper.isLocalNetworkUrl(url))
        }
    }

    @Test
    fun `identifies public domains and public IPs as non-local network`() {
        val publicUrls = listOf(
            "https://riviamigo.com",
            "https://demo.riviamigo.example.org",
            "https://8.8.8.8",
            "https://172.32.0.1",
            "https://100.128.0.1",
            "https://[2606:4700:4700::1111]",
        )
        publicUrls.forEach { url ->
            assertFalse("Expected $url NOT to be classified as local network", LocalNetworkHelper.isLocalNetworkUrl(url))
        }
    }

    @Test
    fun `diagnoses Android 17 missing local network permission, TLS errors, and LAN timeouts clearly`() {
        val permMsg = LocalNetworkHelper.diagnoseConnectionError(
            baseUrl = "https://pi5.local:8080",
            hasLocalPermission = false,
            error = SocketTimeoutException("timeout"),
        )
        assertTrue(permMsg.contains("Local Network permission", ignoreCase = true))

        val sslMsg = LocalNetworkHelper.diagnoseConnectionError(
            baseUrl = "https://riviamigo.lan",
            hasLocalPermission = true,
            error = SSLHandshakeException("CertPathValidatorException"),
        )
        assertTrue(sslMsg.contains("Private CA", ignoreCase = true))

        val dnsMsg = LocalNetworkHelper.diagnoseConnectionError(
            baseUrl = "https://pi5.local",
            hasLocalPermission = true,
            error = UnknownHostException("pi5.local"),
        )
        assertTrue(dnsMsg.contains("mDNS", ignoreCase = true))
    }
}
