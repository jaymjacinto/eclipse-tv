package com.nuvio.tv.livetv.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.*
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator
import androidx.media3.extractor.*
import androidx.media3.extractor.ts.TsExtractor

/**
 * Short skips move the original sample queue cursors. A longer seek reloads from
 * the private session file via Media3's normal progressive seek mechanism.
 * Native windows bypass this. Guide archives and Multiview tiles only keep their feed alive.
 */
@OptIn(UnstableApi::class)
internal class LocalReplay(
    private val defaults: ExtractorsFactory = DefaultExtractorsFactory(),
    /** False keeps the feed alive through dropped connections without adding a rewind window. */
    private val rewinds: Boolean = true,
    private val small: Boolean = false
) : ExtractorsFactory by defaults {
    @Volatile private var relay: SessionReplay? = null
    /** How far behind the newest picture "live" sits, so there is something to play from. */
    @Volatile var headroomMs = 1_500L

    fun dataSource(factory: DataSource.Factory, hangUp: (() -> Unit)? = null, directory: () -> java.io.File) = DataSource.Factory {
        SessionReplay(factory.createDataSource(), small, hangUp, if (rewinds) directory else null).also { relay = it }
    }
    /** This feed can't be opened from its start again. Going live needs a new one. */
    val oneWay get() = !rewinds && relay?.cache != null
    val hasSessionHistory get() = relay?.cache?.windowUs() != null
    /** The channel moved on without us during a long pause. Only a new connection is live. */
    val stale get() = relay?.cache?.stale == true
    fun background(value: Boolean) { relay?.background(value) }
    /** The feed reconnects by itself, so its connection can go without stopping the player. */
    val selfHealing get() = relay?.cache != null
    fun letGo() { relay?.letGo() }

    @Volatile private var tracks = emptyList<SampleQueue>()
    @Volatile private var selected = emptyList<SampleQueue>()
    @Volatile var active = false
        private set

    override fun createExtractors() = watch(defaults.createExtractors())
    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>) =
        watch(defaults.createExtractors(uri, responseHeaders))

    private fun watch(items: Array<Extractor>): Array<Extractor> {
        for (i in items.indices) {
            val ts = items[i]
            if (ts.underlyingImplementation !is TsExtractor) continue
            items[i] = object : ForwardingExtractor(ts) {
                override fun init(output: ExtractorOutput) {
                    relay?.start()
                    val queues = linkedSetOf<SampleQueue>()
                    super.init(object : ExtractorOutput by output {
                        override fun seekMap(map: SeekMap) {
                            val file = relay?.cache
                            if (!rewinds || file == null || map.isSeekable) return output.seekMap(map)
                            output.seekMap(object : ForwardingSeekMap(map) {
                                override fun isSeekable() = true
                                override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints =
                                    SeekMap.SeekPoints(SeekPoint(timeUs, file.index.offset(timeUs)))
                            })
                        }

                        override fun track(id: Int, type: Int): TrackOutput =
                            output.track(id, type).also { if (it is SampleQueue) queues.add(it) }
                        override fun endTracks() {
                            tracks = queues.toList()
                            output.endTracks()
                        }
                    })
                }
            }
        }
        return items
    }

    fun wrap(source: MediaSource): MediaSource = object : WrappingMediaSource(source) {
        override fun onChildSourceInfoRefreshed(newTimeline: Timeline) {
            val info = newTimeline.getWindow(0, Timeline.Window())
            active = rewinds && tracks.isNotEmpty() && info.isLive && !info.isPlaceholder && (!info.isSeekable || relay?.cache != null)
            if (!active) return super.onChildSourceInfoRefreshed(newTimeline)
            super.onChildSourceInfoRefreshed(object : ForwardingTimeline(newTimeline) {
                override fun getWindow(index: Int, window: Window, projectionUs: Long): Window =
                    super.getWindow(index, window, projectionUs).apply { isSeekable = true }
            })
        }

        override fun createPeriod(id: MediaSource.MediaPeriodId, allocator: Allocator, startPositionUs: Long) =
            BufferedPeriod(super.createPeriod(id, allocator, startPositionUs), allocator)

        override fun releasePeriod(mediaPeriod: MediaPeriod) {
            active = false
            selected = emptyList()
            tracks = emptyList()
            relay?.release()
            relay = null
            super.releasePeriod((mediaPeriod as BufferedPeriod).child)
        }
    }

    // Synchronized queue getters. Intersect selected audio/video, ignoring sparse captions.
    private fun boundsUs(): LongRange? {
        val queues = selected
        if (!active || queues.isEmpty()) return null
        var first = 0L
        var last = Long.MAX_VALUE
        for (q in queues) {
            val start = q.firstTimestampUs
            if (start == Long.MIN_VALUE) return null
            first = maxOf(first, start)
            last = minOf(last, q.largestQueuedTimestampUs)
        }
        if (last <= first) return null
        return first..last
    }

    private fun availableUs(): LongRange? {
        val ram = boundsUs()
        val saved = relay?.cache?.windowUs() ?: return ram
        if (ram == null || ram.last < saved.first) return saved
        return minOf(saved.first, ram.first)..maxOf(saved.last, ram.last)
    }

    fun windowMs(): LongRange? = availableUs()?.let {
        // Leave decoder headroom at the leading edge to avoid a rebuffer on +10.
        val start = (it.first + 999) / 1000
        start..maxOf(start, it.last / 1000 - headroomMs)
    }

    private inner class BufferedPeriod(val child: MediaPeriod, val allocator: Allocator) : MediaPeriod by child {
        override fun prepare(callback: MediaPeriod.Callback, positionUs: Long) {
            child.prepare(object : MediaPeriod.Callback {
                override fun onPrepared(mediaPeriod: MediaPeriod) = callback.onPrepared(this@BufferedPeriod)
                override fun onContinueLoadingRequested(source: MediaPeriod) =
                    callback.onContinueLoadingRequested(this@BufferedPeriod)
            }, positionUs)
        }

        override fun selectTracks(selections: Array<ExoTrackSelection?>, retain: BooleanArray,
            streams: Array<SampleStream?>, reset: BooleanArray, positionUs: Long): Long {
            val result = child.selectTracks(selections, retain, streams, reset, positionUs)
            // ProgressiveMediaPeriod exposes one group per queue in registration order.
            val queues = tracks
            val groups = child.trackGroups
            selected = if (queues.size != groups.length) emptyList() else selections.mapNotNull {
                val group = it?.trackGroup ?: return@mapNotNull null
                if (group.type == C.TRACK_TYPE_AUDIO || group.type == C.TRACK_TYPE_VIDEO)
                    queues.getOrNull(groups.indexOf(group)) else null
            }
            return result
        }

        private var discardedAt = C.TIME_UNSET
        override fun discardBuffer(positionUs: Long, toKeyframe: Boolean) {
            relay?.spareMs = (child.bufferedPositionUs - positionUs).coerceIn(0L, 60_000_000L) / 1_000
            // Batch small evictions instead of locking every queue at every renderer tick.
            if (active && discardedAt != C.TIME_UNSET && positionUs >= discardedAt && positionUs - discardedAt < 150_000L) return
            discardedAt = positionUs
            // Forward buffering wins on high bitrate feeds. Respect the normal player budget.
            if (active && selected.isNotEmpty() && allocator.totalBytesAllocated < 32 * 1024 * 1024)
                child.discardBuffer(positionUs - 24_000_000L, true)
            else child.discardBuffer(positionUs, toKeyframe)
        }

        override fun getAdjustedSeekPositionUs(positionUs: Long, seekParameters: SeekParameters): Long {
            if (!active) return child.getAdjustedSeekPositionUs(positionUs, seekParameters)
            return availableUs()?.let { positionUs.coerceIn(it) } ?: positionUs
        }

        override fun seekToUs(positionUs: Long): Long {
            if (!active) return child.seekToUs(positionUs)
            discardedAt = C.TIME_UNSET
            val ram = boundsUs()
            val disk = relay?.cache?.windowUs()
            if ((ram == null || positionUs !in ram) && disk != null) {
                return child.seekToUs(positionUs.coerceIn(disk))
            }
            if (ram == null) return child.seekToUs(positionUs)
            val target = positionUs.coerceIn(ram)
            for (queue in tracks) queue.seekTo(target, true)
            return target
        }
    }
}
