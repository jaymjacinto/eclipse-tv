package com.nuvio.tv.livetv.player

import com.nuvio.tv.livetv.data.CatchupUrlBuilder
import com.nuvio.tv.livetv.model.CatchupInfo

internal const val SKIP_MS = 10_000L
internal const val MINUTE_MS = 60_000L

// Xtream URLs carry a minute timestamp. A ten-second step could request the same URL.
internal fun CatchupInfo?.replayStepMs(): Long =
    if (this?.type == "xc" || this?.type == "xtream") MINUTE_MS else SKIP_MS

internal sealed interface LiveSeek {
    data class Position(val ms: Long) : LiveSeek
    data class Replay(val startUtcMs: Long) : LiveSeek
    data object GoLive : LiveSeek
    data object AtLive : LiveSeek
    data object AtStart : LiveSeek
    data object Unavailable : LiveSeek
}

/** Media3 positions are relative to a moving window. Only provider replay uses UTC. */
internal fun liveSeek(
    positionMs: Long, deltaMs: Long, durationMs: Long, liveEdgeMs: Long?,
    seekable: Boolean, archive: Boolean, replayStartMs: Long?, catchup: CatchupInfo?, nowMs: Long
): LiveSeek {
    val target = positionMs + deltaMs
    val forward = deltaMs > 0
    val inReplay = replayStartMs != null
    if (inReplay && forward && (replayStartMs + target >= nowMs - 1_000L ||
            (durationMs > 0 && target >= durationMs))) return LiveSeek.GoLive

    // Inside a player window, seeking costs no channel change or new provider request.
    if (seekable && !(inReplay && target < 0)) {
        if (!forward && positionMs <= 0) return LiveSeek.AtStart
        val end = liveEdgeMs ?: durationMs.takeIf { it > 0 }?.minus(1)
        if (forward && end != null && positionMs >= end) {
            return if (archive) LiveSeek.Unavailable else LiveSeek.AtLive
        }
        val bounded = if (forward && end != null) minOf(target, end) else target
        return LiveSeek.Position(bounded.coerceAtLeast(0))
    }

    // A past programme opened from the guide has its own time origin. Never jump
    // from it into the current programme by guessing a wall-clock position.
    if (archive && !inReplay) return LiveSeek.Unavailable
    if (!inReplay && forward) return LiveSeek.AtLive
    if (catchup == null) return LiveSeek.Unavailable
    val utc = if (inReplay) replayStartMs + target else nowMs + deltaMs
    val precision = if (catchup.replayStepMs() == MINUTE_MS) MINUTE_MS else 1_000L
    val start = utc - utc % precision
    if (forward && start >= nowMs - precision) return LiveSeek.GoLive
    if (!CatchupUrlBuilder.isAvailable(catchup, start, nowMs)) return LiveSeek.AtStart
    return LiveSeek.Replay(start)
}

internal fun localSeek(positionMs: Long, deltaMs: Long, window: LongRange?): LiveSeek {
    if (window == null || window.isEmpty()) return LiveSeek.Unavailable
    if (deltaMs < 0 && positionMs <= window.first + 100) return LiveSeek.AtStart
    if (deltaMs > 0 && positionMs >= window.last - 100) return LiveSeek.AtLive
    return LiveSeek.Position((positionMs + deltaMs).coerceIn(window))
}

/** All three positions use the same clock. Local sessions use media time, catch-up uses UTC. */
internal data class ReplayRange(
    val start: Long, val position: Long, val end: Long,
    val session: Boolean = false, val archive: Boolean = false
) {
    fun target(delta: Long) = (position + delta).coerceIn(start, end)
}
