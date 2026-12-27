package com.nuvio.tv.live

import com.nuvio.tv.livetv.sports.FollowedTeam
import com.nuvio.tv.livetv.sports.SportsCatalog
import com.nuvio.tv.livetv.sports.SportsFollows
import com.nuvio.tv.livetv.sports.TeamInfo
import org.junit.Assert.*
import org.junit.Test

class Preview23Test {
    private fun follow(league: String, id: String) = FollowedTeam(league, id, "$league $id", id, null, null)
    private fun team(league: String, id: String) = TeamInfo(league, id, id, id, id, null, null, null, null)

    @Test fun followChecksAgreeWithOrderedSearchForAllListSizes() {
        val leagues = listOf("football/nfl", "basketball/nba", "soccer/eng.1", "soccer/cup", "tsdb/one", "rugby/a")
        for (size in listOf(0, 1, 8, 9, 32, 400)) {
            val saved = List(size) { follow(leagues[it % leagues.size], (it % 61).toString()) }
            val follows = SportsFollows(teams = saved)
            assertFalse(follows.followsTeam("soccer/cup", null))
            for (league in leagues + listOf("soccer/other", "rugby/b", "hockey/nhl")) {
                val family = SportsCatalog.teamFamily(league)
                for (id in 0..67) {
                    val key = id.toString()
                    val expected = saved.firstOrNull { it.teamId == key && SportsCatalog.teamFamily(it.leagueId) == family }
                    assertEquals(expected != null, follows.followsTeam(league, key))
                    assertSame(expected, follows.followedTeam(team(league, key)))
                }
            }
        }
    }

    @Test fun editingFollowsRebuildsIndexWithoutMixingSportsOrChangingPriority() {
        val first = follow("soccer/eng.1", "5")
        val second = follow("soccer/cup", "5")
        val sports = List(16) { follow("football/nfl", it.toString()) }
        val before = SportsFollows(teams = sports + first + second)
        val club = team("soccer/other", "5")
        assertSame(first, before.followedTeam(club))
        val after = before.copy(teams = sports + second)
        assertSame(second, after.followedTeam(club))
        assertSame(first, before.followedTeam(club))
        val restored = SportsFollows.fromJson(after.toJson())
        assertEquals(second, restored.followedTeam(club))
        assertFalse(restored.copy(teams = sports).followsTeam("soccer/cup", "5"))
        assertTrue(restored.followsTeam("football/nfl", "5"))
    }
}
