package com.nuvio.tv.livetv.sports

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveNowTest {
    private val now = 1_800_000_000_000L
    private val nba = "basketball/nba"
    private val college = "football/college-football"

    private fun live(id: String, league: String, team: String? = null) = SportsEvent(
        id, league, now - 3_600_000L, true, GameState.LIVE, id, null, null,
        team?.let { Side(TeamInfo(league, it, it, it, it, null, null, null, null), null, null, false, false) },
        null
    )

    @Test fun followedFootballAndBasketballAppearAlongsideCurrentCricket() {
        val cricket = live("Australia vs New Zealand", "cricket").copy(source = EventSource.GUIDE)
        val football = live("Marshall vs C Michigan", college, "Marshall")
        val nets = live("Pelicans vs Nets", nba)
        val magic = live("Raptors vs Magic", nba)
        val follows = SportsFollows(
            teams = listOf(FollowedTeam(college, "Marshall", "Marshall", "MAR", null, null)),
            leagues = setOf(nba)
        )
        val current = listOf(cricket, nets)
        val known = current + listOf(football, magic, magic, live("other season", "baseball"))
        val result = SportsEventListings.liveNow(current, known, follows, setOf(college, nba), now)
        assertEquals(listOf(football, nets, magic, cricket), result)
    }

    @Test fun aFinalOrDelayedStartBeatsAnOlderLiveCopy() {
        val known = listOf(live("ended", nba), live("waiting", nba), live("ongoing", nba))
        val current = listOf(known[0].copy(state = GameState.POST), known[1].copy(state = GameState.PRE),
            known[2].copy(title = "current"))
        assertEquals(listOf(current.last()), SportsEventListings.liveNow(
            current, known, SportsFollows(leagues = setOf(nba)), emptySet(), now))
    }

    @Test fun sourcePreferencesHiddenLeaguesAndExpiredSchedulesStillApply() {
        val guide = live("guide", nba).copy(source = EventSource.GUIDE)
        val pinned = live("pinned", nba)
        val expired = live("expired", nba).copy(endMs = now - 4 * 3_600_000L)
        val hidden = live("hidden", college)
        val follows = SportsFollows(pins = listOf(nba), listingSources = mapOf(nba to SportsListingSource.SCHEDULE))
        assertEquals(listOf(pinned), SportsEventListings.liveNow(
            listOf(guide, hidden), listOf(pinned, expired, guide, hidden), follows, setOf(college), now))
    }
}
