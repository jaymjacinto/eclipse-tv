package com.nuvio.tv.ui.screens.library

import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.ui.screens.collection.CollectionArt
import org.junit.Assert.*
import org.junit.Test

class BrowseRecoveryTest {
    private fun entry(id: String, type: String = "movie") = LibraryEntry(id, type, id, null,
        background = null, logo = null, description = null, releaseInfo = null, imdbRating = null,
        genres = emptyList(), addonBaseUrl = null)

    @Test fun coversTakePriorityOverExtraLogos() {
        val art = CollectionArt("https://example.org/cover", "https://example.org/hero",
            null, "https://example.org/logo")
        assertNotNull(art.cover)
        assertNull(art.overlay(art.cover))
        assertEquals("https://example.org/logo", art.overlay("https://example.org/hero"))
    }

    @Test fun cloudRequiresProviderAndPermission() {
        assertFalse(cloudAvailable(false, 1))
        assertFalse(cloudAvailable(true, 0))
        assertTrue(cloudAvailable(true, 1))
    }

    @Test fun progressUsesLatestEpisodeAndRemotePercent() {
        val old = WatchProgress("x", "series", "Test", null, null, null, "one", 1, 1, null, 5, 100, 20)
        val recent = old.copy(videoId = "two", episode = 2, lastWatched = 40, progressPercent = 45f)
        assertEquals(mapOf("series:x" to .45f), libraryFractions(listOf(recent, old)))
    }

    @Test fun moviesAndSeriesWithTheSameIdStaySeparate() {
        val items = listOf(entry("x"), entry("x", "series"), entry("y"))
        fun select(f: LibraryWatchedFilter) = quickSelection(items, f, setOf("x"), emptySet(),
            mapOf("series:x" to .4f, "movie:x" to .2f))
        assertEquals(listOf(items[0]), select(LibraryWatchedFilter.WATCHED).items)
        assertEquals(listOf(items[1]), select(LibraryWatchedFilter.IN_PROGRESS).items)
        assertEquals(listOf(items[2]), select(LibraryWatchedFilter.UNWATCHED).items)
        assertEquals(3, select(LibraryWatchedFilter.ALL).counts[LibraryWatchedFilter.ALL])
    }

    @Test fun emptyListsHaveNoStaleFilterCounts() {
        val selection = quickSelection(emptyList(), LibraryWatchedFilter.UNWATCHED, setOf("stale"),
            emptySet(), mapOf("series:old" to .65f))
        assertTrue(selection.counts.values.all { it == 0 })
    }
}
