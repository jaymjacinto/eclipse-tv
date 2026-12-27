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
    var active by mutableStateOf(false)
}

// No polling or frame callbacks unless the viewer explicitly starts the short test.
internal class FrameBudget {
    private var count = 0
    private var onTime = 0
    private var within80 = 0
    private var missedSamples = 0
    private val ms = IntArray(101)

    @Synchronized fun record(ns: Long, dropped: Int) {
        missedSamples += dropped
        if (ns <= 0L) return
        count++
        if (ns <= 16_666_667L) onTime++
        if (ns <= 12_500_000L) within80++
        ms[((ns - 1L) / 1_000_000L).coerceAtMost(100L).toInt()]++
    }

    @Synchronized fun report(show80: Boolean = false): String {
        if (count == 0) return "Scroll to measure"
        var rank = (count * 95 + 99) / 100
        var i = 0
        while (i < 100 && rank > ms[i]) rank -= ms[i++]
        val p95 = if (i == 100) ">100" else (i + 1).toString()
        val missing = if (missedSamples > 0) " · $missedSamples samples lost" else ""
        val percent = 100 * onTime / count
        val fast = if (show80) " · ${100 * within80 / count}% within 12.5 ms" else ""
        return "$count frames · $percent% within 16.7 ms$fast · p95 $p95 ms$missing"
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
    if (FrameCheck.active) FrameReadout(window)
}

@Composable
private fun FrameReadout(window: Window) {
    val view = LocalView.current
    val stats = remember(window) { FrameBudget() }
    var label by remember { mutableStateOf("Scroll to measure") }
    var available by remember(window) { mutableStateOf(true) }
    DisposableEffect(window) {
        val worker = HandlerThread("Eclipse frame check")
        worker.start()
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, dropped ->
            if (metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) != 1L)
                stats.record(metrics.getMetric(FrameMetrics.TOTAL_DURATION), dropped)
        }
        val installed = runCatching {
            window.addOnFrameMetricsAvailableListener(listener, Handler(worker.looper))
        }.isSuccess
        available = installed
        onDispose {
            if (installed) runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
            worker.quitSafely()
        }
    }
    LaunchedEffect(stats, available) {
        if (available) {
            repeat(30) {
                delay(1000)
                val hz = view.display?.refreshRate?.roundToInt()?.let { "$it Hz · " }.orEmpty()
                label = "UI · " + hz + stats.report(show80 = true)
            }
        } else label = "Frame metrics unavailable on this TV"
        delay(3500)
        FrameCheck.active = false
    }
    Box(Modifier.fillMaxSize().padding(top = 6.dp), contentAlignment = Alignment.TopCenter) {
        Text(label, color = Color.White, fontSize = 12.sp, maxLines = 1,
            modifier = Modifier.background(Color(0xED151518), RoundedCornerShape(5.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp))
    }
}
