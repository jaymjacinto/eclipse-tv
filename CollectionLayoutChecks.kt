package com.nuvio.tv.ui.screens.collection

import kotlin.math.abs

fun main() {
    val rows = mapOf("stream" to RowLayout(CardFormat.BANNER, CardSize.LARGE),
        "genres" to RowLayout(CardFormat.POSTER, CardSize.SMALL), "mix" to RowLayout(CardFormat.AUTO))
    val settings = CollectionLayout(CardFormat.CUSTOM, rows)
    check(CollectionLayout().resolve("stream") == RowLayout())
    check(settings.resolve("new") == RowLayout())
    rows.forEach { (id, row) ->
        check(settings.resolve(id) == row)
        for (mode in CardFormat.entries.filter { it != CardFormat.CUSTOM }) {
            val global = settings.copy(mode = mode)
            check(global.resolve(id) == RowLayout(mode))
            check(global.copy(mode = CardFormat.CUSTOM).resolve(id) == row)
        }
    }
    check(artworkRatio(0,0,1f) == 1f)
    check(artworkRatio(16,9,1f) == 16f/9)
    check(artworkRatio(2,3,1f) == 2f/3)
    check(artworkRatio(4,3,1f) == 4f/3)
    check(artworkRatio(1,1,1.78f) == 1f)
    for (n in 1..18) {
        val widths = List(n) { listOf(150f,400f,225f)[it%3] }
        for (center in -40..40) {
            check(slotOffset(center,center.toFloat(),widths) == 0f)
            for (i in center-2..center+1) {
                for (p in listOf(center.toFloat(),center+.5f,center+1f)) {
                    val gap = slotOffset(i+1,p,widths)-slotOffset(i,p,widths)
                    val pair = widths[carouselIndex(i,n)] + widths[carouselIndex(i+1,n)]
                    check(gap >= pair * .425f - .001f && gap <= pair * .52f + .001f)
                    if (p == center.toFloat() && i == center) {
                        val expected = widths[carouselIndex(i,n)]*.52f + widths[carouselIndex(i+1,n)]*.425f
                        check(abs(gap - expected) < .001f)
                    }
                }
            }
        }
    }
    println("Layout overrides, orientation, centering and mixed width spacing passed")
}
