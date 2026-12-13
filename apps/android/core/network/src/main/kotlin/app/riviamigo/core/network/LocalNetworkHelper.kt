package app.riviamigo.core.network

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException

/**
 * Android 17 (API 37+) `ACCESS_LOCAL_NETWORK` permission detection and self-hosted LAN/VPN
 * connection diagnostics helper.
 */
object LocalNetworkHelper {
    const val PERMISSION_ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

    /** Android 17 (API 37) enforces runtime `ACCESS_LOCAL_NETWORK` for apps targeting SDK 37+. */
    fun requiresRuntimePermission(): Boolean = Build.VERSION.SDK_INT >= 37

    fun hasLocalNetworkPermission(context: Context): Boolean {
        if (!requiresRuntimePermission()) return true
        return ContextCompat.checkSelfPermission(
            context,
            PERMISSION_ACCESS_LOCAL_NETWORK,
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Returns true when [rawUrl] points at a private LAN, mDNS, CGNAT/Tailscale, or single-label
     * homelab host that requires `ACCESS_LOCAL_NETWORK` on Android 17+.
     */
    fun isLocalNetworkUrl(rawUrl: String?): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val normalized = if ("://" in trimmed) trimmed else "https://$trimmed"
        val host = runCatching { URI(normalized).host }.getOrNull()?.trim()?.trim('[', ']') ?: return false
        return isLocalNetworkHost(host)
    }

    fun isLocalNetworkHost(rawHost: String): Boolean {
        val host = rawHost.trim().trimEnd('.').lowercase(Locale.US)
        if (host.isEmpty()) return false
        if (host == "localhost" || host == "::1") return true

        // mDNS & common local/private suffixes
        if (host.endsWith(".local") ||
            host.endsWith(".lan") ||
            host.endsWith(".home") ||
            host.endsWith(".internal") ||
            host.endsWith(".home.arpa")
        ) {
            return true
        }

        // Single-label hostname (e.g., "riviamigo", "pi5", "nas")
        if ('.' !in host && ':' !in host) return true

        // IPv4 literal check
        parseIpv4(host)?.let { octets ->
            val a = octets[0]
            val b = octets[1]
            return when {
                a == 10 -> true // 10.0.0.0/8 (RFC 1918)
                a == 172 && b in 16..31 -> true // 172.16.0.0/12 (RFC 1918)
                a == 192 && b == 168 -> true // 192.168.0.0/16 (RFC 1918)
                a == 100 && b in 64..127 -> true // 100.64.0.0/10 (CGNAT / Tailscale)
                a == 127 -> true // 127.0.0.0/8 (loopback)
                a == 169 && b == 254 -> true // 169.254.0.0/16 (link-local)
                else -> false
            }
        }

        // IPv6 ULA (fc00::/7) or link-local (fe80::/10)
        if (':' in host) {
            val firstGroup = host.substringBefore(':').toIntOrNull(16) ?: return false
            val isUla = (firstGroup and 0xfe00) == 0xfc00
            val isLinkLocal = (firstGroup and 0xffc0) == 0xfe80
            return isUla || isLinkLocal
        }

        return false
    }

    /**
     * Produces a clear, user-facing connection diagnostic message distinguishing Android 17
     * Local Network permission blocks from TLS/CA mismatches and unreachable hosts.
     */
    fun diagnoseConnectionError(
        baseUrl: String?,
        hasLocalPermission: Boolean,
        error: Throwable?,
    ): String {
        val isLan = isLocalNetworkUrl(baseUrl)
        if (isLan && !hasLocalPermission) {
            return "Local Network permission is required on Android 17 to reach self-hosted LAN servers like ${extractHost(baseUrl) ?: "your server"}. Tap \"Allow Local Network\" to grant access."
        }
        val root = generateSequence(error) { it.cause }.lastOrNull() ?: error
        val msg = root?.message.orEmpty()
        return when {
            root is SSLException || msg.contains("CertPathValidatorException", ignoreCase = true) ||
                msg.contains("SSLHandshake", ignoreCase = true) ->
                "TLS certificate verification failed. If you use a private or Caddy local CA, expand Private CA Options and paste your Root CA PEM or SHA-256 fingerprint."
            root is UnknownHostException ->
                if (isLan) {
                    "Could not resolve ${extractHost(baseUrl) ?: "server"} on this network. Verify Wi-Fi or VPN connectivity and that mDNS/DNS is reachable."
                } else {
                    "Could not resolve ${extractHost(baseUrl) ?: "server"}. Check the URL and your internet connection."
                }
            root is ConnectException || root is SocketTimeoutException ->
                if (isLan) {
                    "Timed out connecting to ${extractHost(baseUrl) ?: "local server"}. Verify your phone is on the same Wi-Fi/VPN and that Local Network access is enabled."
                } else {
                    "Could not reach ${extractHost(baseUrl) ?: "server"} (connection timed out or refused)."
                }
            else -> error?.message ?: "Unable to connect to server."
        }
    }

    private fun extractHost(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val normalized = if ("://" in trimmed) trimmed else "https://$trimmed"
        return runCatching { URI(normalized).host }.getOrNull()
    }

    private fun parseIpv4(host: String): IntArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val out = IntArray(4)
        for (i in 0 until 4) {
            val v = parts[i].toIntOrNull() ?: return null
            if (v !in 0..255) return null
            out[i] = v
        }
        return out
    }
}
