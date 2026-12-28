package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.eclipseGlass
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.remember
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.tv.material3.LocalContentColor
import com.nuvio.tv.Lagoon

// A fully visible row should not move its neighbours. Leave just enough room
// for the focus outline when the remote reaches a viewport edge.
internal fun settingsScrollDistance(offset: Float, size: Float, viewport: Float): Float {
    if (size <= 0f || viewport <= 0f || size >= viewport) return 0f
    val inset = minOf(viewport * .035f, (viewport - size) / 2f)
    val delta = offset - offset.coerceIn(inset, maxOf(inset, viewport - size - inset))
    return if (kotlin.math.abs(delta) < .5f) 0f else delta
}

@OptIn(ExperimentalFoundationApi::class)
internal object SettingsScroll : BringIntoViewSpec {
    // Home's spring. The installed Compose Foundation uses it to track the latest focus
    // bounds. No queue of separate animateScrollToItem jobs.
    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override val scrollAnimationSpec = spring<Float>(dampingRatio = .95f, stiffness = 150f, visibilityThreshold = .5f)
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
        settingsScrollDistance(offset, size, containerSize)
}

// These settings rows never scale. Only the focused row's paint needs to animate.
// Keep the original focus requester, keyboard navigation and switch/button semantics.
@Composable
internal fun SettingsFocusCard(
    modifier: Modifier,
    focused: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = settingsRowShape()
    val accent = Lagoon
    val fill = settingsFocusFillColor()
    val amount = animateFloatAsState(if (focused) 1f else 0f, tween(com.nuvio.tv.ui.screens.home.Look.duration(105)), label = "settingsFocus")
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Column(modifier.eclipseGlass(shape, accent, opacity = .64f).drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val stroke = Stroke(1.8.dp.toPx())
            onDrawBehind {
                val t = amount.value
                if (t > 0f) {
                    drawOutline(outline, fill, alpha = .78f*t)
                    drawOutline(outline, accent, alpha = t, style = stroke)
                }
            }
        }.clickable(enabled = enabled, interactionSource = null, indication = null, onClick = onClick),
            content = content)
    }
}


// Prepare a few upcoming rows and retain recently viewed rows for reversals.
// A viewport-relative window stays bounded even in large expandable sections.
@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun rememberSettingsListState() = rememberLazyListState(
    cacheWindow = remember { LazyLayoutCacheWindow(.55f, .35f) }
)
