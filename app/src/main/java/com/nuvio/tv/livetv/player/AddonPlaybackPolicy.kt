package com.nuvio.tv.livetv.player

/** Session rules for live add-ons. All durations use the player's monotonic clock. */
internal object AddonPlaybackPolicy {
    fun keepTune(sameRequest: Boolean, failed: Boolean, resolving: Boolean,
                 buffering: Boolean, playing: Boolean, ready: Boolean): Boolean =
        sameRequest && !failed && (resolving || buffering || playing || ready)

    // Only shorten the first start for segmented video. A live TS socket can be
    // paced at exactly real time, so it still needs its original head start.
    fun fastStart(segmented: Boolean, rebuffering: Boolean, bufferedUs: Long): Boolean =
        segmented && !rebuffering && bufferedUs >= 850_000L

    fun lowerRate(current: Int, ceiling: Int, floor: Int, rates: List<Int>): Int? =
        rates.filter { it > 0 && it >= floor && it < minOf(current,ceiling) }.maxOrNull()

    fun retryWait(attempt: Int, backup: Boolean, usual: Long): Long =
        if (backup && attempt == 1) 180L else usual
}

internal class AddonBufferWatch(
    private val startedAt: Long,
    initialBufferMs: Long,
    private val backup: Boolean,
    private val repeated: Boolean
) {
    private var best = initialBufferMs.coerceAtLeast(0)
    private var progressAt = startedAt

    /** Allow a slow but growing buffer to finish, up to a hard ceiling. */
    fun stalled(now: Long, bufferMs: Long): Boolean {
        if (bufferMs >= best + 200L) {
            best = bufferMs
            progressAt = now
        }
        val limit = when {
            backup && repeated -> 4_000L
            backup -> 8_000L
            else -> 14_000L
        }
        return now - progressAt >= limit || now - startedAt >= 25_000L
    }
}
