package com.nuvio.tv

import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import com.nuvio.tv.livetv.sports.SportsRepeatGate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Navigation27Test {
    @Test fun tapsAndDirectionChangesRemainImmediateDuringHolds() {
        val gate = SportsRepeatGate()
        assertFalse(gate.skip(KEYCODE_DPAD_RIGHT, 0, 0, false))
        assertTrue(gate.skip(KEYCODE_DPAD_RIGHT, 1, 40, false))
        assertTrue(gate.skip(KEYCODE_DPAD_RIGHT, 2, 79, false))
        assertFalse(gate.skip(KEYCODE_DPAD_RIGHT, 3, 80, false))
        assertFalse(gate.skip(KEYCODE_DPAD_LEFT, 4, 81, false))
        assertFalse(gate.skip(KEYCODE_DPAD_LEFT, 0, 82, false))
        assertTrue(gate.skip(KEYCODE_DPAD_LEFT, 1, 129, true))
        assertFalse(gate.skip(KEYCODE_DPAD_LEFT, 2, 130, true))
    }
}
