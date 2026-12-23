package com.nuvio.tv.ui.screens.player

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Read the two animated values only during drawing. The focus target stays the same size.
internal fun Modifier.playerProgressFill(
    progress: () -> Float,
    bufferedProgress: () -> Float,
    accent: Color,
    focused: Boolean,
    marks: FloatArray
): Modifier = drawBehind {
    val inset = 7.dp.toPx()
    val width = size.width - 2f * inset
    if (width <= 0f) return@drawBehind
    val height = (if (focused) 5.dp else 3.dp).toPx()
    val origin = Offset(inset, center.y - height / 2f)
    val corners = CornerRadius(height / 2f)
    val played = progress().coerceIn(0f, 1f)
    val buffered = bufferedProgress().coerceIn(0f, 1f)
    drawRoundRect(Color.White.copy(alpha = .25f), origin, Size(width, height), corners)
    if (buffered > played) {
        drawRoundRect(Color.White.copy(alpha = .36f), origin, Size(width * buffered, height), corners)
    }
    if (played > 0f) drawRoundRect(accent, origin, Size(width * played, height), corners)
    val gap = 2.dp.toPx()
    for (mark in marks) {
        if (mark > 0f && mark < 1f) {
            drawRect(Color.Black.copy(alpha = .75f), Offset(inset + width * mark - gap / 2f, origin.y),
                Size(gap, height))
        }
    }
    val thumb = Offset(inset + width * played, center.y)
    if (focused) drawCircle(accent.copy(alpha = .28f), 11.dp.toPx(), thumb)
    drawCircle(accent, (if (focused) 7.dp else 5.dp).toPx(), thumb)
    if (focused) drawCircle(Color.White, 3.dp.toPx(), thumb)
}
