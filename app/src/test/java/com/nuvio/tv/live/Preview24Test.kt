package com.nuvio.tv.live

import com.nuvio.tv.livetv.sports.SportsImages
import com.nuvio.tv.livetv.sports.pinnedScrollDistance
import org.junit.Assert.*
import org.junit.Test

class Preview24Test {
    // Preview 31: Sports rows rest at their leading edge, the way Home's do.
    @Test fun focusedGameSettlesAtTheLeadingEdge() {
        fun scroll(x: Float) = pinnedScrollDistance(x, 226f, 884f, 6f)
        assertEquals(0f, scroll(6f), 0f)
        assertEquals(0f, scroll(6.5f), 0f)
        for (x in -1200..1200 step 13) {
            val moved = x - scroll(x.toFloat())
            assertEquals(6f, moved, 1f)
            assertEquals(0f, scroll(moved), 0f)
        }
    }

    @Test fun rowTitleStaysAboveItsGames() {
        fun vertical(y: Float) = pinnedScrollDistance(y, 94f, 260f, 33f)
        assertEquals(0f, vertical(33f), 0f)
        assertEquals(127f, vertical(160f), 0f)
        assertEquals(-13f, vertical(20f), 0f)
    }

    @Test fun tightAndOversizedViewportsSettleWithoutOscillation() {
        for (height in listOf(88f, 140f)) for (y in -200..200 step 7) {
            val moved = y - pinnedScrollDistance(y.toFloat(), height, 90f, 33f)
            assertEquals(0f, pinnedScrollDistance(moved, height, 90f, 33f), 0f)
        }
        assertEquals(0f, pinnedScrollDistance(-99f, 226f, 0f, 6f), 0f)
    }

    @Test fun logoRequestsRoundUpByAtMostSevenPixels() {
        for (pixels in 1..512) {
            val decode = SportsImages.decodeSize(pixels)
            assertTrue(decode in pixels..pixels + 7)
            assertEquals(0, decode % 8)
        }
    }
}
