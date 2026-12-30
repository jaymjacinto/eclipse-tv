package com.nuvio.tv.core.server

import fi.iki.elonen.NanoHTTPD
import java.net.Socket
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The poster setup page over a real connection, the way a phone or a stranger reaches it. */
class PhoneSetupServerTest {
    private var pattern = "https://posters.example/secret-key/{id}"
    private lateinit var server: CustomPosterConfigServer
    private val http = OkHttpClient()
    private val root get() = "http://127.0.0.1:${server.listeningPort}"

    @Before fun start() {
        server = CustomPosterConfigServer({ pattern }, { pattern = it }, port = 0)
        server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
    }

    @After fun stop() = server.stop()

    private fun get(url: String) = http.newCall(Request.Builder().url(url).build()).execute()
        .use { it.code to it.body!!.string() }

    private fun post(url: String, body: String) =
        http.newCall(Request.Builder().url(url).post(body.toRequestBody()).build()).execute()
            .use { it.code to it.body!!.string() }

    @Test fun `without the code nothing is shown or changed`() {
        for (path in listOf("", "/", "/api/pattern", "/aaaaaaaa/api/pattern", "/aaaaaaaa", "//api/pattern")) {
            val (code, body) = get(root + path)
            assertEquals(path, 403, code)
            assertFalse(body.contains("secret-key"))
        }
        assertEquals(403, post("$root/api/pattern", """{"pattern":"https://evil.example/"}""").first)
        assertEquals(403, post("$root/api/clear", "").first)
        assertTrue(pattern.contains("secret-key"))
    }

    @Test fun `the address on the TV opens a page whose own requests work`() {
        val address = server.address("127.0.0.1")
        val (code, html) = get(address)
        assertEquals(200, code)
        val calls = Regex("""fetch\('([^']+)'""").findAll(html).map { it.groupValues[1] }.toList()
        assertEquals(3, calls.size)
        assertTrue(get(root + calls[0]).second.contains("secret-key"))
        assertEquals(200, post(root + calls[1], """{"pattern":"https://new.example/{id}"}""").first)
        assertEquals("https://new.example/{id}", pattern)
        assertEquals(200, get("$address/").first)
        assertEquals(200, get(root + address.removePrefix(root).uppercase()).first)
    }

    @Test fun `every page gets the code in front of its own paths only`() {
        val page = object : PhoneSetupServer(0) {
            override fun respond(session: IHTTPSession, uri: String) =
                page("""<img src="/logo.png">fetch('/api/state');'https://x.example/api/y'""")
        }
        page.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
        try {
            val address = page.address("127.0.0.1")
            val code = address.substringAfterLast('/')
            assertEquals(
                """<img src="/$code/logo.png">fetch('/$code/api/state');'https://x.example/api/y'""",
                get(address).second
            )
        } finally { page.stop() }
    }

    @Test fun `each opening has its own code`() {
        val other = CustomPosterConfigServer({ "" }, {}, port = 0)
        assertNotEquals(server.address("x").substringAfterLast('/'), other.address("x").substringAfterLast('/'))
    }

    @Test fun `a huge or unmeasured body is refused before it is read`() {
        val path = server.address("127.0.0.1").removePrefix(root) + "/api/pattern"
        for (header in listOf("Content-Length: 2000000000", "Content-Length: -1", "Transfer-Encoding: chunked")) {
            Socket("127.0.0.1", server.listeningPort).use { socket ->
                socket.soTimeout = 5_000
                socket.getOutputStream().write("POST $path HTTP/1.1\r\nHost: tv\r\n$header\r\n\r\n".toByteArray())
                assertTrue(header, socket.getInputStream().bufferedReader().readLine().contains(" 400 "))
            }
        }
    }
}
