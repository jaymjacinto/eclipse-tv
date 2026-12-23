package com.nuvio.tv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import com.nuvio.tv.Lagoon

@Composable
internal fun eclipseCanvas(): Brush {
    val base = NuvioTheme.colors.Background
    if (base == androidx.compose.ui.graphics.Color.Black) return Brush.linearGradient(listOf(base, base))
    return Brush.linearGradient(listOf(lerp(base, Lagoon, .095f), base, lerp(NuvioTheme.colors.BackgroundElevated, Lagoon, .035f)))
}

// Give artwork and the surrounding canvas the same low-intensity profile tint.
@Composable
internal fun homeBackground(): androidx.compose.ui.graphics.Color {
    val base=NuvioTheme.colors.Background
    return if(base==androidx.compose.ui.graphics.Color.Black)base else lerp(base,Lagoon,.095f)
}
