package com.nuvio.tv.ui.screens.player

import android.view.KeyEvent

/** A press the player acted on at key down. The rest of it, repeats and release, belongs to no one else. */
internal class HandledPress {
    private var code: Int? = null

    fun claim(event: KeyEvent) {
        code = event.keyCode
    }

    fun owns(event: KeyEvent): Boolean {
        if (event.keyCode != code) return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            // The earlier release never arrived, for example because another window took it.
            code = null
            return false
        }
        if (event.action == KeyEvent.ACTION_UP) code = null
        return true
    }
}
