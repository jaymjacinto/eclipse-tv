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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalInputModeManager
import com.nuvio.tv.domain.model.*
import com.nuvio.tv.ui.components.SynopsisOverlay
import com.nuvio.tv.ui.screens.detail.CompanyLogosSection
import com.nuvio.tv.ui.screens.detail.HeroContentSection
import com.nuvio.tv.ui.theme.NuvioTheme
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.android.asCoroutineDispatcher
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowDialog

/** The real details hero, driven with a remote: Up reaches Read more, OK opens it, Back returns. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="en-rUS-w960dp-h540dp-land-television-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReadMoreTest {
    private val long = "A young student learns that an ordinary life was never the plan. ".repeat(12)
    private var played = 0
    private var trailers = 0
    private var playEnabled by mutableStateOf(true)
    private var description by mutableStateOf(long)
    private var overlay by mutableStateOf(false)

    private fun meta(text: String) = Meta(
        id = "tt1", type = ContentType.SERIES, name = "Sample Series", poster = null, posterShape = PosterShape.POSTER,
        background = null, logo = null, description = text, releaseInfo = "2026-", imdbRating = 8.1f,
        genres = listOf("Fantasy"), runtime = null, director = emptyList(), cast = emptyList(), videos = emptyList(),
        country = "GB", awards = null, language = "en", links = emptyList()
    )

    @Test fun upOpensTheWholeDescription() {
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
        fun press(key: Int) {
            val down = SystemClock.uptimeMillis()
            activity.dispatchKeyEvent(KeyEvent(down, down, KeyEvent.ACTION_DOWN, key, 0)); advance(96)
            activity.dispatchKeyEvent(KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, key, 0)); advance(96)
        }
        fun save(name: String) {
            val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File("build/$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val style = EclipseStyle(activity, null, 1)
        val ok = KeyEvent.KEYCODE_DPAD_CENTER
        val up = KeyEvent.KEYCODE_DPAD_UP
        val down = KeyEvent.KEYCODE_DPAD_DOWN
        val right = KeyEvent.KEYCODE_DPAD_RIGHT
        try {
            view.setContent {
                val input = LocalInputModeManager.current
                SideEffect { input.requestInputMode(InputMode.Keyboard) }
                val play = remember { FocusRequester() }
                val meta = meta(description)
                CompositionLocalProvider(LocalStyle provides style) { NuvioTheme {
                    Column(Modifier.fillMaxSize().background(Color(0xFF1B1D2B))) {
                        HeroContentSection(
                            meta = meta, nextEpisode = null, nextToWatch = null, onPlayClick = { played++ },
                            isPlayEnabled = playEnabled,
                            isInLibrary = false, onToggleLibrary = {}, onLibraryLongPress = {},
                            isMovieWatched = false, isMovieWatchedPending = false, onToggleMovieWatched = {},
                            trailerAvailable = true, onTrailerClick = { trailers++ },
                            playButtonFocusRequester = play, restorePlayFocusToken = 1,
                            onShowFullDescription = { overlay = true }
                        )
                        CompanyLogosSection("Production", listOf("Brontë Film & TV", "Heyday Television", "GRRM",
                            "Bighead Littlehead Productions International", "Peters Creek Entertainment")
                            .mapIndexed { i, name -> MetaCompany(name = name, logo = null, tmdbId = i + 1) }, rememberLazyListState())
                    }
                    if (overlay) SynopsisOverlay(meta.name, long) { overlay = false }
                }
                }
            }
            advance(800)
            press(ok); assertEquals("Play starts focused", 1, played)

            for (steps in 0..2) {
                repeat(steps) { press(right) }
                press(up)
                if (steps == 0) { advance(1000); save("read-more-focused") }
                press(ok)
                assertTrue("Read more opens from button $steps", overlay)
                advance(300)
                val dialog = ShadowDialog.getLatestDialog()
                assertTrue(dialog.isShowing)
                @Suppress("DEPRECATION") dialog.onBackPressed()
                advance(300)
                assertFalse("Back closes it", overlay)
                press(up) // Nothing above the description, so focus stays there.
                press(down)
                val before = played
                press(ok); assertEquals("Down returns to Play", before + 1, played)
            }

            playEnabled = false; advance(200)
            press(up); press(down); press(right); press(right); press(ok)
            assertEquals("Down also leaves the description when playback is unavailable", 1, trailers)
            playEnabled = true; advance(200)
            repeat(2) { press(KeyEvent.KEYCODE_DPAD_LEFT) }

            description = "Short."; advance(400)
            press(up)
            val before = played
            press(ok)
            assertFalse(overlay)
            assertEquals("Up stays on Play when nothing is cut off", before + 1, played)
        } finally {
            view.disposeComposition(); recomposer.cancel(); render.cancel()
        }
    }
}
