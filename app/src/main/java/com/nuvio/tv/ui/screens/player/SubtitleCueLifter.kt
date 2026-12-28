package com.nuvio.tv.ui.screens.player

import androidx.annotation.OptIn
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.SubtitleView

/**
 * Keeps picture subtitles (Blu-ray, DVD and broadcast discs store them as images) above the player's
 * controls. An image has its own place on the screen, so the bottom padding that lifts text can't move it.
 * Used on the main thread only.
 */
@OptIn(UnstableApi::class)
internal class SubtitleCueLifter(private val view: () -> SubtitleView?) {
    private var cues: List<Cue> = emptyList()
    private var liftPx = 0f
    private var moved = false

    /** The view has just been given these cues at their own place. */
    fun show(shown: List<Cue>) {
        cues = shown
        moved = false
        if (liftPx > 0f) place()
    }

    /** Call this again when the view's size or padding changes. */
    fun lift(px: Float) {
        liftPx = px
        if (px > 0f || moved) place()
    }

    private fun place() {
        val target = view() ?: return
        val height = target.height - target.paddingTop - target.paddingBottom
        val floor = if (liftPx > 0f && height > 0) (target.height - liftPx - target.paddingTop) / height else 1f
        val placed = liftPictureCues(cues, floor)
        if (placed === cues && !moved) return
        target.setCues(placed)
        moved = placed !== cues
    }
}

/**
 * Moves the images in the lower half up together until they end at [floor], a fraction of the subtitle
 * area. Images in the upper half stay. Returns the same list when nothing has to move.
 */
@OptIn(UnstableApi::class)
internal fun liftPictureCues(cues: List<Cue>, floor: Float): List<Cue> {
    val lowest = cues.maxOfOrNull { pictureBottom(it) ?: 0f } ?: return cues
    if (lowest <= LOWER_HALF || lowest <= floor) return cues
    val highest = cues.filter { (pictureBottom(it) ?: 0f) > LOWER_HALF }.minOf { checkNotNull(pictureTop(it)) }
    // A full-screen image stays inside the screen.
    val shift = (lowest - floor).coerceAtMost(highest)
    if (shift <= 0f) return cues
    return cues.map { cue ->
        if ((pictureBottom(cue) ?: 0f) <= LOWER_HALF) cue
        else cue.buildUpon().setLine(cue.line - shift, Cue.LINE_TYPE_FRACTION).build()
    }
}

@OptIn(UnstableApi::class)
private fun pictureTop(cue: Cue): Float? {
    val picture = cue.bitmap ?: return null
    if (cue.lineType != Cue.LINE_TYPE_FRACTION || cue.line == Cue.DIMEN_UNSET) return null
    val height = pictureHeight(cue, picture.width, picture.height) ?: return null
    return when (cue.lineAnchor) {
        Cue.ANCHOR_TYPE_END -> cue.line - height
        Cue.ANCHOR_TYPE_MIDDLE -> cue.line - height / 2f
        else -> cue.line
    }
}

@OptIn(UnstableApi::class)
private fun pictureBottom(cue: Cue): Float? {
    val picture = cue.bitmap ?: return null
    return pictureTop(cue)?.plus(pictureHeight(cue, picture.width, picture.height) ?: return null)
}

private fun pictureHeight(cue: Cue, width: Int, height: Int): Float? = when {
    cue.bitmapHeight != Cue.DIMEN_UNSET -> cue.bitmapHeight
    // Without a height the view keeps the image's shape. The player fills a 16:9 screen.
    cue.size != Cue.DIMEN_UNSET && width > 0 -> cue.size * (16f / 9f) * height / width
    else -> null
}

private const val LOWER_HALF = 0.5f
