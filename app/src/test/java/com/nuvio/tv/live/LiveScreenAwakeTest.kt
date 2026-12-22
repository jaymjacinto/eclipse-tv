package com.nuvio.tv.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveScreenAwakeTest {
    @Test fun visiblePlaybackAndActiveBufferingStayAwake() {
        assertTrue(shouldKeepLiveScreenAwake(true, true, false, true, false, false))
        assertTrue(shouldKeepLiveScreenAwake(true, false, true, true, false, false))
    }

    @Test fun endedStoppedOrPausedPlayerAllowsSleep() {
        assertFalse(shouldKeepLiveScreenAwake(true, false, false, true, false, false))
        assertFalse(shouldKeepLiveScreenAwake(true, false, false, false, false, false))
        assertFalse(shouldKeepLiveScreenAwake(true, false, true, false, false, false))
    }

    @Test fun hiddenFailedOrSuppressedPlayerAllowsSleep() {
        for (buffering in listOf(true, false)) {
            assertFalse(shouldKeepLiveScreenAwake(false, !buffering, buffering, true, false, false))
            assertFalse(shouldKeepLiveScreenAwake(true, !buffering, buffering, true, false, true))
            assertFalse(shouldKeepLiveScreenAwake(true, !buffering, buffering, true, true, false))
        }
    }
}
