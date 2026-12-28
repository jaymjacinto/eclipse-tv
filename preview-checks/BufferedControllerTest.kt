package com.nuvio.tv

import android.app.Application
import android.media.MediaFormat
import org.robolectric.shadows.MediaCodecInfoBuilder
import org.robolectric.shadows.ShadowMediaCodecList
import org.robolectric.shadows.ShadowMediaCodec
import android.os.Looper
import androidx.media3.common.Player
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.player.*
import java.io.File
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import okhttp3.mockwebserver.*
import okio.Buffer
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class)
class BufferedControllerTest {
    @Test fun noSecondRequestForRewind() {
        val longFeed = System.getProperty("eclipse.longTs")
        val bytes = File(longFeed ?: checkNotNull(System.getProperty("eclipse.ts"))).readBytes()
        play(bytes) { controller, p, waitUntil ->
            waitUntil { p.isCurrentMediaItemSeekable && p.bufferedPosition > 32_000 && p.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) }
            p.seekTo(30_000)
            waitUntil { p.currentPosition == 30_000L && p.playbackState == Player.STATE_READY }
            check(controller.seekBy(-SKIP_MS) == LiveSeek.Position(20_000))
            waitUntil { p.currentPosition == 20_000L && p.playbackState == Player.STATE_READY }
            check(!p.playWhenReady)
            check(controller.seekBy(SKIP_MS) == LiveSeek.Position(30_000))
            waitUntil { p.currentPosition == 30_000L && p.playbackState == Player.STATE_READY }
            waitUntil { (controller.replayRange()?.end ?: 0) >= 76_000L }
            check(controller.replayRange()?.session == true)
            // The older memory-only implementation discarded everything before 52 s here.
            check(controller.seekBy(46_000L) == LiveSeek.Position(76_000L))
            waitUntil { p.currentPosition == 76_000L && p.playbackState == Player.STATE_READY }
            check(controller.seekBy(-600_000L) == LiveSeek.Position(0L))
            waitUntil { p.currentPosition == 0L && p.playbackState == Player.STATE_READY }
            check(!p.playWhenReady)
            check(controller.seekBy(68_000L) == LiveSeek.Position(68_000L))
            waitUntil { p.currentPosition == 68_000L && p.playbackState == Player.STATE_READY }
            check(controller.seekBy(-55_000L) == LiveSeek.Position(13_000L))
            waitUntil { p.currentPosition == 13_000L && p.playbackState == Player.STATE_READY }
            check(!p.playWhenReady)
            if (longFeed != null) {
                waitUntil { (controller.replayRange()?.end ?: 0) > 1_750_000L }
                check(controller.seekBy(1_727_000) == LiveSeek.Position(1_740_000))
                waitUntil { p.currentPosition == 1_740_000L && p.playbackState == Player.STATE_READY }
                check(controller.seekBy(-3_600_000) == LiveSeek.Position(0))
                waitUntil { p.currentPosition == 0L && p.playbackState == Player.STATE_READY }
                check(controller.seekBy(1_230_000) == LiveSeek.Position(1_230_000))
                waitUntil { p.currentPosition == 1_230_000L && p.playbackState == Player.STATE_READY }
                check(!p.playWhenReady)
            }
        }
    }

    // The second half restarts at zero, as after an encoder restart, or jumps an hour ahead.
    @Test fun rewindAcrossClockReset() = clockJump(0)
    @Test fun rewindAcrossForwardClockJump() = clockJump(3_600 * 90_000L)

    private fun clockJump(ticks: Long) {
        val part = File(checkNotNull(System.getProperty("eclipse.ts"))).readBytes()
        play(part + shiftClock(part, ticks)) { controller, p, waitUntil ->
            fun at(ms: Long) = waitUntil { p.currentPosition == ms && p.playbackState == Player.STATE_READY }
            waitUntil { p.isCurrentMediaItemSeekable && p.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) &&
                (controller.replayRange()?.end ?: 0) >= 180_000L }
            check(controller.replayRange()!!.end < 200_000L)
            check(controller.replayRange()?.session == true)
            check(controller.seekBy(150_000L) == LiveSeek.Position(150_000L))
            at(150_000L)
            check(controller.seekBy(-90_000L) == LiveSeek.Position(60_000L))
            at(60_000L)
            check(controller.seekBy(115_000L) == LiveSeek.Position(175_000L))
            at(175_000L)
            check(!p.playWhenReady)
        }
    }

    private fun play(bytes: ByteArray, steps: (LiveTvPlaybackController, Player, (() -> Boolean) -> Unit) -> Unit) {
        // Robolectric's codec list starts empty. Advertise AAC so Media3 selects
        // the audio stream instead of treating the programme as having no tracks.
        ShadowMediaCodecList.addCodec(MediaCodecInfoBuilder.newBuilder()
            .setName("OMX.google.aac.decoder").setIsEncoder(false).setIsSoftwareOnly(true)
            .setCapabilities(MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
                .setMediaFormat(MediaFormat.createAudioFormat("audio/mp4a-latm",32000,1))
                .setIsEncoder(false).build()).build())
        // The default shadow passes compressed AAC bytes straight to the PCM sink.
        // Give it one frame of 16-bit mono PCM per packet, preserving packet timestamps.
        val pcm = ByteArray(1024 * 2)
        ShadowMediaCodec.addDecoder("OMX.google.aac.decoder",
            ShadowMediaCodec.CodecConfig(8192,8192) { input, output ->
                if (input.hasRemaining()) {
                    input.position(input.limit())
                    output.put(pcm)
                }
            })
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val controller = LiveTvPlaybackController(RuntimeEnvironment.getApplication())
        try {
            server.enqueue(MockResponse().setChunkedBody(Buffer().write(bytes), 16384))
            val channel = LiveChannel("mock", "test", "Local TV", "Sports", null, null, null,
                "all", "All", 1, server.url("/live/123.ts").toString())
            val p = controller.attach()
            controller.play(channel)
            p.pause()
            val main = Shadows.shadowOf(Looper.getMainLooper())
            fun waitUntil(test: () -> Boolean) {
                for (i in 1..1200) {
                    main.idleFor(8,TimeUnit.MILLISECONDS)
                    if (test()) return
                    p.playerError?.let { throw it }
                    Thread.sleep(8)
                }
                error("Player not ready: state=${p.playbackState}, buffered=${p.bufferedPosition}, pos=${p.currentPosition}, seek=${p.isCurrentMediaItemSeekable}, requests=${server.requestCount}, state=${controller.state.value}")
            }
            steps(controller, p, ::waitUntil)
            check(server.requestCount == 1) { "Replay opened another connection" }
        } finally {
            controller.close()
            server.shutdown()
        }
    }
}
