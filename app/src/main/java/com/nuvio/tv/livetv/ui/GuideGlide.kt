package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameNanos
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** A row the list is heading for, and how it moves there. */
internal class GlideSpring {
    /** Home's scrolling stiffness. */
    private val rate = sqrt(150f)
    var velocity = 0f

    /** Pixels to move this frame toward a point [remaining] away. Never overshoots from rest. */
    fun step(remaining: Float, seconds: Float): Float {
        // The exact critically damped path, so a slow frame changes nothing but its own length.
        val decay = exp(-rate * seconds)
        val pull = rate * remaining - velocity
        val left = (remaining + pull * seconds) * decay
        velocity = (velocity + rate * pull * seconds) * decay
        return remaining - left
    }
}

/** While Up or Down is held the highlight rests at Home's 42% line and the guide moves under it. */
internal fun guideHoldTop(count: Int, target: Int): Int = (target - (count * .42f).toInt()).coerceAtLeast(0)

/**
 * One continuous motion for the guide. A new row only moves the destination. The guide keeps its
 * speed, where separate short animations would stop and start on every key repeat.
 */
internal class GuideGlide(private val list: LazyListState, private val scope: CoroutineScope) {
    private var motion: Job? = null
    private var destination = 0
    private var highlight = 0

    /** Where the guide is heading, or null at rest. */
    val heading: Int? get() = destination.takeIf { motion?.isActive == true }

    fun cancel() { motion?.cancel(); motion = null }

    fun to(top: Int, row: Int) {
        destination = top
        highlight = row
        if (motion?.isActive == true) return
        motion = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            list.scroll(MutatePriority.UserInput) {
                val spring = GlideSpring()
                var last = withFrameNanos { it }
                while (true) {
                    val now = withFrameNanos { it }
                    val seconds = ((now - last) / 1_000_000_000f).coerceAtMost(.048f)
                    last = now
                    val info = list.layoutInfo
                    val first = info.visibleItemsInfo.firstOrNull() ?: break
                    val height = first.size.coerceAtLeast(1)
                    // A partly scrolled row has a negative offset, which is distance already covered.
                    val remaining = (destination - first.index) * height.toFloat() + first.offset
                    if (abs(remaining) < .5f) break
                    var move = spring.step(remaining, seconds)
                    // A fast remote may outrun the glide. The highlight still never leaves the screen.
                    val y = (highlight - first.index) * height.toFloat() + first.offset
                    val room = (info.viewportEndOffset - info.viewportStartOffset - height).coerceAtLeast(0).toFloat()
                    move = if (y - move > room) y - room else if (y - move < 0f) y else move
                    // Finish on the pixel instead of creeping through the last one.
                    if (abs(remaining - move) < .5f) move = remaining
                    if (abs(move) >= .01f && scrollBy(move) == 0f && abs(move) >= 1f) break
                }
            }
        }
    }
}
