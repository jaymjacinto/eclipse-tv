package com.nuvio.tv

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ContextThemeWrapper
import com.nuvio.tv.livetv.data.BackgroundWork
import com.nuvio.tv.livetv.sports.SportsLogoRequests
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class Navigation23Test {
    @Test fun logosReuseExactRequestsAndEvictLeastRecentlyUsed() {
        val app = RuntimeEnvironment.getApplication()
        val requests = SportsLogoRequests(ContextThemeWrapper(app, 0), capacity = 2)
        val team = requests.get("team", 56)
        val small = requests.get("team", 28)
        assertSame(small, requests.get("team", 26))
        assertNotSame(team, small)
        assertSame(app, team.context)
        assertSame(team, requests.get("team", 56))
        assertNotSame(team, requests.get("league", 56))
        assertSame(team, requests.get("team", 56))
        assertNotSame(small, requests.get("team", 28))
    }

    @Test fun speculativeLoadsWaitForInputAndReleaseTheirSlotOnCancellation() {
        val main = Looper.getMainLooper()
        val scope = CoroutineScope(Handler(main).asCoroutineDispatcher())
        fun advance(ms: Long) = shadowOf(main).idleFor(ms, TimeUnit.MILLISECONDS)
        var loads = 0
        fun request() = scope.launch { BackgroundWork.prefetchArtworkWhenIdle { loads++ } }
        try {
            BackgroundWork.noteRemoteInput(SystemClock.uptimeMillis())
            request()
            advance(175)
            BackgroundWork.noteRemoteInput(SystemClock.uptimeMillis())
            advance(175)
            assertEquals(0, loads)
            advance(150)
            assertEquals(1, loads)
            val active = scope.launch {
                BackgroundWork.prefetchArtworkWhenIdle { loads++; awaitCancellation() }
            }
            advance(10)
            request()
            advance(10)
            assertEquals(2, loads)
            active.cancel()
            advance(10)
            request()
            advance(10)
            assertEquals(3, loads)
            BackgroundWork.nuvioPlaying.value = true
            request()
            advance(500)
            assertEquals(3, loads)
        } finally {
            BackgroundWork.nuvioPlaying.value = false
            scope.cancel()
        }
    }
}
