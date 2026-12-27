package com.nuvio.tv.livetv.sports

/** Leave room for both team names in a matchup and preserve one column next to video. */
internal fun fixtureColumns(screenDp: Int, preview: Boolean) =
    if (preview || screenDp < 800) 1 else 2

/** Never show a previous division's team when changing the table filters. */
internal fun standingsSpotlight(visible: List<StandingsRow>, focused: String?, marked: Set<String>) =
    visible.firstOrNull { it.id == focused } ?: visible.firstOrNull { it.id in marked } ?: visible.firstOrNull()

/** A provider can include the final score in the name of its channel. */
internal fun fixtureNetwork(hidden: Boolean, broadcast: String?, channel: String?): String? =
    if (hidden) null else broadcast?.takeIf { it.isNotBlank() } ?: channel

/** The same nonempty groups drive lazy rows and remote return positions. */
internal class FixtureGroup(val key: String, val label: String, val games: List<SportsEvent>)

internal data class FixtureTarget(val id: String, val row: Int)

/** Only scan the schedule when returning from a game. Each group has its own heading. */
internal fun fixtureTarget(
    groups: List<FixtureGroup>,
    columns: Int,
    leadingItems: Int,
    returnTo: String?
): FixtureTarget? {
    val first = groups.firstOrNull()?.games?.firstOrNull() ?: return null
    var row = leadingItems + 1
    if (returnTo != null) {
        for (group in groups) {
            val index = group.games.indexOfFirst { it.id == returnTo }
            if (index >= 0) return FixtureTarget(returnTo, row + index / columns)
            row += (group.games.size + columns - 1) / columns + 1
        }
    }
    return FixtureTarget(first.id, leadingItems + 1)
}

/** Index one schedule snapshot for all rows in the current standings family. */
internal fun nextGamesByTeam(events: List<SportsEvent>, family: String): Map<String, SportsEvent> {
    val next = HashMap<String, SportsEvent>()
    fun consider(team: TeamInfo?, event: SportsEvent) {
        if (team == null || SportsCatalog.teamFamily(team.leagueId) != family) return
        val prior = next[team.id]
        if (prior == null || event.startMs < prior.startMs) next[team.id] = event
    }
    for (event in events) {
        if (event.state == GameState.POST) continue
        consider(event.away?.team, event)
        consider(event.home?.team, event)
    }
    return next
}
