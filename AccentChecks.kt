package com.nuvio.tv.ui.theme

import androidx.compose.ui.graphics.Color
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.Spotlight

fun main() {
    val colors = listOf(Spotlight.mint, Color(0xFF8CD6FF), Color(0xFFCCAAFF), Color(0xFFFF8989), Color(0xFFFFD279), Color(0xFFC8CBCE))
    for (theme in AppTheme.entries) {
        val base = ThemeColors.getColorPalette(theme)
        val tints = colors.map { accent ->
            val palette = base.withEclipseAccent(accent)
            check(palette.secondary == accent && palette.secondaryVariant == accent)
            check(palette.focusRing == accent && palette.focusRingGradient == listOf(accent))
            check(palette.accentGradient == listOf(accent))
            check(palette.background == base.background && palette.surface == base.surface)
            check(palette.onSecondary == Color.Black)
            palette.focusBackground
        }
        check(tints.toSet().size == colors.size)
    }
    println("Passed ${AppTheme.entries.size * colors.size} accent/theme checks")
}
