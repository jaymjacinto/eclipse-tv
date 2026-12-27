package com.nuvio.tv.livetv.sports

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.nuvio.tv.ui.util.LocalFastHorizontalNavigationEnabled
import com.nuvio.tv.ui.util.scrollDpadFrames
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Only repeated presses in the same direction are paced. Taps and reversals stay immediate. */
internal class SportsRepeatGate {
    private var previous = 0
    private var acceptedAt = 0L

    fun skip(key: Int, repeat: Int, now: Long, fast: Boolean): Boolean {
        if (repeat == 0 || previous != key) {
            previous = key
            acceptedAt = now
            return false
        }
        if (now - acceptedAt < (if (fast) 48L else 80L)) return true
        acceptedAt = now
        return false
    }
}

/** A single held direction drives one drag. Only composed, playable rows register a landing. */
@Stable
internal class SportsNavigation(
    private val list: LazyListState,
    private val scope: CoroutineScope
) {
    private val targets = HashMap<Any, () -> Boolean>()
    private val gate = SportsRepeatGate()
    private var motion: Job? = null
    private var retry: Job? = null
    private var direction = 0
    private var lastInput = 0L
    var sliding by mutableStateOf(false)
        private set
    var column = 0

    @Composable
    fun Register(key: Any, focus: () -> Boolean) {
        val latest by rememberUpdatedState(focus)
        DisposableEffect(this, key) {
            targets[key] = { latest() }
            onDispose { targets.remove(key) }
        }
    }

    // Prefer the furthest fully visible playable row in the direction of travel.
    // In a small video layout only clipped rows may fit. Pick the most visible one.
    private fun land(sign: Int): Boolean {
        val info = list.layoutInfo
        val rows = info.visibleItemsInfo
        var best = 0
        var candidate: (() -> Boolean)? = null
        for (i in if (sign > 0) rows.indices.reversed() else rows.indices) {
            val item = rows[i]
            val request = targets[item.key] ?: continue
            val pixels = minOf(item.offset + item.size, info.viewportEndOffset) -
                maxOf(item.offset, info.viewportStartOffset)
            if (pixels > 0 && pixels == item.size && request()) return true
            if (pixels > best) {
                best = pixels
                candidate = request
            }
        }
        return candidate?.invoke() == true
    }

    fun cancel() {
        motion?.cancel()
        motion = null
        retry?.cancel()
        retry = null
        direction = 0
        sliding = false
    }

    private fun finish(onEmpty: suspend (Int) -> Unit) {
        val sign = direction
        cancel()
        if (sign == 0 || land(sign)) return
        // A nested LazyRow can attach one layout after its heading.
        retry = scope.launch {
            withFrameNanos { }
            if (land(sign)) return@launch
            onEmpty(sign)
            withFrameNanos { }
            land(sign)
        }
    }

    fun handle(
        event: KeyEvent, speed: Float, fast: Boolean, onEmpty: suspend (Int) -> Unit
    ): Boolean {
        val code = event.keyCode
        val sign = when (code) {
            KeyEvent.KEYCODE_DPAD_DOWN -> 1
            KeyEvent.KEYCODE_DPAD_UP -> -1
            else -> 0
        }
        if (event.action == KeyEvent.ACTION_UP) {
            if (sign != 0 && direction == sign) {
                finish(onEmpty)
                return true
            }
            return false
        }
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (sign == 0) {
            if (sliding) {
                // Never activate the game that was focused before the drag.
                finish(onEmpty)
                if (code in gameSelectKeys) return true
            }
            return (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) &&
                gate.skip(code, event.repeatCount, SystemClock.uptimeMillis(), fast)
        }
        if (event.repeatCount == 0 && !sliding) return false
        lastInput = SystemClock.uptimeMillis()
        if (direction == sign && motion?.isActive == true) return true
        if (if (sign > 0) !list.canScrollForward else !list.canScrollBackward) {
            if (!sliding) return false // focus can still step between visible games
            finish(onEmpty)
            return true
        }
        cancel()
        direction = sign
        sliding = true
        motion = scope.launch {
            try {
                list.scrollDpadFrames(sign * speed, priority = MutatePriority.UserInput) {
                    SystemClock.uptimeMillis() - lastInput >= 160L
                }
                finish(onEmpty)
            } finally {
                if (motion === coroutineContext[Job]) {
                    sliding = false
                    direction = 0
                    motion = null
                }
            }
        }
        return true
    }
}

@Composable
internal fun rememberSportsNavigation(list: LazyListState): SportsNavigation {
    val scope = rememberCoroutineScope()
    val nav = remember(list) { SportsNavigation(list, scope) }
    DisposableEffect(nav) { onDispose { nav.cancel() } }
    return nav
}

@Composable
internal fun Modifier.sportsNavigation(
    nav: SportsNavigation, rowHeight: Dp, onEmpty: suspend (Int) -> Unit = {}
): Modifier {
    val fast = LocalFastHorizontalNavigationEnabled.current
    // Normalize for Sports' compact rows. Fourteen rows/s on both pages.
    val speed = with(LocalDensity.current) { rowHeight.toPx() * 14f }
    val latestEmpty by rememberUpdatedState(onEmpty)
    return onFocusChanged { if (!it.hasFocus) nav.cancel() }
        .onPreviewKeyEvent { nav.handle(it.nativeKeyEvent, speed, fast, latestEmpty) }
}
