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
internal fun slotOffset(slot: Int, position: Float, widths: List<Float>, gap: Float = 0f): Float {
    val bounded = position.coerceIn(slot - 3f, slot + 3f)
    // Each half slot contracts with its own card, including between stops.
    // At one step, reserve 85% of its width for the projected, tilted face.
    fun radius(i: Int): Float {
        val t = kotlin.math.abs(i - bounded).coerceIn(0f, 1f)
        return widths[carouselIndex(i, widths.size)] * (.52f - .095f * t)
    }
    fun step(i: Int) = radius(i) + radius(i + 1) + gap
    val left = kotlin.math.floor(bounded).toInt()
    var x = -(bounded - left) * step(left)
    for (i in left until slot) x += step(i)
    for (i in slot until left) x -= step(i)
    return x
}

// The live carousel and Settings must agree about per-row size overrides.
internal fun CollectionLayout.displayRow(id: String, globalSize: Int): RowLayout {
    val row = resolve(id)
    return if (mode == CardFormat.CUSTOM) row else row.copy(
        size = CardSize.entries.getOrNull(globalSize) ?: CardSize.STANDARD)
}

// The baseline is the original Collections height, before perspective.
// Compensate for focus so the selected card itself meets the size target.
internal val CardSize.bannerRatio: Float get() = when (this) {
    CardSize.SMALL -> .70f
    CardSize.STANDARD -> .75f
    CardSize.LARGE -> .80f
}
internal const val ACTIVE_SCALE = 1.04f
internal fun bandHeight(size: CardSize): Float = .82f * .80f * size.scale * size.bannerRatio / ACTIVE_SCALE
internal fun pageStart(index: Int, count: Int) = (index - 2).coerceIn(0, (count-5).coerceAtLeast(0))
