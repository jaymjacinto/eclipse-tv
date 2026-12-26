package com.nuvio.tv.livetv.sports

import com.nuvio.tv.live.*
import com.nuvio.tv.livetv.data.EpgDatabase
import org.junit.Assert.*
import org.junit.Test

class EclipseGuideAdapterTest {
    private val games = listOf(Show(100, 200, "A vs B"), Show(200, 300, "C vs D"))
    private fun channel(key: String): Channel {
        val stream = Stream(key, "Sports", "1", key, null, "https://example.invalid/$key")
        return Channel(key, stream, setOf("Sports"), listOf(stream), Station(key, key, null, games))
    }

    @Test fun sameGuideScannedOnceForTwoChannelVariants() {
        val db = EpgDatabase()
        db.replace(listOf(channel("SD"), channel("HD")))
        val found = mutableListOf<Pair<List<String>, String>>()
        db.scanListingsGrouped(100, 300, 150) { keys, _, _, title, _, _ -> found.add(keys to title) }
        assertEquals(games.map { listOf("SD","HD") to it.title }, found)
        assertEquals("C vs D", db.currentProgramsAt(200, listOf("HD"))["HD"]?.title)
        assertEquals(1, db.range(120, 200, channels = listOf("HD"))["HD"]?.size)
    }

    @Test fun clearedGuideDoesNotRetainAnotherProfilesListings() {
        val db = EpgDatabase()
        db.replace(listOf(channel("SD")))
        val previous = db.revision()
        db.replace(emptyList())
        assertTrue(db.revision() > previous)
        assertTrue(db.range(100, 300).isEmpty())
        assertTrue(db.currentProgramsAt(180, listOf("SD")).isEmpty())
    }
}
