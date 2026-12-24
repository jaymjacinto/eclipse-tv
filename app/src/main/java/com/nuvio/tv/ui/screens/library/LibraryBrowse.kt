package com.nuvio.tv.ui.screens.library

import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.domain.model.WatchProgress

internal fun cloudAvailable(enabled: Boolean, configuredProviders: Int) =
    enabled && configuredProviders > 0

private fun resumeKey(type: String, id: String) =
    (if (type.equals("movie", true)) "movie:" else "series:") + id

internal fun LibraryEntry.resumeKey() = resumeKey(type, id)

internal fun libraryFractions(rows: List<WatchProgress>): Map<String, Float> {
    val latest = mutableMapOf<String, WatchProgress>()
    for (row in rows) {
        if (!row.isInProgress() || row.contentId.isBlank()) continue
        val key = resumeKey(row.contentType, row.contentId)
        if ((latest[key]?.lastWatched ?: Long.MIN_VALUE) <= row.lastWatched) latest[key] = row
    }
    return latest.mapValues { it.value.progressPercentage.takeIf(Float::isFinite) ?: 0f }
}

internal data class QuickSelection(val items: List<LibraryEntry>, val counts: Map<LibraryWatchedFilter, Int>)

internal fun quickSelection(
    rows: List<LibraryEntry>, selected: LibraryWatchedFilter, movies: Set<String>,
    series: Set<String>, progress: Map<String, Float>
): QuickSelection {
    val counts = LibraryWatchedFilter.entries.associateWith { 0 }.toMutableMap()
    counts[LibraryWatchedFilter.ALL] = rows.size
    val subset = if (selected == LibraryWatchedFilter.ALL) null else ArrayList<LibraryEntry>()
    for (row in rows) {
        val watched = if (row.type.equals("movie", true)) row.id in movies else row.id in series
        val category = when {
            watched -> LibraryWatchedFilter.WATCHED
            row.resumeKey() in progress -> LibraryWatchedFilter.IN_PROGRESS
            else -> LibraryWatchedFilter.UNWATCHED
        }
        counts[category] = counts.getValue(category) + 1
        if (category == selected) subset?.add(row)
    }
    return QuickSelection(subset ?: rows, counts)
}
