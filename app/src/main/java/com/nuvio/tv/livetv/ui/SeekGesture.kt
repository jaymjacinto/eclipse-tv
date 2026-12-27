package com.nuvio.tv.livetv.ui

import android.view.KeyEvent
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.livetv.player.LiveTvPlaybackController
import com.nuvio.tv.livetv.player.ReplayRange
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

// First repeat at 400 ms. Increase the stride for long programmes, independently
// of whether a TV remote generates repeats at 4 Hz, 30 Hz, or not at all.
internal fun scanDistance(tick: Int, step: Long): Long =
    (1L + tick.coerceAtMost(6) + (tick - 6).coerceIn(0, 8) * 3L +
        (tick - 14).coerceIn(0, 10) * 6L + (tick - 24).coerceAtLeast(0) * 18L) * step

/** Only the preview changes during a hold. Commit one seek on release, even for UTC archives. */
internal class SeekGesture(private val scope: CoroutineScope) {
    private var key = KeyEvent.KEYCODE_UNKNOWN
    private var job: Job? = null
    private var step = 0L
    var active by mutableStateOf(false)
        private set
    var distance by mutableLongStateOf(0L)
        private set
    var origin: ReplayRange? = null
        private set

    fun owns(code: Int) = active && code == key

    fun start(code: Int, signedStep: Long, window: ReplayRange?) {
        cancel()
        key = code
        step = signedStep
        origin = window
        active = true
        job = scope.launch {
            delay(400L)
            var tick = 0
            while (true) {
                val value = scanDistance(++tick, signedStep)
                val bounded = window?.let { it.target(value) - it.position } ?: value
                distance = bounded
                if (value != bounded || tick >= 100) break
                delay(180L)
            }
        }
    }

    fun release(cancelled: Boolean, current: ReplayRange?): Long? {
        if (!active) return null
        val start = origin
        val result = when {
            cancelled -> null
            distance == 0L -> step
            start == null || current == null -> distance
            else -> {
                val at = start.target(distance)
                val target = when {
                    at == start.start -> current.start
                    at == start.end -> current.end
                    else -> at.coerceIn(current.start, current.end)
                }
                target - current.position
            }
        }
        cancel()
        return result
    }

    fun cancel() {
        job?.cancel()
        job = null
        origin = null
        distance = 0L
        active = false
        key = KeyEvent.KEYCODE_UNKNOWN
    }
}

internal fun replayTime(ms: Long): String {
    val seconds = abs(ms) / 1000L
    val m = seconds / 60
    val s = (seconds % 60).toString().padStart(2,'0')
    return if (m < 60) "$m:$s" else "${m/60}:${(m%60).toString().padStart(2,'0')}:$s"
}

@Composable
internal fun ReplayTimeline(controls: LiveTvPlaybackController, gesture: SeekGesture, refresh: Int) {
    // Keep clock ticks and held-key updates below the player/video composition.
    val active = gesture.active
    var current by remember(controls, active, refresh) { mutableStateOf(controls.replayRange()) }
    if (!active) LaunchedEffect(controls, refresh) {
        while (true) {
            delay(750)
            current = controls.replayRange()
        }
    }
    val range = gesture.origin ?: current
    val delta = gesture.distance
    if (range == null) {
        LiveText(if (delta != 0L) "Jump ${replayTime(delta)}  ·  Release to seek"
            else "Replay depends on the channel", size = 13.sp, color = slate)
        return
    }
    val target = range.target(delta)
    val span = (range.end - range.start).coerceAtLeast(1L)
    val behind = range.end - target
    val fraction = ((target - range.start).toFloat() / span).coerceIn(0f, 1f)
    val label = when {
        behind < 1_000 && !range.archive -> "LIVE"
        target == range.start -> if (range.session) "Session start" else "Start of replay"
        range.archive -> replayTime(target)
        else -> "${replayTime(behind)} behind live"
    }
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            LiveText(if (range.session) "Since tune-in  ·  ${replayTime(span)}" else "Available  ·  ${replayTime(span)}",
                size = 13.sp, color = slate)
            Spacer(Modifier.weight(1f))
            if (delta != 0L) LiveText((if (delta < 0) "−" else "+") + replayTime(delta) + "   ·   ",
                size = 14.sp, color = mint, weight = FontWeight.Bold)
            LiveText(label, size = 14.sp, weight = FontWeight.Bold)
        }
        val accent = mint
        Spacer(Modifier.fillMaxWidth().height(14.dp).drawBehind {
            val radius = 5.5.dp.toPx()
            val stroke = 4.dp.toPx()
            val left = Offset(stroke / 2, center.y)
            val thumb = Offset(radius + (size.width - 2 * radius) * fraction, center.y)
            drawLine(Color(0xff39494a), left, Offset(size.width - stroke / 2, center.y), stroke, StrokeCap.Round)
            drawLine(accent, left, thumb, stroke, StrokeCap.Round)
            drawCircle(accent, radius, thumb)
        })
    }
}
