// Eclipse TV Sports port, 2026-12-24. See SPORTS-HUB.md for attribution and modifications.
package com.nuvio.tv.livetv.data

import androidx.compose.runtime.snapshotFlow
import com.nuvio.tv.EclipseStyle
import com.nuvio.tv.live.*
import com.nuvio.tv.livetv.model.*
import com.nuvio.tv.livetv.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.IdentityHashMap

internal fun isSmallLiveTvHeap(bytes: Long) = bytes <= 256L * 1024 * 1024
internal object PlaybackMemory {
    val compact = MutableStateFlow(isSmallLiveTvHeap(Runtime.getRuntime().maxMemory()))
}

// Use the current Eclipse profile and Live TV session. Never copy provider credentials into Sports.
class LiveTvPreferences internal constructor(private val store:LiveStore, style:EclipseStyle,
        private val guide:LiveTvViewModel, scope:CoroutineScope) {
    private val disk=style.prefs
    val currentProfile=style.id
    val namespace=style.account?.let { com.nuvio.tv.styleId(it) }.orEmpty()+"_"+currentProfile
    val sportsSettingsJson=MutableStateFlow(disk.getString("hub_config",null).orEmpty())
    val sportsMineJson=MutableStateFlow(disk.getString("hub_follows",null).orEmpty())
    init {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p,k ->
            if (k=="hub_follows") sportsMineJson.value=p.getString(k,null).orEmpty()
            if (k=="hub_config") sportsSettingsJson.value=p.getString(k,null).orEmpty()
        }
        disk.registerOnSharedPreferenceChangeListener(listener)
        scope.coroutineContext[Job]?.invokeOnCompletion { disk.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val sportsShowInSidebar=snapshotFlow<Boolean?> { store.sportsVisible }
    fun sportsShowInSidebarNow()=store.sportsVisible
    @Synchronized fun editSportsSettings(block:(String)->String) = synchronized(disk) {
        val next=block(disk.getString("hub_config",null).orEmpty())
        disk.edit().putString("hub_config",next).apply()
        sportsSettingsJson.value=next
    }
    @Synchronized fun editSportsMine(block:(String)->String) = synchronized(disk) {
        val next=block(disk.getString("hub_follows",null).orEmpty())
        disk.edit().putString("hub_follows",next).apply()
        sportsMineJson.value=next
    }
    val userState=guide.userState
    val settings=MutableStateFlow(guide.settings.value.copy(backupGroupBy=disk.getString("hub_group","SOURCE")!!,
        backupQualityOrder=disk.getString("hub_quality","")!!,backupSourceOrder=disk.getString("hub_source","")!!,
        backupGroupOrder=disk.getString("hub_groups","")!!,autoBackupChannel=store.options.retry))
    init {
        scope.launch {
            snapshotFlow { store.options.retry }.collect { allow ->
                settings.update { it.copy(autoBackupChannel=allow) }
                guide.playback.autoReconnect=allow
            }
        }
    }
    val playlists=snapshotFlow { if(store.enabled && store.hasChannels) listOf(PlaylistSource("local","Live TV","")) else emptyList() }
        .stateIn(scope,SharingStarted.Eagerly,emptyList())
    fun currentSettings()=settings.value
    fun updateSettings(change:(LiveTvSettings)->LiveTvSettings) {
        val next = change(settings.value)
        disk.edit().putString("hub_group",next.backupGroupBy).putString("hub_quality",next.backupQualityOrder)
            .putString("hub_source",next.backupSourceOrder).putString("hub_groups",next.backupGroupOrder).apply()
        settings.value=next
    }
    fun recordWatched(key:String) { store.lineup.firstOrNull{it.key==key}?.let(store::tune) }
}

class LiveTvChannelStore {
    val allDisplayChannels=MutableStateFlow<List<LiveChannel>>(emptyList())
}

// Publish a complete index at once. ProgramList wraps existing guide rows and converts on demand.
class EpgDatabase {
    private data class Guide(val byKey:Map<String,List<EpgProgram>>,val groups:List<Pair<List<String>,List<Show>>>,val revision:Long)
    @Volatile private var guide=Guide(emptyMap(),emptyList(),0L)
    val changes get()=guide.revision
    fun revision()=changes
    fun changedSourceStarts(previous:Long,current:Long):List<LongRange>?=if(previous==current) emptyList() else null
    internal fun replace(rows:List<Channel>) {
        val byKey=HashMap<String,List<EpgProgram>>(rows.size)
        val entries=IdentityHashMap<List<Show>,MutableList<String>>()
        for(ch in rows) if(ch.shows.isNotEmpty()) entries.getOrPut(ch.shows){arrayListOf()}.add(ch.key)
        val groups=entries.map{(shows,keys)->
            val programs=ProgramList(shows)
            keys.forEach{byKey[it]=programs}
            keys.toList() to shows
        }
        guide=Guide(byKey,groups,maxOf(changes+1,System.currentTimeMillis()))
    }
    fun scanListingsGrouped(from:Long,to:Long,minStop:Long,row:(List<String>,Long,Long,String,String?,String?)->Unit) {
        for((keys,shows) in guide.groups) for(p in shows) {
            if(p.start>=to) break
            if(p.start>=from && p.end>minStop) row(keys,p.start,p.end,p.title,p.description.ifEmpty{null},p.category.ifEmpty{null})
        }
    }
    fun range(from:Long,to:Long,light:Boolean=false,channels:Collection<String>?=null,
              checkpoint:(()->Unit)?=null):Map<String,List<EpgProgram>> {
        val all=guide.byKey
        return buildMap {
            (channels?:all.keys).forEach { key->
                checkpoint?.invoke()
                val list=all[key]?.inWindow(from,to).orEmpty()
                if(list.isNotEmpty())put(key,list)
            }
        }
    }
    fun currentProgramsAt(at:Long,channels:List<String>,checkpoint:(()->Unit)?=null):Map<String,EpgProgram> {
        val all=guide.byKey
        return buildMap { channels.forEach{key->checkpoint?.invoke(); all[key]?.atTime(at)?.let{put(key,it)}} }
    }
    fun nowNext(at:Long,channels:Collection<String>)=range(at,at+7*DAY,channels=channels).mapValues{it.value.take(2)}
}

/** True when both show every channel under the same name, number and group title. */
internal fun Choices.sameNames(other:Choices) = this===other || channelNames==other.channelNames &&
    channelNumbers==other.channelNumbers && groupNames==other.groupNames && directory.let { a -> other.directory.let { b ->
        a===b || a.sequential==b.sequential && a.words==b.words && a.cleanChannels==b.cleanChannels &&
            a.cleanGroups==b.cleanGroups && a.cleanVod==b.cleanVod
    } }

class LiveTvRepository internal constructor(private val tv:LiveStore, source:LiveTvChannelStore,
        private val database:EpgDatabase,private val scope:CoroutineScope) {
    data class Status(val loadedOnce:Boolean,val loading:Boolean,val quiet:Boolean)
    // No equals on purpose, see where it is collected.
    private class Feed(val lineup:List<Channel>,val extras:List<Channel>,val choices:Choices)
    val status=snapshotFlow{Status(tv.ready|| !tv.enabled||tv.sources.isEmpty(),tv.busy||tv.guideBusy,tv.lineup.isNotEmpty())}
        .stateIn(scope,SharingStarted.Eagerly,Status(false,false,false))
    val guideGeneration=MutableStateFlow(0L)
    val programs=MutableStateFlow<Map<String,List<EpgProgram>>>(emptyMap())
    val channels=source.allDisplayChannels
    fun guideKeyFor(key:String)=key
    fun guideReadBusy()=status.value.loading
    fun ensureLoaded(updateCheckDelayMs:Long=0){scope.launch{if(tv.enabled)tv.ensure(true)}}
    fun loadChannelsNow(keys:List<String>) {
        val time=System.currentTimeMillis()
        programs.value=database.nowNext(time,keys)
    }
    init {
        ensureLoaded()
        scope.launch {
            // Compare the lists by identity: a value check walks every channel on the main thread. Favorites,
            // hidden channels and guide options don't change what Sports reads, so they don't rebuild it.
            snapshotFlow{ Feed(if(tv.enabled) tv.lineup else emptyList(), if(tv.enabled) tv.extraSports else emptyList(),tv.options) }
                .distinctUntilChanged { a,b -> a.lineup===b.lineup && a.extras===b.extras && a.choices.sameNames(b.choices) }
                .collectLatest { feed ->
                    val (lineup,extras)=feed.lineup to feed.extras
                    withContext(Dispatchers.Default){
                        // Hidden channels stay available here. Only the Live TV page leaves them out.
                        val rows = if (extras.isEmpty()) lineup else {
                            val extraById = extras.associateByTo(linkedMapOf()) { it.key }
                            lineup.map { base ->
                                val other = extraById.remove(base.key)
                                if (other == null) base else base.copy(sources = (base.sources + other.sources).distinctBy { it.url })
                            } + extraById.values
                        }
                        val mapped=rows.mapIndexed { index,c -> c.toLive(index,feed.choices) }
                        ensureActive()
                        database.replace(rows)
                        // Publishing compares the old and new lists, so that stays off the main thread too.
                        channels.value=mapped
                        guideGeneration.value=database.changes
                    }
                }
        }
    }
    companion object { fun isPlaceholderTitle(title:String)=title.isBlank()||title.equals("No listings",true) }
}
internal object LiveTvPosterResolver {
        private val TWENTY_FOUR_SEVEN = Regex("""(?i)\b24\s*[/\\|\-x]?\s*7\b""")
        fun is247(channel: LiveChannel): Boolean =
            TWENTY_FOUR_SEVEN.containsMatchIn(channel.name) || TWENTY_FOUR_SEVEN.containsMatchIn(channel.group) ||
                // The original names too: the channel name editor ("Add common") removes "24/7"
                // from what's shown, and groups can be renamed. The playlist's own names are kept
                // in the channel's key ("playlist|tvg-id|name"), its group id and its tvg-name.
                TWENTY_FOUR_SEVEN.containsMatchIn(channel.key) || TWENTY_FOUR_SEVEN.containsMatchIn(channel.groupId) ||
                (channel.tvgName?.let { TWENTY_FOUR_SEVEN.containsMatchIn(it) } ?: false)
}
