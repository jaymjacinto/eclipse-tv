package com.nuvio.tv.ui.screens.home

import org.junit.Assert.*
import org.junit.Test

class HomeRevealTest {
    @Test fun onlyRenderableLayoutsMaySkipTheStartupWait() {
        assertFalse(canRevealHome(false, true, true, true, true, true))
        assertFalse(canRevealHome(true, false, true, true, true, true))
        assertFalse(canRevealHome(true, true, false, false, false, false))
    }

    @Test fun anyUsefulSectionCanBeShownBeforeOtherRequestsComplete() {
        assertTrue(canRevealHome(true, true, true, false, false, false))
        assertTrue(canRevealHome(true, true, false, true, false, false))
        assertTrue(canRevealHome(true, true, false, false, true, false))
        assertTrue(canRevealHome(true, true, false, false, false, true))
    }

    @Test fun navigationHonorsMotionPreferences() {
        assertEquals(0, transitionTime(150, 0))
        assertEquals(75, transitionTime(150, 1))
        assertEquals(150, transitionTime(150, 2))
    }
}
