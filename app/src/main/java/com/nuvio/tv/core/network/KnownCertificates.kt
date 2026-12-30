package com.nuvio.tv.core.network

import android.content.Context
import android.content.SharedPreferences
import java.security.KeyStore
import java.security.cert.CertPathValidator
import java.security.cert.CertificateFactory
import java.security.cert.PKIXParameters
import java.security.cert.TrustAnchor
import java.security.cert.X509Certificate
import java.util.Date
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLSession
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import okhttp3.internal.tls.OkHostnameVerifier

/**
 * Decides which servers may use a certificate that no authority vouches for. Home servers often
 * do, so an unknown server still may. A server that has shown a genuine certificate before may
 * not: someone on the network is then answering in its place.
 *
 * OkHttp asks this after every handshake, redirects included, and before it sends anything.
 */
internal class KnownCertificates(private val system: () -> X509TrustManager) {
    private val trust by lazy(system)
    private val hosts = LinkedHashSet<String>()
    private var store: SharedPreferences? = null

    /** For clients that accept any certificate during the handshake. */
    val lenient = HostnameVerifier { host, session -> accepts(host, session) }

    /** For clients that already check certificates: only remembers the server. */
    val strict = HostnameVerifier { host, session ->
        OkHostnameVerifier.verify(host, session).also { if (it) remember(host) }
    }

    @Synchronized
    fun load(preferences: SharedPreferences) {
        store = preferences
        hosts += preferences.getString(KEY, null).orEmpty().split('\n').filter(String::isNotEmpty)
    }

    private fun accepts(host: String, session: SSLSession): Boolean {
        val chain = runCatching { session.peerCertificates.map { it as X509Certificate } }.getOrNull()
        if (chain.isNullOrEmpty()) return false
        if (OkHostnameVerifier.verify(host, chain.first()) && genuine(chain)) {
            remember(host)
            return true
        }
        return !isKnown(host)
    }

    private fun genuine(chain: List<X509Certificate>): Boolean =
        runCatching { trust.checkServerTrusted(chain.toTypedArray(), "UNKNOWN") }.isSuccess ||
            runCatching { checkIgnoringDate(chain) }.isSuccess

    /** A lapsed certificate, or a TV with the wrong date, is not someone else's server. */
    private fun checkIgnoringDate(chain: List<X509Certificate>) {
        val anchors = trust.acceptedIssuers.mapTo(HashSet()) { TrustAnchor(it, null) }
        val leaf = chain.first()
        val path = chain.filterNot { it.subjectX500Principal == it.issuerX500Principal }
        val parameters = PKIXParameters(anchors).apply {
            isRevocationEnabled = false
            date = Date((leaf.notBefore.time + leaf.notAfter.time) / 2)
        }
        require(leaf in path)
        CertPathValidator.getInstance("PKIX")
            .validate(CertificateFactory.getInstance("X.509").generateCertPath(path), parameters)
    }

    @Synchronized
    private fun isKnown(host: String) = host.lowercase() in hosts

    @Synchronized
    private fun remember(host: String) {
        val name = host.lowercase()
        // The most recently used servers stay when the list is full.
        val isNew = !hosts.remove(name)
        hosts += name
        if (!isNew) return
        while (hosts.size > LIMIT) hosts.remove(hosts.first())
        store?.edit()?.putString(KEY, hosts.joinToString("\n"))?.apply()
    }

    companion object {
        private const val KEY = "hosts"
        private const val LIMIT = 1000

        val shared = KnownCertificates {
            TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
                .apply { init(null as KeyStore?) }
                .trustManagers.filterIsInstance<X509TrustManager>().first()
        }

        fun load(context: Context) =
            shared.load(context.getSharedPreferences("known_certificates", Context.MODE_PRIVATE))
    }
}
