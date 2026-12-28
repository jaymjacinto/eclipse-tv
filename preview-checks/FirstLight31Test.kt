package com.nuvio.tv

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import com.nuvio.tv.ui.components.FirstLightScene
import com.nuvio.tv.ui.components.StartupOpening
import com.nuvio.tv.ui.components.StartupSplashScreen
import com.nuvio.tv.ui.theme.NuvioTheme
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowChoreographer

/** The First light opening: its clock, its remote keys, its pictures and its place in the splash. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FirstLight31Test {
    @Test fun alwaysPlaysToTheEndAtItsOwnPace() {
        val opening = StartupOpening(true)
        var frames = 0
        while (opening.running) { opening.advance(1 / 60f); frames++; check(frames < 1000) }
        assertEquals(150f, frames.toFloat(), 2f)
        assertFalse(StartupOpening(false).running)
    }

    @Test fun oneKeySkipsAndNeverReachesTheHiddenScreen() {
        fun key(action: Int, code: Int, repeat: Int = 0) = KeyEvent(0, 0, action, code, repeat)
        val ok = KeyEvent.KEYCODE_DPAD_CENTER
        val opening = StartupOpening(true)
        assertFalse("Volume still works", opening.consumeKey(key(0, KeyEvent.KEYCODE_VOLUME_UP), true))
        assertFalse("Back still leaves", opening.consumeKey(key(0, KeyEvent.KEYCODE_BACK), true))
        assertTrue("OK still held from the launcher is taken", opening.consumeKey(key(0, ok, 3), true))
        assertTrue(opening.running)
        assertTrue(opening.consumeKey(key(0, ok), true))
        assertFalse(opening.running)
        assertTrue(opening.consumeKey(key(0, ok, 1), false))
        assertTrue(opening.consumeKey(key(1, ok), false))
        assertFalse("The next press is the app's", opening.consumeKey(key(0, ok), false))
        assertFalse("Not covering", StartupOpening(true).consumeKey(key(0, ok), false))
    }

    @Test fun drawsEveryStage() {
        val resources = RuntimeEnvironment.getApplication().resources
        val scene = FirstLightScene(resources)
        val out = File(System.getProperty("java.io.tmpdir"), "firstlight").apply { mkdirs() }
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        for (t in listOf(0f, .2f, .5f, .85f, 1f, 1.25f, 1.5f, 1.75f, 2.5f)) {
            scene.draw(canvas, 1920f, 1080f, t)
            File(out, "t%.2f.png".format(t)).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertEquals("The name is solid at the end", 0xFFFCFCFC.toInt(), bitmap.getPixel((960 + (487 - 388) * 1.35f).toInt(), (540 + (228 - 235) * 1.35f).toInt()))
        scene.draw(canvas, 1920f, 1080f, 0f)
        assertEquals("Starts on the system splash colour", 0xFF141416.toInt(), bitmap.getPixel(960, 540))
    }

    @Test fun playsInsideTheSplashAndHandsOver() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val style = EclipseStyle(activity, null, 1)
        val opening = StartupOpening(true)
        var ready by mutableStateOf(false)
        val view = ComposeView(activity)
        activity.setContentView(view)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        view.setContent {
            CompositionLocalProvider(LocalStyle provides style) { NuvioTheme {
                Box(Modifier.fillMaxSize().background(Color.Red)) {
                    if (!ready || opening.running) StartupSplashScreen(null, null, opening = opening)
                }
            } }
        }
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        fun frame() {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
            view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, 1920, 1080)
            view.draw(Canvas(bitmap))
        }
        var waited = 0
        while (opening.time == 0f && waited++ < 400) { frame(); Thread.sleep(5) }
        assertTrue("The clock never started", opening.time > 0f)
        repeat(20) { frame() }
        assertTrue("${opening.time}", opening.time in .2f..0.6f)
        assertTrue(opening.running)
        ready = true
        val left = (StartupOpening.LENGTH - opening.time) / .016f
        var frames = 0
        while (opening.running && frames < 300) { frame(); frames++ }
        assertEquals("Sped up or cut short once the app was ready", left, frames.toFloat(), 4f)
        repeat(3) { frame() }
        assertEquals("The app shows", Color.Red.value, Color(bitmap.getPixel(960, 540)).value)
    }
}
