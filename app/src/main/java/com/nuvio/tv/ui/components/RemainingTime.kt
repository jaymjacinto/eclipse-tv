package com.nuvio.tv.ui.components

internal fun remainingTimeMs(duration: Long, position: Long, percent: Float?): Long? {
    if (duration <= 0L) return null
    val elapsed = when {
        position > 0 -> position.coerceAtMost(duration)
        percent != null && percent.isFinite() -> (duration * (percent.coerceIn(0f, 100f) / 100.0)).toLong()
        else -> 0L
    }
    return duration - elapsed
}
