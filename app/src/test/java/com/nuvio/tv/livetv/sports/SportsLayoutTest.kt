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
}
