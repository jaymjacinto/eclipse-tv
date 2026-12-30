package com.nuvio.tv.core.network

import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Real handshakes against servers with genuine, lapsed and made-up certificates. */
class KnownCertificatesTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var authority: X509TrustManager
    private lateinit var known: KnownCertificates

    private fun keytool(vararg arguments: String) {
        val tool = File(System.getProperty("java.home"), "bin/keytool").path
        val process = ProcessBuilder(listOf(tool) + arguments + listOf("-storepass", "password"))
            .redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor() == 0) { output }
    }

    private fun path(name: String) = File(folder.root, name).path

    private fun certificate(name: String, start: String, signed: Boolean) {
        val signer = if (signed) arrayOf("-signer", "ca", "-signerkeypass", "password") else emptyArray()
        keytool("-genkeypair", "-alias", name, "-keystore", path("keys"), "-keyalg", "EC", "-dname", "CN=localhost",
            "-ext", "san=dns:localhost", "-startdate", start, "-validity", "30", *signer)
    }

    @Before fun setUp() {
        keytool("-genkeypair", "-alias", "ca", "-keystore", path("keys"), "-keyalg", "EC", "-dname", "CN=Test CA",
            "-ext", "bc:c", "-startdate", "-400d", "-validity", "800")
        certificate("genuine", "-1d", signed = true)
        certificate("lapsed", "-90d", signed = true)
        certificate("fake", "-1d", signed = false)
        val anchors = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setCertificateEntry("ca", keys().getCertificate("ca"))
        }
        authority = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(anchors) }.trustManagers.filterIsInstance<X509TrustManager>().first()
        known = KnownCertificates { authority }
    }

    private fun keys() = KeyStore.getInstance("PKCS12")
        .apply { File(path("keys")).inputStream().use { load(it, "password".toCharArray()) } }

    private fun visit(certificate: String, verifier: HostnameVerifier, trust: X509TrustManager = anything): Int {
        val only = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            val password = "password".toCharArray()
            setKeyEntry("it", keys().getKey(certificate, password), password, keys().getCertificateChain(certificate))
        }
        val serverSide = SSLContext.getInstance("TLS").apply {
            init(KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
                .apply { init(only, "password".toCharArray()) }.keyManagers, null, SecureRandom())
        }
        val clientSide = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), SecureRandom()) }
        return MockWebServer().use { server ->
            server.useHttps(serverSide.socketFactory, false)
            server.enqueue(MockResponse())
            server.start()
            OkHttpClient.Builder().sslSocketFactory(clientSide.socketFactory, trust).hostnameVerifier(verifier).build()
                .newCall(Request.Builder().url("https://localhost:${server.port}/").build())
                .execute().use { it.code }
        }
    }

    private val anything = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    @Test fun `a home server with its own certificate keeps working`() {
        repeat(2) { assertEquals(200, visit("fake", known.lenient)) }
    }

    @Test fun `a server that was genuine can't be replaced by a fake`() {
        assertEquals(200, visit("genuine", known.lenient))
        assertThrows(SSLPeerUnverifiedException::class.java) { visit("fake", known.lenient) }
        assertEquals(200, visit("genuine", known.lenient))
    }

    @Test fun `the checking client teaches the lenient one`() {
        assertEquals(200, visit("genuine", known.strict, authority))
        assertThrows(SSLPeerUnverifiedException::class.java) { visit("fake", known.lenient) }
    }

    @Test fun `a genuine certificate that ran out still works`() {
        assertEquals(200, visit("genuine", known.lenient))
        assertEquals(200, visit("lapsed", known.lenient))
    }

    @Test fun `the shared list is empty until something was genuine`() {
        val store = MemoryPreferences()
        known.load(store)
        visit("fake", known.lenient)
        assertEquals(null, store.getString("hosts", null))
        visit("genuine", known.lenient)
        assertEquals("localhost", store.getString("hosts", null))
        // After a restart.
        known = KnownCertificates { authority }.apply { load(store) }
        assertThrows(SSLPeerUnverifiedException::class.java) { visit("fake", known.lenient) }
    }
}

private class MemoryPreferences : android.content.SharedPreferences, android.content.SharedPreferences.Editor {
    private val values = HashMap<String, String?>()
    override fun getAll(): Map<String, *> = values
    override fun getString(key: String, default: String?) = values[key] ?: default
    override fun getStringSet(key: String, default: Set<String>?) = default
    override fun getInt(key: String, default: Int) = default
    override fun getLong(key: String, default: Long) = default
    override fun getFloat(key: String, default: Float) = default
    override fun getBoolean(key: String, default: Boolean) = default
    override fun contains(key: String) = key in values
    override fun edit() = this
    override fun registerOnSharedPreferenceChangeListener(l: android.content.SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: android.content.SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun putString(key: String, value: String?) = apply { values[key] = value }
    override fun putStringSet(key: String, value: Set<String>?) = this
    override fun putInt(key: String, value: Int) = this
    override fun putLong(key: String, value: Long) = this
    override fun putFloat(key: String, value: Float) = this
    override fun putBoolean(key: String, value: Boolean) = this
    override fun remove(key: String) = apply { values.remove(key) }
    override fun clear() = apply { values.clear() }
    override fun commit() = true
    override fun apply() = Unit
}
