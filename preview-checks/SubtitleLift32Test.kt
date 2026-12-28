package com.nuvio.tv.ui.screens.player

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.media3.common.text.Cue
import androidx.media3.ui.SubtitleView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws a Blu-ray style subtitle and looks where its pixels end up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w960dp-h540dp-land-television-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SubtitleLift32Test {
    @Test fun pictureSubtitlesClearTheControls() {
        val view = SubtitleView(RuntimeEnvironment.getApplication())
        view.setPadding(0, 0, 0, 13)
        view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 1920, 1080)
        val picture = Bitmap.createBitmap(800, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val cue = Cue.Builder().setBitmap(picture).setLine(900 / 1080f, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_START)
            .setPosition(.3f).setPositionAnchor(Cue.ANCHOR_TYPE_START).setSize(800 / 1920f).setBitmapHeight(120 / 1080f).build()
        val lifter = SubtitleCueLifter { view }

        fun rows(): IntRange {
            val screen = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(screen))
            val lit = (0 until 1080).filter { Color.alpha(screen.getPixel(960, it)) > 128 }
            return lit.first()..lit.last()
        }

        view.setCues(listOf(cue)); lifter.show(listOf(cue))
        val home = rows()
        assertTrue("$home", home.last > 960)
        // The title starts 340 pixels above the bottom.
        lifter.lift(340f)
        val lifted = rows()
        assertTrue("$lifted", lifted.last in 730..740)
        assertEquals(home.count(), lifted.count(), 1)
        lifter.lift(0f)
        assertEquals(home, rows())
    }

    private fun assertEquals(a: Int, b: Int, slack: Int) = assertTrue("$a $b", kotlin.math.abs(a - b) <= slack)
}
