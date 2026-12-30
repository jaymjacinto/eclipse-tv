package com.nuvio.tv.live

import android.content.Context
import android.util.Xml
import androidx.compose.runtime.*
import com.nuvio.tv.*
import com.nuvio.tv.core.profile.ProtectedProfilePreferences
import com.nuvio.tv.data.remote.supabase.SupabaseProfileSettingsBlob
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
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
    val addonChannels:Boolean = true,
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
        var remaining = 1500
        fun accepted(keys: Collection<String>): Boolean {
            remaining -= keys.size
            return remaining >= 0 && keys.all(channelKeyPattern::matches)
        }
        return directory.valid() && pictureMode in 0..2 && channelNames.size+channelNumbers.size+groupNames.size<=1500 &&
            channelNames.values.all { it.length<=160 } && groupNames.values.all { it.length<=90 } &&
            hiddenGroups.size<=1500 && hiddenGroups.all { it.startsWith("list:") && it.length<=520 } && order.size<=1500 && order.distinct().size==order.size && categoryOrder.size<=1500 && accepted(favorites) && accepted(hidden) &&
            accepted(matches.keys) && custom.values.all { accepted(it) } &&
            custom.keys.all { it.length in 1..32 } && matches.values.all { it.length < 256 } &&
            intArrayOf(density,sort,format,refresh,groupSort,textSize,logoSize,duration,startup).all { it in 0..2 }
    }
}

/** [gentle] leaves most of the connection to a channel that is playing. Only for guides, which have the time. */
internal class Limited(input: InputStream, var left: Long, gentle: Boolean = false) : FilterInputStream(input) {
    private val pace = if (gentle) com.nuvio.tv.livetv.player.LivePriority.Pace() else null
    private var waited = 0L
    override fun read(): Int { if (left-- <= 0) throw TooLarge(); return super.read() }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (left <= 0) throw TooLarge()
        waited = com.nuvio.tv.livetv.player.LivePriority.yieldTo(waited)
        pace?.step()
        // A guide read from storage has no connection to cancel.
        if (activeFetch.get()?.stopped == true) throw CancellationException()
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
        .callTimeout(100,TimeUnit.SECONDS).followSslRedirects(false).addInterceptor(AgentFallback).build()
}
// A large guide on a slow connection needs longer than a playlist. A silent server still times out.
private val patient by lazy {
    client.newBuilder().readTimeout(60,TimeUnit.SECONDS).callTimeout(20,TimeUnit.MINUTES).build()
}
/** [saved] hands over the bytes as they were sent, for a guide that is stored before it is unpacked. */
internal fun <T> download(url: String, limit: Long, agent:String, fixedHost:Boolean=false, saved:Boolean=false,
    known:GuideTag?=null, tag:(GuideTag)->Unit={}, block: (InputStream,String) -> T): T {
    val transport = if (fixedHost) client.newBuilder().followRedirects(false).apply { interceptors().clear() }.build()
        else if (saved) patient else client
    var current = url.toHttpUrl()
    repeat(5) {
        val request = transport.newCall(Request.Builder().url(current).header("User-Agent",agent.ifBlank { DEFAULT_AGENT })
            .apply { if (known!=null) header(if (known.dated) "If-Modified-Since" else "If-None-Match",known.value) }.build())
        activeFetch.get()?.let { it.call=request; if(it.stopped) throw CancellationException() }
        val response=request.execute()
        response.use {
            if (it.isRedirect) {
                val next = current.resolve(it.header("Location").orEmpty()) ?: error("Redirect")
                if (current.isHttps && !next.isHttps) throw SourceProblem("Server redirected to an insecure address")
                if (fixedHost) require(next.isHttps && next.host == current.host && next.port == current.port &&
                    next.username.isEmpty() && next.password.isEmpty())
                current = next
            } else {
                if(!it.isSuccessful) throw HttpFailure(it.code)
                (it.header("ETag")?.let { v -> GuideTag(v,false) } ?: it.header("Last-Modified")?.let { v -> GuideTag(v,true) })?.let(tag)
                val body = it.body.byteStream().buffered()
                val gzip = !saved && body.isGzip()
                return block(Limited(if (gzip) GZIPInputStream(body) else body,limit,gentle=saved),current.toString())
            }
        }
    }
    error("Redirect loop")
}

// One instance per account and viewer. Plaintext streams never enter the appearance snapshot.
internal class LiveStore(
    context: Context,
    private val style: EclipseStyle,
    protectedSources: (Context, String, String) -> ProtectedProfilePreferences = ::ProtectedProfilePreferences
) {
    private val owner = style.account?.let(::styleId) ?: "guest"
    private val prefs = context.getSharedPreferences("live_${owner}_${style.id}",0)
    private val vault by lazy { protectedSources(context,"tv_sources_$owner","eclipse.live.$owner") }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    // Local per-viewer counters never enter Choices, sync payloads or the Recent list.
    private val visits = context.getSharedPreferences("visits_${owner}_${style.id}", 0)
    private var counts: Map<String, Int>? = null
    private suspend fun watchCounts(): Map<String, Int> {
        counts?.let { return it }
        val loaded = withContext(Dispatchers.IO) {
            visits.all.mapNotNull { (key, count) ->
                if (count is Int && count > 0 && channelKeyPattern.matches(key)) key to count else null
            }.toMap()
        }
        return counts ?: loaded.also { counts = it }
    }
    var shortcutsCollapsed by mutableStateOf(prefs.getBoolean("shortcutsCollapsed", false))
        private set
    fun toggleShortcuts() {
        shortcutsCollapsed = !shortcutsCollapsed
        prefs.edit().putBoolean("shortcutsCollapsed", shortcutsCollapsed).apply()
    }
    var autoSettingsSync by mutableStateOf(prefs.getBoolean("autoSettingsSync",true))
        private set
    var settingsPending by mutableStateOf(false)
    /** More choices than one synced copy can hold. They stay saved on this TV. */
    var settingsTooLarge by mutableStateOf(false)
    fun enableSettingsSync(value:Boolean){
        autoSettingsSync=value
        prefs.edit().putBoolean("autoSettingsSync",value).apply()
    }
    var enabled by mutableStateOf(prefs.getBoolean("enabled",false))
        private set
    var sportsVisible by mutableStateOf(prefs.getBoolean("sportsVisible",false))
        private set
    fun showSports(value:Boolean) {
        sportsVisible=value
        prefs.edit().putBoolean("sportsVisible",value).apply()
    }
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
    private var writing by mutableStateOf(false)
    private var fetching by mutableStateOf(false)
    val busy get()=writing || fetching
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
    /** Whether this source's channels need a provider login, so its connections can be asked for. */
    fun login(source:Source)=source.login(lists[source]?.streams.orEmpty())
    suspend fun connections(login:Source)=withContext(Dispatchers.IO) { login.connections() }
    private var failedFeeds by mutableStateOf(emptySet<String>())
    internal data class SourceArt(val label:String,val counts:Coverage?,val issue:String?)
    suspend fun artworkReport():List<SourceArt> {
        val data=epgs
        val errors=failedFeeds
        val reasons=issues
        val rows=sources.flatMap { s->s.guides(lists[s]).mapIndexed { i,url->
            url to if(i==0)s.label else s.label+" · "+(i+1)
        }}.distinctBy { it.first }
        return withContext(Dispatchers.Default) {
            val now=System.currentTimeMillis()
            rows.map { (url,label)->SourceArt(label,data[url]?.let{coverage(it,now)},if(url in errors)reasons[url] ?: "Refresh failed" else null) }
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
            if(bounds.outWidth !in 32..4096 || bounds.outHeight !in 32..4096 || !posterShaped(bounds.outWidth,bounds.outHeight)) false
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
    private val guideTags=GuideTags(context.getSharedPreferences("live_guide_tags_"+owner+"_"+style.id,0))
    private val cache=LiveCache(context,owner+"_"+style.id)
    private var loading:Job?=null
    private var syncing:Job?=null
    private var indexing:Job?=null
    private var mapping:Job?=null
    // Do not expose addresses, headers or logins in the Sports settings store.
    private fun Source.sportKey() = feedId("sport",address,user)
    var sportsOnlyIds by mutableStateOf(prefs.getStringSet("sportsOnly", emptySet()).orEmpty().toSet())
        private set
    var extraSports by mutableStateOf(emptyList<Channel>(),referentialEqualityPolicy())
        private set
    fun isSportsOnly(source:Source) = source.sportKey() in sportsOnlyIds
    fun setSportsOnly(source:Source, value:Boolean) {
        if (source.onlyGuide || source !in sources) return
        val key = source.sportKey()
        applySportsOnly(if (value) sportsOnlyIds + key else sportsOnlyIds - key)
    }
    fun applySportsOnly(ids:Set<String>) {
        if(ids==sportsOnlyIds) return
        sportsOnlyIds=ids
        prefs.edit().putStringSet("sportsOnly",sportsOnlyIds).apply()
        if(!enabled) return
        pageJob?.cancel()
        builtLists = null
        opening = null
        directory = emptyList()
        lineup = emptyList()
        extraSports = emptyList()
        rebuild()
    }
    var publicGuideMode by mutableIntStateOf(prefs.getInt("publicGuide",0).coerceIn(0,publicModes.lastIndex))
        private set
    var publicGuideStatus by mutableStateOf("")
        private set
    var publicGuideCount by mutableIntStateOf(0)
        private set
    private var publicStations = emptyMap<String,Station>()
    private var publicLayer = PublicLayer(emptyList(),emptyMap())
    private val retryPublicAt = mutableMapOf<String,Long>()

    private fun clearPublicGuide() {
        publicStations = emptyMap()
        publicLayer = PublicLayer(emptyList(),emptyMap())
        publicGuideCount = 0
        publicGuideStatus = ""
    }

    fun choosePublicGuide(mode: Int) {
        if (mode !in publicModes.indices || mode == publicGuideMode) return
        publicGuideMode = mode
        prefs.edit().putInt("publicGuide",mode).apply()
        val hadListings = publicStations.isNotEmpty()
        clearPublicGuide()
        if (enabled && hadListings) rebuild()
    }

    // The add-on collector owns cancellation. Requests use fixed regional paths.
    suspend fun refreshPublicGuide(result: TvCatalogResult, mode: Int) {
        fun valid() = currentGuide(result) && publicGuideMode == mode
        if (!valid() || mode == publicModes.lastIndex) return
        val regions = withContext(Dispatchers.Default) { regionalRows(result.entries.map { it.row },mode) }
        if (!valid()) return
        if (regions.isEmpty()) {
            publicGuideStatus = "No supported region found. Choose a region for unlabelled channels."
            if (publicStations.isNotEmpty()) { publicStations=emptyMap(); rebuild() }
            return
        }
        val messages = linkedMapOf<String,String>()
        val collected = mutableMapOf<String,Station>()
        val pending = mutableListOf<String>()
        fun report(region:String, message:String) {
            messages[region]=message
            publicGuideStatus=messages.entries.joinToString("  ·  ") { it.key+" "+it.value }
        }
        suspend fun publish() {
            val old = publicStations
            val changed = withContext(Dispatchers.Default) { collected != old }
            if (changed && valid()) {
                publicStations=collected.toMap()
                rebuild()
            }
        }

        // Read both markets before the first network request. A failed update must
        // never evict a usable local schedule.
        for ((market,rows) in regions) {
            if (!valid()) return
            val url = requireNotNull(RegionalGuide.feed(market))
            if (url in feeds()) {
                report(market,"already configured under XMLTV")
                continue
            }
            val cached = cache.loadGuide(PUBLIC_PAGE+market)
            if (!valid()) return
            val now = System.currentTimeMillis()
            val saved = if (cached == null) emptyMap() else withContext(Dispatchers.Default) {
                publicMatches(rows,market,cached.second,now)
            }
            if (!valid()) return
            collected.putAll(saved)
            when {
                cached != null && RegionalGuide.fresh(cached.first,now) &&
                    cached.second.any { (it.shows.lastOrNull()?.end ?: 0L) > now } ->
                    report(market,if (saved.isEmpty()) "no matching schedules" else "saved guide")
                (retryPublicAt[market] ?: 0L) > now ->
                    report(market,if (saved.isEmpty()) "retry pending" else "using saved guide")
                else -> {
                    pending.add(market)
                    report(market,if (saved.isEmpty()) "checking…" else "updating saved guide…")
                }
            }
        }
        publish()
        if (pending.isEmpty()) return
        delay(2000L)
        for (market in pending) {
            if (!valid()) return
            val url = requireNotNull(RegionalGuide.feed(market))
            val rows = regions.getValue(market)
            val snapshot = lineup
            val assigned = options.matches
            val now = System.currentTimeMillis()
            val needed = withContext(Dispatchers.Default) {
                val covered = snapshot.asSequence().filter { it.main.url.startsWith(ADDON_REF) &&
                    (it.key in assigned || (it.at(now)!=null && it.at(now+2*HALF)!=null)) }
                    .map { it.main.id }.toHashSet()
                rows.any { it.id in collected || it.id !in covered }
            }
            if (!valid()) return
            if (!needed || url in feeds()) {
                report(market,"covered by other guides")
                continue
            }
            report(market,"downloading…")
            try {
                val fresh = fetchIo {
                    download(url,192L shl 20,"Eclipse TV",fixedHost=true) { input,base ->
                        guide(input,Xml.newPullParser(),now,base,publicFeed=true)
                    }
                }
                if (!valid()) return
                val matched = withContext(Dispatchers.Default) {
                    require(fresh.any { (it.shows.lastOrNull()?.end ?: 0L) > now })
                    publicMatches(rows,market,fresh,now)
                }
                if (!valid()) return
                retryPublicAt.remove(market)
                val retainingSaved = rows.any { it.id in collected && it.id !in matched }
                collected.putAll(matched)
                report(market,when {
                    matched.isNotEmpty() -> "updated"
                    rows.any { it.id in collected } -> "using saved listings"
                    else -> "no matching schedules"
                })
                publish()
                if (!valid()) return
                // Avoid replacing a useful disk page with a response that lacks
                // every previously matched schedule, even if it contains other channels.
                if (matched.isNotEmpty() || !retainingSaved) cache.saveGuide(PUBLIC_PAGE+market,fresh)
                else retryPublicAt[market]=System.currentTimeMillis()+60*MINUTE
            } catch (e:CancellationException) {
                throw e
            } catch (_:Exception) {
                if (!valid()) return
                retryPublicAt[market]=System.currentTimeMillis()+10*MINUTE
                report(market,if (rows.any { it.id in collected }) "unavailable, using saved guide" else "guide unavailable")
            }
        }
    }

    private var addonStations=emptyMap<String,Station>()
    private val lastGuideCheck=mutableMapOf<String,Long>()
    private val lastGuideMessage=mutableMapOf<String,String>()
    private var guideSave:Job?=null
    private var guideKeys=emptyMap<String,String>()
    var addonGuideSummary by mutableStateOf("")
        private set
    var addonGuideCoverage by mutableStateOf("")
        private set
    var nativeCoverage by mutableStateOf("")
        private set
    var nativeCheck by mutableStateOf("")
        private set
    var addonGuideLoading by mutableStateOf(false)
        private set

    private fun currentGuide(result:TvCatalogResult)=enabled && options.addonChannels &&
        result.entries.isNotEmpty() && addonBindings[result.entries.first().row.url]===result.entries.first()

    suspend fun restoreAddonGuide(result:TvCatalogResult) {
        val keys=withContext(Dispatchers.Default) { guideCacheKeys(result.entries) }
        if(!currentGuide(result))return
        guideKeys=keys
        val saved=cache.loadGuide(ADDON_GUIDE_PAGE)?.second ?: return
        val restored=withContext(Dispatchers.Default) {
            restoreStations(saved,result.entries,keys,System.currentTimeMillis())
        }
        if(currentGuide(result))updateAddonGuide(result,restored,fromCache=true)
    }

    // Keep disk writes off the playback path. Persist a snapshot after listings settle.
    private fun saveAddonGuide() {
        if(guideKeys.isEmpty() || addonStations.isEmpty())return
        guideSave?.cancel()
        guideSave=scope.launch {
            delay(2500)
            val snapshot=addonStations
            val keys=guideKeys
            val rows=withContext(Dispatchers.Default) { cacheStations(snapshot,keys,System.currentTimeMillis()) }
            if(rows.isNotEmpty())cache.saveGuide(ADDON_GUIDE_PAGE,rows)
        }
    }

    suspend fun refreshAddonGuide(result:TvCatalogResult) {
        val api=addonApi ?: return
        if(!currentGuide(result))return
        addonGuideLoading=true
        val report=NativeReport()
        nativeCheck=""
        try {
            coroutineScope {
                // Both the collector and timer run on Main. Coalesce fast pages so
                // a large IPTV directory is not reindexed on every network response.
                val pending=mutableMapOf<String,Station>()
                var timer:Job?=null
                fun flush() {
                    if(pending.isEmpty())return
                    updateAddonGuide(result,pending)
                    pending.clear()
                }
                AddonGuide.pages(api,result.entries,System.currentTimeMillis(),report).collect { page ->
                    AddonGuide.mergeInto(pending,page)
                    if(timer?.isActive!=true)timer=launch { delay(1500);flush() }
                }
                timer?.cancel()
                flush()
                if (currentGuide(result) && result.entries.any { it.addon.isPengu() }) {
                    nativeCheck=report.summary()
                    // When an entire grid is blank, check a small sample even if
                    // "Hide unlisted" prevents the user from focusing a channel.
                    val now=System.currentTimeMillis()
                    val pengu=result.entries.filter { it.addon.isPengu() }
                    if(!report.blocked && pengu.none { b -> addonStations[b.row.id]?.shows?.any { it.contains(now) }==true }) {
                        val sample=pengu.distinctBy { it.row.group }.take(2)
                        checkVisibleGuide(sample.map { it.row.url })
                    }
                }
            }
        } finally { addonGuideLoading=false }
    }

    suspend fun checkVisibleGuide(urls:List<String>) {
        val api=addonApi ?: return
        if(!enabled || !options.addonChannels)return
        val now=System.currentTimeMillis()
        val visible=urls.distinct().mapNotNull { addonBindings[it] }
        val focused=visible.firstOrNull() ?: return
        val entries=visible.filter { b ->
            now-(lastGuideCheck[b.row.url] ?: 0L) !in 0L..119999L &&
                addonStations[b.row.id]?.shows.orEmpty().none { it.start<=now && now<it.end }
        }.take(12)
        val label=focused.row.name.take(36)+" · "
        val current=addonStations[focused.row.id]?.shows.orEmpty().any { it.contains(now) }
        addonGuideSummary=label+when {
            current -> "Current program available"
            focused in entries -> "Checking channel…"
            else -> lastGuideMessage[focused.row.url] ?: "Waiting to retry"
        }
        if(entries.isEmpty())return
        val result=TvCatalogResult(entries,0)
        val snapshot=addonBindings
        scanVisibleGuide(entries,
            active={ scope.isActive && addonBindings===snapshot && currentGuide(result) },
            fetch={ AddonGuide.channel(api,it) }
        ) { completed ->
            val found=completed.values.mapNotNull { it.station }.associateBy { it.id }
            if(found.isNotEmpty())updateAddonGuide(result,found)
            val stamp=System.currentTimeMillis()
            for((binding,check) in completed) {
                val message=check.describe(stamp)
                lastGuideCheck[binding.row.url]=stamp
                lastGuideMessage[binding.row.url]=message
                if(binding===focused)addonGuideSummary=label+message
            }
        }
    }

    private fun updateAddonGuide(result:TvCatalogResult, guide:Map<String,Station>,fromCache:Boolean=false) {
        if(!currentGuide(result))return
        val now=System.currentTimeMillis()
        val next=addonStations.filterValues { (it.shows.lastOrNull()?.end ?: 0L)>now }.toMutableMap()
        for((id,station) in guide) {
            val old=next[id]?.shows.orEmpty().filter { it.end>now }
            val shows=when {
                old.isEmpty() -> station.shows
                fromCache -> mergeSchedule(old,station.shows)
                else -> mergeSchedule(station.shows,old)
            }
            next[id]=station.copy(shows=shows)
        }
        if(next!=addonStations) {
            addonStations=next
            if(!fromCache)saveAddonGuide()
            rebuild()
        }
    }
    private var addonBindings=emptyMap<String,TvBinding>()
    private var addonApi:com.nuvio.tv.data.remote.api.AddonApi?=null
    var addonCount by mutableIntStateOf(0)
        private set
    var addonLoading by mutableStateOf(false)
    var addonSummary by mutableStateOf("")
    var addonRefresh by mutableIntStateOf(0)
    val hasChannels get()=addonCount>0 || sources.any { !it.onlyGuide }
    fun updateAddons(api:com.nuvio.tv.data.remote.api.AddonApi?,result:TvCatalogResult) {
        val previous=addonBindings
        val changed=previous.values.map { it.row } != result.entries.map { it.row } ||
            result.entries.any { previous[it.row.url]?.addon?.baseUrl!=it.addon.baseUrl }
        guideSave?.cancel()
        guideKeys=emptyMap()
        lastGuideCheck.clear()
        lastGuideMessage.clear()
        addonGuideSummary=""
        nativeCheck=""
        nativeCoverage=""
        addonApi=api
        addonBindings=result.entries.associateBy { it.row.url }
        if(changed) {
            clearPublicGuide()
            addonGuideCoverage=""
            addonStations=addonStations.filterKeys {
                val url=ADDON_REF+it.removePrefix("addon-")
                url in addonBindings && previous[url]?.addon?.baseUrl==addonBindings[url]?.addon?.baseUrl
            }
        }
        addonCount=addonBindings.size
        if(!changed)nativeCoverage=penguCoverage(addonBindings.values,addonStations,System.currentTimeMillis())
        addonSummary=when {
            result.failures>0 -> "$addonCount channels · Some catalogs could not load. Try Refresh."
            addonCount==0 -> "No TV channels found. Try Home & Collections → Content & Discovery → Addons."
            else -> "$addonCount channels from "+result.entries.map { it.addon.displayName }.distinct().joinToString(", ")
        }
        if(enabled && changed) {
            builtLists=null
            rebuild()
        }
    }
    suspend fun resolveAddon(ch:com.nuvio.tv.livetv.model.LiveChannel):com.nuvio.tv.livetv.model.LiveChannel? {
        val binding=addonBindings[ch.url] ?: return null
        val api=addonApi ?: return null
        if(!enabled || !options.addonChannels)return null
        return LiveAddons.resolve(api,binding,ch)?.takeIf {
            scope.isActive && enabled && options.addonChannels && addonBindings[ch.url]?.addon==binding.addon
        }
    }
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
    private fun Source.storeId()=feedId("list-v2",address,user,password,agent,options.format.toString())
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
    private fun identity()=feedId("opening-v4",publicGuideMode.toString(),options.addonChannels.toString(),sportsOnlyIds.sorted().joinToString(","),Json.encodeToString(sources),options.format.toString(),options.merge.toString(),options.hideNoListings.toString(),options.directory.hashCode().toString())
    private var book=SourceBook(emptyList())
    var sourceRevision by mutableIntStateOf(0)
        private set
    var sourceMessage by mutableStateOf("")
        private set
    var linking by mutableStateOf(false)
        private set
    var editingSource by mutableStateOf(false)
    private val receipt=context.getSharedPreferences("eclipse_source_receipt_"+owner,0)
    var lastSourceSync by mutableLongStateOf(receipt.getLong("time",0L))
        private set
    private var checkedEnvelope:String?=null
    var recoveryReady by mutableStateOf(false)
        private set
    // In-memory only. Bind the TV confirmation to both copies the viewer reviewed.
    class SourceReview(val local:SourceBook,val remote:SupabaseProfileSettingsBlob?,val merge:Boolean)
    var sourceReview by mutableStateOf<SourceReview?>(null)
        private set
    var liveVerified by mutableLongStateOf(style.prefs.getLong("_liveVerified",0L))
    var sportsVerified by mutableLongStateOf(style.prefs.getLong("_sportsVerified",0L))
    var sportsPending by mutableStateOf(false)
    private var verifyOnNextCheck = false
    fun requestSources() {
        verifyOnNextCheck = true
        sourceRevision++
    }
    val sourceStatus: String get() = when {
        linking -> "Checking your account…"
        !ready && status.isNotBlank() -> status
        else -> sourceMessage.ifBlank { "Checking your sources…" }
    }

    private fun retrySources(issue: SourceIssue) {
        recoveryReady = false
        checkedEnvelope = null
        sourcePollMs = when (issue) {
            SourceIssue.CHANGED -> 1_500L
            SourceIssue.WAIT, SourceIssue.SERVER, SourceIssue.CONFIG, SourceIssue.LINKED -> 60_000L
            else -> 15_000L
        }
        sourceMessage = issue.note
    }
    var sourcePollMs=45000L
        private set

    private fun useBook(next:SourceBook) {
        book=next
        sourceReview=null
    }
    private suspend fun saveBook(before:SourceBook,next:SourceBook) {
        writing=true
        try {
            // Commit and publish together if the activity pauses during a secure write.
            withContext(NonCancellable) {
                withContext(Dispatchers.IO){ AccountSources.commit(vault,before,next) }
                useBook(next)
            }
            currentCoroutineContext().ensureActive()
        } finally { writing=false }
    }

    // Automatic for signed-in viewers. A source edit, account change or stale
    // server timestamp invalidates the exchange instead of overwriting a newer list.
    suspend fun syncSources(cloud:EclipseCloud,confirmed:SourceReview?=null) {
        val account=style.account ?: return
        if(linking)return
        if(!ready || writing) { sourcePollMs=1500L;return }
        if(confirmed!=null && (confirmed!==sourceReview || confirmed.local!==book || editingSource || fetching)) {
            retrySources(SourceIssue.CHANGED)
            return
        }
        linking=true
        val manual = verifyOnNextCheck || confirmed!=null
        verifyOnNextCheck = false
        var before=book
        var stage = SourceIssue.DOWNLOAD
        var recoveryIssue: SourceIssue? = null
        fun current()=book===before && !writing && scope.isActive
        fun offer(remote:SupabaseProfileSettingsBlob?,merge:Boolean=false) {
            if(before.local.none { !it.onlyGuide } || !current())return
            val previous=sourceReview
            if(previous==null || previous.local!==before || previous.remote!=remote || previous.merge!=merge)
                sourceReview=SourceReview(before,remote,merge)
        }
        try {
            val remote=sourceRequest { cloud.sourceCopy(style) }
            check(current())
            if(confirmed!=null && confirmed.remote!=remote) {
                sourceReview=null
                throw SourceSyncFailure(SourceIssue.CHANGED)
            }
            val repair=confirmed!=null && !confirmed.merge
            if(remote==null && !before.established && before.code.isEmpty() && before.local.isNotEmpty()){
                stage = SourceIssue.STORAGE
                val saved=before.copy(code=AccountSources.generate())
                saveBook(before,saved)
                before=saved
            }
            stage = SourceIssue.BACKUP
            val doc=if(repair)null else remote?.settingsJson
            suspend fun recover(action:String,value:String):String? {
                check(current())
                return try {
                    sourceStage(SourceIssue.KEY_SERVICE) {
                        sourceRequest(45_000L) { cloud.sourceVault(style,action,value) }
                    }
                } catch (e:SourceSyncFailure) {
                    // Older devices may still exchange a key while the service is offline.
                    recoveryIssue=e.issue
                    null
                }
            }
            val result=try {
                val input=when {
                    repair -> SourceBook(before.local,code=AccountSources.generate())
                    confirmed?.merge==true -> before.copy(baseline=emptyList())
                    else -> before
                }
                SignInSources.prepare(account,input,doc,::recover,
                    verifyExisting=manual || SignInSources.envelope(doc)!=checkedEnvelope,
                    device={ SourceExchange.device(owner) })
            } catch(e:SourceSyncFailure) {
                if(confirmed==null && SignInSources.canRepair(e.issue,doc))offer(remote)
                else sourceReview=null
                throw e
            }
            check(current())
            val step=result.step
            val update=result.update
            // On the first upgrade of a working preview, never silently remove a
            // local playlist because a previously unreachable cloud copy changed.
            if(confirmed==null && BuildConfig.APPLICATION_ID.startsWith("tv.eclipse.preview.sportshub.") &&
                !receipt.getBoolean("reviewed26",false) && step.next!=null &&
                before.local.any { !it.onlyGuide && it !in step.next.local }) {
                offer(remote,merge=true)
                recoveryReady=false
                sourceMessage="The account list would remove playlists from this TV. Review both before syncing."
                sourcePollMs=60_000L
                return
            }
            // Let QR edits upload while the session stays open. Do not replace
            // the list under an open editor or an in-flight playlist download.
            if(step.next!=null && step.next.local!=before.local && (editingSource || fetching)) {
                sourcePollMs=2000L
                sourceMessage="Waiting for the current source operation to finish…"
                return
            }
            if(repair) {
                check(result.recoverable && update!=null && step.next?.local==before.local)
                stage=SourceIssue.ARCHIVE
                if(remote!=null)sourceRequest { cloud.archiveSources(style,remote.settingsJson) }
                check(current() && !editingSource && !fetching)
            }
            stage = SourceIssue.UPLOAD
            update?.let { sourceRequest { cloud.saveSources(style,it,remote?.updatedAt) } }
            check(current())
            if(update!=null && result.recoverable && (repair || doc?.get("accountKey")==null)) {
                // Exercise the fresh-install path using a new read, without this TV's key.
                stage=SourceIssue.VERIFY
                val uploaded=sourceRequest { cloud.sourceCopy(style) }?.settingsJson
                check(uploaded!=null && uploaded==update)
                val fresh=SignInSources.prepare(account,SourceBook(emptyList()),uploaded,::recover,true) {
                    error("Expected sign-in recovery")
                }
                check(current() && fresh.recoverable && fresh.update==null && fresh.step.next?.local==step.next?.local)
            }
            val done=step.next
            if(done==null) {
                sourcePollMs=12000L
                recoveryReady=false
                // A newly posted request changes the revision. Wait for the next pull
                // before offering repair against that exact snapshot.
                if(update==null && SignInSources.canRepair(SourceIssue.LEGACY,doc))offer(remote) else sourceReview=null
                sourceMessage=SourceIssue.LEGACY.note
                return
            }
            sourceReview=null
            stage = SourceIssue.STORAGE
            if(done!=before) {
                if(done.local!=before.local){
                    if(editingSource || fetching) { sourcePollMs=2000L; return }
                    replace(done.local,done)?.join()
                    check(book==done)
                } else saveBook(before,done)
            }
            recoveryReady=result.recoverable
            checkedEnvelope=if(result.recoverable) (update ?: doc)?.get("accountKey")?.jsonPrimitive?.content else null
            sourcePollMs=if(!result.recoverable && done.local.isNotEmpty())15000L else 45000L
            if(result.recoverable || (doc == null && done.local.isEmpty())) {
                lastSourceSync=System.currentTimeMillis()
                receipt.edit().putLong("time",lastSourceSync).putBoolean("reviewed26",true).apply()
            }
            sourceMessage=when {
                done.local.isEmpty() -> "No playlists or guides in this account’s backup. Check sync on the installation with your channels."
                !result.recoverable -> recoveryIssue?.note ?: "Saved locally · Retrying automatic recovery setup…"
                else -> "Ready for sign-in · "+done.local.count { !it.onlyGuide }+" playlists · "+
                    done.local.count { it.onlyGuide || it.epg.isNotBlank() }+" configured guides"
            }
        } catch(e:CancellationException){
            currentCoroutineContext().ensureActive()
            retrySources(SourceIssue.TIMEOUT)
        } catch(e: SourceSyncFailure) {
            if(stage!=SourceIssue.BACKUP)sourceReview=null
            retrySources(e.issue)
        } catch(_:SignInSources.Pending){
            sourceReview=null
            retrySources(recoveryIssue ?: SourceIssue.UNAVAILABLE)
        } catch(_:Exception){
            sourceReview=null
            retrySources(if (current()) stage else SourceIssue.CHANGED)
        } finally {linking=false}
    }

    init { if(enabled) ensure(false) }

    private suspend fun restorePage(){
        if(!enabled || sources.none { !it.onlyGuide }) return
        val page=cache.loadOpening(identity()) ?: return
        if(!enabled || page.groupKey == MOST_WATCHED || directory.isNotEmpty() || page.rows.any { it.key in options.hidden } ||
            options.groupHidden(page.groupKey) || (!options.rememberGroup && page.groupKey!="all") ||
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
        if(group.key == MOST_WATCHED) return
        pageJob=scope.launch {
            delay(300)
            val id=identity()
            val page=withContext(Dispatchers.Default) { OpeningGuide.capture(group,index,System.currentTimeMillis()) }
            cache.saveOpening(id,page)
        }
    }
    private suspend fun firstRows():((List<Stream>)->Unit)? {
        if(directory.isNotEmpty() || sportsOnlyIds.isNotEmpty()) return null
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
    // Visibility lists are built on demand from the whole lineup, never from the filtered guide.
    private suspend fun loadedLineup():List<Channel>? {
        if(lineup.isEmpty()) ensure(false)
        return withTimeoutOrNull(12_000) { snapshotFlow { lineup }.first { it.isNotEmpty() } }
    }
    suspend fun categoryRows():List<CategoryRow>? {
        val rows=loadedLineup() ?: return null
        val cfg=options
        val rec=recent
        val visits=watchCounts()
        return withContext(Dispatchers.Default) { categoryRows(rows,cfg,rec,System.currentTimeMillis(),visits) }
    }
    suspend fun channelsToManage(id:String):Group? {
        val rows=loadedLineup() ?: return null
        val cfg=options
        val rec=recent
        val visits=watchCounts()
        val listed=directory.firstOrNull { it.key==id }
        return withContext(Dispatchers.Default) { channelsToManage(rows,cfg,rec,System.currentTimeMillis(),visits,id,listed) }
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
            updateAddons(null,TvCatalogResult(emptyList(),0))
            lists=emptyMap();epgs=emptyMap();failedFeeds=emptySet();posterHealth.clear();indexPosters();stations=emptyList();lineup=emptyList();extraSports=emptyList();directory=emptyList()
        } else ensure(true)
    }
    fun recordVisit(key: String) {
        if (!enabled || !channelKeyPattern.matches(key)) return
        scope.launch {
            val previous = watchCounts()
            val all = directory.firstOrNull { it.key == "all" } ?: return@launch
            if (all.index(key) < 0) return@launch
            val total = (previous[key] ?: 0).coerceAtMost(Int.MAX_VALUE - 1) + 1
            val next = previous + (key to total)
            counts = next
            visits.edit().putInt(key, total).apply()
            val cfg = options.directory
            if (cfg.watchOrder || cfg.watchFavorites) {
                reindex()
            } else {
                val updated = withContext(Dispatchers.Default) { all.mostWatched(next) }
                if (counts === next && directory.any { it === all }) {
                    directory = directory.map { if (it.key == MOST_WATCHED) updated else it }
                }
            }
        }
    }
    fun clearMostWatched() {
        counts = emptyMap()
        visits.edit().clear().apply()
        if (opening?.groupKey == MOST_WATCHED) { opening = null; directory = emptyList() }
        reindex()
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
    /** False when the choices are over what one profile can save, and nothing changed. */
    fun change(next:Choices):Boolean {
        val old=options
        if (next == old) return true
        if(!next.valid()) {status="This change exceeds the saved list limit.";return false}
        options=next
        prefs.edit().putString("prefs",Json.encodeToString(next)).apply()
        if(!enabled)return true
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
        return true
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
                val frequency=watchCounts()
                val bindings=addonBindings.values
                val native=addonStations
                val layer=publicLayer
                val (index,coverage,provider)=withContext(Dispatchers.Default) {
                    Triple(groups(rows,cfg,rec,now).withWatchOrder(cfg.directory,frequency),guideCoverage(rows,now) to layer.addedNow(now),penguCoverage(bindings,native,now))
                }
                if(rec==recent && counts === frequency) {
                    opening=null
                    directory=index
                    addonGuideCoverage=coverage.first
                    publicGuideCount=coverage.second
                    nativeCoverage=provider
                } else reindex()
            } catch(e:CancellationException){throw e}
            catch(_:Exception){status="Unable to organize channels. Try refreshing."}
        }
    }
    private fun rebuild():Job {
        mapping?.cancel()
        val requestedLists=lists
        val addonRows=addonBindings.values.map { it.row }
        val nativeGuide=addonStations
        val fallback=publicStations
        val (sports, data) = requestedLists.entries.partition { isSportsOnly(it.key) }
        val guideSnapshot=epgs
        val existing=lineup.takeIf { it.isNotEmpty() && requestedLists===builtLists && options.merge==builtMerge }
        val providers=feeds().keys.mapNotNull { guideSnapshot[it] }
        val cfg=options
        return scope.launch {
            try {
                val (guide,combined,counts)=withContext(Dispatchers.Default) {
                    val all=providers.flatten()
                    val baseRows=if(existing!=null) attachListings(existing,all,cfg.matches) else
                        channels((data.singleOrNull()?.value?.streams ?: data.flatMap { (src,list) ->
                            if (!cfg.directory.byPlaylist) list.streams else {
                                val prefix=src.label.replace(PLAYLIST_BREAK," ")+PLAYLIST_BREAK
                                list.streams.map { it.copy(group=prefix+it.group) }
                            }
                        }).let { if(addonRows.isEmpty())it else it+addonRows },all,cfg.matches,cfg.merge)
                    val primary=attachAddonGuide(baseRows,nativeGuide,cfg.matches)
                    val layer=attachPublicGuide(primary,fallback,cfg.matches)
                    val mapped=layer.rows
                    val extras = if (sports.isEmpty()) emptyList() else
                        channels(sports.flatMap { it.value.streams },all,cfg.matches,cfg.merge)
                    Triple(all.distinctBy { it.id }.sortedBy { it.name },layer to extras,matchedPrograms(if (extras.isEmpty()) mapped else mapped + extras,guideSnapshot))
                }
                programCounts=counts
                builtLists=requestedLists
                builtMerge=cfg.merge
                stations=guide
                extraSports=combined.second
                publicLayer=combined.first
                lineup=publicLayer.rows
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
            writing=true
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
                finally { writing=false }
                if(ready && enabled && !wantGuide) warmDisk()
                if(ready && wantGuide){wantGuide=false;ensure(true)}
            }
            return
        }
        if(guide && warming?.isActive==true){ wantGuide=true;return }
        if(!guide || !enabled || busy) return
        val now=System.currentTimeMillis()
        if(now/HALF!=indexSlot && lineup.isNotEmpty()) reindex()
        if(sources.isEmpty())return
        if(updated==0L || (options.auto && now-updated>=maxOf(interval,4*60*MINUTE))) load(false)
        else if(guideUpdated==0L || (options.auto && now-guideUpdated>=interval)) startGuide(false,false)
    }
    fun replace(next:List<Source>,received:SourceBook?=null):Job?{
        if(busy || !ready)return null
        if(next.distinct().size!=next.size || next.size>AccountSources.LIMIT || next.any{!it.valid()}){
            status="Check for a duplicate or invalid source. Maximum 96 sources.";return null
        }
        writing=true
        return scope.launch {
            try {
                warming?.cancelAndJoin();warming=null;wantGuide=false
                syncing?.cancelAndJoin()
                val saved=received ?: book.copy(local=next,confirmedClear=next.isEmpty() && book.local.isNotEmpty())
                withContext(Dispatchers.IO){
                    if(style.account!=null)AccountSources.commit(vault,book,saved)
                    else vault.write(style.id,Json.encodeToString(next))
                }
                useBook(saved)
                if(received==null) {
                    recoveryReady=false
                    sourceMessage="Saving source changes…"
                    sourceRevision++
                }
                pageJob?.cancel();opening=null;lastSelection=null;watching=null;directory=emptyList()
                extraSports=emptyList()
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
            finally {writing=false}
            if(enabled) refresh()
        }
    }
    fun refresh() {
        if(options.addonChannels)addonRefresh++
        if(warming?.isActive==true){scope.launch{warming?.join();load(true)};return}
        load(true)
    }
    private fun load(force:Boolean){
        if(!enabled || busy || !ready || sources.isEmpty()) return
        fetching=true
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
                fetching=false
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
        if(options.addonChannels)addonRefresh++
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
                        val held=epgs[url]
                        val known=if(held!=null)guideTags.find(id,System.currentTimeMillis()) else null
                        var tag:GuideTag?=null
                        val data=try { fetchIo {
                            // Menus and playback come first while a large guide is read.
                            val thread=android.os.Process.myTid()
                            val usual=android.os.Process.getThreadPriority(thread)
                            android.os.Process.setThreadPriority(usual+5)
                            try {
                                loadGuide(url,agent,File(appContext.cacheDir,"live-guide"),Xml.newPullParser(),System.currentTimeMillis(),
                                    known=known,tag={tag=it})
                            } finally { android.os.Process.setThreadPriority(usual) }
                        }} catch(e:HttpFailure) {
                            if(e.code!=304 || known==null)throw e
                            stamps=stamps+(url to System.currentTimeMillis())
                            issues=issues-url
                            continue
                        }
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
                        val stored=cache.saveGuide(id,data)!=null
                        guideTags.keep(id,tag,System.currentTimeMillis(),stored)
                    } catch(e:CancellationException){throw e}
                    catch(e:Exception){
                        failures.add(url)
                        val reason=when(e) {
                            is HttpFailure -> "HTTP "+e.code
                            is SourceProblem -> e.note
                            is java.io.InterruptedIOException -> "Timed out"
                            is java.net.UnknownHostException -> "Server not found"
                            is IllegalArgumentException, is org.xmlpull.v1.XmlPullParserException -> "Invalid XMLTV"
                            is TooLarge -> "Guide is too large"
                            is javax.net.ssl.SSLException -> "Secure connection failed"
                            is java.net.ConnectException -> "Couldn't reach the server"
                            is java.io.IOException -> "Download was cut off"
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
