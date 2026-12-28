package com.nuvio.tv.ui.components

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The clock of the opening animation. It plays once for each launch, on top of whatever is loading.
 * It always plays to the end at its own pace, even over an app that is ready. Only a new press of a
 * navigation key skips it.
 */
class StartupOpening(allowed: Boolean) {
    var running by mutableStateOf(allowed)
        private set
    var time by mutableFloatStateOf(0f)
        private set
    private var swallowed = 0

    fun advance(seconds: Float) {
        if (!running) return
        time = minOf(LENGTH, time + seconds)
        if (time >= LENGTH) running = false
    }

    fun skip() {
        time = LENGTH
        running = false
    }

    /** Takes the key that skips the opening, up to its release, so it can't press something hidden behind. */
    fun consumeKey(event: KeyEvent, covering: Boolean): Boolean {
        val key = event.keyCode
        if (key == swallowed) {
            if (event.action == KeyEvent.ACTION_UP) {
                swallowed = 0
                return true
            }
            if (event.repeatCount > 0) return true
            swallowed = 0
        }
        if (!covering || !running || event.action != KeyEvent.ACTION_DOWN) return false
        if (key !in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER && key != KeyEvent.KEYCODE_ENTER) return false
        // Still held from the launcher. It opened the app, so it isn't a request to skip.
        if (event.repeatCount > 0) return true
        swallowed = key
        skip()
        return true
    }

    companion object {
        const val LENGTH = 2.5f
    }
}
