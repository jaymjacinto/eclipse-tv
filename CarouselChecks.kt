package com.nuvio.tv.ui.screens.collection

fun main() {
    check(rowHeading(" Streaming ",0) == "Streaming")
    check(rowHeading("Genres",1) == "Genres")
    check(rowHeading(" ",2) == "Collection 3")
    val ids = listOf("streaming","genres","studios")
    val sizes = mapOf("streaming" to 12,"genres" to 32,"studios" to 4)
    val saved = mapOf("streaming" to 11,"genres" to 0,"studios" to 3)
    check(rowIndex(ids, null) == 0)
    check(rowIndex(ids, "deleted") == 0)
    check(rowIndex(ids.reversed(),"streaming") == 2)
    for (id in ids + ids.reversed()) {
        val key = ids[rowIndex(ids, id)]
        val size = sizes.getValue(key)
        val pos = rowPosition(saved.getValue(key), size)
        check(carouselIndex(pos,size) == saved.getValue(id))
        check(carouselSlots(pos,size).all { carouselIndex(it,size) in 0 until size })
    }
    check(carouselIndex(rowPosition(12,12),12) == 0)
    check(carouselIndex(rowPosition(-1,32),32) == 31)
    check(rowPosition(4,4) == 3)
    check(rowPosition(-1,4) == 0)
    check(rowPosition(13,1) == 0)
    println("Passed row titles, selection, reordering and independent navigation checks")
    var checks = 0
    for (size in 0..100) {
        val centers = if (size < 5) 0..maxOf(0, size-1) else -2*size..2*size
        for (center in centers) {
            val slots = carouselSlots(center, size)
            check(slots.count() <= 7)
            if (size == 0) {
                check(slots.isEmpty())
                continue
            }
            check(center in slots)
            val visible = slots.filter { kotlin.math.abs(it - center) <= 2 }.map { carouselIndex(it,size) }
            check(visible.distinct().size == visible.size)
            check(visible.all { it in 0 until size })
            if (size >= 5) {
                check(visible.size == 5)
                check(visible[2] == Math.floorMod(center,size))
                check(visible[3] == (visible[2]+1)%size)
                check(visible[1] == (visible[2]+size-1)%size)
            } else check(slots.toList() == (0 until size).toList())
            checks++
        }
    }
    println("Passed empty state and $checks carousel positions")
}
