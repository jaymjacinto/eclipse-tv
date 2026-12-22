package com.nuvio.tv.live

import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import okio.ByteString.Companion.encodeUtf8

internal data class ArtworkOptions(
    val guide:Boolean, val cinemeta:Boolean, val maze:Boolean, val preload:Boolean, val save:Boolean, val tmdb:Boolean=false
) {
    val external get() = cinemeta || maze || tmdb
    val enabled get() = guide || external
    val summary get() = when {
        tmdb && guide && cinemeta && maze -> "All sources"
        tmdb && (cinemeta || maze) -> "Custom"
        tmdb -> if(guide)"Guide + TMDB" else "TMDB only"
        !enabled -> "Off"
        guide && !external -> "Guide only"
        guide && cinemeta && maze -> "Guide + both"
        !guide && cinemeta && maze -> "External only"
        guide && cinemeta -> "Guide + Cinemeta"
        guide -> "Guide + TVmaze"
        cinemeta -> "Cinemeta only"
        else -> "TVmaze only"
    }

    // Keep existing Preview 9 files usable when both sources are allowed.
    // Separate single-source keys prevent a disabled service's art reappearing.
    fun key(q:PosterQuery) = when {
        tmdb -> "tmdb|$cinemeta|$maze|" + q.key
        cinemeta && maze -> q.key
        cinemeta -> "cinemeta|" + q.key
        else -> "tvmaze|" + q.key
    }
}

internal val Choices.artwork get() = ArtworkOptions(guideArt,cinemetaArt,mazeArt,preloadArt,cacheArt,tmdbArt)

internal fun guideSlots(density:Int) = when(density) { 0 -> 8; 2 -> 6; else -> 7 }
internal fun guideMinHeight(density:Int) = when(density) { 0 -> 32; 2 -> 42; else -> 36 }

private const val MAX_IMAGE = 1_500_000L
private const val CACHE_BYTES = 32L * 1024 * 1024
private val requests = Semaphore(2)
private val mazeGate = Mutex()
private var nextMazeCall = 0L

private suspend fun paceMaze() = mazeGate.withLock {
    val remaining = nextMazeCall - System.nanoTime()/1_000_000L
    if(remaining>0) delay(remaining)
    nextMazeCall = System.nanoTime()/1_000_000L + 600
}

internal suspend fun fetchPosterBytes(url:String, limit:Long):ByteArray = fetchIo {
    download(url,limit,"EclipseTV/1.3 (Live TV artwork)") { stream,_ -> stream.readBytes() }
}

// Per-profile, bounded disk cache of verified images only. No EPG or stream
// addresses are written to this directory. All file work runs on IO.
internal class PosterLibrary(
    private val folder:File,
    private val valid:(ByteArray)->Boolean,
    private val metadata:(suspend (String)->String?)?=null,
    private val fetch:suspend (String,Long)->ByteArray = ::fetchPosterBytes
) {
    private val gates=Array(32){Mutex()}
    private val disk=Mutex()
    private val misses=LinkedHashMap<String,Long>()
    private var generation=0
    // Without disk caching, only the two prefetched neighbors can stay in RAM.
    private val nearby=LinkedHashMap<String,ByteArray>()
    private fun file(key:String) = File(folder,key.encodeUtf8().sha256().hex()+".img")

    suspend fun clear():Boolean = withContext(Dispatchers.IO) {
        disk.withLock {
            generation++
            misses.clear()
            nearby.clear()
            folder.listFiles()?.map { it.delete() }.orEmpty().all { it }
        }
    }

    private suspend fun saved(key:String):File? = withContext(Dispatchers.IO) {
        disk.withLock {
            val f=file(key)
            if(f.length() !in 1L..MAX_IMAGE) return@withLock null
            if(System.currentTimeMillis()-f.lastModified()>30*DAY) {
                f.delete()
                return@withLock null
            }
            f
        }
    }

    suspend fun cached(q:PosterQuery):File? = saved(q.key)

    suspend fun cached(q:PosterQuery, options:ArtworkOptions):Any? {
        if(!options.external) return null
        val key=options.key(q)
        return when {
            options.save -> saved(key)
            options.preload -> disk.withLock { nearby[key] }
            else -> null
        }
    }

    suspend fun invalidate(q:PosterQuery, options:ArtworkOptions) = withContext(Dispatchers.IO) {
        disk.withLock {
            nearby.remove(options.key(q))
            if(options.save) file(options.key(q)).delete()
        }
    }

    private fun store(key:String,bytes:ByteArray):File? {
        folder.mkdirs()
        val target=file(key)
        val tmp=File.createTempFile("art",".tmp",folder)
        try {
            tmp.writeBytes(bytes)
            if(!tmp.renameTo(target)) return null
        } finally { tmp.delete() }
        val files=folder.listFiles()?.filter { it!=target }.orEmpty()
        var total=files.sumOf { it.length() }+bytes.size
        if(total>CACHE_BYTES || files.size>=400) {
            var count=files.size+1
            for(f in files.sortedBy { it.lastModified() }) {
                if(total<=CACHE_BYTES && count<=400)break
                val n=f.length()
                if(f.delete()){total-=n;count--}
            }
        }
        return target
    }

    suspend fun resolve(q:PosterQuery, automatic:Boolean):File? =
        resolve(q,ArtworkOptions(true,true,automatic,false,true)) as? File

    suspend fun resolve(q:PosterQuery, options:ArtworkOptions, prefetch:Boolean=false):Any? = withContext(Dispatchers.IO) {
        if(!options.external || (prefetch && !options.preload))return@withContext null
        val key=options.key(q)
        val gate=gates[q.key.hashCode() and 31]
        gate.withLock lookup@{
            cached(q,options)?.let { return@lookup it }
            val missKey=key
            val version=disk.withLock {
                if((misses[missKey] ?: Long.MIN_VALUE)>System.nanoTime()/1_000_000L) return@lookup null
                generation
            }
            requests.withPermit {
                var transient=false
                var imdb:String?=null
                // A final, explicitly enabled TMDB request uses the app's relay.
                // Never pass a provider URL, channel name or credential to it.
                val order:List<Catalog?> = if(options.tmdb && metadata!=null) q.catalogs+listOf(null) else q.catalogs
                for(catalog in order) {
                    if(catalog!=null && !(if(catalog==Catalog.TVMAZE) options.maze else options.cinemeta)) continue
                    currentCoroutineContext().ensureActive()
                    try {
                        if(catalog==Catalog.TVMAZE)paceMaze()
                        val image=if(catalog==null) {
                            val response=withTimeoutOrNull(6_000L){metadata?.invoke(q.tmdbPath(imdb))}
                            if(response==null){transient=true;continue}
                            q.tmdbImage(response)
                        } else {
                            val body=withTimeoutOrNull(5_000L){fetch(q.endpoint(catalog),800_000L)}
                            if(body==null){transient=true;continue}
                            val response=body.decodeToString()
                            if(options.tmdb && imdb==null) imdb=q.imdb(catalog,response)
                            q.match(catalog,response)
                        } ?: continue
                        val bytes=withTimeoutOrNull(5_000L){fetch(image,MAX_IMAGE)}
                        if(bytes==null || bytes.size.toLong() !in 1L..MAX_IMAGE || !valid(bytes)){
                            transient=true
                            continue
                        }
                        currentCoroutineContext().ensureActive()
                        return@lookup disk.withLock {
                            when {
                                version!=generation -> null
                                options.save -> store(key,bytes)
                                else -> {
                                    if(prefetch) {
                                        if(nearby.size>=2) nearby.remove(nearby.keys.first())
                                        nearby[key]=bytes
                                    }
                                    bytes
                                }
                            }
                        }
                    } catch(e:CancellationException){throw e}
                    catch(e:Exception){
                        transient=true
                        if(catalog==Catalog.TVMAZE && e is HttpFailure && e.code==429)
                            mazeGate.withLock { nextMazeCall=System.nanoTime()/1_000_000L+6000 }
                    }
                }
                disk.withLock {
                    if(version==generation) {
                        if(misses.size>=192) misses.remove(misses.keys.first())
                        misses[missKey]=System.nanoTime()/1_000_000L + if(transient) 12_000L else 5*MINUTE
                    }
                }
                null
            }
        }
    }
}
