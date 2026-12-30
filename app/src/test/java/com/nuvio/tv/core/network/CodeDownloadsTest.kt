package com.nuvio.tv.core.network

import com.nuvio.tv.core.logging.hostForLog
import java.io.IOException
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeDownloadsTest {
    private val here = object : Dns {
        override fun lookup(hostname: String) = listOf(java.net.InetAddress.getByName("127.0.0.1"))
    }

    @Test fun `plugins from a server at home may be plain, public ones not`() {
        MockWebServer().use { server ->
            server.start()
            val client = OkHttpClient.Builder().dns(here).onlySecureCode().build()
            fun get(host: String) = client.newCall(
                Request.Builder().url("http://$host:${server.port}/plugin.js").build()
            ).execute().use { it.body!!.string() }

            server.enqueue(MockResponse().setBody("code"))
            assertEquals("code", get("127.0.0.1"))
            // Tried as https, which this plain server can't answer.
            assertThrows(IOException::class.java) { get("plugins.example") }
            // Redirected to a plain public address.
            server.enqueue(MockResponse().setResponseCode(302)
                .setHeader("Location", "http://plugins.example:${server.port}/swapped.js"))
            server.enqueue(MockResponse().setBody("swapped"))
            assertThrows(IOException::class.java) { get("127.0.0.1") }
        }
    }

    @Test fun `home addresses`() {
        for (host in listOf("192.168.1.4", "10.0.0.2", "172.20.1.1", "100.100.1.1", "nas", "nas.local", "::1", "fd00::1"))
            assertTrue(host, isHomeHost(host))
        for (host in listOf("8.8.8.8", "172.32.1.1", "plugins.example", "10.example.com", "fd.example.com", "2606:4700::1"))
            assertFalse(host, isHomeHost(host))
    }

    @Test fun `a download stops at its limit`() {
        assertEquals("abc", "abc".toResponseBody().stringUpTo(3))
        assertThrows(IOException::class.java) { "abcd".toResponseBody().stringUpTo(3) }
    }

    @Test fun `logs name only the server`() {
        assertEquals("addon.example", "https://user:pass@addon.example/my-key/manifest.json?token=x".hostForLog())
        assertEquals("[redacted]", "my-key".hostForLog())
    }
}
