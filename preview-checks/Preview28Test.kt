package com.nuvio.tv

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.nuvio.tv.livetv.model.CatchupInfo
import com.nuvio.tv.livetv.player.*
import com.nuvio.tv.livetv.sports.sportsCharcoal
import org.junit.Assert.*
import org.junit.Test

class Preview28Test {
    private val now = 1_800_000_000_000L
    private val shift = CatchupInfo("shift", null, 2)
    private val xc = CatchupInfo("xc", null, 1)

    @Test fun seekWithinTheLiveWindowAndStopAtItsEdges() {
        fun seek(position: Long, delta: Long) =
            liveSeek(position, delta, 90_000, 78_000, true, false, null, shift, now)
        assertEquals(LiveSeek.Position(68_000), seek(78_000, -SKIP_MS))
        assertEquals(LiveSeek.Position(78_000), seek(72_000, SKIP_MS))
        assertEquals(LiveSeek.AtLive, seek(78_000, SKIP_MS))
        assertEquals(LiveSeek.AtLive, seek(80_000, SKIP_MS))
        assertEquals(LiveSeek.Position(0), seek(4_000, -SKIP_MS))
        assertEquals(LiveSeek.AtStart, seek(0, -SKIP_MS))
    }

    @Test fun providerReplayMovesRelativeToTheClipAndCanReturnLive() {
        fun seek(start: Long?, delta: Long, elapsed: Long = 0) =
            liveSeek(elapsed, delta, -1, null, false, start != null, start, shift, now)
        assertEquals(LiveSeek.Replay(now - SKIP_MS), seek(null, -SKIP_MS, 91_000))
        assertEquals(LiveSeek.Replay(now - 37_000), seek(now - 30_000, -SKIP_MS, 3_000))
        assertEquals(LiveSeek.Replay(now - 17_000), seek(now - 30_000, SKIP_MS, 3_000))
        assertEquals(LiveSeek.GoLive, seek(now - 10_000, SKIP_MS))
        assertEquals(LiveSeek.AtStart, seek(now - 2 * 86_400_000L, -SKIP_MS))
        assertEquals(LiveSeek.AtLive, seek(null, SKIP_MS))
    }

    @Test fun minuteOnlyProvidersHaveDistinctSkipTargets() {
        assertEquals(MINUTE_MS, xc.replayStepMs())
        assertEquals(SKIP_MS, shift.replayStepMs())
        assertEquals(LiveSeek.Replay(now - MINUTE_MS),
            liveSeek(0, -MINUTE_MS, -1, null, false, false, null, xc, now + 21_000))
        assertEquals(LiveSeek.GoLive,
            liveSeek(0, MINUTE_MS, -1, null, false, true, now - MINUTE_MS, xc, now + 21_000))
    }

    @Test fun unseekableFeedsAndPastShowsNeverRequestAnUnrelatedProgram() {
        assertEquals(LiveSeek.Unavailable, liveSeek(0, -SKIP_MS, -1, null, false, false, null, null, now))
        assertEquals(LiveSeek.Unavailable, liveSeek(0, -SKIP_MS, -1, null, false, true, null, xc, now))
        assertEquals(LiveSeek.Position(59_999), liveSeek(55_000, 30_000, 60_000, null, true, true, null, xc, now))
        assertEquals(LiveSeek.Position(85_000), liveSeek(55_000, 30_000, -1, null, true, true, null, xc, now))
    }

    @Test fun charcoalIsOpaqueAndFollowsTheProfileAtEveryStop() {
        val warm = sportsCharcoal(Color(0xffffd279))
        val cool = sportsCharcoal(Color(0xff8cd6ff))
        assertEquals(3, warm.size)
        warm.zip(cool).forEach { (gold, ice) ->
            assertTrue(gold.red > gold.blue && ice.blue > ice.red)
            assertNotEquals(gold, ice)
            for (c in listOf(gold, ice)) {
                assertEquals(1f, c.alpha, 0f)
                assertTrue(c.luminance() < .06f)
                assertTrue(maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue) < .06f)
            }
        }
    }
}
