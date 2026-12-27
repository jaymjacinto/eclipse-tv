package com.nuvio.tv.live

import com.nuvio.tv.FrameBudget
import com.nuvio.tv.livetv.sports.*
import org.junit.Assert.*
import org.junit.Test

class Preview22Test {
    @Test fun slowRenderIsNotAScrollInterval() {
        val stats = FrameBudget()
        val t = 1_000_000_000L
        stats.direction(t)
        repeat(793) { i ->
            val start = t + 16_666_667L * i
            if (i % 6 == 0) stats.direction(start)
            stats.record(if (i == 0) 10_000_000L else 99_000_000L, 0, start, 20_000_000L)
        }
        val text = stats.readout(60)
        assertTrue(text, text.contains("792 UI gaps · p95 16.7 ms"))
        assertTrue(text, text.contains("0.1% met Android deadline"))
        assertTrue(text, text.contains("793 frames · 0.1% within 16.7 ms · p95 99 ms"))
        assertFalse(text.contains("12.5 ms"))
        assertTrue(stats.readout(120).contains("0.1% within 12.5 ms"))
    }

    @Test fun remoteBurstsExcludeIdleTimeAndMissingReports() {
        val stats = FrameBudget()
        fun frame(ms: Long, missed: Int = 0, duration: Long = 12_500_000L) =
            stats.record(duration, missed, ms * 1_000_000L, -1L)
        frame(100)
        stats.direction(400_000_000L)
        frame(350)
        frame(401)
        frame(418)
        frame(501, 2)
        frame(520, duration = -1)
        frame(590)
        frame(710)
        stats.direction(2_000_000_000L)
        frame(2001)
        frame(2022)
        val text = stats.readout(120)
        assertTrue(text, text.contains("2 UI gaps · p95 21.0 ms"))
        assertTrue(text, text.contains("9 frames · 100% within 16.7 ms · 100% within 12.5 ms"))
        assertTrue(text, text.contains("2 samples lost"))
        assertFalse(text.contains("deadline"))
    }

    @Test fun longFramesAndRareSuccessesStayVisible() {
        val stats = FrameBudget()
        repeat(3000) { stats.record(310_000_000L, 0) }
        assertTrue(stats.report().contains("0% within 16.7 ms · p95 >250 ms"))
        stats.record(9_000_000L, 0)
        assertTrue(stats.report().contains("<0.1% within 16.7 ms"))
    }

    private fun side(id: String, home: Boolean, league: String = "soccer/eng.1") =
        Side(TeamInfo(league, id, id, id, id, null, null, null, null), "0", null, false, home)

    private val game = SportsEvent("a", "soccer/eng.1", 100, true, GameState.LIVE, "Game",
        null, null, side("1", false), side("2", true))

    @Test fun scoringNeedsTwoNonBlankScoresAndAStartedGame() {
        assertTrue(game.hasScore)
        assertTrue(game.copy(state = GameState.POST).hasScore)
        assertFalse(game.copy(state = GameState.PRE).hasScore)
        assertFalse(game.copy(away = null).hasScore)
        assertFalse(game.copy(home = game.home?.copy(score = " ")).hasScore)
    }

    @Test fun standingsMatchOriginalSearchAcrossLeaguesAndTies() {
        val events = listOf(
            game.copy(id = "ended", startMs = 1, state = GameState.POST),
            game.copy(id = "other", startMs = 2, away = side("1", false, "football/nfl"), home = null),
            game.copy(id = "cup", startMs = 50, away = null, home = side("2", true, "soccer/cup")),
            game, game.copy(id = "tie"), game.copy(id = "future", state = GameState.PRE, startMs = 105)
        )
        val next = nextGamesByTeam(events, "soccer")
        assertEquals("a", next["1"]?.id)
        assertEquals("cup", next["2"]?.id)
        assertEquals("other", nextGamesByTeam(events, "football/nfl")["1"]?.id)
        assertTrue(nextGamesByTeam(events, "rugby").isEmpty())
        assertTrue(nextGamesByTeam(emptyList(), "soccer").isEmpty())
    }

    @Test fun indexedAndPerRowLookupsAgreeOnLargeSchedule() {
        val events = List(2048) { i ->
            game.copy(id = i.toString(), startMs = (i * 31L) % 1021,
                away = side((i % 64).toString(), false), home = side(((i + 3) % 64).toString(), true),
                state = GameState.entries[i % 4])
        }
        val teams = List(64) { it.toString() }
        val next = nextGamesByTeam(events, "soccer")
        for (id in teams) {
            val expected = events.filter { ev -> ev.state != GameState.POST && ev.sides.any {
                it.team.id == id && SportsCatalog.teamFamily(it.team.leagueId) == "soccer"
            } }.minByOrNull { it.startMs }
            assertSame(expected, next[id])
        }
    }

    @Test fun repeatedLogoReadsRespectSizeBucketsAndFallbacks() {
        val url = "http://a.espncdn.com/i/teamlogos/nfl/500/sea.png"
        val small = SportsImages.sized(url, 44)
        assertTrue(small!!.endsWith("&w=64&h=64"))
        assertEquals(small, SportsImages.sized(url, 64))
        assertTrue(SportsImages.sized(url, 65)!!.endsWith("&w=128&h=128"))
        repeat(2) { assertNull(SportsImages.sized("$url?v=1", 44)) }
        assertNull(SportsImages.sized(url, 513))
        assertNull(SportsImages.sized(url, 0))
    }
}
