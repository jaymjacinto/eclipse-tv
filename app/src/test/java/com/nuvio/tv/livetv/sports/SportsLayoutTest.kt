package com.nuvio.tv.livetv.sports

import org.junit.Assert.*
import org.junit.Test

class SportsLayoutTest {
    private fun team(id: String) = StandingsRow(id, id, id, id, null, 1, emptyMap())
    @Test fun focusAndFavoritesStayInsideTheActiveTable() {
        val visible = listOf(team("a"), team("b"), team("c"))
        val marked = setOf("other", "c")
        assertEquals("b", standingsSpotlight(visible, "b", marked)?.id)
        assertEquals("c", standingsSpotlight(visible, "other", marked)?.id)
        assertEquals("a", standingsSpotlight(visible, null, emptySet())?.id)
        assertNull(standingsSpotlight(emptyList(), "a", marked))
    }
    @Test fun smallDisplaysAndPlaybackKeepWideRows() {
        assertEquals(1, fixtureColumns(720, false))
        assertEquals(2, fixtureColumns(960, false))
        assertEquals(1, fixtureColumns(960, true))
    }
    @Test fun spoilersInNetworkNamesStayHidden() {
        assertNull(fixtureNetwork(true, "Final 24-17", "24-17 replay"))
        assertNull(fixtureNetwork(true, null, "24-17 replay"))
        assertEquals("ABC", fixtureNetwork(false, "ABC", "Local"))
        assertEquals("Local", fixtureNetwork(false, " ", "Local"))
    }

    private fun group(key: String, vararg ids: String) = FixtureGroup(key, key, ids.map {
        SportsEvent(it, "football/nfl", 0L, true, GameState.PRE, it, null, null, null, null)
    })

    @Test fun restoreIncludesBothNotesHeadingsAndPartlyFilledRows() {
        val groups = listOf(group("live", "a", "b", "c"), group("today", "d"), group("tomorrow", "e", "f"))
        assertEquals(FixtureTarget("f", 8), fixtureTarget(groups, 2, 2, "f"))
        assertEquals(FixtureTarget("f", 10), fixtureTarget(groups, 1, 2, "f"))
        assertEquals(FixtureTarget("b", 1), fixtureTarget(groups, 2, 0, "b"))
    }

    @Test fun returnTracksGameAcrossSectionsAndFallsBackOnlyIfMissing() {
        val before = listOf(group("live", "a"), group("up", "b", "c"))
        val after = listOf(group("live", "a", "c"), group("up", "b"))
        assertEquals(FixtureTarget("c", 3), fixtureTarget(before, 2, 0, "c"))
        assertEquals(FixtureTarget("c", 1), fixtureTarget(after, 2, 0, "c"))
        assertEquals(FixtureTarget("a", 2), fixtureTarget(after, 2, 1, "expired"))
        assertEquals(FixtureTarget("a", 1), fixtureTarget(after, 1, 0, null))
        assertNull(fixtureTarget(emptyList(), 1, 0, "c"))
    }
}
