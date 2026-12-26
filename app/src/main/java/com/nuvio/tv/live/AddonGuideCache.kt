package com.nuvio.tv.live

// One encrypted snapshot per viewer. Scope saved stations to the installed add-on
// configuration as well as the channel ID. Never serialize a manifest or stream.
internal const val ADDON_GUIDE_PAGE="addon-guide-v1"

internal fun guideCacheKeys(entries:List<TvBinding>):Map<String,String> {
    val providers=hashMapOf<String,String>()
    return entries.associate { binding ->
        val url=binding.addon.baseUrl
        binding.row.id to providers.getOrPut(url) { feedId("guide-config",url) }
    }
}

internal fun cacheStations(stations:Map<String,Station>,keys:Map<String,String>,now:Long):List<Station> {
    val result=ArrayList<Station>()
    // Stay within the shared guide decoder's 155,000 programme limit. Favor
    // near-term coverage across the lineup over the tail of very long schedules.
    val perChannel=(150000/stations.size.coerceAtLeast(1)).coerceAtMost(576)
    for((id,station) in stations) {
        val key=keys[id] ?: continue
        val shows=station.shows.asSequence().filter { it.end>now && it.start<now+2*DAY }
            .take(perChannel).map { it.copy(description=it.description.take(320),artwork="",alternateArt="") }.toList()
        if(shows.isNotEmpty())result.add(Station(key+"|"+id,"",null,shows))
    }
    return result
}

internal fun restoreStations(saved:List<Station>,entries:List<TvBinding>,keys:Map<String,String>,now:Long):Map<String,Station> {
    val rows=entries.associateBy { it.row.id }
    val result=mutableMapOf<String,Station>()
    for(station in saved) {
        val id=station.id.substringAfter('|',"")
        val row=rows[id]?.row ?: continue
        if(keys[id]!=station.id.substringBefore('|'))continue
        val shows=station.shows.filter { it.end>now && it.start<now+2*DAY && it.start<it.end }
        if(shows.isNotEmpty())result[id]=Station(id,row.name,row.logo,shows)
    }
    return result
}
