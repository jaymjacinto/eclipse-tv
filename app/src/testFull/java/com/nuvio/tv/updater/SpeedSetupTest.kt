package com.nuvio.tv.updater

import com.nuvio.tv.updater.ui.SpeedState
import com.nuvio.tv.updater.ui.canCompileNow
import com.nuvio.tv.updater.ui.speedSubtitle
import org.junit.Assert.*
import org.junit.Test

class SpeedSetupTest {
    @Test fun onlyOfferedWhereAnInstallCanCarryAProfile() {
        assertFalse(canCompileNow(27, 0))
        assertTrue(canCompileNow(28, 0))
        assertFalse(canCompileNow(34, 2))
    }

    @Test fun eachStateSaysSomethingDifferent() {
        assertEquals(3, SpeedState.entries.map { speedSubtitle(it, false) }.toSet().size)
        assertTrue(speedSubtitle(SpeedState.NEEDED, true).startsWith("Preparing"))
    }
}
