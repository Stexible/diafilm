package ru.diafilm.app.source

import android.content.Context
import android.os.Build
import okhttp3.OkHttpClient
import ru.diafilm.app.R
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Android releases below 7.1.1 (API 25) do not ship the ISRG Root X1 anchor,
 * while diafilmy.su uses a Let's Encrypt certificate chain that ends at it.
 * Without the anchor the HTTPS handshake fails on Android 5/6 even though the
 * chain is valid.
 *
 * This adds the root from `res/raw/isrg_root_x1.pem` as an extra, fallback
 * anchor. The system trust manager is always tried first, so platform trust
 * decisions are unchanged whenever the platform already accepts the chain.
 * On API 25+ the system store already has the root, so nothing is changed.
 *
 * Certificate source: https://letsencrypt.org/certs/isrgrootx1.pem
 * SHA-256: 96:BC:EC:06:26:49:76:F3:74:60:77:9A:CF:28:C5:A7:CF:E8:A3:C0:AA:E1:1A:8F:FC:EE:05:C0:BD:DF:08:C6
 */
object LegacyTls {
    private val extraRootRes = R.raw.isrg_root_x1

    fun configure(context: Context, builder: OkHttpClient.Builder): OkHttpClient.Builder {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) return builder
        val system = defaultTrustManager()
        val extra = bundledTrustManager(context) ?: return builder
        val combined = CombinedTrustManager(system, extra)
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(combined), SecureRandom())
        }
        return builder.sslSocketFactory(sslContext.socketFactory, combined)
    }

    private fun defaultTrustManager(): X509TrustManager? = runCatching {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        factory.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
    }.getOrNull()

    private fun bundledTrustManager(context: Context): X509TrustManager? = runCatching {
        val certificate = context.resources.openRawResource(extraRootRes).use { input ->
            CertificateFactory.getInstance("X.509").generateCertificate(input)
        }
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null)
            setCertificateEntry("isrg-root-x1", certificate)
        }
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(keyStore)
        factory.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
    }.getOrNull()

    private class CombinedTrustManager(
        private val system: X509TrustManager?,
        private val extra: X509TrustManager
    ) : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            if (system != null) {
                system.checkClientTrusted(chain, authType)
            } else {
                extra.checkClientTrusted(chain, authType)
            }
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            if (system != null) {
                try {
                    system.checkServerTrusted(chain, authType)
                    return
                } catch (_: CertificateException) {
                    // Fall back to the bundled ISRG Root X1 anchor below.
                }
            }
            extra.checkServerTrusted(chain, authType)
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> {
            val systemIssuers = system?.acceptedIssuers.orEmpty().asList()
            val extraIssuers = extra.acceptedIssuers.asList()
            return (systemIssuers + extraIssuers).distinct().toTypedArray()
        }
    }
}
