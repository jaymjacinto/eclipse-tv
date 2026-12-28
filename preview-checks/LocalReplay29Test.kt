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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class)
class LocalReplay29Test {
    @Test fun replayOnProgressiveTransportStream() = exercise(false)
    @Test fun audioAndVideoAfterDeepSeeks() = exercise(true)

    @Test fun seekKeepsTheFeedAndChannelChangeReleasesABlockedReader() {
        val available = ByteArray(10_000) { it.toByte() }
        val raw = ByteArrayDataSource(available)
        val reading = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        val closes = AtomicInteger()
        val upstream = object : DataSource by raw {
            override fun open(dataSpec: DataSpec): Long {
                raw.open(dataSpec)
                return C.LENGTH_UNSET.toLong()
            }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                val n = raw.read(buffer, offset, length)
                if (n < 0) {
                    reading.countDown()
                    stopped.await(5, TimeUnit.SECONDS)
                }
                return n
            }
            override fun close() {
                closes.incrementAndGet()
                stopped.countDown()
                raw.close()
            }
        }
        val source = SessionReplay(upstream) { File(checkNotNull(System.getProperty("java.io.tmpdir"))) }
        val spec = DataSpec(android.net.Uri.parse("https://example.invalid/live.ts"))
        try {
            source.open(spec)
            val buf = ByteArray(512)
            check(source.read(buf,0,buf.size) == buf.size)
            source.background(true)
            source.start()
            check(source.cache != null)
            source.background(false)
            check(reading.await(4,TimeUnit.SECONDS))
            source.close()
            check(closes.get() == 0)
            source.open(spec.subrange(100))
            check(source.read(buf,0,buf.size) == buf.size)
            check(buf.contentEquals(available.copyOfRange(100,612)))
            source.close()
            check(closes.get() == 0)
        } finally {
            source.release()
        }
        check(stopped.await(4,TimeUnit.SECONDS))
        check(closes.get() == 1)
    }

    @Test fun aLongTimeInTheBackgroundMakesTheFeedOld() {
        val raw = ByteArrayDataSource(ByteArray(10_000))
        val upstream = object : DataSource by raw {
            override fun open(dataSpec: DataSpec): Long {
                raw.open(dataSpec)
                return C.LENGTH_UNSET.toLong()
            }
        }
        val source = SessionReplay(upstream) { File(checkNotNull(System.getProperty("java.io.tmpdir"))) }
        try {
            source.open(DataSpec(android.net.Uri.parse("https://example.invalid/live.ts")))
            check(source.read(ByteArray(512),0,512) == 512)
            source.start()
            val cache = checkNotNull(source.cache)
            source.background(true)
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(10))
            source.background(false)
            check(!cache.stale) { "A quick look at the home screen keeps the connection" }
            source.background(true)
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(5))
            check(!cache.stale)
            source.background(false)
            check(cache.stale) { "Going live needs a new connection" }
        } finally {
            source.release()
        }
    }

    private fun exercise(disk: Boolean) {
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
        val feed = if (disk) local.dataSource(factory) { File(checkNotNull(System.getProperty("java.io.tmpdir"))) } else factory
        val source = local.wrap(DefaultMediaSourceFactory(feed, local)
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
                for (attempt in 0..1200) {
                    looper.idle()
                    val until = period.bufferedPositionUs
                    if (until == C.TIME_END_OF_SOURCE || until >= us + 500_000L) break
                    period.continueLoading(info)
                    Thread.sleep(4)
                }
                for (s in streams.filterNotNull()) {
                    val holder = FormatHolder()
                    val sample = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL)
                    var result = s.readData(holder,sample,0)
                    if (result == C.RESULT_FORMAT_READ) result = s.readData(holder,sample,0)
                    check(result == C.RESULT_BUFFER_READ && !sample.isEndOfStream)
                    // A file seek feeds the decoder a few seconds of keyframe preroll.
                    // Check the first presentable sample on both audio and video.
                    check(sample.timeUs >= us - 6_000_000L)
                    while (sample.timeUs < us) {
                        sample.clear()
                        check(s.readData(holder,sample,0) == C.RESULT_BUFFER_READ && !sample.isEndOfStream)
                    }
                    check(sample.timeUs - us < 150_000L) { "wanted $us got ${sample.timeUs}" }
                }
            }
            readAt(35_000)
            period.discardBuffer(35_000_000L,false)
            val range = local.windowMs()!!
            if (disk) check(range.first == 0L) else check(range.first in 9_000L..11_100L) { "range=$range" }
            readAt((localSeek(35_000,-SKIP_MS,range) as LiveSeek.Position).ms)
            readAt((localSeek(25_000,SKIP_MS,range) as LiveSeek.Position).ms)
            if (disk) {
                readAt(0)
                readAt(70_000)
                period.discardBuffer(70_000_000L,false)
                readAt(13_000)
            }
            check(opens.get() == 1)
        } finally {
            source.releasePeriod(period)
            source.releaseSource(caller)
            check(!local.active && local.windowMs()==null)
        }
    }
}
