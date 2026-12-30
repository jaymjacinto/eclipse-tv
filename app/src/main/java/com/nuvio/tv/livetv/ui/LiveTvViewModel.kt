// Nuvio + IPTV by homelessbrian and contributors, GPL-3.0. Eclipse integration 2026-12-21. See LIVE-TV-PORT.md.
package com.nuvio.tv.livetv.ui

import android.content.Context
import androidx.compose.runtime.*
import com.nuvio.tv.live.*
import com.nuvio.tv.livetv.model.*
import com.nuvio.tv.livetv.player.LiveTvPlaybackController
import com.nuvio.tv.livetv.data.CatchupUrlBuilder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

enum class LiveMenuStyle { CLASSIC, MODERN, MODERN_BLUR }
data class LiveTvUiState(
    val groups: List<ChannelGroup> = emptyList(),
    val selectedGroupId: String = ChannelGroup.ALL,
    val channels: List<LiveChannel> = emptyList(),
    val allVisibleChannels: List<LiveChannel> = emptyList(),
    val hasSources: Boolean = true,
    val searchQuery: String = "",
    /** Non-special groups in the order shown, used when the user moves a group. */
    val orderableGroupIds: List<String> = emptyList(),
    val customGroups: List<ChannelGroup> = emptyList(),
    /** Where "back" and fallbacks go: All channels, or the first group when that's hidden. */
    val defaultGroupId: String = ChannelGroup.ALL
) {
    /** The group to switch to so [channel] is in the list. */
    fun groupFor(channel: LiveChannel): String =
        if (groups.any { it.id == ChannelGroup.ALL }) ChannelGroup.ALL else groups.find{it.id==channel.groupId}?.id ?: defaultGroupId
}

internal data class LiveTvStatus(val loading:Boolean, val message:String?)

// Eclipse owns source credentials and profile lifecycle. Adapt only the visible
// rows to Nuvio + IPTV models. No extra copy of a large lineup or XMLTV guide.
internal fun Channel.toLive(index:Int, cfg:Choices):LiveChannel {
    val id="list:"+main.group
    return LiveChannel(key,"local","Live TV",cfg.channelNames[key] ?: cfg.directory.channel(main.name),main.id,main.alias,
        logo,id,cfg.groupLabel(id),numberAt(index,cfg),
        main.url, main.headers, if (sources.size <= 1) emptyList() else List(sources.size - 1) { i ->
            val alternate = sources[i + 1]
            alternate.url to alternate.headers
        },
        catchup=main.archive, logoBackups=buildList {
            for (source in sources) {
                val art = source.logo ?: continue
                if (art != this@toLive.logo && art !in this) add(art)
                if (size == 3) break
            }
        },
        stationId=station?.id,guideName=station?.name)
}
internal fun Channel.numberAt(index:Int, cfg:Choices) =
    if(cfg.directory.sequential)index+1 else cfg.channelNumbers[key] ?: main.number.toIntOrNull() ?: (index+1)

internal class ChannelRows(val group:Group, private val cfg:Choices, private val offset:Int=0):AbstractList<LiveChannel>() {
    override val size get()=group.rows.size
    fun numberIndex(number:Int):Int {
        if(cfg.directory.sequential)return (number-offset-1).takeIf{it in 0 until size} ?: -1
        group.rows.forEachIndexed { i,c->if(c.numberAt(i+offset,cfg)==number)return i }
        return -1
    }
    fun numbered(number:Int)=getOrNull(numberIndex(number))
    fun withoutListings():SearchRows {
        val hits=IntArray(size)
        var count=0
        group.rows.forEachIndexed { i,c->if(c.shows.isEmpty())hits[count++]=i }
        return SearchRows(this,hits,count)
    }
    // Reuse only the visible window. Never materialize the entire playlist for lazy keys.
    private val window=arrayOfNulls<LiveChannel>(128)
    private val indices=IntArray(window.size){-1}
    override fun get(index:Int):LiveChannel {
        val slot=index%window.size
        if(indices[slot]!=index){
            window[slot]=group.rows[index].toLive(index+offset,cfg)
            indices[slot]=index
        }
        return window[slot]!!
    }
    override fun equals(other:Any?)=this===other
    override fun hashCode()=System.identityHashCode(this)
}
// Search scans provider rows off the main thread. Only visible hits need UI models.
internal class SearchRows(private val rows:ChannelRows, private val hits:IntArray,override val size:Int):AbstractList<LiveChannel>() {
    override fun get(index:Int):LiveChannel {
        if(index !in indices) throw IndexOutOfBoundsException()
        return rows[hits[index]]
    }
    fun keyAt(index:Int)=rows.group.rows[hits[index]].key
    fun position(key:String?):Int {
        val original=rows.group.index(key)
        if(original<0) return -1
        return hits.binarySearch(original,0,size).let { if(it<0) -1 else it }
    }
    override fun equals(other:Any?)=this===other
    override fun hashCode()=System.identityHashCode(this)
}

internal fun searchRows(group:Group, prefs:Choices, term:String, offset:Int, checkActive:()->Unit):List<LiveChannel> {
    if(term.isBlank()) return emptyList()
    // Parse once per query. A text search never needs to format every channel number.
    val number = term.toIntOrNull()?.takeIf { it.toString() == term }
    val hits=IntArray(group.rows.size)
    var count=0
    group.rows.forEachIndexed { i,c ->
        if(i%64==0) checkActive()
        if((prefs.channelNames[c.key] ?: c.main.name).contains(term,true) ||
            (number != null && c.numberAt(i+offset,prefs) == number) ||
            c.shows.any { it.title.contains(term,true) }) hits[count++]=i
    }
    return SearchRows(ChannelRows(group,prefs,offset),hits,count)
}

internal fun List<LiveChannel>.rowKey(i:Int):String = when(this) {
    is ChannelRows -> group.rows[i].key
    is SearchRows -> keyAt(i)
    else -> get(i).key
}
internal fun List<LiveChannel>.keys():Set<String> = indices.mapTo(HashSet(size*2)){rowKey(it)}
internal fun List<LiveChannel>.position(key:String?):Int =
    if(this is ChannelRows) group.index(key) else if(this is SearchRows) position(key) else indexOfFirst { it.key==key }

// Only construct presentation objects for shows the viewer actually visits.
// Keep a small direct-mapped cache so a guide row never maps days of data on focus.
internal class ProgramList(private val source: List<Show>) : AbstractList<EpgProgram>() {
    override val size get() = source.size
    private val cache = arrayOfNulls<EpgProgram>(minOf(32, size))
    override fun get(index: Int): EpgProgram {
        val show = source[index]
        val slot = index % cache.size
        val cached = cache[slot]
        if (cached != null && cached.startMs == show.start) return cached
        return EpgProgram(show.start, show.end, show.title, description = show.description.ifBlank { null },
            icon = show.artwork.ifBlank { null }, alternateArt = show.alternateArt.ifBlank { null },
            category = show.category.ifBlank { null }, episode = show.episode.ifBlank { null })
            .also { cache[slot] = it }
    }
    fun firstEndingAfter(at: Long): Int {
        var lo = 0
        var hi = size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (source[mid].end <= at) lo = mid + 1 else hi = mid
        }
        return lo
    }
}

internal fun List<EpgProgram>.firstAfter(at: Long): Int {
    if (this is ProgramList) return firstEndingAfter(at)
    var lo = 0
    var hi = size
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (get(mid).stopMs <= at) lo = mid + 1 else hi = mid
    }
    return lo
}

internal fun List<EpgProgram>.inWindow(from: Long, until: Long): List<EpgProgram> {
    val start = firstAfter(from)
    var end = start
    while (end < size && get(end).startMs < until) end++
    return if (end == start) emptyList() else subList(start, end)
}

internal fun List<EpgProgram>.atTime(time: Long): EpgProgram? =
    getOrNull(firstAfter(time))?.takeIf { it.isLive(time) }

internal class Listings(private val all: Group?) {
    private val recent = object : LinkedHashMap<String,List<EpgProgram>>(64,0.75f,true) {
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,List<EpgProgram>>?) = size > 64
    }
    operator fun get(key: String): List<EpgProgram>? {
        val group = all ?: return null
        return recent.getOrPut(key) {
            val shows = group.rows.getOrNull(group.index(key))?.shows.orEmpty()
            if (shows.isEmpty()) emptyList() else ProgramList(shows)
        }
    }
}

internal class LiveTvViewModel(context:Context,private val store:LiveStore,private val scope:CoroutineScope) {
    val playback=LiveTvPlaybackController(context).apply { resolveAddon=store::resolveAddon }
    val playbackState=playback.state
    val now=MutableStateFlow(System.currentTimeMillis())
    private var selected by mutableStateOf(if(store.options.rememberGroup) store.lastGroup else "all")
    private var query by mutableStateOf("")
    private var search by mutableStateOf<List<LiveChannel>>(emptyList())
    private var searchJob:Job?=null
    private var autoStarted=false
    private var returning=false
    val menuStyle=MutableStateFlow(LiveMenuStyle.CLASSIC)
    private val cfg get()=store.options
    private val all by derivedStateOf(referentialEqualityPolicy()) { store.directory.firstOrNull{it.key=="all"} }
    private fun <T> observe(read:()->T)=snapshotFlow(read).stateIn(scope,SharingStarted.Eagerly,read())
    val settings=observe { LiveTvSettings(showGroupCounts=cfg.directory.counts,showChannelNumbers=cfg.numbers,showChannelLogos=cfg.logos,
        showPreview=cfg.preview,showProgramDetails=cfg.details,compactRows=cfg.density==0,
        rowDensity=cfg.density,guideText=cfg.textSize,logoSize=cfg.logoSize,pinned=cfg.pinned,autoPlayLastChannel=cfg.startup==1,openFullscreenOnSelect=true,
        infoBannerSeconds=when (cfg.duration) { 0 -> 3; 2 -> 8; else -> 4 },autoReconnect=cfg.retry,solidHighlight=false,
        resumeLastInPreview=cfg.startup==0 && cfg.preview,rememberLastGroup=cfg.rememberGroup) }
    private val assignments by derivedStateOf { cfg.matches.mapValues { EpgAssignment("guide",it.value) } }
    val userState=observe { LiveUserState(hiddenChannels=cfg.hidden,hiddenGroups=cfg.hiddenGroups,
        favorites=cfg.favorites,recent=store.recent,lastChannelKey=store.recent.firstOrNull(),
        previousChannelKey=store.recent.getOrNull(1),lastGroupId=selected,
        epgOverrides=assignments) }
    val status=observe { LiveTvStatus((store.busy || store.addonLoading) && store.directory.isEmpty(),store.status.ifBlank{null}) }
    val programs=snapshotFlow{all}.map{Listings(it)}.stateIn(scope,SharingStarted.Eagerly,Listings(all))
    val epgSources=snapshotFlow { store.stations }.mapLatest { stations ->
        withContext(Dispatchers.Default) {
            if(stations.isEmpty()) emptyList() else listOf(EpgSourceChannels("guide","XMLTV","Guide",
                stations.map { EpgChannelEntry(it.id,listOf(it.name),it.icon) }))
        }
    }.stateIn(scope,SharingStarted.WhileSubscribed(0),emptyList())
    fun autoMatch(key:String):EpgAssignment? {
        val g=all ?: return null
        return g.rows.getOrNull(g.index(key))?.station?.let{EpgAssignment("guide",it.id)}
    }
    private val menu by derivedStateOf {
        val groups=store.directory
        val shortcuts=shortcutNames.filter { !cfg.groupHidden(it.first) }.map { (id,name) ->
            val count=if(store.opening?.groupKey==id)store.opening?.total else groups.firstOrNull { it.key==id }?.rows?.size
            ChannelGroup(id,name,count ?: 0,true)
        }
        val items=shortcuts + groups.filter { it.key.startsWith("list:") || it.key.startsWith("custom:") }.map { ChannelGroup(it.key,cfg.groupTitle(it),
            if(it.key==store.opening?.groupKey) store.opening?.total ?: it.rows.size else it.rows.size,
            !it.key.startsWith("list:") && !it.key.startsWith("custom:")) }
        Triple(listOf(ChannelGroup(ChannelGroup.SEARCH,"Search",0,true))+items,
            items.filterNot{it.special}.map{it.id},items.filter{it.id.startsWith("custom:")})
    }
    private val allRows by derivedStateOf { all?.let {ChannelRows(it,cfg,store.opening?.offset ?: 0)} }
    private val selectedRows by derivedStateOf(structuralEqualityPolicy()) {
        val groups=store.directory
        val fallback=if(cfg.directory.all) "all" else groups.firstOrNull { it.key.startsWith("list:") && it.rows.isNotEmpty() }?.key
            ?: groups.firstOrNull { cfg.directory.visible(it.key) && it.rows.isNotEmpty() }?.key ?: "sports"
        val group=groups.firstOrNull { it.key==selected && !cfg.groupHidden(it.key) }
            ?: groups.firstOrNull { it.key==fallback } ?: all
        group to fallback
    }
    // Updates to Recent and Most Watched must not reset the active guide's scroll animation.
    private val currentGroup by derivedStateOf(referentialEqualityPolicy()) { selectedRows.first }
    private val currentRows by derivedStateOf {
        currentGroup?.let { if (it === all) allRows else ChannelRows(it, cfg, store.opening?.offset ?: 0) }
    }
    val uiState=observe {
        val group = currentGroup
        val fallback = selectedRows.second
        val isSearch=selected==ChannelGroup.SEARCH
        val (items,order,custom)=menu
        val full=allRows ?: emptyList()
        LiveTvUiState(items,
            if(isSearch) selected else group?.key ?: "all",
            if(isSearch) search else currentRows ?: emptyList(),
            full,!store.ready || store.hasChannels || store.addonLoading,query,
            order,custom,fallback)
    }
    init {
        scope.launch { playbackState.trackVisits(store::recordVisit) }
        scope.launch { while(isActive){now.value=System.currentTimeMillis();store.checkListingChanges(now.value);delay(60_000L - Math.floorMod(now.value,60_000L))} }
        scope.launch {settings.collect { playback.autoReconnect=it.autoReconnect }}
        scope.launch { snapshotFlow{all}.collect { if(selected==ChannelGroup.SEARCH) setSearchQuery(query) } }
    }
    fun selectGroup(id:String) {
        selected=id
        if(id!=ChannelGroup.SEARCH) {
            searchJob?.cancel()
            search=emptyList()
            store.lastGroup=id
        } else if(query.isNotBlank()) runSearch()
    }
    fun setSearchQuery(q:String) {
        query=q.trim()
        selected=ChannelGroup.SEARCH
        runSearch()
    }
    private fun runSearch() {
        searchJob?.cancel()
        search=emptyList()
        val group=all ?: return
        val prefs=cfg
        val term=query
        if(term.isBlank())return
        val offset=store.opening?.offset ?: 0
        searchJob=scope.launch {
            delay(85)
            search=withContext(Dispatchers.Default) {
                searchRows(group,prefs,term,offset) { ensureActive() }
            }
        }
    }
    val savedKey get()=if(cfg.startup==2)null else store.lastSelection ?: lastShown()
    fun rememberRow(rows:List<LiveChannel>,index:Int) {
        if(rows is ChannelRows && rows.group.key==selected) store.rememberPosition(rows.group,index)
    }
    val pictureMode get()=cfg.pictureMode
    fun setPictureMode(mode:Int) { store.change(cfg.copy(pictureMode=mode)) }
    fun preview(channel:LiveChannel) {
        playback.play(channel)
        val g=all ?: return
        g.rows.getOrNull(g.index(channel.key))?.let { store.tune(it) }
        val group=store.directory.firstOrNull{it.key==selected && it.index(channel.key)>=0} ?: g
        store.rememberPosition(group,group.index(channel.key))
    }
    /** The open group with its hidden channels back in their usual places, ready to be shown again. */
    suspend fun channelsWithHidden():List<LiveChannel> {
        val visible=uiState.value.channels
        val searching=selected==ChannelGroup.SEARCH
        val group=store.channelsToManage(if(searching)"all" else uiState.value.selectedGroupId) ?: return visible
        val prefs=cfg
        val term=query
        return if(searching) withContext(Dispatchers.Default) { searchRows(group,prefs,term,0) { ensureActive() } }
            else ChannelRows(group,prefs)
    }
    fun saveVisibility(rows:List<LiveChannel>,hidden:Set<String>):Boolean {
        val keys=rows.keys()
        return store.change(cfg.copy(hidden=(cfg.hidden-keys)+(hidden intersect keys)))
    }
    suspend fun categoriesWithHidden():List<CategoryRow> = store.categoryRows().orEmpty()
    fun saveCategories(rows:List<CategoryRow>,hidden:Set<String>):Boolean {
        if(!store.change(cfg.withCategories(rows,hidden))) return false
        if(cfg.groupHidden(selected)) selectGroup("all")
        return true
    }
    fun markFullscreenOpened(){returning=true}
    fun consumeReturningFromFullscreen()=returning.also{returning=false}
    fun toggleFavorite(c:LiveChannel)=store.change(cfg.copy(favorites=cfg.favorites.flip(c.key)))
    fun moveFavorite(c:LiveChannel,d:Int)=store.change(cfg.copy(favorites=cfg.favorites.move(c.key,d)))
    fun moveChannel(c:LiveChannel,d:Int){
        if(store.opening!=null) return
        val g=store.directory.firstOrNull { it.key==uiState.value.selectedGroupId } ?: return
        val i=g.index(c.key)
        if(i<0 || i+d !in g.rows.indices || maxOf(i,i+d)>=1500) return
        if(g.key.startsWith("list:")){
            val dir=cfg.directory
            val current=dir.order[g.key].orEmpty()
            val updated=g.rows.take(maxOf(i+1,i+d+1,current.size)).map{it.key}.move(c.key,d)
            store.change(cfg.copy(directory=dir.copy(order=dir.order+(g.key to updated))))
        } else store.change(cfg.copy(order=g.rows.take(maxOf(i+1,i+d+1,cfg.order.size)).map{it.key}.move(c.key,d)))
    }
    fun hideChannel(c:LiveChannel)=store.change(cfg.copy(hidden=cfg.hidden+c.key))
    fun hideGroup(id:String){
        store.change(cfg.copy(hiddenGroups=cfg.hiddenGroups+hiddenKey(id)))
        if(selected==id)selectGroup("all")
    }
    fun refresh()=store.refresh()
    fun fullEpgScan()=store.refreshGuide()
    fun setChannelEpg(c:LiveChannel,source:String,id:String){
        if(source=="guide")store.change(cfg.copy(matches=cfg.matches+(c.key to id)))
    }
    fun resetChannelEpg(c:LiveChannel)=store.change(cfg.copy(matches=cfg.matches-c.key))
    fun renameChannel(c:LiveChannel,name:String)=store.change(cfg.copy(channelNames=if(name.isBlank())cfg.channelNames-c.key else cfg.channelNames+(c.key to name.take(160))))
    fun setChannelNumber(c:LiveChannel,n:Int?)=store.change(cfg.copy(channelNumbers=if(n==null || n<=0)cfg.channelNumbers-c.key else cfg.channelNumbers+(c.key to n)))
    fun renameGroup(id:String,name:String)=store.change(cfg.copy(groupNames=if(name.isBlank())cfg.groupNames-id else cfg.groupNames+(id to name.take(90))))
    fun moveGroup(id:String,delta:Int)=store.change(cfg.copy(categoryOrder=uiState.value.orderableGroupIds.move(id,delta).take(1500)))
    private fun custom(id:String,show:Boolean=false,edit:(List<String>)->List<String>){
        val name=id.removePrefix("custom:").trim().take(32)
        if(name.isNotBlank())store.change(cfg.copy(custom=cfg.custom+(name to edit(cfg.custom[name].orEmpty())),
            hiddenGroups=if(show)cfg.hiddenGroups-hiddenKey("custom:$name") else cfg.hiddenGroups))
    }
    // A name that belongs to a hidden group brings that group back instead of adding to it unseen.
    fun createGroupWith(name:String,c:LiveChannel?)=custom(name,show=true){(it+listOfNotNull(c?.key)).distinct()}
    fun addToGroup(id:String,c:LiveChannel){
        if(!id.startsWith("list:"))return custom(id){(it+c.key).distinct()}
        val dir=cfg.directory
        val keys=(dir.copies[id].orEmpty()+c.key).distinct()
        store.change(cfg.copy(directory=dir.copy(copies=dir.copies+(id to keys))))
    }
    fun removeFromGroup(id:String,c:LiveChannel){
        if(!id.startsWith("list:"))return custom(id){it-c.key}
        val dir=cfg.directory
        val keys=dir.copies[id].orEmpty()-c.key
        store.change(cfg.copy(directory=dir.copy(copies=if(keys.isEmpty())dir.copies-id else dir.copies+(id to keys))))
    }
    fun moveInGroup(id:String,c:LiveChannel,d:Int)=custom(id){it.move(c.key,d)}
    fun deleteGroup(id:String){
        store.change(cfg.copy(custom=cfg.custom-id.removePrefix("custom:"),groupNames=cfg.groupNames-id,hiddenGroups=cfg.hiddenGroups-hiddenKey(id)))
        if(selected==id)selectGroup("all")
    }
    fun channelByKey(key:String?):LiveChannel? {
        if(cfg.directory.sequential){
            val visible=uiState.value.channels
            val position=visible.position(key)
            if(position>=0)return visible[position]
        }
        val g=all ?: return null
        val i=g.index(key)
        if (i < 0) return null
        if ((store.opening?.offset ?: 0) == 0) return allRows?.getOrNull(i)
        return g.rows.getOrNull(i)?.toLive(i,cfg)
    }
    fun currentProgram(key:String)=programs.value[key]?.atTime(now.value)
    // Sports can play channels that are hidden here, so step past the ones this page doesn't have.
    fun previousChannel()=store.recent.drop(1).firstNotNullOfOrNull(::channelByKey)
    fun channelByNumber(n:Int)=if(cfg.directory.sequential) uiState.value.channels.getOrNull(n-1) else allRows?.numbered(n)
    fun zapList()=uiState.value.channels.ifEmpty{uiState.value.allVisibleChannels}
    fun zap(key:String?,direction:Int):LiveChannel? {
        val rows=zapList()
        if(rows.isEmpty())return null
        val i=rows.position(key)
        return rows[if(i<0)0 else Math.floorMod(i+direction,rows.size)]
    }
    private fun lastShown()=cfg.hidden.let { hidden -> store.recent.firstOrNull { it !in hidden } }
    private suspend fun lastWatched():LiveChannel? {
        val key=lastShown() ?: return null
        return withTimeoutOrNull(15000){snapshotFlow{channelByKey(key)}.filterNotNull().first()}
    }
    suspend fun resumeCandidate()=if(settings.value.resumeLastInPreview)lastWatched() else null
    suspend fun autoPlayCandidate():LiveChannel? {
        if(autoStarted || !settings.value.autoPlayLastChannel)return null
        autoStarted=true
        return lastWatched()
    }
    fun playCatchup(channel: LiveChannel, program: EpgProgram): Boolean {
        val catchup = channel.catchup ?: return false
        val now = System.currentTimeMillis()
        if (!CatchupUrlBuilder.isAvailable(catchup, program.startMs, now)) return false
        val shift = settings.value.epgOffsetMinutes * 60_000L
        val url = CatchupUrlBuilder.build(channel.url, catchup, program.startMs - shift, program.stopMs - shift, now)
            ?: return false
        playback.play(channel, overrideUrl = url, catchupTitle = program.title)
        return true
    }
}
