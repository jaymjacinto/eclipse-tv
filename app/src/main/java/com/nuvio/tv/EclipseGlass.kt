package com.nuvio.tv

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** Cached tinted glass. No backdrop capture, blur, animation loop or offscreen layer.
 * Use on chrome only. The guide grid and image rails keep their cheap solid fills. */
internal fun Modifier.eclipseGlass(
    shape: Shape,
    accent: Color = Lagoon,
    focused: Boolean = false,
    selected: Boolean = false,
    solidFocus: Boolean = false,
    opacity: Float = .76f,
    base: Color = Color(0xff101320)
): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val bright = focused && solidFocus
    val alpha = if (bright) 1f else opacity.coerceIn(0f, 1f)
    val tint = when {
        bright -> accent
        focused -> lerp(base, accent, .34f)
        selected -> lerp(base, accent, .21f)
        else -> lerp(base, accent, .045f)
    }
    val face = Brush.verticalGradient(
        0f to lerp(tint, Color.White, if (bright) .26f else .115f).copy(alpha),
        .48f to tint.copy(alpha),
        1f to lerp(tint, accent, .055f).copy(alpha)
    )
    val rim = Brush.linearGradient(
        0f to Color.White.copy(.47f * alpha),
        .39f to Color.White.copy(.10f * alpha),
        .78f to accent.copy(.20f * alpha),
        1f to Color.White.copy(.35f * alpha)
    )
    val edge = Stroke((if (focused) 2.dp else 1.dp).toPx())
    onDrawBehind {
        drawOutline(outline, face)
        if (focused) drawOutline(outline, if (bright) Color.White.copy(.8f) else accent, style = edge)
        else drawOutline(outline, rim, style = edge)
    }
}
