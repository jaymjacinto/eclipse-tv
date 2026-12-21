package com.nuvio.tv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import com.nuvio.tv.Lagoon

@Composable
internal fun eclipseCanvas(): Brush {
    val base = NuvioTheme.colors.Background
    if (base == androidx.compose.ui.graphics.Color.Black) return Brush.linearGradient(listOf(base, base))
    return Brush.linearGradient(listOf(lerp(base, Lagoon, .14f), base, NuvioTheme.colors.BackgroundElevated))
}
