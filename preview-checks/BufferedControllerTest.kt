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
            val bytes = File(checkNotNull(System.getProperty("eclipse.ts"))).readBytes()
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
            waitUntil { p.isCurrentMediaItemSeekable && p.bufferedPosition > 32_000 && p.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) }
            p.seekTo(30_000)
            waitUntil { p.currentPosition == 30_000L && p.playbackState == Player.STATE_READY }
            check(controller.seekBy(-SKIP_MS) == LiveSeek.Position(20_000))
            waitUntil { p.currentPosition == 20_000L && p.playbackState == Player.STATE_READY }
            check(!p.playWhenReady)
            check(controller.seekBy(SKIP_MS) == LiveSeek.Position(30_000))
            waitUntil { p.currentPosition == 30_000L && p.playbackState == Player.STATE_READY }
            check(server.requestCount == 1)
        } finally {
            controller.close()
            server.shutdown()
        }
    }
}
