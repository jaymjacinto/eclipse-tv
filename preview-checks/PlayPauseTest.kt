package com.nuvio.tv

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalInputModeManager
import com.nuvio.tv.ui.screens.player.*
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

/** The real movie player screen, with the playback engine replaced by a switch. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="en-rUS-w960dp-h540dp-land-television-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayPauseTest {
    private val ui = MutableStateFlow(PlayerUiState(isPlaying = true, showControls = false, showLoadingOverlay = false))
    private var toggles = 0

    private fun model(): PlayerViewModel {
        val vm = mockk<PlayerViewModel>(relaxed = true)
        every { vm.uiState } returns ui
        every { vm.playbackTimeline } returns MutableStateFlow(PlaybackTimelineState(currentPosition = 60_000, duration = 600_000))
        every { vm.postPlayRecommendationUiState } returns MutableStateFlow(PostPlayRecommendationUiState())
        every { vm.effectiveAutoplayEnabled } returns flowOf(false)
        every { vm.exoPlayer } returns null
        every { vm.controller.exoPlayerView } returns null
        every { vm.controller.subtitleCueTracker } returns SubtitleCueTracker()
        every { vm.controller.screenPoster } returns MutableStateFlow(null)
        every { vm.party.state } returns MutableStateFlow(com.nuvio.tv.core.party.PartyUiState())
        every { vm.party.playback } returns MutableStateFlow(null)
        every { vm.party.available } returns MutableStateFlow(false)
        every { vm.party.canUse } returns MutableStateFlow(false)
        every { vm.party.profile } returns MutableStateFlow(com.nuvio.tv.core.party.PartyProfile("Test", null, null))
        every { vm.party.notices } returns MutableSharedFlow()
        every { vm.onEvent(any()) } answers {
            if (firstArg<PlayerEvent>() == PlayerEvent.OnPlayPause) {
                toggles++
                ui.update { it.copy(isPlaying = !it.isPlaying, showControls = true, showPauseOverlay = false) }
            }
        }
        return vm
    }

    @Test fun onePressTogglesOnce() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }.get()
        val frames = BroadcastFrameClock()
        val render = CoroutineScope(Handler(Looper.getMainLooper()).asCoroutineDispatcher() + frames)
        val recomposer = Recomposer(render.coroutineContext)
        render.launch { recomposer.runRecomposeAndApplyChanges() }
        val view = ComposeView(activity)
        view.setParentCompositionContext(recomposer)
        activity.setContentView(view)
        fun advance(ms: Long) {
            val main = Shadows.shadowOf(Looper.getMainLooper())
            repeat((ms / 16).toInt().coerceAtLeast(1)) {
                main.idleFor(16, TimeUnit.MILLISECONDS)
                Snapshot.sendApplyNotifications(); main.idle()
                frames.sendFrame(SystemClock.elapsedRealtimeNanos()); main.idle()
                view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
                view.layout(0, 0, 1920, 1080)
            }
        }
        fun press(key: Int, repeats: Int = 0) {
            val down = SystemClock.uptimeMillis()
            fun send(action: Int, n: Int = 0) = activity.dispatchKeyEvent(KeyEvent(down, SystemClock.uptimeMillis(), action, key, n))
            send(KeyEvent.ACTION_DOWN); advance(96)
            repeat(repeats) { send(KeyEvent.ACTION_DOWN, it + 1); advance(48) }
            send(KeyEvent.ACTION_UP); advance(96)
        }
        try {
            view.setContent {
                val input = LocalInputModeManager.current
                androidx.compose.runtime.SideEffect { input.requestInputMode(InputMode.Keyboard) }
                NuvioTheme { PlayerScreen(viewModel = vm, onBackPress = { _, _, _, _, _ -> }) }
            }
            advance(400)
            for (key in listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)) {
                for (repeats in listOf(0, 8)) {
                    fun check(what: String, playing: Boolean) {
                        assertEquals("$what, key $key, repeats $repeats", 1, toggles)
                        assertEquals(playing, ui.value.isPlaying)
                    }
                    ui.update { it.copy(isPlaying = true, showControls = false, showPauseOverlay = false) }; advance(400)
                    toggles = 0; press(key, repeats); check("Pause with controls hidden", false)
                    toggles = 0; press(key, repeats); check("Resume on the button", true)
                    toggles = 0; press(key, repeats); check("Pause on the button", false)
                    ui.update { it.copy(showControls = false, showPauseOverlay = true) }; advance(400)
                    toggles = 0; press(key, repeats); check("Resume from the pause screen", true)
                }
            }
        } finally {
            view.disposeComposition(); recomposer.cancel(); render.cancel()
        }
    }

    private val vm by lazy { model() }
}
