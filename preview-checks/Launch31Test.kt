package com.nuvio.tv

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import com.nuvio.tv.ui.components.StartupOpening
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowChoreographer

/** Starts the real app, signed out (no test server: its first requests go out or fail), and watches the opening hand over to the
 * first screen. Run it separately: it leaves the app's background work running. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = NuvioApplication::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Launch31Test {
    private val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
    private val out = File(System.getProperty("java.io.tmpdir"), "launch31").apply { mkdirs() }

    companion object {
        /** On a device androidx.startup hands the sign-in library its context. Here nothing does. */
        @org.junit.BeforeClass @JvmStatic fun signInStorage() {
            val late = object : android.content.ContextWrapper(null) {
                override fun getPackageName() = "launch31"
                override fun getSharedPreferences(name: String?, mode: Int) =
                    RuntimeEnvironment.getApplication().getSharedPreferences(name, mode)
            }
            Class.forName("com.russhwolf.settings.NoArgKt").getDeclaredField("appContext")
                .apply { isAccessible = true }.set(null, late)
        }
    }

    private fun opening(activity: MainActivity) = MainActivity::class.java.getDeclaredField("opening")
        .apply { isAccessible = true }.get(activity) as StartupOpening

    private fun frame(view: View) {
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
        view.draw(Canvas(bitmap))
        Thread.sleep(4)
    }

    private fun save(name: String) =
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun launch(): MainActivity {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        return Robolectric.buildActivity(MainActivity::class.java).setup().visible().get()
    }

    @Test fun openingPlaysThenTheFirstScreenShows() {
        val activity = launch()
        val view = activity.window.decorView
        val opening = opening(activity)
        assertTrue("A normal launch plays the opening", opening.running)
        var frames = 0
        while (opening.time == 0f && frames++ < 600) frame(view)
        assertTrue("The clock never started", opening.time > 0f)
        save("playing")
        frames = 0
        while (opening.running && frames++ < 300) { frame(view); if (frames == 25) save("middle") }
        assertFalse("Still playing after $frames frames", opening.running)
        assertTrue("Cut short after $frames frames", frames >= 145)
        println("LAUNCH finished after $frames frames")
        repeat(60) { frame(view) }
        save("after")
        assertNotEquals("The splash is gone", 0xFFFCFCFC.toInt(),
            bitmap.getPixel((960 + (487 - 388) * 1.35f).toInt(), (540 + (228 - 235) * 1.35f).toInt()))
    }

    @Test fun okSkipsTheOpening() {
        val activity = launch()
        val view = activity.window.decorView
        val opening = opening(activity)
        var frames = 0
        while (opening.time < .2f && frames++ < 600) frame(view)
        assertTrue(opening.running)
        assertTrue(activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)))
        assertFalse(opening.running)
        assertTrue(activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)))
        repeat(60) { frame(view) }
        save("skipped")
    }
}
