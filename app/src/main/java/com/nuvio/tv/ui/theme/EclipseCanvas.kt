package com.nuvio.tv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import com.nuvio.tv.Lagoon

@Composable
internal fun eclipseCanvas(): Brush {
    val base = NuvioTheme.colors.Background
    if (base == androidx.compose.ui.graphics.Color.Black) return Brush.linearGradient(listOf(base, base))
    val accent = Lagoon
    val elevated = NuvioTheme.colors.BackgroundElevated
    return androidx.compose.runtime.remember(base, elevated, accent) {
        Brush.linearGradient(listOf(lerp(base, accent, .15f), base, lerp(elevated, accent, .065f)))
    }
}

// Give artwork and the surrounding canvas the same low-intensity profile tint.
@Composable
internal fun homeBackground(): androidx.compose.ui.graphics.Color {
    val base=NuvioTheme.colors.Background
    return if(base==androidx.compose.ui.graphics.Color.Black)base else lerp(base,Lagoon,.095f)
}
