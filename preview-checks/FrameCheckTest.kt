package com.nuvio.tv

import android.app.Application
import android.os.Looper
import android.view.FrameMetrics
import androidx.activity.ComponentActivity
import android.os.Handler
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.ComposeView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.FrameMetricsBuilder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "land-television-xhdpi")
class FrameCheckTest {
    @Test fun listenerIsOptInAndStopsBeforeReadoutDisappears() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)
        fun emit(start: Long, first: Boolean = false) {
            val frame = FrameMetricsBuilder()
                .setMetric(FrameMetrics.FIRST_DRAW_FRAME, if (first) 1 else 0)
                .setMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP, start)
                .setMetric(FrameMetrics.VSYNC_TIMESTAMP, start)
                .setMetric(FrameMetrics.DRAW_DURATION, 9_000_000L)
                .build()
            shadowOf(activity.window).reportOnFrameMetricsAvailable(frame)
        }
        // Route coroutine delays to the same virtual Android clock as the frame callbacks.
        val scope = CoroutineScope(AndroidUiDispatcher.CurrentThread + Handler(Looper.getMainLooper()).asCoroutineDispatcher())
        val recomposer = Recomposer(scope.coroutineContext)
        try {
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            val view = ComposeView(activity)
            view.setParentCompositionContext(recomposer)
            view.setContent { BrowseFramePolicy(activity.window, browsing = true) }
            activity.setContentView(view)
            advance(100)
            assertTrue(FrameCheck.available)
            assertNull(FrameCheck.sampling)
            FrameCheck.active = true
            advance(100)
            val budget = checkNotNull(FrameCheck.sampling)
            budget.direction(1_000_000_000L)
            emit(1_000_000_000L, first = true)
            emit(1_016_666_667L)
            emit(1_033_333_334L)
            val result = budget.readout(60)
            assertTrue(result, result.contains("2 frames"))
            assertTrue(result, result.contains("p95 16.7 ms"))
            advance(30_500)
            assertNull(FrameCheck.sampling)
            assertTrue(FrameCheck.active)
            emit(32_000_000_000L)
            assertEquals(result, budget.readout(60))
            advance(7_000)
            assertFalse(FrameCheck.active)
            FrameCheck.active = true
            advance(100)
            assertNotSame(budget, checkNotNull(FrameCheck.sampling))
            FrameCheck.active = false
            advance(100)
            assertNull(FrameCheck.sampling)
        } finally {
            FrameCheck.active = false
            recomposer.cancel()
            scope.cancel()
            controller.pause().stop().destroy()
        }
    }
}
