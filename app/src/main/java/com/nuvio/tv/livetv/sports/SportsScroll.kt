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
import com.nuvio.tv.ui.components.NuvioScrollDefaults

/** Home's resting place for a row: its start stays [leading] from the viewport's edge. */
internal fun pinnedScrollDistance(offset: Float, size: Float, viewport: Float, leading: Float): Float {
    if (viewport <= 0f || size <= 0f) return 0f
    val distance = offset - leading.coerceAtMost((viewport - size).coerceAtLeast(0f))
    return if (kotlin.math.abs(distance) < 1f) 0f else distance
}

/**
 * Sports lists move the way Home does: the focused card holds its place and the list glides
 * under it, on Home's own spring. A held key can then never carry the highlight off screen.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SportsPinnedScrolling(leading: Dp = 6.dp, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val start = with(density) { leading.roundToPx().toFloat() }
    val spec = remember(start) {
        object : BringIntoViewSpec {
            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            override val scrollAnimationSpec = NuvioScrollDefaults.smoothScrollSpec.scrollAnimationSpec
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
                pinnedScrollDistance(offset, size, containerSize, start)
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec,
        LocalCardText provides (LocalCardText.current ?: rememberCardText()), content = content)
}

/** For a single column of rows: Home's glide and its 42% resting line. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SportsGlideScrolling(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides NuvioScrollDefaults.smoothScrollSpec,
        LocalCardText provides (LocalCardText.current ?: rememberCardText()), content = content)
}
