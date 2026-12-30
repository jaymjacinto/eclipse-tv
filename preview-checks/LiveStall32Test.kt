package com.nuvio.tv

import android.app.Application
import android.graphics.SurfaceTexture
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import androidx.media3.common.Player
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.player.LiveTvPlaybackController
import java.io.File
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Random
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.*

/**
 * Plays a simulated provider through the real Live TV controller on a fast clock and counts stalls.
 * The clock runs about ten times faster than real time. Decoding and drawing are not measured.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LiveStall32Test {
    private val feed = File(System.getProperty("eclipse.longTs")!!).readBytes()
    private val feedSeconds = 1800.0
    @org.junit.Before fun fresh() = com.nuvio.tv.livetv.player.LiveCushion.forget()

    /** The same broadcast in 10 second pieces, cut at full pictures. */
    private val pieces: List<ByteArray> by lazy {
        val packets = feed.size / 188
        fun u(p: Int, i: Int) = feed[p * 188 + i].toInt() and 255
        fun pid(p: Int) = ((u(p, 1) and 31) shl 8) or u(p, 2)
        val video = 0x100
        val tables = (0 until packets).filter { pid(it) != video && pid(it) != video + 1 }.distinctBy(::pid)
            .fold(ByteArray(0)) { all, p -> all + feed.copyOfRange(p * 188, p * 188 + 188) }
        val full = (0 until packets).filter { pid(it) == video && u(it, 3) and 32 != 0 && u(it, 4) > 0 && u(it, 5) and 0x40 != 0 }
        // The fixture has one full picture each second.
        full.filterIndexed { i, _ -> i % 10 == 0 }.zipWithNext { a, b -> tables + feed.copyOfRange(a * 188, b * 188) }.take(60)
    }
    private fun now() = SystemClock.elapsedRealtime()

    /** Every answer is paced by the shared fast clock. */
    private inner class Provider(val answer: Provider.(String, Socket, Int) -> Unit) {
        val opened = now()
        val requests = AtomicInteger()
        /** How many viewers the provider counts right now, and the most it ever counted. */
        val open = AtomicInteger()
        val most = AtomicInteger()
        @Volatile var up = true
        val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        fun at() = now() - opened
        init {
            thread(isDaemon = true) {
                while (up) {
                    val s = try { server.accept() } catch (_: Exception) { break }
                    thread(isDaemon = true) {
                        most.accumulateAndGet(open.incrementAndGet(), ::maxOf)
                        runCatching {
                            s.use {
                                val lines = it.getInputStream().bufferedReader()
                                while (up) {
                                    val first = lines.readLine() ?: break
                                    while (!lines.readLine().isNullOrEmpty()) Unit
                                    answer(first.split(' ')[1], it, requests.incrementAndGet())
                                }
                            }
                        }
                        open.decrementAndGet()
                    }
                }
            }
        }
        fun url(path: String) = "http://127.0.0.1:${server.localPort}$path"
        fun waitFor(ms: Long) { while (up && at() < ms) Thread.sleep(0, 300_000) }
        fun close() { up = false; server.close() }
    }

    private data class Result(var stalls: Int = 0, var stalledMs: Long = 0, var startMs: Long = -1, var errors: Int = 0,
        var playedMs: Long = 0, var rewinds: Int = 0, var requests: Int = 0,
        var receivedMs: Long = 0)

    private fun decoder() {
        ShadowMediaCodecList.reset()
        ShadowMediaCodecList.addCodec(MediaCodecInfoBuilder.newBuilder()
            .setName("OMX.google.h264.decoder").setIsEncoder(false).setIsSoftwareOnly(true)
            .setCapabilities(MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
                .setMediaFormat(MediaFormat.createVideoFormat("video/avc", 1920, 1080))
                .setProfileLevels(arrayOf(MediaCodecInfo.CodecProfileLevel().apply {
                    profile = MediaCodecInfo.CodecProfileLevel.AVCProfileHigh
                    level = MediaCodecInfo.CodecProfileLevel.AVCLevel52
                }))
                .setColorFormats(intArrayOf(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible))
                .setIsEncoder(false).build()).build())
        ShadowMediaCodec.addDecoder("OMX.google.h264.decoder", ShadowMediaCodec.CodecConfig(500_000, 500_000) { input, output ->
            if (input.hasRemaining()) output.put(input)
        })
    }

    private fun watch(seconds: Int, provider: Provider, path: String): Result {
        decoder()
        val controller = LiveTvPlaybackController(RuntimeEnvironment.getApplication())
        val result = Result()
        val main = Shadows.shadowOf(Looper.getMainLooper())
        try {
            val p = controller.attach()
            p.setVideoSurface(Surface(SurfaceTexture(1)))
            val from = now()
            controller.play(LiveChannel("mock", "test", "Local TV", "Sports", null, null, null, "all", "All", 1, provider.url(path)))
            var since = -1L
            var last = 0L
            var seenError: String? = null
            while (now() - from < seconds * 1000L) {
                main.idleFor(20, TimeUnit.MILLISECONDS)
                Thread.sleep(1)
                val state = p.playbackState
                val ready = state == Player.STATE_READY
                if (result.startMs < 0 && ready) result.startMs = now() - from
                if (result.startMs >= 0) {
                    if (!ready && since < 0) { since = now(); result.stalls++ }
                    if (ready && since >= 0) {
                        val took = now() - since
                        println("STALL at ${(since - from) / 1000}s for ${took}ms")
                        result.stalledMs += took; since = -1
                    }
                }
                val timeline = p.currentTimeline
                val pos = p.currentPosition - if (timeline.isEmpty) 0 else
                    timeline.getPeriod(p.currentPeriodIndex, androidx.media3.common.Timeline.Period()).positionInWindowMs
                if (pos < last - 1_500) { println("BACK at ${(now() - from) / 1000}s $last to $pos"); result.rewinds++ }
                else if (pos > last && ready) result.playedMs += minOf(pos - last, 1_000)
                last = pos
                val error = controller.state.value.error
                if (error != null && error != seenError) { println("ERROR at ${(now() - from) / 1000}s $error"); result.errors++ }
                seenError = error
            }
            if (since >= 0) result.stalledMs += now() - since
            result.requests = provider.requests.get()
            result.receivedMs = p.bufferedPosition - p.currentPosition + result.playedMs
        } finally {
            controller.close()
            provider.close()
            main.idle()
        }
        return result
    }

    private fun OutputStream.head(type: String, length: Int? = null) {
        write(("HTTP/1.1 200 OK\r\nContent-Type: $type\r\n" + (if (length != null) "Content-Length: $length\r\n" else "Connection: close\r\n") + "\r\n").toByteArray())
    }

    /** 10 s pieces like most Xtream panels, each up to [late] ms late, [speed] times faster than real time. */
    private fun hls(late: Int, speed: Double, keep: Int = 6, gaps: Map<Int, Double> = emptyMap()) = Provider { path, socket, _ ->
        val out = socket.getOutputStream()
        val lateness = LongArray(60).also { l -> val r = Random(7); for (i in l.indices) l[i] = (r.nextDouble() * late).toLong() }
        if (path.endsWith(".m3u8")) {
            // Six pieces are already published when the viewer tunes in.
            var newest = keep - 1
            while (newest + 1 < 59 && at() >= (newest + 2 - keep) * 10_000L + lateness[newest + 1]) newest++
            val text = buildString {
                append("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:10\n#EXT-X-MEDIA-SEQUENCE:${newest - keep + 1}\n")
                for (i in newest - keep + 1..newest) append("#EXTINF:10.000000,\nseg%03d.ts\n".format(i))
            }.toByteArray()
            out.head("application/vnd.apple.mpegurl", text.size); out.write(text); out.flush()
        } else {
            val bytes = pieces[path.substringAfterLast("seg").removeSuffix(".ts").toInt()]
            out.head("video/mp2t", bytes.size)
            val start = at()
            var sent = 0
            while (sent < bytes.size) {
                waitFor(start + (sent.toDouble() / bytes.size * 10_000 / speed).toLong())
                gaps.entries.firstOrNull { (at, len) -> at() in at * 1000L until at * 1000L + (len * 1000).toLong() }?.let { (at, len) -> waitFor(at * 1000L + (len * 1000).toLong()) }
                val n = minOf(8192, bytes.size - sent)
                out.write(bytes, sent, n); out.flush(); sent += n
            }
        }
    }

    /**
     * One endless stream. [ahead] seconds arrive at once, then it is paced at real time. The line goes quiet for
     * each of [gaps] and catches up afterwards. The server hangs up every [dropEvery] seconds.
     */
    private fun ts(ahead: Int, gaps: Map<Int, Double> = emptyMap(), dropEvery: Int = 0, abrupt: Boolean = false,
        silentAfter: Int = 0, ownClock: Boolean = false) = Provider { _, socket, _ ->
        val out = socket.getOutputStream()
        val rate = feed.size / feedSeconds
        out.head("video/mp2t")
        val joined = at()
        // Some servers start every connection's clock at zero, so nothing in it says where the viewer was.
        val base = if (ownClock) 20 + ahead - joined / 1000.0 else 20.0
        var sent = ((joined / 1000.0 + base - ahead) * rate).toInt() / 188 * 188
        while (up) {
            val t = at()
            if (dropEvery > 0 && t - joined >= dropEvery * 1000L) {
                if (abrupt) socket.setSoLinger(true, 0)
                socket.close(); break
            }
            if (silentAfter > 0 && t - joined >= silentAfter * 1000L) { waitFor(t + 60_000); break }
            val quiet = gaps.any { (at, len) -> t in at * 1000L until at * 1000L + (len * 1000).toLong() }
            val due = ((t / 1000.0 + base) * rate).toInt() / 188 * 188
            if (!quiet && due > sent) { out.write(feed, sent, due - sent); out.flush(); sent = due }
            Thread.sleep(1)
        }
    }

    private fun channel(provider: Provider, path: String) =
        LiveChannel("mock$path", "test", "Local TV", "Sports", null, null, null, "all", "All", 1, provider.url(path))

    private fun session(provider: Provider, block: (LiveTvPlaybackController, (Int) -> Unit) -> Unit) {
        decoder()
        val controller = LiveTvPlaybackController(RuntimeEnvironment.getApplication())
        val main = Shadows.shadowOf(Looper.getMainLooper())
        try {
            controller.attach().setVideoSurface(Surface(SurfaceTexture(1)))
            block(controller) { seconds ->
                val from = now()
                while (now() - from < seconds * 1000L) { main.idleFor(20, TimeUnit.MILLISECONDS); Thread.sleep(1) }
            }
        } finally { controller.close(); provider.close(); main.idle() }
    }

    /** Providers sell a number of connections. One TV must never hold more than one, or keep it after leaving. */
    @Test fun aHiddenAppGivesItsConnectionBack() = ts(3).let { provider ->
        session(provider) { controller, run ->
            controller.play(channel(provider, "/live/1.ts")); run(15)
            assertTrue("plays", controller.state.value.isPlaying)
            assertTrue("one viewer", provider.open.get() == 1)
            controller.onAppBackground(); run(10)
            assertTrue("still counted: ${provider.open.get()}", provider.open.get() == 0)
            run(60)
            assertTrue("came back while hidden", provider.open.get() == 0)
            controller.onAppForeground(); run(15)
            assertTrue("plays again", controller.state.value.isPlaying)
            assertTrue("one viewer again: ${provider.open.get()}", provider.open.get() == 1)
            // A quick look at another app.
            controller.onAppBackground(); run(12); controller.onAppForeground(); run(15)
            assertTrue("plays after a short break", controller.state.value.isPlaying)
            assertTrue("one viewer after a short break", provider.open.get() == 1)
        }
    }

    @Test fun aHiddenAppStopsAskingForHlsPieces() = hls(500, 3.0).let { provider ->
        session(provider) { controller, run ->
            controller.play(channel(provider, "/live/1.m3u8")); run(20)
            assertTrue("plays", controller.state.value.isPlaying)
            controller.onAppBackground(); run(8)
            val asked = provider.requests.get()
            run(60)
            assertTrue("asked ${provider.requests.get() - asked} times", provider.requests.get() == asked)
            controller.onAppForeground(); run(20)
            assertTrue("plays again", controller.state.value.isPlaying)
        }
    }

    /** A panel that needs 12 seconds to notice that another device left. */
    @Test fun aBusyProviderIsAskedAgain() {
        val feed = ts(3)
        val panel = Provider { path, socket, count ->
            if (at() < 12_000) socket.getOutputStream().run {
                write("HTTP/1.1 458 Busy\r\nContent-Length: 0\r\n\r\n".toByteArray()); flush()
            } else feed.answer(feed, path, socket, count)
        }
        session(panel) { controller, run ->
            controller.play(channel(panel, "/live/1.ts")); run(5)
            assertTrue(controller.state.value.error.orEmpty(), "connection limit" in controller.state.value.error.orEmpty())
            run(25)
            assertTrue("plays", controller.state.value.isPlaying)
            assertTrue("asked ${panel.requests.get()} times", panel.requests.get() <= 4)
        }
        feed.close()
    }

    /** The same shaky line for both formats: every 25 seconds nothing arrives for 4 to 9 seconds. */
    private val shaky = (1..11).associate { it * 25 to 4.0 + it * 7 % 6 }

    @Test fun shakyDirect() = println("SHAKY ts " + watch(280, ts(3, gaps = shaky), "/live/1.ts"))
    @Test fun shakyDirectBurst() = println("SHAKY ts-burst " + watch(280, ts(10, gaps = shaky), "/live/1.ts"))
    @Test fun shakyHls() = println("SHAKY hls " + watch(280, hls(6000, 1.6, gaps = shaky), "/live/1.m3u8"))
    /** Another device with the same login: the provider closes this one again and again. */
    @Test fun kicked() = println("SHAKY kicked " + watch(120, ts(3, dropEvery = 4), "/live/1.ts"))

    @Test fun changingChannelsKeepsOneConnection() = ts(3).let { provider ->
        session(provider) { controller, run ->
            for (n in 1..5) { controller.play(channel(provider, "/live/$n.ts")); run(6) }
            println("MOST CONNECTIONS ${provider.most.get()}, now ${provider.open.get()}")
            assertTrue("left open: ${provider.open.get()}", provider.open.get() == 1)
            assertTrue("at once: ${provider.most.get()}", provider.most.get() <= 2)
            controller.stop(); run(4)
            assertTrue("after closing", provider.open.get() == 0)
        }
    }

    private fun check(name: String, r: Result, stalledMs: Long = 0, requests: Int = Int.MAX_VALUE) {
        println("RESULT $name: start ${r.startMs}ms, stalls ${r.stalls}, stalled ${r.stalledMs}ms, played ${r.playedMs}ms, back ${r.rewinds}, errors ${r.errors}, requests ${r.requests}")
        assertTrue("$name: $r", r.startMs >= 0 && r.errors == 0 && r.rewinds == 0 && r.stalledMs <= stalledMs && r.requests <= requests)
    }

    @Test fun lateHlsPiecesDoNotStop() = check("hls-late", watch(150, hls(5000, 1.7), "/live/1.m3u8"))
    @Test fun aShortHlsPlaylistDoesNotStop() = check("hls-window3", watch(150, hls(3500, 2.5, keep = 3), "/live/1.m3u8"))
    @Test fun aSteadyChannelUsesOneConnection() = check("ts-steady", watch(100, ts(3), "/live/1.ts"), requests = 1)
    @Test fun aClosedConnectionIsNotNoticed() = check("ts-closed", watch(150, ts(8, dropEvery = 45), "/live/1.ts"), requests = 4)
    @Test fun aBrokenConnectionIsNotNoticed() = check("ts-reset", watch(150, ts(8, dropEvery = 45, abrupt = true), "/live/1.ts"), requests = 4)
    @Test fun aSilentConnectionIsReplaced() = check("ts-silent", watch(150, ts(8, silentAfter = 60), "/live/1.ts"), stalledMs = 2_500, requests = 3)
    @Test fun aServerWithItsOwnClockContinues() = check("ts-own-clock", watch(150, ts(8, dropEvery = 45, ownClock = true), "/live/1.ts"), requests = 4)

    /**
     * Jay, 2026-12-29: channels jump back about 8 seconds. This server hangs up, then sends the last 8 seconds again,
     * [speed] times faster than they play. [restamp] gives every connection its own clock.
     */
    private fun repeats(speed: Double, restamp: Boolean) = Provider { _, socket, count ->
        val out = socket.getOutputStream()
        val rate = feed.size / feedSeconds
        out.head("video/mp2t")
        val joined = at()
        val from = joined / 1000.0 + 20
        var sent = (from * rate).toInt() / 188 * 188
        val shift = if (restamp) Math.floorMod((count * 977L - from.toLong()) * 90_000L, WRAP) else 0L
        while (up) {
            val t = at()
            if (t - joined >= 45_000L) { socket.close(); break }
            val live = (t / 1000.0 + 28) * rate
            val quick = if (count == 1) live else (from + (t - joined) / 1000.0 * speed) * rate
            val due = minOf(live, quick).toInt() / 188 * 188
            if (due > sent) {
                val part = feed.copyOfRange(sent, due)
                out.write(if (restamp) shiftClock(part, shift) else part); out.flush(); sent = due
            }
            Thread.sleep(1)
        }
    }

    private fun once(name: String, r: Result) {
        println("$name received ${r.receivedMs}")
        // 8 seconds ahead of the clock from the start. Showing them again after each drop would add 8 more.
        assertTrue("$name: $r", r.receivedMs in 90_000L..110_500L)
    }
    @Test fun repeatedSecondsAreNotShownAgain() = watch(100, repeats(20.0, false), "/live/1.ts").let { check("ts-repeat", it, 500); once("ts-repeat", it) }
    @Test fun repeatedSecondsWithANewClockAreNotShownAgain() = watch(100, repeats(20.0, true), "/live/1.ts").let { check("ts-restamp", it, 500); once("ts-restamp", it) }
    @Test fun repeatedSecondsOnASlowLineAreNotShownAgain() = watch(100, repeats(2.2, true), "/live/1.ts").let { check("ts-slow", it, 4_000); once("ts-slow", it) }
}
