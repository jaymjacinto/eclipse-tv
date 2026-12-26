package com.nuvio.tv.live

import java.util.Locale

internal const val PUBLIC_PAGE = "public-xmltv-v1-"
internal val publicModes = listOf("Automatic", "United States", "United Kingdom", "Canada", "Australia", "Off")
private val markets = listOf("", "US", "GB", "CA", "AU")

// Keep explicitly labelled foreign feeds out of the device's default lineup.
internal fun regionalRows(rows: List<Stream>, mode: Int,
                          country: String = Locale.getDefault().country): Map<String, List<Stream>> {
    val chosen = markets.getOrNull(mode) ?: return emptyMap()
    val result = linkedMapOf<String, MutableList<Stream>>()
    for (row in rows) {
        if (!row.url.startsWith(ADDON_REF)) continue
        val market = RegionalGuide.region(row.name, row.group, chosen.ifEmpty { country })
        if (chosen.isNotEmpty() && market != chosen || market !in markets || market.isEmpty()) continue
        result.getOrPut(market) { mutableListOf() }.add(row)
    }
    return result.entries.sortedByDescending { it.value.size }.take(2).associate { it.key to it.value }
}

internal fun publicMatches(rows: List<Stream>, market: String, stations: List<Station>,
                           now: Long): Map<String, Station> {
    val index = RegionalGuide<Station>()
    // Include empty stations in collision detection too, so a partial update can't
    // silently change the intended feed when a different feed has listings.
    for (station in stations) index.add(market, station.id, station.name, station)
    return buildMap {
        for (row in rows) {
            val station = index.find(market, row.name) ?: continue
            if ((station.shows.lastOrNull()?.end ?: 0L) > now) put(row.id, station)
        }
    }
}

internal data class PublicLayer(val rows: List<Channel>, val previous: Map<String, Channel>) {
    fun addedNow(now: Long): Int = if (previous.isEmpty()) 0 else rows.count { row ->
        val before = previous[row.key]
        before != null && before.at(now) == null && row.at(now) != null
    }
}

// Rebuilt from the original native and user guides each time, never from an earlier
// public layer. Keep the actual channel identity, tuning URL and logo.
internal fun attachPublicGuide(rows: List<Channel>, matches: Map<String, Station>,
                               assigned: Map<String, String>): PublicLayer {
    if (matches.isEmpty()) return PublicLayer(rows, emptyMap())
    val previous = mutableMapOf<String, Channel>()
    val mapped = rows.map { channel ->
        val row = channel.main
        if (!row.url.startsWith(ADDON_REF) || channel.key in assigned) return@map channel
        val extra = matches[row.id] ?: return@map channel
        val shows = mergeSchedule(channel.shows, extra.shows)
        if (shows == channel.shows) return@map channel
        previous[channel.key] = channel
        val station = channel.station ?: Station(row.id, row.name, row.logo, emptyList())
        channel.copy(station = station.copy(shows = shows))
    }
    return PublicLayer(mapped, previous)
}
