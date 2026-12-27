package com.nuvio.tv

import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal object FrameCheck {
    val available = BuildConfig.APPLICATION_ID.startsWith("tv.eclipse.preview.sportshub.")
    var active by mutableStateOf(false)
    @Volatile var sampling: FrameBudget? = null
}

// No polling or frame callbacks unless the viewer explicitly starts the short test.
internal class FrameBudget {
    private var count = 0
    private var onTime = 0
    private var within80 = 0
    private var missedSamples = 0
    private var deadlines = 0
    private var met = 0
    private val ms = IntArray(251)
    private val gaps = IntArray(2501) // Tenths of a millisecond, only during D-pad bursts.
    private var intervals = 0
    private var previous = 0L
    private var from = 0L
    private var until = 0L

    @Synchronized fun direction(atNs: Long) {
        if (atNs > until) {
            from = atNs
            previous = 0L
        }
        until = atNs + 300_000_000L
    }

    fun record(ns: Long, dropped: Int) = record(ns, dropped, 0L, 0L)

    @Synchronized fun record(ns: Long, dropped: Int, vsync: Long, deadline: Long) {
        // The listener can lose reports. Never attribute that gap to the renderer.
        missedSamples += dropped
        if (dropped > 0 || ns <= 0L || vsync <= 0L) previous = 0L
        if (ns <= 0L) return
        count++
        if (ns <= 16_666_667L) onTime++
        if (ns <= 12_500_000L) within80++
        ms[((ns - 1L) / 1_000_000L).coerceAtMost(ms.lastIndex.toLong()).toInt()]++
        if (deadline > 0L) {
            deadlines++
            if (ns < deadline) met++
        }
        // VSYNC_TIMESTAMP is the UI frame clock, not a presentation timestamp.
        // Delayed callbacks from before this burst and idle pauses are excluded.
        if (vsync > 0L && vsync in from..until && vsync > previous) {
            if (previous > 0L) {
                val gap = (vsync - previous + 50_000L) / 100_000L
                gaps[gap.coerceAtMost(gaps.lastIndex.toLong()).toInt()]++
                intervals++
            }
            previous = vsync
        }
    }

    private fun percentile(bins: IntArray, samples: Int): Int {
        var rank = (samples * 95 + 99) / 100
        var i = 0
        while (i < bins.lastIndex && rank > bins[i]) rank -= bins[i++]
        return i
    }

    private fun percent(n: Int, total: Int): String {
        val tenths = (1000L * n + total / 2) / total
        return when {
            n > 0 && tenths == 0L -> "<0.1%"
            n < total && tenths == 1000L -> ">99.9%"
            tenths % 10 == 0L -> "${tenths / 10}%"
            else -> "${tenths / 10}.${tenths % 10}%"
        }
    }

    @Synchronized fun report(show80: Boolean = false): String {
        if (count == 0) return "Scroll to measure"
        val i = percentile(ms, count)
        val p95 = if (i == ms.lastIndex) ">250" else (i + 1).toString()
        val missing = if (missedSamples > 0) " · $missedSamples samples lost" else ""
        val fast = if (show80) " · ${percent(within80, count)} within 12.5 ms" else ""
        return "$count frames · ${percent(onTime, count)} within 16.7 ms$fast · p95 $p95 ms$missing"
    }

    @Synchronized fun readout(hz: Int): String {
        val gap = if (intervals == 0) "Hold a direction to measure UI gaps" else {
            val i = percentile(gaps, intervals)
            val value = if (i == gaps.lastIndex) "≥250" else "${i / 10}.${i % 10}"
            "D-pad · $intervals UI gaps · p95 $value ms"
        }
        val deadline = if (deadlines > 0) " · ${percent(met, deadlines)} met Android deadline" else ""
        return (if (hz > 0) "$hz Hz · " else "") + gap + deadline + "\nRender · " + report(hz >= 80)
    }
}

@Composable
internal fun BrowseFramePolicy(window: Window, browsing: Boolean) {
    val view = LocalView.current
    if (Build.VERSION.SDK_INT >= 35 && browsing) {
        DisposableEffect(view) {
            val original = view.requestedFrameRate
            // A hint only. Never select a physical mode or cap faster panels.
            val hint = android.view.View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
            if (original == android.view.View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT) {
                view.requestedFrameRate = hint
            }
            onDispose {
                if (original == android.view.View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT &&
                    view.requestedFrameRate == hint) view.requestedFrameRate = original
            }
        }
    }
    if (FrameCheck.available && FrameCheck.active) FrameReadout(window)
}

@Composable
private fun FrameReadout(window: Window) {
    val view = LocalView.current
    val stats = remember(window) { FrameBudget() }
    var label by remember { mutableStateOf("Scroll to measure") }
    var available by remember(window) { mutableStateOf(true) }
    var finished by remember(window) { mutableStateOf(false) }
    if (!finished) DisposableEffect(window) {
        val worker = HandlerThread("Eclipse frame check")
        worker.start()
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, dropped ->
            if (metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) != 1L)
                stats.record(metrics.getMetric(FrameMetrics.TOTAL_DURATION), dropped,
                    if (Build.VERSION.SDK_INT >= 26) metrics.getMetric(FrameMetrics.VSYNC_TIMESTAMP) else 0L,
                    if (Build.VERSION.SDK_INT >= 31) metrics.getMetric(FrameMetrics.DEADLINE) else 0L)
        }
        val installed = runCatching {
            window.addOnFrameMetricsAvailableListener(listener, Handler(worker.looper))
        }.isSuccess
        available = installed
        if (installed) FrameCheck.sampling = stats
        onDispose {
            if (FrameCheck.sampling === stats) FrameCheck.sampling = null
            if (installed) runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
            worker.quitSafely()
        }
    }
    LaunchedEffect(stats, available) {
        if (available) {
            repeat(30) {
                delay(1000)
                val hz = view.display?.refreshRate?.roundToInt() ?: 0
                label = if (Build.VERSION.SDK_INT >= 26) stats.readout(hz)
                    else "$hz Hz · Render · " + stats.report(hz >= 80)
            }
        } else label = "Frame metrics unavailable on this TV"
        finished = true
        delay(6500)
        FrameCheck.active = false
    }
    Box(Modifier.fillMaxSize().padding(top = 6.dp), contentAlignment = Alignment.TopCenter) {
        Text(label, color = Color.White, fontSize = 11.sp, maxLines = 2,
            modifier = Modifier.background(Color(0xED151518), RoundedCornerShape(5.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp))
    }
}
