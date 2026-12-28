package com.nuvio.tv

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SetupBackdropTest {
    @Test fun `setup draws a dark graphite gradient and no picture`() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        val view = ComposeView(activity)
        activity.setContentView(view)
        view.setContent { SetupBackdrop() }
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        repeat(4) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(25, TimeUnit.MILLISECONDS)
            view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, 1920, 1080)
        }
        view.draw(Canvas(bitmap))
        var above = 256
        for (y in listOf(10, 270, 540, 810, 1070)) {
            val row = listOf(10, 480, 960, 1440, 1910).map { bitmap.getPixel(it, y) }
            val levels = row.map { (Color.red(it) + Color.green(it) + Color.blue(it)) / 3 }
            assertTrue("Row $y is one shade: $levels", levels.max() - levels.min() <= 2)
            assertTrue("Row $y is darker than the one above", levels[2] < above)
            row.forEach { assertTrue("Neutral, not blue", Color.blue(it) - Color.red(it) <= 4) }
            above = levels[2]
        }
        assertTrue(above > 0)
    }
}
