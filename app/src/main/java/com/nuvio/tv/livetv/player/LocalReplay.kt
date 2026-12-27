package com.nuvio.tv.livetv.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.*
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator
import androidx.media3.extractor.*
import androidx.media3.extractor.ts.TsExtractor

/**
 * A progressive live TS has no byte-range seek. Media3 would reopen the socket at zero
 * even for samples it still holds. Keep a short tail of the original encoded queues and
 * move their read cursors together on the playback thread. No copy, disk or second tune.
 * Scoped to one media source. Native windows, guide archives and tiles bypass this.
 */
@OptIn(UnstableApi::class)
internal class LocalReplay(private val defaults: ExtractorsFactory = DefaultExtractorsFactory()) :
    ExtractorsFactory by defaults {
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
                    val queues = linkedSetOf<SampleQueue>()
                    super.init(object : ExtractorOutput by output {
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
            active = tracks.isNotEmpty() && info.isLive && !info.isPlaceholder && !info.isSeekable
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

    fun windowMs(): LongRange? = boundsUs()?.let {
        // Leave decoder headroom at the leading edge to avoid a rebuffer on +10.
        val start = (it.first + 999) / 1000
        start..maxOf(start, it.last / 1000 - 1_500)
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

        override fun discardBuffer(positionUs: Long, toKeyframe: Boolean) {
            // Forward buffering wins on high bitrate feeds. Respect the normal player budget.
            if (active && selected.isNotEmpty() && allocator.totalBytesAllocated < 32 * 1024 * 1024)
                child.discardBuffer(positionUs - 24_000_000L, true)
            else child.discardBuffer(positionUs, toKeyframe)
        }

        override fun getAdjustedSeekPositionUs(positionUs: Long, seekParameters: SeekParameters): Long {
            if (!active) return child.getAdjustedSeekPositionUs(positionUs, seekParameters)
            return boundsUs()?.let { positionUs.coerceIn(it) } ?: positionUs
        }

        override fun seekToUs(positionUs: Long): Long {
            if (!active) return child.seekToUs(positionUs)
            val window = boundsUs() ?: return child.seekToUs(positionUs)
            val target = positionUs.coerceIn(window)
            for (queue in tracks) queue.seekTo(target, true)
            return target
        }
    }
}
