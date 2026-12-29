package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.updater.UpdateChannel
import com.nuvio.tv.updater.VersionUtils
import com.nuvio.tv.updater.validRelease
import org.junit.Assert.*
import org.junit.Test

class PlaybackPresentationTest {
    @Test fun missingPostersHaveNoSlot() {
        listOf(null, "", "   ", "null", " NULL ").forEach { assertNull(playbackPosterUrl(it)) }
    }

    @Test fun posterPreservesSignedQueryAndPath() {
        val url = "https://example.org/p%20a.jpg?x=1&y=%2F"
        assertEquals(url, playbackPosterUrl("  $url "))
    }

    @Test fun episodeStillIsNeverTheLaunchPoster() {
        assertNull(launchPoster("https://example.org/still.jpg", "series", 1))
        assertNull(launchPoster("https://example.org/still.jpg", "TV", null))
        assertNull(launchPoster("https://example.org/still.jpg", "anime", 1))
        assertEquals("https://example.org/film.jpg", launchPoster("https://example.org/film.jpg", "movie", null))
        assertEquals("https://example.org/file.jpg", launchPoster("https://example.org/file.jpg", "cloud", 1))
    }

    @Test fun clockRespectsSpeedAndMinuteBoundaries() {
        assertEquals(2L, playbackEndMinute(60_000, 10_000, 130_000, 2f))
        assertEquals(5L, playbackEndMinute(60_000, 10_000, 130_000, .5f))
        assertEquals(1L, playbackEndMinute(59_999, 9_999, 10_000, 1f))
        assertEquals(0L, playbackEndMinute(59_998, 9_999, 10_000, 1f))
    }

    @Test fun clockHandlesUnsetDurationAndStreamTransitions() {
        assertEquals(3L, playbackEndMinute(180_000, 5, Long.MIN_VALUE, 1f))
        assertEquals(3L, playbackEndMinute(180_000, 125_000, 60_000, 1f))
        assertEquals(4L, playbackEndMinute(180_000, Long.MIN_VALUE, 60_000, Float.NaN))
        assertEquals(4L, playbackEndMinute(180_000, 0, 60_000, 0f))
        assertEquals(Long.MAX_VALUE / 60_000L, playbackEndMinute(180_000, 0, Long.MAX_VALUE, .5f))
    }

    @Test fun seekIconsMatchShortStep() {
        assertEquals(10_000L, PlayerScrubRates.STEP_SHORT_MS)
        assertEquals(-10_000L, PlayerScrubRates.deltaMsForKeyRepeat(0, false))
        assertEquals(10_000L, PlayerScrubRates.deltaMsForKeyRepeat(0, true))
    }

    @Test fun betaHasSeparateFeedAndUpgradePath() {
        val version = "1.3.1-beta.1"
        val hash = "a".repeat(64)
        assertTrue(validRelease(version, 1157, 160_000_000, hash, UpdateChannel.BETA))
        assertFalse(validRelease(version, 1157, 160_000_000, hash, UpdateChannel.STABLE))
        assertEquals(UpdateChannel.BETA, UpdateChannel.defaultForVersion(version))
        assertTrue(VersionUtils.isRemoteNewer(version, "1.3.0"))
        assertTrue(VersionUtils.isRemoteNewer("1.3.1", version))
        assertFalse(VersionUtils.isRemoteNewer(version, "1.3.1"))
    }
}
