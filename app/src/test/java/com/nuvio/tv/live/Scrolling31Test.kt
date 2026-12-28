package com.nuvio.tv.live

import com.nuvio.tv.livetv.sports.restingDistance
import com.nuvio.tv.livetv.ui.GlideSpring
import com.nuvio.tv.livetv.ui.guideHoldTop
import com.nuvio.tv.ui.util.holdScrollLanded
import com.nuvio.tv.ui.util.holdScrollSpeed
import org.junit.Assert.*
import org.junit.Test

class Scrolling31Test {
    @Test fun heldRowsNeverRunFasterThanHomeOrCrawl() {
        assertEquals(1862f, holdScrollSpeed(133f, 1f), .5f)
        assertEquals(6400f, holdScrollSpeed(900f, 2f), 0f)
        assertEquals(640f, holdScrollSpeed(20f, 1f), 0f)
    }

    @Test fun landingContinuesInTheDirectionOfTravel() {
        // A 500 px viewport rests at 210.
        assertFalse(holdScrollLanded(1, 0f, 100f, 0f, 500f))
        assertTrue(holdScrollLanded(1, 200f, 300f, 0f, 500f))
        assertFalse(holdScrollLanded(-1, 300f, 400f, 0f, 500f))
        assertTrue(holdScrollLanded(-1, 100f, 200f, 0f, 500f))
    }

    @Test fun sportsRestingPlaces() {
        assertEquals(40f, restingDistance(true, 40f, 133f, 260f), 0f)
        assertEquals(0f, restingDistance(false, 160f, 100f, 500f), 0f)
    }

    @Test fun guideKeepsMovingWhenTheDestinationMoves() {
        val spring = GlideSpring()
        var position = 0f
        val moves = ArrayList<Float>()
        // Twenty held steps of one 50 px row, four frames apart.
        for (frame in 0 until 80) {
            val target = (frame / 4 + 1) * 50f
            spring.step(target - position, 1 / 60f).also { moves += it; position += it }
        }
        // Past the start, no frame stalls or lurches.
        val steady = moves.drop(30)
        assertTrue("$steady", steady.all { it in 10f..15f })
        repeat(90) { position += spring.step(1000f - position, 1 / 60f) }
        assertEquals(1000f, position, .5f)
    }

    @Test fun guideSpringNeverOvershootsAndIgnoresFrameLength() {
        fun run(fps: Int): Float {
            val spring = GlideSpring()
            var at = 0f
            repeat(fps / 4) { at += spring.step(100f - at, 1f / fps); assertTrue(at <= 100f) }
            return at
        }
        assertEquals(run(120), run(24), .1f)
    }

    @Test fun heldGuideRowRestsAwayFromBothEdges() {
        assertEquals(0, guideHoldTop(7, 1))
        assertEquals(18, guideHoldTop(7, 20))
    }
}
