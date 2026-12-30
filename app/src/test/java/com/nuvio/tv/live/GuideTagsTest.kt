package com.nuvio.tv.live

import com.nuvio.tv.EclipseStyle
import com.nuvio.tv.core.profile.ProtectedProfilePreferences
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.*
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class GuideTagsTest {
    @Test fun aVersionIsTrustedForHalfADay() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val tags = GuideTags(context.getSharedPreferences("tags", 0))
        val now = 1_798_000_000_000L
        assertNull(tags.find("a", now))
        tags.keep("a", GuideTag("W/\"x|y\"", false), now)
        assertEquals(GuideTag("W/\"x|y\"", false), tags.find("a", now + DAY / 2 - 1))
        assertNull(tags.find("a", now + DAY / 2))
        assertNull(tags.find("a", now - 1))
        tags.keep("a", GuideTag("Wed, 30 Dec 2026 06:01:53 GMT", true), now)
        assertTrue(tags.find("a", now)!!.dated)
        // Listings that couldn't be saved are only trusted until the app closes.
        tags.keep("b", GuideTag("v2", false), now, stored = false)
        assertEquals("v2", tags.find("b", now)!!.value)
        assertNull(GuideTags(context.getSharedPreferences("tags", 0)).find("b", now))
        // A server that names no version is asked for the whole guide next time.
        tags.keep("a", null, now)
        assertNull(tags.find("a", now))
    }
    /** The whole refresh, from the button to the listings, against a server on this computer. */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun refreshingAnUnchangedGuideKeepsItsListings() {
        val server = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
        val answers = java.util.Collections.synchronizedList(ArrayList<String>())
        var version = 1
        fun stamp(t: Long) = java.text.SimpleDateFormat("yyyyMMddHHmmss Z", java.util.Locale.US).format(t)
        thread(isDaemon = true) {
            while (!server.isClosed) runCatching { server.accept().use { socket ->
                val lines = socket.getInputStream().bufferedReader().lineSequence().takeWhile { it.isNotEmpty() }.toList()
                val out = socket.getOutputStream()
                fun send(code: Int, body: String, more: String = "") = out.write(
                    "HTTP/1.1 $code Answer\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n$more\r\n$body".toByteArray())
                val now = System.currentTimeMillis()
                when {
                    "/list" in lines.first() -> send(200, "#EXTM3U\n#EXTINF:-1 tvg-id=\"a\",News\nhttp://127.0.0.1/1.ts\n")
                    lines.any { it.equals("If-None-Match: \"v$version\"", true) } -> { send(304, ""); answers.add("same") }
                    else -> {
                        send(200, "<tv><programme channel=\"a\" start=\"${stamp(now - HALF)}\" stop=\"${stamp(now + HALF)}\"><title>Show $version</title></programme></tv>",
                            "ETag: \"v$version\"\r\n")
                        answers.add("full")
                    }
                }
                out.flush()
            } }
        }
        Dispatchers.setMain(Dispatchers.Unconfined)
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        val base = "http://127.0.0.1:${server.localPort}"
        val book = Json.encodeToString(SourceBook(listOf(Source("Test", "$base/list", epg = "$base/guide"))))
        val prefs = mockk<ProtectedProfilePreferences>()
        every { prefs.read(any(), any()) } answers { if (firstArg<Int>() == 0) book else null }
        every { prefs.write(any(), any()) } returns Unit
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val tv = LiveStore(app, EclipseStyle(app, "guide-test", 1)) { _, _, _ -> prefs }
        try {
            runBlocking {
                suspend fun until(what: String, test: () -> Boolean) =
                    assertNotNull(what + " " + answers + " " + tv.status + listOf(tv.enabled, tv.sources.size, tv.busy, tv.guideBusy, tv.lineup.size), withTimeoutOrNull(8000) { while (!test()) { looper.idleFor(java.time.Duration.ofMillis(10)); delay(10) }; true })
                fun title() = tv.lineup.firstOrNull()?.at(System.currentTimeMillis())?.title
                tv.ensure(false)
                until("open") { tv.ready }
                // The database library loads slowly the first time here.
                withContext(Dispatchers.IO) { LiveCache(app, "probe").loadList("x") }
                tv.toggle()
                until("first") { title() == "Show 1" && !tv.guideBusy }
                tv.refreshGuide()
                until("same") { answers.lastOrNull() == "same" && !tv.guideBusy }
                assertEquals("Show 1", title())
                assertNull(tv.guideInfo(tv.sources.single())!!.issue)
                version = 2
                tv.refreshGuide()
                until("new") { title() == "Show 2" && !tv.guideBusy }
                assertEquals("full", answers.last())
            }
        } finally { tv.close(); server.close(); Dispatchers.resetMain() }
    }
}
