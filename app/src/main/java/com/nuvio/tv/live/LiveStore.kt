package com.nuvio.tv.live

import android.content.Context
import android.util.Xml
import androidx.compose.runtime.*
import com.nuvio.tv.*
import com.nuvio.tv.core.profile.ProtectedProfilePreferences
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.*
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

internal val LocalLive = staticCompositionLocalOf<LiveStore> { error("Missing TV profile") }

@Serializable
internal data class Source(val label: String, val address: String, val user: String = "",
                           val password: String = "", val epg: String = "", val onlyGuide: Boolean = false, val agent:String = "") {
    val xtream get() = user.isNotEmpty()
    fun valid() = label.isNotBlank() && label.length <= 48 && web(address) != null &&
        user.isNotBlank() == password.isNotBlank() && (epg.isBlank() || web(epg) != null) &&
        agent.length<=256 && agent.all { it in ' '..'~' } && user !in setOf(".","..") && password !in setOf(".","..") &&
        listOf(address,user,password,epg).all { it.length <= 4096 }
    fun endpoint(path: String): HttpUrl.Builder = base().addPathSegment(path)
        .addQueryParameter("username",user).addQueryParameter("password",password)
    fun playlistUrl(format: Int) = if (!xtream) address else endpoint("get.php")
        .addQueryParameter("type","m3u_plus")
        .addQueryParameter("output",if (format == 1) "ts" else "m3u8").build().toString()
    fun guides(list: Playlist?) = when {
        onlyGuide -> listOf(address)
        epg.isNotBlank() -> listOf(epg)
        xtream -> listOf(endpoint("xmltv.php").build().toString())
        else -> list?.guides.orEmpty()
    }
    override fun toString() = "TV source"
}

@Serializable
internal data class Choices(
    val channelNames:Map<String,String> = emptyMap(),
    val channelNumbers:Map<String,Int> = emptyMap(),
    val groupNames:Map<String,String> = emptyMap(),
    val hiddenGroups: Set<String> = emptySet(),
    val favorites: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
    val custom: Map<String,List<String>> = emptyMap(),
    val matches: Map<String,String> = emptyMap(),
    val directory:DirectoryOptions = DirectoryOptions(),
    val profileTint:Boolean = true, val hideNoListings:Boolean = false,
    val pictureMode:Int = 0, val posterSearch:Boolean = false, val automaticPosters:Boolean = false,
    // Derive defaults from each profile's Preview 9 consent. The new values
    // serialize independently, including changes back to false.
    val tmdbArt:Boolean = false, val guideArt:Boolean = true, val cinemetaArt:Boolean = posterSearch || automaticPosters,
    val mazeArt:Boolean = automaticPosters, val preloadArt:Boolean = automaticPosters,
    val cacheArt:Boolean = true,
    val density: Int = 1, val logos: Boolean = true, val preview: Boolean = true,
    val rememberGroup: Boolean = true, val merge: Boolean = true, val sort: Int = 0,
    val format: Int = 0, val retry: Boolean = true, val refresh: Int = 1,
    val numbers: Boolean = true,
    val order: List<String> = emptyList(), val categoryOrder: List<String> = emptyList(),
    val groupSort: Int = 0, val textSize: Int = 1, val logoSize: Int = 1, val pinned: Boolean = false,
    val details: Boolean = true, val duration: Int = 1, val startup: Int = 0, val auto: Boolean = true
) {
    fun valid(): Boolean {
        val keys = favorites + hidden + custom.values.flatten() + matches.keys
        return directory.valid() && pictureMode in 0..2 && channelNames.size+channelNumbers.size+groupNames.size<=1500 &&
            channelNames.values.all { it.length<=160 } && groupNames.values.all { it.length<=90 } &&
            hiddenGroups.size<=1500 && hiddenGroups.all { it.startsWith("list:") && it.length<=520 } && order.size<=1500 && order.distinct().size==order.size && categoryOrder.size<=1500 && keys.size <= 1500 && keys.all(channelKeyPattern::matches) &&
            custom.keys.all { it.length in 1..32 } && matches.values.all { it.length < 256 } &&
            listOf(density,sort,format,refresh,groupSort,textSize,logoSize,duration,startup).all { it in 0..2 }
    }
}

private class Limited(input: InputStream, var left: Long) : FilterInputStream(input) {
    override fun read(): Int { check(left-- > 0); return super.read() }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        check(left > 0)
        return super.read(b,off,len).also { if (it > 0) left -= it }
    }
}

// Synchronous parsers run on IO. Propagate cancellation to the active socket
// even while the provider is holding a read open.
private class Fetch {
    @Volatile var call:Call?=null
    @Volatile var stopped=false
}
private val activeFetch = ThreadLocal<Fetch>()
internal suspend fun <T> fetchIo(block:()->T):T = withContext(Dispatchers.IO) {
    suspendCancellableCoroutine { c ->
        val request=Fetch()
        c.invokeOnCancellation { request.stopped=true; request.call?.cancel() }
        activeFetch.set(request)
        try { if(c.isActive) c.resumeWith(runCatching(block)) }
        finally { activeFetch.remove() }
    }
}
private val client by lazy {
    OkHttpClient.Builder().connectTimeout(12,TimeUnit.SECONDS).readTimeout(28,TimeUnit.SECONDS)
        .callTimeout(100,TimeUnit.SECONDS).followSslRedirects(false).build()
}
internal fun <T> download(url: String, limit: Long, agent:String, block: (InputStream,String) -> T): T {
    var current = url.toHttpUrl()
    repeat(5) {
        val request = client.newCall(Request.Builder().url(current).header("User-Agent",agent.ifBlank { "Eclipse TV" }).build())
        activeFetch.get()?.let { it.call=request; if(it.stopped) throw CancellationException() }
        val response=request.execute()
        response.use {
            if (it.isRedirect) {
                val next = current.resolve(it.header("Location").orEmpty()) ?: error("Redirect")
                require(!current.isHttps || next.isHttps)
                current = next
            } else {
                if(!it.isSuccessful) throw HttpFailure(it.code)
                val body = it.body.byteStream().buffered()
                body.mark(2)
                val gzip = body.read() == 31 && body.read() == 139
                body.reset()
                return block(Limited(if (gzip) GZIPInputStream(body) else body,limit),current.toString())
            }
        }
    }
    error("Redirect loop")
}

// One instance per account and viewer. Plaintext streams never enter the appearance snapshot.
internal class LiveStore(context: Context, private val style: EclipseStyle) {
    private val owner = style.account?.let(::styleId) ?: "guest"
    private val prefs = context.getSharedPreferences("live_${owner}_${style.id}",0)
    private val vault by lazy { ProtectedProfilePreferences(context,"tv_sources_$owner","eclipse.live.$owner") }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    var shortcutsCollapsed by mutableStateOf(prefs.getBoolean("shortcutsCollapsed", false))
        private set
    fun toggleShortcuts() {
        shortcutsCollapsed = !shortcutsCollapsed
        prefs.edit().putBoolean("shortcutsCollapsed", shortcutsCollapsed).apply()
    }
    var enabled by mutableStateOf(prefs.getBoolean("enabled",false))
        private set
    var openSetup = false
    var fullscreen by mutableStateOf(false)
    var sources by mutableStateOf(emptyList<Source>())
        private set
    var options by mutableStateOf(runCatching { Json.decodeFromString<Choices>(prefs.getString("prefs",null) ?: "{}") }.getOrNull()?.takeIf { it.valid() } ?: Choices())
        private set
    var recent by mutableStateOf(prefs.getString("recent","").orEmpty().split(',').filter { it.isNotEmpty() })
        private set
    var lastGroup: String
        get() = prefs.getString("group","all") ?: "all"
        set(value) { prefs.edit().putString("group",value).apply() }
    var busy by mutableStateOf(false)
        private set
    var ready by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
        private set
    var lineup by mutableStateOf(emptyList<Channel>(),referentialEqualityPolicy())
        private set
    var stations by mutableStateOf(emptyList<Station>(),referentialEqualityPolicy())
        private set
    private var lists = emptyMap<Source,Playlist>()
    private var epgs = emptyMap<String,List<Station>>()
    private val stationLogos=scope.async(Dispatchers.IO,start=CoroutineStart.LAZY) {
        runCatching { context.assets.open("live-station-index.bin").use { StationLogos(it.readBytes()) } }.getOrNull()
    }
    suspend fun alternateLogos(ids:List<String>,names:List<String>,group:String):List<String> =
        withContext(Dispatchers.Default) { stationLogos.await()?.lookup(ids,names,group).orEmpty() }

    // Session-only memory of successful fallbacks prevents repeatedly trying
    // broken URLs on scroll. Bound the map and never write provider URLs to disk.
    val workingLogos=android.util.LruCache<String,String>(256)

    val posterHealth=PosterHealth()
    var posterGuide by mutableStateOf<PosterGuide?>(null)
        private set
    private var posterIndexJob:Job?=null
    private var indexedFeeds:Map<String,List<Station>>?=null
    var guideRevision by mutableIntStateOf(0)
        private set
    private var stamps by mutableStateOf(emptyMap<String,Long>())
    private var programCounts by mutableStateOf(emptyMap<String,Int>())
    private var issues by mutableStateOf(emptyMap<String,String>())
    private var activeGuide by mutableStateOf<String?>(null)
    data class GuideInfo(val count:Int?,val stamp:Long?,val issue:String?,val updating:Boolean)
    fun guideInfo(source:Source):GuideInfo? {
        val urls=source.guides(lists[source])
        if(urls.isEmpty())return null
        val counts=urls.mapNotNull(programCounts::get)
        return GuideInfo(if(counts.isEmpty())null else counts.sum(), urls.mapNotNull(stamps::get).minOrNull(),
            urls.firstNotNullOfOrNull(issues::get),activeGuide in urls)
    }
    private var failedFeeds by mutableStateOf(emptySet<String>())
    internal data class SourceArt(val label:String,val counts:Coverage?,val failed:Boolean)
    suspend fun artworkReport():List<SourceArt> {
        val data=epgs
        val errors=failedFeeds
        val rows=sources.flatMap { s->s.guides(lists[s]).mapIndexed { i,url->
            url to if(i==0)s.label else s.label+" · "+(i+1)
        }}.distinctBy { it.first }
        return withContext(Dispatchers.Default) {
            val now=System.currentTimeMillis()
            rows.map { (url,label)->SourceArt(label,data[url]?.let{coverage(it,now)},url in errors) }
        }
    }
    private fun indexPosters() {
        if(indexedFeeds===epgs)return
        posterIndexJob?.cancel()
        val snapshot=epgs
        indexedFeeds=snapshot
        guideRevision++
        posterGuide=null
        if(snapshot.isEmpty())return
        posterIndexJob=scope.launch {
            val index=withContext(Dispatchers.Default) { PosterGuide(snapshot.values.flatten()) }
            if(epgs===snapshot)posterGuide=index
        }
    }
    private val appContext=context.applicationContext
    private val metadataClient by lazy {
        com.nuvio.tv.core.tmdb.EclipseAccess.client(context.applicationContext).newBuilder()
            .callTimeout(5,TimeUnit.SECONDS).build()
    }
    private suspend fun tmdb(path:String):String? = fetchIo {
        if(BuildConfig.ECLIPSE_WORKER.isEmpty() && !com.nuvio.tv.core.tmdb.EclipseAccess.configured(appContext))return@fetchIo null
        val request=metadataClient.newCall(Request.Builder().url("https://api.themoviedb.org/3/$path").build())
        activeFetch.get()?.let { it.call=request; if(it.stopped)throw CancellationException() }
        request.execute().use {
            if(!it.isSuccessful)throw HttpFailure(it.code)
            val data=it.body.source()
            if(data.request(800001))null else data.readUtf8()
        }
    }
    val posters by lazy {
        PosterLibrary(File(context.cacheDir,"live-covers-${owner}_${style.id}"), valid={ bytes ->
            val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
            android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
            if(bounds.outWidth !in 32..4096 || bounds.outHeight !in 32..4096) false
            else {
                val options=android.graphics.BitmapFactory.Options().apply {
                    while(maxOf(bounds.outWidth,bounds.outHeight)/inSampleSize.coerceAtLeast(1)>256)
                        inSampleSize=inSampleSize.coerceAtLeast(1)*2
                }
                android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)?.let {
                    it.recycle()
                    true
                } ?: false
            }
        },metadata=::tmdb)
    }
    private val cache=LiveCache(context,owner+"_"+style.id)
    private var loading:Job?=null
    private var syncing:Job?=null
    private var indexing:Job?=null
    private var mapping:Job?=null
    private var builtLists:Map<Source,Playlist>?=null
    private var builtMerge=false
    private var warming:Job?=null
    private var wantGuide=false
    private var updated=0L
    private var guideUpdated=0L
    private var indexSlot=-1L
    private var indexedMinute=-1L
    private var listMessage=""
    var guideBusy by mutableStateOf(false)
        private set
    var directory by mutableStateOf(emptyList<Group>(),referentialEqualityPolicy())
        private set
    private val interval get()=listOf(1,4,12)[options.refresh]*60*MINUTE
    private fun Source.storeId()=feedId("list",address,user,password,agent,options.format.toString())
    private fun feeds() = linkedMapOf<String,String>().apply {
        for (s in sources) if (s.onlyGuide || s in lists) s.guides(lists[s]).forEach { put(it,s.agent) }
    }
    // Only read local data before the user opens Live TV. No network or
    // player work during app startup. The source vault is authoritative.
    var opening by mutableStateOf<OpeningGuide?>(null,referentialEqualityPolicy())
        private set
    var lastSelection:String?=null
        private set
    var watching:String?=null
    private var pageJob:Job?=null
    private fun identity()=feedId("opening-v2",Json.encodeToString(sources),options.format.toString(),options.merge.toString(),options.hideNoListings.toString(),options.directory.hashCode().toString())
    private var book=SourceBook(emptyList())
    var sourceRevision by mutableIntStateOf(0)
        private set
    var sourceMessage by mutableStateOf("")
        private set
    var linking by mutableStateOf(false)
        private set
    var editingSource=false
    var sourcePollMs=45000L
        private set
    private var retryVaultAt=0L
    private fun useBook(next:SourceBook) {
        book=next
        if(style.account!=null && !prefs.contains("enabled") && next.local.any{!it.onlyGuide}) enabled=true
    }
    private suspend fun saveBook(before:SourceBook,next:SourceBook) {
        busy=true
        try {
            withContext(Dispatchers.IO){ AccountSources.commit(vault,before,next) }
            useBook(next)
        } finally { busy=false }
    }

    // Automatic for signed-in viewers. A source edit, account change or stale
    // server timestamp invalidates the exchange instead of overwriting a newer list.
    suspend fun syncSources(cloud:EclipseCloud) {
        val account=style.account ?: return
        if(linking)return
        if(!ready || busy || editingSource) { sourcePollMs=5000L;return }
        linking=true
        var before=book
        fun current()=book===before && !busy && !editingSource && scope.isActive
        try {
            val remote=cloud.sourceCopy(style)
            check(current())
            if(remote==null && before.code.isEmpty() && before.local.isNotEmpty()){
                val saved=before.copy(code=AccountSources.generate())
                saveBook(before,saved)
                before=saved
            }
            val doc=remote?.settingsJson
            val envelope=doc?.get("accountKey")?.jsonPrimitive?.content
            val restored=if(envelope!=null && !before.established) {
                requireNotNull(cloud.sourceVault(style,"unwrap",envelope))
            } else null
            check(current())
            val step=withContext(Dispatchers.IO) {
                val input=if(restored==null)before else before.copy(code=restored)
                SourceExchange.step(account,input,doc,System.currentTimeMillis()) {
                    SourceExchange.device(owner)
                }
            }
            check(current())
            val key=step.next?.code?.takeIf { it.isNotEmpty() }
            val wrapped=if(key!=null && envelope==null && System.currentTimeMillis()>=retryVaultAt) {
                cloud.sourceVault(style,"wrap",key).also { if(it==null)retryVaultAt=System.currentTimeMillis()+300000L }
            } else envelope
            check(current())
            val update=SourceExchange.attachKey(step,doc,wrapped)
            update?.let { cloud.saveSources(style,it,remote?.updatedAt) }
            check(current())
            val done=step.next
            if(done==null) {
                sourcePollMs=12000L
                sourceMessage="Waiting for sources. Open Eclipse on a TV that already has them."
                return
            }
            if(done!=before) {
                if(done.local!=before.local){
                    replace(done.local,done)?.join()
                    check(book==done)
                } else saveBook(before,done)
            }
            sourcePollMs=45000L
            sourceMessage=if(done.local.isEmpty())"Connected · Add a source on any TV."
                else if(wrapped==null) "Saved. Open Eclipse on this TV once when adding another TV."
                else "Connected · ${done.local.size} sources shared across all profiles"
        } catch(e:CancellationException){throw e}
        catch(_:Exception){
            sourcePollMs=(sourcePollMs*2).coerceIn(15000L,180000L)
            sourceMessage="Sync pending. Local sources are safe. Eclipse will retry automatically."
        } finally {linking=false}
    }

    init { if(enabled) ensure(false) }

    private suspend fun restorePage(){
        if(!enabled || sources.none { !it.onlyGuide }) return
        val page=cache.loadOpening(identity()) ?: return
        if(!enabled || directory.isNotEmpty() || page.rows.any { it.key in options.hidden } ||
            page.groupKey in options.hiddenGroups || (!options.rememberGroup && page.groupKey!="all") ||
            page.groupKey != (if(options.rememberGroup) lastGroup else "all") ||
            (options.startup==2 && page.offset!=0)) return
        if(options.hideNoListings && page.rows.any { !it.hasListingNow(System.currentTimeMillis()) })return
        lastSelection=page.selection
        opening=page
        directory=page.asGroups()
    }
    fun rememberPosition(group:Group,index:Int){
        val row=group.rows.getOrNull(index) ?: return
        lastSelection=row.key
        if(opening!=null || lineup.isEmpty()) return
        pageJob?.cancel()
        pageJob=scope.launch {
            delay(300)
            val id=identity()
            val page=withContext(Dispatchers.Default) { OpeningGuide.capture(group,index,System.currentTimeMillis()) }
            cache.saveOpening(id,page)
        }
    }
    private suspend fun firstRows():((List<Stream>)->Unit)? {
        if(directory.isNotEmpty()) return null
        val cfg=options
        val task=currentCoroutineContext().job
        return { streams ->
            if(task.isActive) {
                val sample=channels(streams,emptyList(),emptyMap(),cfg.merge).filterNot { it.key in cfg.hidden }
                if(sample.isNotEmpty()) scope.launch {
                    if(enabled && !options.hideNoListings && task.isActive && directory.isEmpty() && lineup.isEmpty()) {
                        val page=OpeningGuide.capture(Group("all","All channels",sample),0,System.currentTimeMillis())
                        opening=page
                        directory=page.asGroups()
                    }
                }
            }
        }
    }
    fun close() { scope.cancel() }
    fun toggle() {
        enabled = !enabled
        prefs.edit().putBoolean("enabled",enabled).apply()
        if (!enabled) {
            pageJob?.cancel();opening=null;lastSelection=null;watching=null
            fullscreen=false
            warming?.cancel();builtLists=null;loading?.cancel();syncing?.cancel();mapping?.cancel();indexing?.cancel()
            updated=0;guideUpdated=0;wantGuide=false
            stamps=emptyMap();issues=emptyMap();programCounts=emptyMap()
            lists=emptyMap();epgs=emptyMap();failedFeeds=emptySet();posterHealth.clear();indexPosters();stations=emptyList();lineup=emptyList();directory=emptyList()
        } else ensure(true)
    }
    fun clearRecent(){
        recent=emptyList()
        prefs.edit().remove("recent").apply()
        reindex()
    }
    fun tune(channel:Channel){
        watching=channel.key
        if(recent.firstOrNull()==channel.key) return
        recent=(listOf(channel.key)+(recent-channel.key)).take(30)
        prefs.edit().putString("recent",recent.joinToString(",")).apply()
        val recents=recent
        val position=directory.indexOfFirst{it.key=="recent"}.takeIf{it>=0} ?: 1
        val all=directory.firstOrNull { it.key=="all" } ?: return
        val rows=recents.mapNotNull { all.rows.getOrNull(all.index(it)) }
        directory=directory.filterNot { it.key=="recent" }.toMutableList().apply {
            add(position.coerceAtMost(size),Group("recent","Recent",rows))
        }
    }
    fun change(next:Choices) {
        if(!next.valid()) {status="This change exceeds the saved list limit.";return}
        val old=options
        options=next
        prefs.edit().putString("prefs",Json.encodeToString(next)).apply()
        if(!enabled)return
        if(next.hideNoListings!=old.hideNoListings) {
            pageJob?.cancel()
            if(opening!=null){
                opening=null
                directory=emptyList()
            }
        }
        if(next.directory.byPlaylist!=old.directory.byPlaylist)builtLists=null
        if(next.format!=old.format) refresh()
        else if(next.matches!=old.matches || next.merge!=old.merge || next.directory.byPlaylist!=old.directory.byPlaylist) rebuild()
        else if(next.hideNoListings!=old.hideNoListings || next.hiddenGroups!=old.hiddenGroups || next.sort!=old.sort || next.groupSort!=old.groupSort || next.favorites!=old.favorites ||
            next.custom!=old.custom || next.hidden!=old.hidden || next.order!=old.order ||
            next.categoryOrder!=old.categoryOrder || next.directory.requiresIndex(old.directory) || next.channelNumbers!=old.channelNumbers || next.channelNames!=old.channelNames) reindex()
    }
    private fun reindex() {
        indexing?.cancel()
        val rows=lineup
        if(rows.isEmpty()) { if(opening==null) directory=emptyList();return }
        val cfg=options
        val rec=recent
        val now=System.currentTimeMillis()
        indexSlot=now/HALF
        indexedMinute=now/MINUTE
        indexing=scope.launch {
            try {
                val index=withContext(Dispatchers.Default) { groups(rows,cfg,rec,now) }
                if(rec==recent) {
                    opening=null
                    directory=index
                } else reindex()
            } catch(e:CancellationException){throw e}
            catch(_:Exception){status="Unable to organize channels. Try refreshing."}
        }
    }
    private fun rebuild():Job {
        mapping?.cancel()
        val requestedLists=lists
        val data=requestedLists.entries.toList()
        val guideSnapshot=epgs
        val existing=lineup.takeIf { it.isNotEmpty() && requestedLists===builtLists && options.merge==builtMerge }
        val providers=feeds().keys.mapNotNull { guideSnapshot[it] }
        val cfg=options
        return scope.launch {
            try {
                val (guide,rows,counts)=withContext(Dispatchers.Default) {
                    val all=providers.flatten()
                    val mapped=if(existing!=null) attachListings(existing,all,cfg.matches) else
                        channels(data.singleOrNull()?.value?.streams ?: data.flatMap { (src,list) ->
                            if (!cfg.directory.byPlaylist) list.streams else {
                                val prefix=src.label.replace(PLAYLIST_BREAK," ")+PLAYLIST_BREAK
                                list.streams.map { it.copy(group=prefix+it.group) }
                            }
                        },all,cfg.matches,cfg.merge)
                    Triple(all.distinctBy { it.id }.sortedBy { it.name },mapped,matchedPrograms(mapped,guideSnapshot))
                }
                programCounts=counts
                builtLists=requestedLists
                builtMerge=cfg.merge
                stations=guide
                lineup=rows
                reindex()
                indexing?.join()
                indexPosters()
            } catch(e:CancellationException){throw e}
            catch(_:Exception){status="Unable to organize this playlist."}
        }.also { mapping=it }
    }
    // Only local encrypted files are eligible for preloading. The 25-row
    // opening page remains interactive while the full directory is indexed.
    private fun warmDisk() {
        if(!enabled || sources.isEmpty() || lists.isNotEmpty() || busy || warming?.isActive==true)return
        val providers=sources.filterNot {it.onlyGuide}
        if(providers.isEmpty())return
        warming=scope.launch {
            try {
                val now=System.currentTimeMillis()
                var oldest=now
                for(provider in providers){
                    val cached=cache.loadList(provider.storeId(),firstRows()) ?: continue
                    lists=lists+(provider to cached.second)
                    oldest=minOf(oldest,cached.first)
                }
                if(lists.isNotEmpty()){
                    // Publish the directory independently of guide IO.
                    val requested=feeds()
                    // A filtered opening page already contains valid listings. Publishing a
                    // schedule-free lineup here would erase it until disk reads complete.
                    val holdPage=opening!=null && options.hideNoListings && requested.isNotEmpty()
                    val indexingJob=if(holdPage)null else rebuild()
                    var lastGuide=now
                    for((url,agent) in requested) {
                        val saved=cache.loadGuide(feedId("guide",url,agent)) ?: continue
                        epgs=epgs+(url to saved.second)
                        stamps=stamps+(url to saved.first)
                        lastGuide=minOf(lastGuide,saved.first)
                    }
                    indexingJob?.join()
                    if(holdPage || epgs.isNotEmpty()) rebuild().join()
                    if(requested.keys.all{it in epgs}) guideUpdated=lastGuide
                    if(providers.all{it in lists})updated=oldest
                    status="${lineup.size} channels"
                }
            } catch(e:CancellationException){ throw e }
            catch(_:Exception){ status="Couldn’t restore the guide. Refresh to try again." }
            warming=null
            if(wantGuide){wantGuide=false;ensure(true)}
        }
    }
    fun checkListingChanges(now:Long) {
        if(!options.hideNoListings || now/MINUTE==indexedMinute || lineup.isEmpty() || indexing?.isActive==true)return
        val data=lineup
        val previous=indexedMinute*MINUTE
        indexedMinute=now/MINUTE
        scope.launch {
            val changed=withContext(Dispatchers.Default) {
                data.any { it.hasListingNow(previous)!=it.hasListingNow(now) }
            }
            if(data===lineup && changed && options.hideNoListings)reindex()
        }
    }
    fun ensure(guide:Boolean){
        if(!ready){
            wantGuide=wantGuide || guide
            if(busy) return
            busy=true
            scope.launch {
                try {
                    val opened=withContext(Dispatchers.IO){
                        if(style.account!=null)AccountSources.open(vault)
                        else SourceBook(Json.decodeFromString<List<Source>>(vault.read(style.id,true)?:"[]").filter { it.valid() })
                    }
                    useBook(opened)
                    sources=opened.local
                    sourceRevision++
                    restorePage()
                    ready=true
                } catch(e:CancellationException){throw e}
                catch(_:Exception){ status="Couldn't open saved playlists. Try again." }
                finally { busy=false }
                if(ready && enabled && !wantGuide) warmDisk()
                if(ready && wantGuide){wantGuide=false;ensure(true)}
            }
            return
        }
        if(guide && warming?.isActive==true){ wantGuide=true;return }
        if(!guide || !enabled || sources.isEmpty() || busy) return
        val now=System.currentTimeMillis()
        if(now/HALF!=indexSlot && lineup.isNotEmpty()) reindex()
        if(updated==0L || (options.auto && now-updated>=maxOf(interval,4*60*MINUTE))) load(false)
        else if(guideUpdated==0L || (options.auto && now-guideUpdated>=interval)) startGuide(false,false)
    }
    fun replace(next:List<Source>,received:SourceBook?=null):Job?{
        if(busy || !ready)return null
        if(next.distinct().size!=next.size || next.size>AccountSources.LIMIT || next.any{!it.valid()}){
            status="Check for a duplicate or invalid source. Maximum 96 sources.";return null
        }
        busy=true
        return scope.launch {
            try {
                warming?.cancelAndJoin();warming=null;wantGuide=false
                syncing?.cancelAndJoin()
                val saved=received ?: book.copy(local=next)
                withContext(Dispatchers.IO){
                    if(style.account!=null)AccountSources.commit(vault,book,saved)
                    else vault.write(style.id,Json.encodeToString(next))
                }
                useBook(saved)
                if(received==null)sourceRevision++
                pageJob?.cancel();opening=null;lastSelection=null;watching=null;directory=emptyList()
                sources=next
                lists=lists.filterKeys { it in next }
                val urls=feeds()
                epgs=epgs.filterKeys { it in urls }
                stamps=stamps.filterKeys { it in urls }
                issues=issues.filterKeys { it in urls }
                failedFeeds=failedFeeds.intersect(urls.keys)
                updated=0;guideUpdated=0;listMessage="";status=""
                rebuild().join()
                cache.prune(next.map { it.storeId() }.toSet()+urls.map { feedId("guide",it.key,it.value) })
            } catch(e:CancellationException){throw e}
            catch(_:Exception){status="Unable to save securely on this device.";return@launch}
            finally {busy=false}
            if(enabled) refresh()
        }
    }
    fun refresh() {
        if(warming?.isActive==true){scope.launch{warming?.join();load(true)};return}
        load(true)
    }
    private fun load(force:Boolean){
        if(!enabled || busy || !ready || sources.isEmpty()) return
        busy=true
        val format=options.format
        loading=scope.launch {
            try {
                val providers=sources.filterNot { it.onlyGuide }
                val now=System.currentTimeMillis()
                var oldest=now
                if(!force && lists.isEmpty()){
                    for(s in providers){
                        val cached=cache.loadList(s.storeId(),firstRows()) ?: continue
                        lists=lists+(s to cached.second)
                        oldest=minOf(oldest,cached.first)
                    }
                    if(lists.isNotEmpty()) {
                        rebuild().join()
                        status="${lineup.size} channels"
                        startGuide(false,true)
                    }
                }
                if(!force && providers.all { it in lists } && updated==0L && lists.isNotEmpty() &&
                    (!options.auto || now-oldest<maxOf(interval,4*60*MINUTE))) {
                    updated=oldest
                    return@launch
                }
                listMessage=""
                var guideStarted=false
                for(s in providers){
                    status="Loading ${s.label}…"
                    val id=s.storeId()
                    try {
                        val early=firstRows()
                        val list=fetchIo { s.fetch(format,early) }
                        if(lists[s] !== list && withContext(Dispatchers.Default){lists[s]!=list}) {
                            lists=lists+(s to list)
                            rebuild().join()
                        }
                        // Guide downloads need not wait for a large encrypted playlist write.
                        if(providers.size==1 && !guideStarted && feeds().isNotEmpty() && !guideBusy && (force || guideUpdated==0L)){guideStarted=true;startGuide(force,false)}
                        cache.saveList(id,list)
                    } catch(e:CancellationException){throw e}
                    catch(e:Exception){ if(listMessage.isBlank())listMessage="${s.label.take(25)} · ${problem(e)}" }
                }
                if(lists.isEmpty() && opening!=null) listMessage="Saved channels only. Refresh to retry."
                updated=System.currentTimeMillis()
                status=listMessage.ifEmpty { "${lineup.size} channels" }
                if(!guideStarted && feeds().isNotEmpty() && (force || guideUpdated==0L || System.currentTimeMillis()-guideUpdated>=interval)) startGuide(force,false)
            } catch(e:CancellationException){throw e}
            catch(_:Exception){status="Couldn’t refresh channels. Check your source."}
            finally {
                busy=false
                // A fast Off → On may arrive before cancelled network work unwinds.
                if(!isActive && enabled && scope.isActive) ensure(true)
            }
        }
    }
    fun refreshGuide(source:Source) {
        if(!enabled || !ready || busy || guideBusy)return
        scope.launch {
            warming?.join()
            val targets=source.guides(lists[source]).toSet()
            if(targets.isNotEmpty() && source in sources)startGuide(true,false,targets)
        }
    }
    fun refreshGuide(){
        if(warming?.isActive==true){ scope.launch { warming?.join();startGuide(true,false) } }
        else startGuide(true,false)
    }
    private fun startGuide(force:Boolean,restore:Boolean,only:Set<String>?=null){
        if(!enabled || guideBusy || !ready)return
        val original=feeds()
        val requested=if(only==null)original else original.filterKeys{it in only}
        if(requested.isEmpty())return
        guideBusy=true
        syncing=scope.launch {
            try {
                
                val failures=mutableSetOf<String>()
                var oldest=System.currentTimeMillis()
                val now=System.currentTimeMillis()
                // Restore every local feed before waiting on any provider. Publish one
                // combined mapping rather than duplicating the lineup once per feed.
                var dirty=false
                if(restore) {
                    for((url,agent) in requested) {
                        if(url in epgs)continue
                        val cached=cache.loadGuide(feedId("guide",url,agent)) ?: continue
                        epgs=epgs+(url to cached.second)
                        stamps=stamps+(url to cached.first)
                        dirty=true
                    }
                    if(dirty) { rebuild().join(); dirty=false }
                }
                for((url,agent) in requested) {
                    val id=feedId("guide",url,agent)
                    val stamp=stamps[url]
                    if(!force && stamp!=null && url in epgs && url !in issues && (!options.auto || now-stamp<interval)){
                        oldest=minOf(oldest,stamp)
                        continue
                    }
                    activeGuide=url
                    try {
                        val data=fetchIo {download(url,320L shl 20,agent){input,base ->
                            guide(input,Xml.newPullParser(),System.currentTimeMillis(),base)
                        }}
                        ensureActive()
                        val old=epgs[url]
                        if(withContext(Dispatchers.Default){data.none { it.shows.isNotEmpty() } && old?.any { it.shows.isNotEmpty() }==true})
                            throw SourceProblem("Guide returned no programs")
                        if(withContext(Dispatchers.Default){old!=data}){
                            epgs=epgs+(url to data)
                            dirty=true
                        }
                        stamps=stamps+(url to System.currentTimeMillis())
                        issues=issues-url
                        if(dirty && (programCounts.isEmpty() || programCounts.values.all { it==0 })){
                            rebuild().join();dirty=false
                        }
                        cache.saveGuide(id,data)
                    } catch(e:CancellationException){throw e}
                    catch(e:Exception){
                        failures.add(url)
                        val reason=when(e) {
                            is HttpFailure -> "HTTP "+e.code
                            is SourceProblem -> e.note
                            is java.io.InterruptedIOException -> "Timed out"
                            is java.net.UnknownHostException -> "Server not found"
                            is IllegalArgumentException, is org.xmlpull.v1.XmlPullParserException -> "Invalid XMLTV"
                            else -> "Refresh failed"
                        }
                        issues=issues+(url to reason)
                    } finally { activeGuide=null }
                }
                if(dirty)rebuild().join()
                failedFeeds=(failedFeeds-requested.keys)+failures
                guideRevision++
                if(only==null)guideUpdated=oldest
                val rows=lineup
                val counts=withContext(Dispatchers.Default){
                    val current=System.currentTimeMillis()
                    val programs=rows.mapNotNull { it.at(current) }
                    val art=programs.count { it.artwork.isNotEmpty() || it.alternateArt.isNotEmpty() }
                    "${programs.size} on now · $art with guide art"
                }
                status=listMessage.ifEmpty {
                    if(failedFeeds.isNotEmpty()) "${rows.size} channels · ${failedFeeds.size} guide(s) need attention · See Sources"
                    else "${rows.size} channels · $counts"
                }
            } catch(e:CancellationException){throw e}
            catch(_:Exception){status="Guide unavailable. Check your XMLTV source."}
            finally {
                guideBusy=false
                if(isActive && enabled && feeds()!=original) startGuide(false,true)
                if(!isActive && enabled && !busy && scope.isActive) ensure(true)
            }
        }
    }
}
