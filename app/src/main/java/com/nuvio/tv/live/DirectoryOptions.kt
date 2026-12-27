package com.nuvio.tv.live

import com.nuvio.tv.livetv.model.ChannelNameEditor
import kotlinx.serialization.Serializable

/** Profile-specific display choices. Never rewrite a provider name, stream ID or guide key. */
// The private display caches only memoize pure translations. Public choices change by copy.
@androidx.compose.runtime.Stable
@Serializable
internal data class DirectoryOptions(
    val cleanChannels:Boolean=true, val cleanGroups:Boolean=true, val cleanVod:Boolean=false,
    val words:String="", val hideStrays:Boolean=false,
    val favorites:Boolean=true, val recent:Boolean=true, val all:Boolean=true,
    val byPlaylist:Boolean=false, val counts:Boolean=true, val icons:Boolean=true,
    val sequential:Boolean=false, val checks:Int=0,
    val copies:Map<String,List<String>> = emptyMap(),
    val order:Map<String,List<String>> = emptyMap(),
    val mostWatched:Boolean=true, val watchOrder:Boolean=false, val watchFavorites:Boolean=false
) {
    fun valid()=checks in 0..2 && words.length<=512 && words.count { it==',' }<48 &&
        listOf(copies,order).all { map ->
            map.size<=1500 && map.values.sumOf { it.size }<=6000 &&
                map.all { (id,keys) -> id.startsWith("list:") && id.length<=520 &&
                    keys.distinct().size==keys.size && keys.all { channelKeyPattern.matches(it) } }
        }
    @kotlinx.serialization.Transient
    val terms=ChannelNameEditor.terms(words)
    @kotlinx.serialization.Transient
    private val labels=object:LinkedHashMap<String,String>(256,0.75f,true) {
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,String>?)=size>1024
    }
    fun channel(raw:String):String {
        synchronized(labels){labels[raw]?.let{return it}}
        val name=if(cleanChannels) automaticLabel(raw) else raw
        val result=if(terms.isEmpty()) name else ChannelNameEditor.clean(name,terms)
        synchronized(labels){labels[raw]=result}
        return result
    }
    @kotlinx.serialization.Transient
    private val groupLabels=object:LinkedHashMap<String,String>(64,0.75f,true) {
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,String>?)=size>256
    }
    fun group(raw:String):String {
        synchronized(groupLabels){ groupLabels[raw]?.let {return it} }
        val clean=if(vodLabel.containsMatchIn(raw))cleanVod else cleanGroups
        if(!clean) return raw
        val name=automaticLabel(raw,true)
        val result=if(terms.isEmpty()) name else ChannelNameEditor.clean(name,terms)
        synchronized(groupLabels){groupLabels[raw]=result}
        return result
    }
    // Display toggles and metadata checks never require sorting or walking the lineup.
    fun requiresIndex(previous:DirectoryOptions):Boolean =
        watchOrder!=previous.watchOrder || watchFavorites!=previous.watchFavorites ||
        copies!=previous.copies || order!=previous.order || hideStrays!=previous.hideStrays ||
        words!=previous.words || cleanChannels!=previous.cleanChannels ||
        cleanGroups!=previous.cleanGroups || cleanVod!=previous.cleanVod
    fun visible(id:String)=when(id) {
        "favorites"->favorites
        "recent"->recent
        MOST_WATCHED->mostWatched
        "all"->all
        else->true
    }
}
internal val channelKeyPattern=Regex("[0-9a-f]{64}")
private val vodLabel=Regex("""(?i)\b(vod|on demand|video on demand)\b""")
private val strayEpisode=Regex("""(?i)(?:^|\s)(?:S\d{1,3}\s*E\d{1,4}|\d{1,2}x\d{1,3})(?:\s|$|[.:-])""")
internal fun List<Channel>.omitStrays():List<Channel>{
    val counts=HashMap<String,Int>()
    for(row in this)for(g in row.groups)counts[g]=(counts[g] ?: 0)+1
    return filterNot { row ->
        row.groups.size==1 && counts[row.main.group]==1 && row.shows.isEmpty() &&
            row.main.id.isBlank() && strayEpisode.containsMatchIn(row.main.name)
    }
}
internal const val PLAYLIST_BREAK="⁣•⁣"
internal fun playlistPart(id:String)=id.removePrefix("list:").substringBefore(PLAYLIST_BREAK,"")
internal fun baseGroup(id:String)=id.removePrefix("list:").substringAfter(PLAYLIST_BREAK)
internal fun Choices.groupLabel(key:String):String =
    groupNames[key] ?: groupNames["list:"+baseGroup(key)] ?: directory.group(baseGroup(key))

// Count distinct saved programme records for stations actually mapped to this lineup.
// Multiple streams of one station never inflate the feed's count.
internal fun matchedPrograms(rows:List<Channel>, feeds:Map<String,List<Station>>):Map<String,Int> {
    val ids=rows.mapNotNullTo(hashSetOf()){it.station?.id?.lowercase()}
    return feeds.mapValues { (_,stations) ->
        stations.sumOf { if(it.id.lowercase() in ids)it.shows.size else 0 }
    }
}
