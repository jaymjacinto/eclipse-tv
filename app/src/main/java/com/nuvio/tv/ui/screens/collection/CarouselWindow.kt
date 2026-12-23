package com.nuvio.tv.ui.screens.collection

internal fun carouselIndex(slot: Int, size: Int): Int =
    if (size == 0) 0 else ((slot % size) + size) % size

internal fun carouselSlots(center: Int, size: Int): IntRange =
    if (size >= 5) center - 3..center + 3
    else maxOf(0, center - 3)..minOf(size - 1, center + 3)

internal fun rowPosition(saved: Int, count: Int): Int =
    if (count >= 5) saved else saved.coerceIn(0, maxOf(0, count - 1))

internal fun rowHeading(title: String, index: Int): String =
    title.trim().ifEmpty { "Collection ${index + 1}" }

internal fun rowIndex(ids: List<String>, selected: String?): Int =
    ids.indexOf(selected).coerceAtLeast(0)

internal fun coverWidth(displayWidth: Int): Int =
    ((displayWidth.coerceIn(1,440) + 31) / 32 * 32).coerceIn(160,440)

internal fun groupTravel(from: Int, to: Int) =
    if (from < 0 || to < 0) 0 else to.compareTo(from)
