package com.nuvio.tv

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.media3.common.Player
import androidx.media3.exoplayer.source.SilenceMediaSource
import com.nuvio.tv.live.LiveStore
import com.nuvio.tv.live.LocalLive
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.ui.LiveTvPlayerScreen
import com.nuvio.tv.livetv.ui.LiveTvViewModel
import com.nuvio.tv.ui.theme.NuvioTheme
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.android.asCoroutineDispatcher
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="en-rUS-w960dp-h540dp-land-television-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveRemote28Test {
    @Test fun mediaKeysAndOnScreenButtonsLeaveMultiviewReachable() {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        host.windowFocusChanged(true)
        val activity = host.get()
        val style = EclipseStyle(activity, null, 1)
        val store = LiveStore(activity, style)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val vm = LiveTvViewModel(activity, store, scope)
        val channel = LiveChannel("local", "sample", "Test", "Sports", null, null, null,
            "all", "All", 12, "https://example.invalid/channel")
        var multiview: LiveChannel? = null
        val player = vm.playback.attach()
        // Keep the window's frame callbacks local to this test. Other TV fixtures
        // use a different Choreographer and can leave its virtual clock paused.
        val frames = BroadcastFrameClock()
        val render = CoroutineScope(Handler(Looper.getMainLooper()).asCoroutineDispatcher() + frames)
        val recomposer = Recomposer(render.coroutineContext)
        render.launch { recomposer.runRecomposeAndApplyChanges() }
        val view = ComposeView(activity)
        view.setParentCompositionContext(recomposer)
        activity.setContentView(view)
        fun advance(ms: Long) {
            val main = Shadows.shadowOf(Looper.getMainLooper())
            var remaining = ms
            while (remaining > 0) {
                val tick = minOf(16L, remaining)
                main.idleFor(tick, TimeUnit.MILLISECONDS)
                Snapshot.sendApplyNotifications()
                main.idle()
                frames.sendFrame(SystemClock.elapsedRealtimeNanos())
                main.idle()
                view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
                view.layout(0, 0, 1920, 1080)
                remaining -= tick
            }
        }
        fun press(key: Int) {
            val down = SystemClock.uptimeMillis()
            val handled = activity.dispatchKeyEvent(KeyEvent(down, down, KeyEvent.ACTION_DOWN, key, 0))
            advance(16)
            activity.dispatchKeyEvent(KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, key, 0))
            advance(80)
            check(handled) { "Player missed key $key with focus on ${activity.currentFocus}" }
        }
        fun held(key: Int, ms: Int, before: Long, cancel: Boolean = false) {
            val down = SystemClock.uptimeMillis()
            fun send(action: Int, code: Int, repeat: Int = 0) =
                activity.dispatchKeyEvent(KeyEvent(down, SystemClock.uptimeMillis(), action, code, repeat))
            check(send(KeyEvent.ACTION_DOWN, key))
            repeat(ms / 100) { n ->
                advance(100)
                check(send(KeyEvent.ACTION_DOWN, key, n + 1))
                check(player.currentPosition == before) { "Seek during hold at ${player.currentPosition}" }
            }
            if (cancel) {
                val bitmap = Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                File("build/Hold.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
                send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
                advance(16)
                send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)
                advance(16)
            }
            send(KeyEvent.ACTION_UP, key)
            advance(80)
            check(!player.playWhenReady)
        }
        try {
            // Bind a channel label without tuning an external source. The player is
            // a real ExoPlayer with a local two-minute, seekable timeline.
            vm.playback.javaClass.getDeclaredField("currentChannel").apply {
                isAccessible = true
                set(vm.playback, channel)
            }
            player.setMediaSource(SilenceMediaSource(120_000_000L))
            player.prepare()
            player.pause()
            player.seekTo(45_000)
            view.setContent {
                CompositionLocalProvider(LocalLive provides store, LocalStyle provides style) {
                    val input = LocalInputModeManager.current
                    LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
                    NuvioTheme { LiveTvPlayerScreen({}, vm, onMulti = { multiview = it }) }
                }
            }
            // The ExoPlayer thread runs on wall time while the activity runs on
            // Robolectric's clock. Wait for both to finish the initial seek.
            fun ready() = view.hasFocus() && player.playbackState == Player.STATE_READY &&
                player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) &&
                player.isCurrentMediaItemSeekable && player.currentPosition == 45_000L
            repeat(6) { advance(25) }
            for (attempt in 1..150) {
                if (ready()) break
                Thread.sleep(10)
                advance(25)
            }
            check(ready()) { "Setup failed with focus=${view.hasFocus()}, playback=${player.playbackState}, position=${player.currentPosition}" }
            press(KeyEvent.KEYCODE_MEDIA_REWIND)
            check(player.currentPosition == 35_000L) { "Remote rewind at ${player.currentPosition}" }
            press(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
            check(player.currentPosition == 45_000L)
            held(KeyEvent.KEYCODE_MEDIA_REWIND, 700, 45_000)
            check(player.currentPosition == 15_000L) { "Hardware hold ${player.currentPosition}" }
            held(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, 700, 15_000)
            check(player.currentPosition == 45_000L)
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            held(KeyEvent.KEYCODE_DPAD_CENTER, 700, 45_000, cancel = true)
            check(player.currentPosition == 45_000L)
            held(KeyEvent.KEYCODE_DPAD_CENTER, 700, 45_000)
            check(player.currentPosition == 15_000L) { "Button hold ${player.currentPosition}" }
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            held(KeyEvent.KEYCODE_DPAD_CENTER, 700, 15_000)
            check(player.currentPosition == 45_000L)
            press(KeyEvent.KEYCODE_DPAD_LEFT)
            held(KeyEvent.KEYCODE_DPAD_CENTER, 3400, 45_000)
            check(player.currentPosition == 0L)
            player.seekTo(45_000)
            advance(200)
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            check(player.currentPosition == 35_000L) {
                "On-screen rewind at ${player.currentPosition}, playing=${player.playWhenReady}"
            }
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            check(player.currentPosition == 45_000L)
            check(!player.playWhenReady)
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            val bitmap = Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File("build/Controls.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            check(multiview == channel)
        } finally {
            host.pause().stop().destroy()
            recomposer.cancel()
            render.cancel()
            vm.playback.close()
            scope.cancel()
            store.close()
        }
    }
}
