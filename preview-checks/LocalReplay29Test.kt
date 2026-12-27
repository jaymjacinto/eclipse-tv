package com.nuvio.tv

import android.app.Application
import android.os.Looper
import androidx.media3.common.*
import androidx.media3.datasource.*
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.*
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.*
import androidx.media3.exoplayer.trackselection.*
import androidx.media3.exoplayer.upstream.DefaultAllocator
import com.nuvio.tv.livetv.player.*
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class)
class LocalReplay29Test {
    @Test fun replayOnProgressiveTransportStream() {
        val bytes = File(checkNotNull(System.getProperty("eclipse.ts"))).readBytes()
        val opens = AtomicInteger()
        val factory = DataSource.Factory {
            val raw = ByteArrayDataSource(bytes)
            object : DataSource by raw {
                override fun open(dataSpec: DataSpec): Long {
                    opens.incrementAndGet()
                    raw.open(dataSpec)
                    return C.LENGTH_UNSET.toLong()
                }
            }
        }
        val local = LocalReplay()
        val source = local.wrap(DefaultMediaSourceFactory(factory, local)
            .createMediaSource(MediaItem.fromUri("https://example.invalid/test.ts")))
        var timeline: Timeline? = null
        val caller = MediaSource.MediaSourceCaller { _, t -> timeline=t }
        source.prepareSource(caller, null, PlayerId.UNSET)
        val looper = Shadows.shadowOf(Looper.getMainLooper())
        looper.idle()
        val period = source.createPeriod(MediaSource.MediaPeriodId(timeline!!.getUidOfPeriod(0)),
            DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE),0L)
        try {
            var ready = false
            val info = LoadingInfo.Builder().setPlaybackPositionUs(0L).build()
            period.prepare(object: MediaPeriod.Callback {
                override fun onPrepared(mediaPeriod: MediaPeriod) { check(mediaPeriod === period); ready = true }
                override fun onContinueLoadingRequested(source: MediaPeriod) { source.continueLoading(info) }
            },0L)
            repeat(1200) {
                if (!ready) {
                    looper.idle()
                    period.maybeThrowPrepareError()
                    Thread.sleep(4)
                }
            }
            check(ready)
            val groups = period.trackGroups
            val selected = Array<ExoTrackSelection?>(groups.length){ FixedTrackSelection(groups.get(it),0) }
            val streams = arrayOfNulls<SampleStream>(groups.length)
            period.selectTracks(selected,BooleanArray(groups.length),streams,BooleanArray(groups.length),0L)
            repeat(1200) {
                if ((local.windowMs()?.last ?: 0L) < 40_000L) {
                    period.continueLoading(info)
                    looper.idle()
                    Thread.sleep(4)
                }
            }
            check(local.active && local.windowMs()!!.last >= 40_000L) { "live=${local.active} range=${local.windowMs()}" }
            check(timeline.getWindow(0,Timeline.Window()).isSeekable)
            // Model two selected tracks, keyframe preroll, ordinary eviction, a remote
            // rewind and a fast forward. Verify actual media timestamps after each seek.
            fun readAt(ms: Long) {
                val us = ms * 1000
                check(period.getAdjustedSeekPositionUs(us,SeekParameters.EXACT) == us)
                check(period.seekToUs(us) == us)
                for (s in streams.filterNotNull()) {
                    val holder = FormatHolder()
                    val sample = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL)
                    var result = s.readData(holder,sample,0)
                    if (result == C.RESULT_FORMAT_READ) result = s.readData(holder,sample,0)
                    check(result == C.RESULT_BUFFER_READ && !sample.isEndOfStream)
                    check(kotlin.math.abs(sample.timeUs - us) < 1_100_000L) { "wanted $us got ${sample.timeUs}" }
                }
            }
            readAt(35_000)
            period.discardBuffer(35_000_000L,false)
            val range = local.windowMs()!!
            check(range.first in 9_000L..11_100L)
            readAt((localSeek(35_000,-SKIP_MS,range) as LiveSeek.Position).ms)
            readAt((localSeek(25_000,SKIP_MS,range) as LiveSeek.Position).ms)
            check(opens.get() == 1)
        } finally {
            source.releasePeriod(period)
            source.releaseSource(caller)
            check(!local.active && local.windowMs()==null)
        }
    }
}
