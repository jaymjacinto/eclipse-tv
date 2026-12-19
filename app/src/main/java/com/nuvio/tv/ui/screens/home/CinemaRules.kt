package com.nuvio.tv.ui.screens.home

internal fun cinemaDelay(choice: Int): Long = when (choice) {
    1 -> 10000L
    2 -> 20000L
    3 -> 30000L
    else -> 0L
}

internal fun cinemaReady(delayMs: Long, elapsed: Long, active: Boolean) =
    active && delayMs > 0 && elapsed >= delayMs

internal fun transitionTime(ms: Int, speed: Int) = when(speed) {
    0 -> 0
    1 -> ms / 2
    else -> ms
}

internal fun restoreCard(ids: List<String>, saved: String?) = ids.indexOf(saved).coerceAtLeast(0)

internal fun quickStep(index: Int, direction: Int, count: Int): Int {
    require(count > 0)
    return (index.coerceIn(0, count - 1) + direction.coerceIn(-1, 1) + count) % count
}

// Wait out D-pad repeats, but avoid penalizing a single deliberate step.
internal fun heroSettleMs(previous: Long, now: Long): Long =
    if (previous > 0 && now - previous in 0..179) 260L else 145L

internal fun artworkKey(url: String, width: Int, height: Int, revision: Int = 0) =
    "${url}_${width}x${height}_v$revision"

internal fun nextArtworkIndex(first: Int, last: Int, previousFirst: Int, count: Int): Int? {
    if (first < 0 || last < first) return null
    val next = if (first < previousFirst) first - 1 else last + 1
    return next.takeIf { it in 0 until count }
}
