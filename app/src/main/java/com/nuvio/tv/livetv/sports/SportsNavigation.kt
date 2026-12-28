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
import com.nuvio.tv.ui.components.NuvioScrollDefaults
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

/** How far a row is from where a single press would leave it: the top, or Home's 42% line. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun restingDistance(pinned: Boolean, offset: Float, size: Float, viewport: Float): Float =
    if (pinned) offset else NuvioScrollDefaults.smoothScrollSpec.calculateScrollDistance(offset, size, viewport)

/** A single held direction drives one drag. Only composed, playable rows register a landing. */
@Stable
internal class SportsNavigation(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    private val pinned: Boolean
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

    // Land on the row nearest its resting place, ahead of it in the direction of travel, so the
    // final glide carries on instead of reversing. At either end that is the outermost row.
    private fun land(sign: Int): Boolean {
        val info = list.layoutInfo
        val viewport = info.viewportEndOffset - info.viewportStartOffset
        val atEnd = if (sign > 0) !list.canScrollForward else !list.canScrollBackward
        val rows = info.visibleItemsInfo.filter {
            targets.containsKey(it.key) && it.offset + it.size > info.viewportStartOffset && it.offset < info.viewportEndOffset
        }
        fun away(offset: Int, size: Int) = sign * restingDistance(
            pinned, (offset - info.viewportStartOffset).toFloat(), size.toFloat(), viewport.toFloat())
        val ordered = if (atEnd) (if (sign > 0) rows.asReversed() else rows)
            else rows.sortedBy { away(it.offset, it.size).let { d -> if (d >= -1f) d else viewport - d } }
        return ordered.any { targets[it.key]?.invoke() == true }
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
internal fun rememberSportsNavigation(list: LazyListState, pinned: Boolean = false): SportsNavigation {
    val scope = rememberCoroutineScope()
    val nav = remember(list, pinned) { SportsNavigation(list, scope, pinned) }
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
