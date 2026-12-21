package app.odometrix.core.network

import java.io.ByteArrayInputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Supports self-hosted Riviamigo instances behind private/homelab CAs (e.g. Caddy Local Authority,
 * Step-CA, mkcert) without disabling TLS verification:
 * - Always checks the Android system + user trust stores first.
 * - Optionally merges an imported PEM CA certificate for the active server profile.
 * - Optionally validates an explicit user-confirmed SHA-256 certificate fingerprint pin.
 */
object CustomCaTrustManager {

    data class SslConfig(
        val socketFactory: SSLSocketFactory,
        val trustManager: X509TrustManager,
    )

    fun build(
        customCaPem: String? = null,
        pinnedCertSha256: String? = null,
    ): SslConfig {
        val defaultTm = systemTrustManager()
        val customTm = customCaPem?.takeIf { it.isNotBlank() }?.let(::pemTrustManager)
        val normalizedPin = pinnedCertSha256
            ?.replace(":", "")
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotBlank() }

        val compositeTm = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                defaultTm.checkClientTrusted(chain, authType)
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                if (chain.isNullOrEmpty()) throw CertificateException("Empty certificate chain")

                if (normalizedPin != null) {
                    val matchesPin = chain.any { cert -> sha256Hex(cert.encoded) == normalizedPin }
                    if (matchesPin) return
                    throw CertificateException("Server certificate did not match configured SHA-256 pin")
                }

                val defaultError = runCatching { defaultTm.checkServerTrusted(chain, authType) }.exceptionOrNull()
                if (defaultError == null) return

                if (customTm != null) {
                    val customError = runCatching { customTm.checkServerTrusted(chain, authType) }.exceptionOrNull()
                    if (customError == null) return
                }

                throw CertificateException("Server certificate not trusted by system or configured local CA", defaultError)
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> {
                val base = defaultTm.acceptedIssuers
                val extra = customTm?.acceptedIssuers ?: emptyArray()
                return base + extra
            }
        }

        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(compositeTm), null)
        }
        return SslConfig(sslContext.socketFactory, compositeTm)
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun systemTrustManager(): X509TrustManager {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    private fun pemTrustManager(pem: String): X509TrustManager {
        val certFactory = CertificateFactory.getInstance("X.509")
        val certs = certFactory.generateCertificates(ByteArrayInputStream(pem.toByteArray()))
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            certs.forEachIndexed { index, cert ->
                setCertificateEntry("riviamigo-custom-ca-$index", cert)
            }
        }
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(keyStore)
        return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    }
}
