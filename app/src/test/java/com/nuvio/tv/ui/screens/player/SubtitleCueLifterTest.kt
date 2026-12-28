package com.nuvio.tv.ui.screens.player

import android.graphics.Bitmap
import androidx.media3.common.text.Cue
import androidx.media3.ui.SubtitleView
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleCueLifterTest {
    private val picture = mockk<Bitmap> { every { width } returns 960; every { height } returns 108 }

    private fun image(top: Float, height: Float = 0.1f) = Cue.Builder().setBitmap(picture)
        .setLine(top, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_START)
        .setPosition(0.25f).setSize(0.5f).setBitmapHeight(height).build()

    @Test
    fun `an image ends right above the controls`() {
        val moved = liftPictureCues(listOf(image(0.85f)), floor = 0.68f).single()
        assertEquals(0.58f, moved.line, 0.0001f)
        assertEquals(0.25f, moved.position)
        assertSame(picture, moved.bitmap)
    }

    @Test
    fun `an image that is already clear stays`() {
        val cues = listOf(image(0.55f))
        assertSame(cues, liftPictureCues(cues, floor = 0.68f))
    }

    @Test
    fun `two lines keep their distance and a caption at the top stays`() {
        val moved = liftPictureCues(listOf(image(0.05f), image(0.75f), image(0.85f)), floor = 0.68f)
        assertEquals(listOf(0.05f, 0.48f, 0.58f), moved.map { Math.round(it.line * 100) / 100f })
    }

    @Test
    fun `an image as tall as the screen never leaves it`() {
        val cues = listOf(image(0f, height = 1f))
        assertSame(cues, liftPictureCues(cues, floor = 0.68f))
    }

    @Test
    fun `an image anchored by its bottom and one without a height are measured`() {
        val byBottom = image(0.95f).buildUpon().setLineAnchor(Cue.ANCHOR_TYPE_END).build()
        assertEquals(0.68f, liftPictureCues(listOf(byBottom), 0.68f).single().line, 0.0001f)
        // Half the width of a 16:9 screen, 960 by 108: a tenth of its height.
        val shapeOnly = image(0.85f).buildUpon().setBitmapHeight(Cue.DIMEN_UNSET).build()
        assertEquals(0.58f, liftPictureCues(listOf(shapeOnly), 0.68f).single().line, 0.0001f)
    }

    @Test
    fun `text is left to the bottom padding`() {
        val cues = listOf(Cue.Builder().setText("Hello").build())
        assertSame(cues, liftPictureCues(cues, floor = 0.68f))
    }

    @Test
    fun `the controls move a paused image and give its place back`() {
        val shown = mutableListOf<List<Cue>>()
        val view = mockk<SubtitleView> {
            every { height } returns 1080
            every { paddingTop } returns 0
            every { paddingBottom } returns 0
            every { setCues(any()) } answers { shown += firstArg<List<Cue>>() }
        }
        val lifter = SubtitleCueLifter { view }
        val first = listOf(image(0.85f))
        lifter.show(first)
        assertTrue(shown.isEmpty())

        lifter.lift(345.6f)
        assertEquals(0.58f, shown.last().single().line, 0.0001f)
        // A new line while the controls are open never shows under them.
        val second = listOf(image(0.8f))
        lifter.show(second)
        assertEquals(0.58f, shown.last().single().line, 0.0001f)

        lifter.lift(0f)
        assertSame(second, shown.last())
        val calls = shown.size
        lifter.lift(0f)
        lifter.show(first)
        assertEquals(calls, shown.size)
    }

    @Test
    fun `mpv image formats are told apart from text`() {
        listOf("hdmv_pgs_subtitle", "dvd_subtitle", "dvb_subtitle", "xsub").forEach { assertTrue(it, isPictureSubtitleCodec(it)) }
        listOf("subrip", "ass", "webvtt", "mov_text", "dvb_teletext", "eia_608").forEach { assertFalse(it, isPictureSubtitleCodec(it)) }
    }
}
