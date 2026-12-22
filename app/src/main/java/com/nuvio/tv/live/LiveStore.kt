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
    val favorites: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
    val custom: Map<String,List<String>> = emptyMap(),
    val matches: Map<String,String> = emptyMap(),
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
        return order.size<=1500 && order.distinct().size==order.size && categoryOrder.size<=1500 && keys.size <= 1500 && keys.all { it.matches(Regex("[0-9a-f]{64}")) } &&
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
private suspend fun <T> fetchIo(block:()->T):T = withContext(Dispatchers.IO) {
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
    var enabled by mutableStateOf(prefs.getBoolean("enabled",false))
        private set
    var openSetup = false
    var retrySignal by mutableIntStateOf(0)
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
    private val cache=LiveCache(context,owner+"_"+style.id)
    private var loading:Job?=null
    private var syncing:Job?=null
    private var indexing:Job?=null
    private var mapping:Job?=null
    private var wantGuide=false
    private var updated=0L
    private var guideUpdated=0L
    private var indexSlot=-1L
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
    fun close() { scope.cancel() }
    fun toggle() {
        enabled = !enabled
        prefs.edit().putBoolean("enabled",enabled).apply()
        if (!enabled) {
            fullscreen=false
            loading?.cancel();syncing?.cancel();mapping?.cancel();indexing?.cancel()
            updated=0;guideUpdated=0;wantGuide=false
            lists=emptyMap();epgs=emptyMap();stations=emptyList();lineup=emptyList();directory=emptyList()
        } else ensure(true)
    }
    fun tune(channel:Channel){
        if(recent.firstOrNull()==channel.key) return
        recent=(listOf(channel.key)+(recent-channel.key)).take(30)
        prefs.edit().putString("recent",recent.joinToString(",")).apply()
        val recents=recent
        val position=directory.indexOfFirst{it.key=="recent"}.takeIf{it>=0} ?: 2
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
        if(next.format!=old.format) refresh()
        else if(next.matches!=old.matches || next.merge!=old.merge) rebuild()
        else if(next.sort!=old.sort || next.groupSort!=old.groupSort || next.favorites!=old.favorites ||
            next.custom!=old.custom || next.hidden!=old.hidden || next.order!=old.order ||
            next.categoryOrder!=old.categoryOrder) reindex()
    }
    private fun reindex() {
        indexing?.cancel()
        val rows=lineup
        if(rows.isEmpty()) { directory=emptyList();return }
        val cfg=options
        val rec=recent
        val now=System.currentTimeMillis()
        indexSlot=now/HALF
        indexing=scope.launch {
            try {
                val index=withContext(Dispatchers.Default) { groups(rows,cfg,rec,now) }
                if(rec==recent) directory=index else reindex()
            } catch(e:CancellationException){throw e}
            catch(_:Exception){status="Unable to organize channels. Try refreshing."}
        }
    }
    private fun rebuild():Job {
        mapping?.cancel()
        val data=lists.values.toList()
        val providers=epgs.values.toList()
        val cfg=options
        return scope.launch {
            try {
                val (guide,rows)=withContext(Dispatchers.Default) {
                    val all=providers.flatten()
                    all.distinctBy { it.id }.sortedBy { it.name } to channels(data.flatMap { it.streams },all,cfg.matches,cfg.merge)
                }
                stations=guide
                lineup=rows
                reindex()
                indexing?.join()
            } catch(e:CancellationException){throw e}
            catch(_:Exception){status="Unable to organize this playlist."}
        }.also { mapping=it }
    }
    fun ensure(guide:Boolean){
        if(!ready){
            wantGuide=wantGuide || guide
            if(busy) return
            busy=true
            scope.launch {
                try {
                    sources=withContext(Dispatchers.IO){Json.decodeFromString<List<Source>>(vault.read(style.id)?:"[]").filter { it.valid() }.take(16)}
                    ready=true
                } catch(e:CancellationException){throw e}
                catch(_:Exception){ status="Couldn't open saved playlists. Try again." }
                finally { busy=false }
                if(ready && wantGuide){wantGuide=false;ensure(true)}
            }
            return
        }
        if(!guide || !enabled || sources.isEmpty() || busy) return
        val now=System.currentTimeMillis()
        if(now/HALF!=indexSlot && lineup.isNotEmpty()) reindex()
        if(updated==0L || (options.auto && now-updated>=maxOf(interval,4*60*MINUTE))) load(false)
        else if(options.auto && now-guideUpdated>=interval) refreshGuide()
    }
    fun replace(next:List<Source>){
        if(busy || !ready)return
        if(next.distinct().size!=next.size || next.size>16 || next.any{!it.valid()}){
            status="Check for a duplicate or invalid source. Maximum 16 sources.";return
        }
        busy=true
        scope.launch {
            try {
                syncing?.cancelAndJoin()
                withContext(Dispatchers.IO){ vault.write(style.id,Json.encodeToString(next)) }
                sources=next
                lists=lists.filterKeys { it in next }
                val urls=feeds()
                epgs=epgs.filterKeys { it in urls }
                updated=0;guideUpdated=0;listMessage="";status=""
                rebuild().join()
                cache.prune(next.map { it.storeId() }.toSet()+urls.map { feedId("guide",it.key,it.value) })
            } catch(e:CancellationException){throw e}
            catch(_:Exception){status="Unable to save securely on this device.";return@launch}
            finally {busy=false}
            if(enabled) refresh()
        }
    }
    fun refresh()=load(true)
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
                        val cached=cache.loadList(s.storeId()) ?: continue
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
                for(s in providers){
                    status="Loading ${s.label}…"
                    val id=s.storeId()
                    try {
                        val list=fetchIo { s.fetch(format) }
                        if(lists[s] !== list && withContext(Dispatchers.Default){lists[s]!=list}) {
                            lists=lists+(s to list)
                            rebuild().join()
                            cache.saveList(id,list)
                        }
                    } catch(e:CancellationException){throw e}
                    catch(e:Exception){ if(listMessage.isBlank())listMessage="${s.label.take(25)} · ${problem(e)}" }
                }
                updated=System.currentTimeMillis()
                status=listMessage.ifEmpty { "${lineup.size} channels" }
                if(feeds().isNotEmpty() && (force || guideUpdated==0L || System.currentTimeMillis()-guideUpdated>=interval)) startGuide(force,false)
            } catch(e:CancellationException){throw e}
            catch(_:Exception){status="Couldn’t refresh channels. Check your source."}
            finally { busy=false }
        }
    }
    fun refreshGuide()=startGuide(true,false)
    private fun startGuide(force:Boolean,restore:Boolean){
        if(!enabled || guideBusy)return
        val requested=feeds()
        if(requested.isEmpty())return
        guideBusy=true
        syncing=scope.launch {
            try {
                var errors=0
                var oldest=System.currentTimeMillis()
                val now=System.currentTimeMillis()
                for((url,agent) in requested) {
                    val id=feedId("guide",url,agent)
                    if(restore && url !in epgs) {
                        val cached=cache.loadGuide(id)
                        if(cached!=null) {
                            epgs=epgs+(url to cached.second)
                            rebuild().join()
                            if(!force && (!options.auto || now-cached.first<interval)){oldest=minOf(oldest,cached.first);continue}
                        }
                    }
                    try {
                        val data=fetchIo {download(url,320L shl 20,agent){input,base ->
                            guide(input,Xml.newPullParser(),now,base)
                        }}
                        if(withContext(Dispatchers.Default){epgs[url]!=data}){
                            epgs=epgs+(url to data)
                            rebuild().join()
                            cache.saveGuide(id,data)
                        }
                    } catch(e:CancellationException){throw e}
                    catch(_:Exception){errors++}
                }
                guideUpdated=oldest
                val rows=lineup
                val count=withContext(Dispatchers.Default){rows.count { it.shows.isNotEmpty() }}
                status=listMessage.ifEmpty {
                    if(errors>0) "${rows.size} channels · Guide update failed"
                    else "${rows.size} channels · $count with listings"
                }
            } catch(e:CancellationException){throw e}
            catch(_:Exception){status="Guide unavailable. Check your XMLTV source."}
            finally {
                guideBusy=false
                if(isActive && enabled && feeds()!=requested) startGuide(false,true)
            }
        }
    }
}
