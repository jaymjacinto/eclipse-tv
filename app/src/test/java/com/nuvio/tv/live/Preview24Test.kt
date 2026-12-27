package com.nuvio.tv.live

import com.nuvio.tv.livetv.sports.SportsImages
import com.nuvio.tv.livetv.sports.edgeScrollDistance
import org.junit.Assert.*
import org.junit.Test

class Preview24Test {
    @Test fun visibleGamesStayPutAndClippedOnesMoveOnlyByTheOverflow() {
        fun scroll(x: Float) = edgeScrollDistance(x, 226f, 884f, 6f, 6f)
        for (x in listOf(6f, 240f, 474f, 652f, 652.5f)) assertEquals(0f, scroll(x), 0f)
        assertEquals(56f, scroll(708f), 0f)
        assertEquals(-56f, scroll(-50f), 0f)
        for (x in -1200..1200 step 13) {
            val moved = x - scroll(x.toFloat())
            assertEquals(0f, scroll(moved), 0f)
            assertTrue(moved in 6f..652f)
        }
    }

    @Test fun restoreRowTitleAndKeepLastCardAboveFooter() {
        fun vertical(y: Float) = edgeScrollDistance(y, 94f, 260f, 33f, 6f)
        assertEquals(0f, vertical(33f), 0f)
        assertEquals(0f, vertical(160f), 0f)
        assertEquals(-13f, vertical(20f), 0f)
        assertEquals(8f, vertical(168f), 0f)
    }

    @Test fun tightAndOversizedViewportsSettleWithoutOscillation() {
        fun distance(y: Float, height: Float) = edgeScrollDistance(y, height, 90f, 33f, 6f)
        assertEquals(0f, distance(-20f, 140f), 0f)
        assertEquals(-10f, distance(-60f, 140f), 0f)
        assertEquals(20f, distance(20f, 140f), 0f)
        assertEquals(0f, distance(2f, 88f), 0f)
        assertEquals(0f, edgeScrollDistance(-99f, 226f, 0f, 6f, 6f), 0f)
    }

    @Test fun logoRequestsRoundUpByAtMostSevenPixels() {
        for (pixels in 1..512) {
            val decode = SportsImages.decodeSize(pixels)
            assertTrue(decode in pixels..pixels + 7)
            assertEquals(0, decode % 8)
        }
    }
}
