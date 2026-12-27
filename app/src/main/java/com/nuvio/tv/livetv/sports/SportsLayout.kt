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
