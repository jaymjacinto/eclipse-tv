package com.nuvio.tv.ui.screens.collection

internal enum class CardFormat(val label: String) {
    AUTO("Automatic"), BANNER("Banners"), POSTER("Posters"), CUSTOM("Custom")
}

internal enum class CardSize(val label: String, val scale: Float) {
    SMALL("Small", .8f), STANDARD("Standard", 1f), LARGE("Large", 1.2f)
}

internal data class RowLayout(
    val format: CardFormat = CardFormat.POSTER,
    val size: CardSize = CardSize.STANDARD
)

internal data class CollectionLayout(
    val mode: CardFormat = CardFormat.POSTER,
    val rows: Map<String, RowLayout> = emptyMap()
) {
    fun resolve(id: String) = if (mode == CardFormat.CUSTOM) rows[id] ?: RowLayout() else RowLayout(mode)
}

internal fun artworkRatio(width: Int, height: Int, fallback: Float): Float =
    if (width > 0 && height > 0) (width.toFloat() / height).coerceIn(2f/3, 16f/9) else fallback

// Distances use the actual widths on both sides of each gap, including wraparound.
internal fun slotOffset(slot: Int, position: Float, widths: List<Float>): Float {
    fun width(i: Int) = widths[carouselIndex(i, widths.size)]
    fun step(i: Int) = (width(i) + width(i + 1)) * .506f
    val bounded = position.coerceIn(slot - 3f, slot + 3f)
    val left = kotlin.math.floor(bounded).toInt()
    var x = -(bounded - left) * step(left)
    for (i in left until slot) x += step(i)
    for (i in slot until left) x -= step(i)
    return x
}
