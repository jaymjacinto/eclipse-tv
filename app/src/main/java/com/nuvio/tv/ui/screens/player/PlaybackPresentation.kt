package com.nuvio.tv.ui.screens.player

internal fun playbackPosterUrl(source: String?): String? =
    source?.trim()?.takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }

internal fun isEpisode(type: String?, season: Int?): Boolean =
    !type.equals("cloud", ignoreCase = true) && (season != null || type?.lowercase() in listOf("series", "tv"))

internal fun launchPoster(poster: String?, type: String?, season: Int?): String? =
    poster.takeUnless { isEpisode(type, season) }

// Both clock locations use the same estimate and format only when its minute changes.
internal fun playbackEndMinute(now: Long, position: Long, duration: Long, speed: Float): Long {
    val rate = speed.takeIf { it.isFinite() && it > 0f } ?: 1f
    val remaining = (duration.coerceAtLeast(0L) - position.coerceAtLeast(0L)).coerceAtLeast(0L)
    val elapsed = kotlin.math.ceil(remaining.toDouble() / rate).toLong()
    return (now + elapsed.coerceAtMost(Long.MAX_VALUE - now.coerceAtLeast(0L))) / 60_000L
}
