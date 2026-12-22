package com.nuvio.tv.ui.screens.ambient

import android.os.SystemClock
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AmbientIdleController {
    private val _lastInteractionAt = MutableStateFlow(SystemClock.uptimeMillis())
    val lastInteractionAt: StateFlow<Long> = _lastInteractionAt.asStateFlow()

    private val _isShowing = MutableStateFlow(false)
    val isShowing: StateFlow<Boolean> = _isShowing.asStateFlow()

    private var swallowedKeyCode: Int? = null

    fun onInteraction() {
        _lastInteractionAt.value = SystemClock.uptimeMillis()
    }

    // The guide and full-screen player can briefly overlap when switching surfaces.
    // Give each visible surface its own token. All calls run on the UI thread.
    private val liveSurfaces = mutableSetOf<Any>()

    internal fun setLivePlayback(token: Any, active: Boolean) {
        if (active) {
            if (liveSurfaces.add(token) && _isShowing.value) dismiss()
        } else if (liveSurfaces.remove(token) && liveSurfaces.isEmpty()) {
            // Give a viewer a fresh idle period after pausing or leaving Live TV.
            onInteraction()
        }
    }

    fun show() {
        if (liveSurfaces.isNotEmpty()) return
        _isShowing.value = true
    }

    fun dismiss() {
        _isShowing.value = false
        onInteraction()
    }

    fun consumeKeyEvent(event: KeyEvent): Boolean {
        onInteraction()
        val continuesSwallowedPress = event.keyCode == swallowedKeyCode &&
            (event.action == KeyEvent.ACTION_UP || event.repeatCount > 0)
        if (continuesSwallowedPress) {
            if (event.action == KeyEvent.ACTION_UP) swallowedKeyCode = null
            return true
        }
        swallowedKeyCode = null
        if (_isShowing.value && event.action == KeyEvent.ACTION_DOWN) {
            swallowedKeyCode = event.keyCode
            dismiss()
            return true
        }
        return false
    }
}
