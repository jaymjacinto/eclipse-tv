package com.nuvio.tv.live

import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.data.remote.dto.TvProgrammeDto
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import com.nuvio.tv.data.remote.dto.TvGuideResponseDto
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.Instant
import java.time.ZoneOffset

internal fun CatalogDescriptor.acceptsExtra(key:String) =
    key in extraSupported || key in extraRequired || extra.any { it.name == key }

internal fun guideDate(now:Long) = Instant.ofEpochMilli(now).atOffset(ZoneOffset.UTC).toLocalDate().toString()

private fun timestamp(text:String?):Long? {
    val value=text?.trim() ?: return null
    value.toLongOrNull()?.let {
        return when(value.length) { 10 -> it*1000; 13 -> it; else -> null }
    }
    return runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()
        ?: runCatching { java.time.OffsetDateTime.parse(value.replace(' ', 'T')).toInstant().toEpochMilli() }.getOrNull()
}

private fun TvProgrammeDto.asShow():Show? {
    val label = (title?.takeIf { it.isNotBlank() } ?: name)?.trim()?.take(220)?.takeIf { it.isNotEmpty() } ?: return null
    val start = timestamp(startTime) ?: return null
    val end = timestamp(endTime) ?: return null
    if (end <= start) return null
    return Show(start,end,label,description=(overview ?: description).orEmpty().take(1400),
        artwork=web(thumbnail).orEmpty())
}

// Prefer catalog pages. Only query metadata for visible rows missing listings. Keep the regular
// catalog usable even when an optional date request times out.
internal object AddonGuide {
    internal data class Lookup(val station:Station?=null,val status:String="No program times supplied",val rateLimited:Boolean=false)

    suspend fun channel(api:AddonApi, binding:TvBinding):Lookup {
        return try {
            withTimeoutOrNull(5000L) {
                val response=api.getTvGuide(LiveAddons.endpoint(binding.addon,"meta",binding.type,binding.id))
                if (!response.isSuccessful) {
                    response.errorBody()?.close()
                    return@withTimeoutOrNull Lookup(status="Guide HTTP "+response.code(),rateLimited=response.code()==429)
                }
                val meta=response.body()?.meta
                if(meta==null || (meta.id!=null && decodedGuideId(meta.id)!=decodedGuideId(binding.id)))
                    return@withTimeoutOrNull Lookup(status="No matching channel metadata")
                val shows=meta.videos.orEmpty().filterNotNull().mapNotNull { it.asShow() }
                    .sortedBy { it.start }.distinctBy { it.start }.take(576)
                val row=binding.row
                if(shows.isEmpty() && !meta.videos.isNullOrEmpty()) Lookup(status="No usable program times")
                else if(shows.isEmpty()) Lookup()
                else Lookup(Station(row.id,row.name,row.logo,shows),"Program times received")
            } ?: Lookup(status="Guide timed out")
        } catch(e:CancellationException) { throw e }
        catch(_:Exception) { Lookup(status="Could not read channel guide") }
    }

    // A page failure must not discard earlier pages. Retry only a transient failure,
    // never a rejected request or a rate limit. Let the parent cancel immediately.
    private suspend fun page(api:AddonApi,url:String,report:NativeReport):TvGuideResponseDto? {
        var failure="Timed out"
        repeat(2) { attempt ->
            if(attempt>0) delay(550)
            if(report.blocked)return null
            try {
                val response=withTimeoutOrNull(8000L) { api.getTvGuide(url) } ?: return@repeat
                if(response.isSuccessful) {
                    val body=response.body()
                    if(body==null)report.fail("Empty response") else report.received()
                    return body
                }
                response.errorBody()?.close()
                val code=response.code()
                failure="HTTP $code"
                if(code!=408 && code !in 500..599) {
                    report.fail(failure,stop=code==429 || code==401 || code==403)
                    return null
                }
            } catch(e:CancellationException) { throw e }
            catch(_:java.io.IOException) { failure="Network or JSON error" }
            catch(_:Exception) { report.fail("Unreadable response");return null }
        }
        report.fail(failure)
        return null
    }

    private suspend fun read(api:AddonApi, addon:Addon, catalog:CatalogDescriptor,
                             date:String?, rows:NativeRows, report:NativeReport,
                             publish:suspend (Map<String,Station>)->Unit):Boolean {
        val pengu=addon.isPengu()
        val args=linkedMapOf<String,String>()
        if(date!=null)args["date"]=date
        val limit=catalog.acceptsExtra("limit")
        val startAtZero=limit || "skip" in catalog.extraRequired ||
            catalog.extra.any { it.name=="skip" && it.isRequired }
        if(startAtZero)args["skip"]="0"
        if(limit)args["limit"]=catalog.extra.firstOrNull { it.name=="limit" }?.defaultValue
            ?.toIntOrNull()?.takeIf { it in 1..1000 }?.toString() ?: "100"
        for(e in catalog.extra) {
            val value=e.defaultValue
            if(!value.isNullOrBlank() && e.name !in setOf("date","skip","limit"))args[e.name]=value
        }
        val seen=hashSetOf<String>()
        var skip=0
        var found=false
        while(seen.size<2000 && !report.blocked) {
            if(skip>0)args["skip"]=skip.toString()
            val body=page(api,LiveAddons.endpoint(addon,"catalog",catalog.apiType,catalog.id,args),report) ?: break
            val channels=body.detailed.orEmpty().ifEmpty { body.metas.orEmpty() }
            if(channels.isEmpty())break
            val before=seen.size
            val result=mutableMapOf<String,Station>()
            for(channel in channels.filterNotNull()) {
                val id=channel.id?.takeIf { it.isNotBlank() } ?: continue
                if(!seen.add(id))continue
                val row=rows[id]
                val shows=channel.videos.orEmpty().asSequence().filterNotNull().mapNotNull { it.asShow() }
                    .sortedBy { it.start }.distinctBy { it.start }.take(288).toList()
                report.record(id,!channel.videos.isNullOrEmpty(),shows.isNotEmpty(),row)
                if(row!=null && shows.isNotEmpty())result[row.id]=Station(row.id,row.name,row.logo,shows)
            }
            if(result.isNotEmpty()) {
                found=true
                publish(result)
            }
            if((!pengu && !catalog.acceptsExtra("skip")) || seen.size==before)break
            skip+=channels.size
        }
        return found
    }

    // Date queries are inexpensive compared with checking every channel. A stale
    // Pengu manifest may lack the hint or pagination extras. Always try its TV
    // catalogs, stop on repeated IDs, and isolate failures to the provider.
    fun pages(api:AddonApi, entries:List<TvBinding>, now:Long,
              penguReport:NativeReport=NativeReport()):Flow<Map<String,Station>> = channelFlow {
        val permits=Semaphore(2)
        val today=guideDate(now)
        class Source(val group:List<TvBinding>) {
            val addon=group.first().addon
            val pengu=addon.isPengu()
            val report=if(pengu)penguReport else NativeReport()
            val rows=NativeRows(group)
            val catalogs=addon.catalogs.filter { LiveAddons.eligible(it) &&
                (pengu || it.acceptsExtra("date") || (addon.behaviorHints?.epgProvider==true && it.apiType=="tv")) }
                .distinctBy { it.apiType to it.id }.take(32)
        }
        val sources=entries.groupBy { it.addon.baseUrl }.values.map { Source(it) }
        for(date in listOf(today,guideDate(now+DAY))) {
            coroutineScope {
                for(source in sources)for(c in source.catalogs)launch {
                    permits.withPermit {
                        val report=source.report
                        try {
                            val finished=withTimeoutOrNull(120_000L) {
                                val found=read(api,source.addon,c,date,source.rows,report) { send(it) }
                                // Some catalogs carry programs directly in the ordinary
                                // channel response. Only check once if today was blank.
                                if(!found && source.pengu && date==today && !report.blocked &&
                                    "date" !in c.extraRequired && c.extra.none { it.name=="date" && it.isRequired }) {
                                    read(api,source.addon,c,null,source.rows,report) { send(it) }
                                }
                                true
                            }
                            if(finished==null)report.fail("Catalog timed out")
                        } catch(e:CancellationException) { throw e }
                        catch(_:Exception) { report.fail("Could not read catalog") }
                    }
                }
            }
        }
    }.buffer(4).flowOn(Dispatchers.IO)

    suspend fun load(api:AddonApi,entries:List<TvBinding>,now:Long):Map<String,Station> {
        val result=mutableMapOf<String,Station>()
        pages(api,entries,now).collect { mergeInto(result,it) }
        return result
    }

    fun mergeInto(result:MutableMap<String,Station>,part:Map<String,Station>) {
        for((id,station) in part) {
            val old=result[id]
            result[id]=if(old==null)station else station.copy(shows=mergeSchedule(old.shows,station.shows))
        }
    }
}

// A manual XMLTV assignment wins. For automatic matches use XMLTV to fill
// holes only and never borrow a similarly named channel from another add-on.
internal fun attachAddonGuide(rows:List<Channel>, native:Map<String,Station>,
                              assigned:Map<String,String>):List<Channel> {
    if(native.isEmpty()) return rows
    return rows.map { ch ->
        val station=native[ch.main.id]
        if(!ch.main.url.startsWith(ADDON_REF) || station==null ||
            (assigned.containsKey(ch.key) && ch.station!=null)) ch
        else ch.copy(station=if(ch.shows.isEmpty()) station
            else station.copy(shows=mergeSchedule(station.shows,ch.shows)))
    }
}
