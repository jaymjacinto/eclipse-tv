package com.nuvio.tv.live

import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.data.mapper.toDomain
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.styleId
import java.net.URLEncoder
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

// Opaque, stable channel references. Never store expiring media links, provider
// configuration or request headers in the guide or in favorites.
internal const val ADDON_REF="eclipse-addon:"
internal class TvBinding(val addon:Addon,val type:String,val id:String,val row:Stream,val defaultVideo:String?=null) {
    // Remember only the working metadata ID for this catalog instance. Always get
    // fresh media URLs and headers, even if the user returns to the same channel.
    @Volatile var preferVideoId = false
}
internal class TvCatalogResult(val entries:List<TvBinding>,val failures:Int)
internal fun Addon.isPengu():Boolean = id.equals("com.penguplay",true) ||
    (baseUrl.contains("pengu.uk",true) && baseUrl.toHttpUrlOrNull()?.host?.let { it=="pengu.uk" || it.endsWith(".pengu.uk") }==true)

internal object LiveAddons {
    // Re-read the installed configuration. Never replace it with the public manifest
    // (which has no personal rows), or replace a usable directory on a failed fetch.
    private suspend fun configured(api:AddonApi, installed:Addon):Addon {
        if(!installed.isPengu())return installed
        val url=installed.baseUrl.toHttpUrlOrNull() ?: return installed
        val path=url.encodedPath.trimEnd('/').removeSuffix("/manifest.json")
        val manifest=url.newBuilder().encodedPath("$path/manifest.json").fragment(null).build()
        return try {
            val reply=withTimeoutOrNull(6000L) { api.getManifest(manifest.toString()) } ?: return installed
            if(!reply.isSuccessful) {
                reply.errorBody()?.close()
                return installed
            }
            val fresh=reply.body()?.toDomain(installed.baseUrl) ?: return installed
            if(fresh.id!=installed.id || fresh.catalogs.none(::eligible))return installed
            installed.copy(catalogs=fresh.catalogs,behaviorHints=fresh.behaviorHints ?: installed.behaviorHints)
        } catch(e:CancellationException) { throw e }
          catch(_:Exception) { installed }
    }

    private val types=setOf("tv","live","livetv","iptv","channel","channels","tvchannel")
    private fun television(type:String)=type.lowercase().replace("-","").replace("_","").replace(" ","") in types
    fun eligible(c:CatalogDescriptor):Boolean {
        if(!television(c.apiType) || c.id.isBlank())return false
        val required=c.extraRequired+c.extra.filter{it.isRequired}.map{it.name}
        return required.all { name -> name=="skip" || name=="limit" || name=="date" || name!="search" &&
            c.extra.any { it.name==name && !it.defaultValue.isNullOrBlank() } }
    }
    private fun encode(s:String)=URLEncoder.encode(s,"UTF-8").replace("+","%20")
    fun endpoint(a:Addon,resource:String,type:String,id:String,extra:Map<String,String> = emptyMap()):String {
        val raw=a.baseUrl.substringBefore('#')
        val path=raw.substringBefore('?').trimEnd('/').removeSuffix("/manifest.json")
        val query=raw.indexOf('?').let { if(it<0) "" else raw.substring(it) }
        val args=if(extra.isEmpty())"" else extra.entries.joinToString("&","/"){ encode(it.key)+"="+encode(it.value) }
        require(web(path)!=null && resource in setOf("catalog","stream","meta"))
        return path+"/"+resource+"/"+encode(type)+"/"+encode(id)+args+".json"+query
    }
    private fun safeLabel(s:String)=s.replace(Regex("[\\p{Cntrl}]")," ").trim().take(120)
    private val prefix=Regex("""^\s*(?:📺\s*)?(?:[A-Z]{2,3}\s*[:|]\s*)?""")
    private suspend fun read(api:AddonApi,a:Addon,c:CatalogDescriptor):List<TvBinding> {
        val result=linkedMapOf<String,TvBinding>()
        val paged="skip" in c.extraSupported || "skip" in c.extraRequired || c.extra.any {it.name=="skip"}
        val args=c.extra.mapNotNull { e->e.defaultValue?.takeIf { it.isNotBlank() }?.let { e.name to it } }.toMap().toMutableMap()
        if ("date" in c.extraRequired || c.extra.any { it.name=="date" && it.isRequired })
            args["date"]=guideDate(System.currentTimeMillis())
        else args.remove("date")
        if("limit" in c.extraRequired || c.extra.any { it.name=="limit" && it.isRequired })
            args.putIfAbsent("limit","100")
        val group=safeLabel(a.displayName)+" · "+safeLabel(c.name.ifBlank { "Live TV" })
        var skip=0
        // A short page is not the end. Stop on empty/repeated pages or the directory limit.
        val started=System.nanoTime()
        while(result.size<2000 && System.nanoTime()-started<60_000_000_000L) {
            if(paged && (skip>0 || "skip" in c.extraRequired || c.extra.any { it.name=="skip" && it.isRequired })) args["skip"]=skip.toString()
            val response=try {
                withTimeoutOrNull(12000L) { api.getCatalog(endpoint(a,"catalog",c.apiType,c.id,args)) }
                    ?: error("Catalog timed out")
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) { if(result.isEmpty())throw e else break }
            if(!response.isSuccessful) {
                response.errorBody()?.close()
                if(skip>0)break
                error("Catalog unavailable")
            }
            val body=response.body() ?: break
            val rows=body.metas.ifEmpty { body.detailed.orEmpty().mapNotNull { row ->
                row?.let { com.nuvio.tv.data.remote.dto.MetaPreviewDto(id=it.id,name=it.name,type=it.type,logo=it.logo,poster=it.poster) }
            } }
            val before=result.size
            for(meta in rows.filterNotNull()) {
                val name=meta.name?.let(::safeLabel)?.takeIf { it.isNotEmpty() } ?: continue
                val id=meta.id?.takeIf { it.isNotBlank() && it.length<=1024 } ?: continue
                val type=meta.type?.takeIf {it.isNotBlank()} ?: c.apiType
                if(!television(type))continue
                val token=styleId(listOf(a.id,type,id).joinToString("\u0000"))
                val url=ADDON_REF+token
                val row=Stream(name,group,"","addon-"+token,web(meta.logo) ?: web(meta.poster),url,alias=prefix.replaceFirst(name,""))
                result[url]=TvBinding(a,type,id,row,meta.behaviorHints?.defaultVideoId?.takeIf { !it.isNullOrBlank() && it.length<=1024 && ":epg:" !in it })
                if(result.size>=2000)break
            }
            if(!paged || result.size==before || result.size>=2000)break
            skip+=rows.size
        }
        return result.values.toList()
    }
    suspend fun catalogs(api:AddonApi,installed:List<Addon>):TvCatalogResult=withContext(Dispatchers.IO) {
        val permits=Semaphore(3)
        val configured=installed.filter { it.enabled }.map { installedAddon ->
            async { permits.withPermit { configured(api,installedAddon) } }
        }.awaitAll()
        val reads=configured.flatMap { a -> a.catalogs.filter(::eligible).map { a to it } }
            .distinctBy { (a,c)-> Triple(a.baseUrl,c.apiType,c.id) }.take(32).map { (a,c)->
                async { permits.withPermit {
                    try { read(api,a,c) }
                    catch(e:CancellationException){throw e}
                    catch(_:Exception){null}
                } }
            }.awaitAll()
        TvCatalogResult(reads.filterNotNull().flatten().distinctBy { it.row.url }.take(10000),reads.count {it==null})
    }
    suspend fun resolve(api:AddonApi,binding:TvBinding,ch:LiveChannel):LiveChannel?=withContext(Dispatchers.IO) {
        if(ch.url!=binding.row.url)return@withContext null
        val ids=listOfNotNull(binding.id,binding.defaultVideo).distinct()
        for(id in if(binding.preferVideoId) ids.asReversed() else ids) {
            ensureActive()
            val response=api.getStreams(endpoint(binding.addon,"stream",binding.type,id))
            if(!response.isSuccessful) {
                response.errorBody()?.close()
                if(response.code() !in listOf(400,404)) return@withContext null
                continue
            }
            val links=response.body()?.streams.orEmpty().filterNotNull().mapNotNull(::addonLink)
                .distinctBy { it.url }.take(8)
            val first=links.firstOrNull() ?: continue
            binding.preferVideoId = id != binding.id
            return@withContext ch.copy(url=first.url,headers=first.headers,
                alternates=links.drop(1).map { it.url to it.headers },
                addonHlsUrls=links.filter { it.hls }.map { it.url }.toSet())
        }
        null
    }
}
