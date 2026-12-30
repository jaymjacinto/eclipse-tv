package com.nuvio.tv

import android.app.Application
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ComposeView
import com.nuvio.tv.ui.components.AddonLinkDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.android.asCoroutineDispatcher
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowDialog

/** The question before a link installs an addon, with the remote. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="en-rUS-w960dp-h540dp-land-television-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AddonLink34Test {
    private lateinit var activity: ComponentActivity
    private lateinit var view: ComposeView
    private lateinit var recomposer: Recomposer
    private lateinit var render: CoroutineScope
    private val frames = BroadcastFrameClock()
    private var installed = 0
    private var dismissed = 0

    @Before fun open() {
        // Load the native buffer classes here. A background thread that asks first cannot find them and ends the run.
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.ByteBuffer.allocateDirect(4))
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }.get()
        render = CoroutineScope(Handler(Looper.getMainLooper()).asCoroutineDispatcher() + frames)
        recomposer = Recomposer(render.coroutineContext)
        render.launch { recomposer.runRecomposeAndApplyChanges() }
        view = ComposeView(activity)
        view.setParentCompositionContext(recomposer)
        activity.setContentView(view)
    }
    @After fun close() { view.disposeComposition(); recomposer.cancel(); render.cancel() }

    private fun advance(ms: Long) {
        val main = Shadows.shadowOf(Looper.getMainLooper())
        repeat((ms / 16).toInt().coerceAtLeast(1)) {
            main.idleFor(16, TimeUnit.MILLISECONDS)
            Snapshot.sendApplyNotifications(); main.idle()
            frames.sendFrame(SystemClock.elapsedRealtimeNanos()); main.idle()
            // Compose lays out again only when its view does. On a TV that happens before each picture is drawn.
            view.forceLayout(); view.getChildAt(0)?.forceLayout()
            view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, 1920, 1080)
        }
    }
    private fun press(key: Int) {
        val dialog = ShadowDialog.getLatestDialog()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val at = SystemClock.uptimeMillis()
            dialog.dispatchKeyEvent(KeyEvent(at, at, action, key, 0)); advance(96)
        }
    }
    private fun show() {
        view.setContent {
            NuvioTheme { AddonLinkDialog("https://addon.example/private-key/manifest.json", { installed++ }, { dismissed++ }) }
        }
        advance(600)
        ShadowDialog.getLatestDialog().window!!.decorView.dispatchWindowFocusChanged(true)
        // Leave touch mode and let go of the button that opened the link.
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        advance(300)
    }

    @Test fun okAloneNeverInstalls() {
        show()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(0, installed)
        assertEquals(1, dismissed)
    }

    @Test fun installHasToBeChosen() {
        show()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1, installed)
        assertEquals(0, dismissed)
    }
}
