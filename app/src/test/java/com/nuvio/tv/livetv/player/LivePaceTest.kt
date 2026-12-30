package com.nuvio.tv.livetv.player

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LivePaceTest {
    @After fun reset() { LivePriority.playing = false }

    /** Milliseconds rested while a guide needs [work] ms of downloading. */
    private fun rested(work: Long): Long {
        val pace = LivePriority.Pace()
        var now = 1_000L
        var rest = 0L
        for (i in 0 until work / 10) { now += 10; pace.step(now) { now += it; rest += it } }
        return rest
    }

    @Test fun aGuideRunsAtFullSpeedWhenNothingPlays() = assertEquals(0L, rested(20_000))

    @Test fun aGuideLeavesMostOfTheLineToAPlayingChannel() {
        LivePriority.playing = true
        val rest = rested(20_000)
        assertTrue("$rest", rest in 30_000L..40_000L)
    }

    @Test fun aHugeGuideStillFinishesInTime() {
        LivePriority.playing = true
        assertTrue(rested(15 * 60_000L) <= LivePriority.REST_MOST_MS + 400)
    }

    @Test fun theRefillGrowsWithEachStop() =
        assertEquals(listOf(4_500L, 6_500L, 8_000L, 8_000L), (1..4).map(LiveCushion::refillMs))
}
