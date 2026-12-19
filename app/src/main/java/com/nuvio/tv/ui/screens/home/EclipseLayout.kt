package com.nuvio.tv.ui.screens.home

// Use one decision for artwork selection, image prefetch, row sizing and focus.
internal fun eclipseWideRow(enabled: Boolean, type: String?): Boolean =
    enabled && !type.equals("series", true) && !type.equals("tv", true) &&
        !type.equals("show", true) && !type.equals("tvshow", true)

internal enum class EclipseBackdrop(val width: Int, val height: Int, val fadeMs: Int) {
    LITE(1280, 720, 0), BALANCED(1920, 1080, 180), ULTRA(3840, 2160, 260)
}

internal fun eclipseBackdrop(mode: Int, lowMemory: Boolean): EclipseBackdrop = when (mode) {
    1 -> EclipseBackdrop.LITE
    2 -> EclipseBackdrop.BALANCED
    3 -> if (lowMemory) EclipseBackdrop.BALANCED else EclipseBackdrop.ULTRA
    4 -> if (lowMemory) EclipseBackdrop.LITE else EclipseBackdrop.BALANCED
    else -> if (lowMemory) EclipseBackdrop.LITE else EclipseBackdrop.BALANCED
}
