package com.nuvio.tv.livetv.sports

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Move just enough to show the focused card and its outline. Do not chase an oversized card. */
internal fun edgeScrollDistance(
    offset: Float, size: Float, viewport: Float, leading: Float, trailing: Float
): Float {
    if (viewport <= 0f || size <= 0f) return 0f
    val room = (viewport - size).coerceAtLeast(0f)
    val start = leading.coerceAtMost(room)
    val end = viewport - size - trailing.coerceAtMost(room - start)
    // A card that fills the viewport can stay anywhere between the two edges.
    val distance = offset - offset.coerceIn(minOf(start, end), maxOf(start, end))
    return if (kotlin.math.abs(distance) < 1f) 0f else distance
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SportsEdgeScrolling(
    leading: Dp = 6.dp, trailing: Dp = 6.dp, content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val spec = remember(density, leading, trailing) {
        val start = with(density) { leading.roundToPx().toFloat() }
        val end = with(density) { trailing.roundToPx().toFloat() }
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
                edgeScrollDistance(offset, size, containerSize, start, end)
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}
