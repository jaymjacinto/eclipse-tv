package com.nuvio.tv.ui.util

import android.graphics.Rect
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import com.nuvio.tv.ui.theme.NuvioFocus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Rows a held key passes each second. Matches the pace of the Sports pages. */
private const val HOLD_ROWS_PER_SEC = 14f

/** Home's drag speed. Tall poster rows never go faster than Home does. */
private const val HOLD_MAX_DP_PER_SEC = 3200f
private const val HOLD_MIN_DP_PER_SEC = 640f
private const val HOLD_END_TIMEOUT_MS = 160L

/** Enough to cross a screen of compact rows after the drag stops. */
private const val MAX_LANDING_STEPS = 16

internal fun holdScrollSpeed(rowPitchPx: Float, density: Float): Float =
    (rowPitchPx * HOLD_ROWS_PER_SEC).coerceIn(HOLD_MIN_DP_PER_SEC * density, HOLD_MAX_DP_PER_SEC * density)

/** True once a card has reached the resting line, seen in the direction of travel. */
internal fun holdScrollLanded(sign: Int, top: Float, bottom: Float, viewTop: Float, viewBottom: Float): Boolean {
    val line = viewTop + (viewBottom - viewTop) * NuvioFocus.tokens.scrollViewportTarget
    val center = (top + bottom) / 2f
    // The focused card can still be off screen, on the side the list came from.
    return if (sign > 0) center >= line && bottom > viewTop else center <= line && top < viewBottom
}

@OptIn(ExperimentalFoundationApi::class)
@Suppress("DEPRECATION")
private class HoldScroll(private val list: ScrollableState, private val scope: CoroutineScope) {
    lateinit var view: View
    lateinit var focus: FocusManager
    lateinit var spec: BringIntoViewSpec
    var density = 1f
    var coordinates: LayoutCoordinates? = null
    var hasFocus = false
    var landing = false
        private set
    private var motion: Job? = null
    private var direction = 0
    private var lastInput = 0L
    private var column = 0
    // A list that has reached its end keeps the key until release. Holding Up must not
    // run on into the tabs above.
    private var heldKey = 0

    private fun rowPitch(): Float = when (list) {
        is LazyListState -> list.layoutInfo.run {
            if (visibleItemsInfo.isEmpty()) 0f
            else visibleItemsInfo.sumOf { it.size }.toFloat() / visibleItemsInfo.size + mainAxisItemSpacing
        }
        is LazyGridState -> list.layoutInfo.run {
            val rows = visibleItemsInfo.distinctBy { it.row }
            if (rows.isEmpty()) 0f else rows.sumOf { it.size.height }.toFloat() / rows.size + mainAxisItemSpacing
        }
        else -> 0f
    }

    private fun focused(): Rect? = Rect().also { view.getFocusedRect(it) }.takeUnless { it.isEmpty }

    /** The grid column under the focused card, read before it scrolls away. */
    private fun focusedColumn(): Int {
        val grid = list as? LazyGridState ?: return 0
        val left = (focused() ?: return 0).exactCenterX() - (coordinates?.takeIf { it.isAttached }?.boundsInRoot()?.left ?: 0f)
        return grid.layoutInfo.visibleItemsInfo
            .firstOrNull { left >= it.offset.x && left < it.offset.x + it.size.width }?.column ?: 0
    }

    // A screen that pads its end so the last row can rest near the top must not scroll on into
    // that empty space.
    private fun pastLastRow(): Boolean {
        val info = (list as? LazyListState)?.layoutInfo ?: return false
        val height = info.viewportEndOffset - info.viewportStartOffset
        if (info.afterContentPadding < height * .3f) return false
        val last = info.visibleItemsInfo.lastOrNull() ?: return false
        return last.index == info.totalItemsCount - 1 &&
            spec.calculateScrollDistance((last.offset - info.viewportStartOffset).toFloat(), last.size.toFloat(), height.toFloat()) <= 0f
    }

    /** One last glide to where a single press would leave this row. */
    private fun settle(sign: Int) {
        scope.launch {
            // The walk asked for every row it crossed to be shown. Let those requests start, then
            // replace them, or the list may rest on one of them. The next press replaces this.
            withFrameNanos { }
            val bounds = coordinates?.takeIf { it.isAttached }?.boundsInRoot() ?: return@launch
            val at = focused()?.takeIf { hasFocus && direction == 0 } ?: return@launch
            val distance = spec.calculateScrollDistance(at.top - bounds.top, at.height().toFloat(), bounds.height)
            // The drag can pass the last row's resting place by one frame. Leave it there.
            val back = distance * sign < 0f && sign > 0 && pastLastRow()
            list.animateScrollBy(if (back) 0f else distance, spec.scrollAnimationSpec)
        }
    }

    fun cancel() {
        motion?.cancel()
        motion = null
        direction = 0
    }

    // Focus stayed on the card where the hold began. Walk it to the resting line, so the
    // last glide continues the same way instead of pulling the list back.
    private fun land(sign: Int): Boolean {
        val bounds = coordinates?.takeIf { it.isAttached }?.boundsInRoot() ?: return true
        val step = if (sign > 0) FocusDirection.Down else FocusDirection.Up
        val atEnd = if (sign > 0) !list.canScrollForward || pastLastRow() else !list.canScrollBackward
        var moved = false
        var aligned = list !is LazyGridState
        landing = true
        try {
            repeat(MAX_LANDING_STEPS) {
                val at = focused() ?: return moved
                val visible = at.bottom > bounds.top && at.top < bounds.bottom
                if (visible && !aligned) {
                    // A card kept alive off screen has no column of its own.
                    aligned = true
                    if (moved) repeat(column) { if (focusedColumn() < column) focus.moveFocus(FocusDirection.Right) }
                }
                if (visible && !atEnd && holdScrollLanded(sign, at.top.toFloat(), at.bottom.toFloat(), bounds.top, bounds.bottom)) return true
                if (!focus.moveFocus(step)) return moved || visible
                moved = true
            }
        } finally {
            landing = false
        }
        return true
    }

    private fun finish() {
        val sign = direction
        cancel()
        if (sign == 0 || !hasFocus) return
        if (land(sign)) {
            settle(sign)
            return
        }
        // The next row can attach one layout later.
        scope.launch {
            withFrameNanos { }
            if (hasFocus && direction == 0 && land(sign)) settle(sign)
        }
    }

    fun handle(event: KeyEvent): Boolean {
        val code = event.keyCode
        val sign = when (code) {
            KeyEvent.KEYCODE_DPAD_DOWN -> 1
            KeyEvent.KEYCODE_DPAD_UP -> -1
            else -> 0
        }
        if (event.action == KeyEvent.ACTION_UP) {
            if (code == heldKey) heldKey = 0
            if (sign != 0 && direction == sign) finish()
            return false
        }
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (sign == 0) {
            if (direction != 0) {
                finish()
                // OK must not open the card the hold began on.
                return code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER ||
                    code == KeyEvent.KEYCODE_NUMPAD_ENTER
            }
            return false
        }
        if (event.repeatCount == 0) {
            heldKey = 0
            if (direction != 0) finish()
            return false
        }
        lastInput = SystemClock.uptimeMillis()
        if (direction == sign && motion?.isActive == true) return true
        if (if (sign > 0) !list.canScrollForward || pastLastRow() else !list.canScrollBackward) {
            if (direction != 0) finish()
            return heldKey == code // rows already on screen can still be stepped through
        }
        val pitch = rowPitch()
        if (pitch <= 0f) return false
        if (direction == 0) column = focusedColumn()
        cancel()
        direction = sign
        heldKey = code
        val speed = sign * holdScrollSpeed(pitch, density)
        motion = scope.launch {
            list.scrollDpadFrames(speed, priority = MutatePriority.UserInput) {
                SystemClock.uptimeMillis() - lastInput >= HOLD_END_TIMEOUT_MS || (sign > 0 && pastLastRow())
            }
            finish()
        }
        return true
    }
}

/**
 * Home's held Up and Down for any lazy list or grid. The list glides at a steady speed on the
 * frame clock while focus waits, then the highlight lands on the row at Home's resting line.
 * Single presses keep the normal focus movement. Place it before any key throttle.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
fun Modifier.dpadHoldScroll(state: ScrollableState, enabled: Boolean = true): Modifier = composed {
    val scope = rememberCoroutineScope()
    val hold = remember(state) { HoldScroll(state, scope) }
    val view = LocalView.current
    val focus = LocalFocusManager.current
    val density = LocalDensity.current.density
    val spec = LocalBringIntoViewSpec.current
    SideEffect {
        hold.view = view
        hold.focus = focus
        hold.density = density
        hold.spec = spec
    }
    DisposableEffect(hold) { onDispose { hold.cancel() } }
    onPlaced { hold.coordinates = it }
        .onFocusChanged {
            hold.hasFocus = it.hasFocus
            if (!it.hasFocus) hold.cancel()
        }
        .onPreviewKeyEvent { enabled && hold.handle(it.nativeKeyEvent) }
        .focusProperties { onExit = { if (hold.landing) cancelFocusChange() } }
        .focusGroup()
}
