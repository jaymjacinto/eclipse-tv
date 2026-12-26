package com.nuvio.tv.livetv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuideNavigationTest {
    private val now = 11 * 3600000L + 18 * 60000L
    private val halfHour = 1800000L

    @Test fun leftAtLiveOpensCategoriesEvenWithCatchup() {
        assertNull(previousGuideTime(now - 7200000L, now))
        assertNull(previousGuideTime(now, now))
    }

    @Test fun emptySlotAtLiveAndOlderSlotsExit() {
        val emptyStart = now - now % halfHour
        assertNull(previousGuideTime(emptyStart, now))
        assertNull(previousGuideTime(emptyStart - 4 * halfHour, now))
    }

    @Test fun futureLeftStepsBackOneBlockThenExitsAtLive() {
        val upcoming = now - now % halfHour + halfHour
        assertEquals(upcoming - 1, previousGuideTime(upcoming, now))
        assertEquals(now, previousGuideTime(now + 1, now))
        assertNull(previousGuideTime(upcoming - halfHour, now))
    }

    @Test fun explicitRewindHonorsArchiveLimit() {
        val floor = now - 6 * halfHour
        assertEquals(now - 1, previousGuideTime(now, now, floor))
        assertEquals(floor, previousGuideTime(floor + 1, now, floor))
        assertNull(previousGuideTime(floor, now, floor))
        assertNull(previousGuideTime(now, now, now))
    }
}
