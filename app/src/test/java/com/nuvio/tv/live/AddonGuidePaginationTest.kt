package com.nuvio.tv.live

import com.nuvio.tv.data.mapper.toDomain
import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.data.remote.dto.*
import com.nuvio.tv.domain.model.*
import com.squareup.moshi.Moshi
import java.io.*
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response

class AddonGuidePaginationTest {
    private val now=Instant.parse("2026-12-26T12:05:00Z").toEpochMilli()
    private val catalog=CatalogDescriptor(ContentType.TV,id="us",name="US",extra=listOf(CatalogExtra("date"),CatalogExtra("skip")))
    private val provider=Addon(id="fixture",name="Test",version="1",description=null,logo=null,
        baseUrl="https://example.invalid/",catalogs=listOf(catalog),types=listOf(ContentType.TV),resources=emptyList())

    private class Pages(val page:Int, val total:Int=198):AddonApi {
        val calls=CopyOnWriteArrayList<String>()
        var repeatPage=false
        var transient=false
        var failedPage:Int?=null
        var stalled=false
        var catalogFail=false
        private fun offset(url:String)=if(repeatPage)0 else url.substringAfter("skip=","0").substringBefore(".").toInt()
        override suspend fun getTvGuide(url:String):Response<TvGuideResponseDto>{
            calls.add(url)
            val day=url.substringAfter("date=").take(10)
            val skip=offset(url)
            if(skip==page && transient) { transient=false;throw IOException("Temporary") }
            if(skip==failedPage)throw IOException("Disconnected")
            if(skip>0 && stalled)awaitCancellation()
            val rows=(skip until minOf(total,skip+page)).map { i ->
                TvGuideRowDto(id="c:$i",type="tv",videos=listOf(TvProgrammeDto(title="News $i",
                    startTime=day+"T12:00:00Z",endTime=day+"T13:00:00Z")))
            }
            return Response.success(TvGuideResponseDto(detailed=rows))
        }
        override suspend fun getCatalog(catalogUrl:String):Response<CatalogResponseDto> {
            val skip=offset(catalogUrl)
            if(catalogFail && skip>0)throw IOException("Unavailable")
            return Response.success(CatalogResponseDto((skip until minOf(total,skip+page)).map { i ->
                MetaPreviewDto(id="c:$i",name="Channel $i",type="tv")
            }))
        }
        override suspend fun getStreams(streamUrl:String):Response<StreamResponseDto> = error("unexpected")
        override suspend fun getManifest(manifestUrl:String):Response<AddonManifestDto> = error("unexpected")
        override suspend fun getMeta(metaUrl:String):Response<MetaResponseDto> = error("unexpected")
        override suspend fun getSubtitles(subtitleUrl:String):Response<SubtitleResponseDto> = error("unexpected")
    }

    @Test fun fullDirectoryAndGuideWithTinyPages()=runBlocking {
        for(size in listOf(5,10,20,100)) {
            val api=Pages(size)
            val bindings=LiveAddons.catalogs(api,listOf(provider)).entries
            assertEquals(198,bindings.size)
            val guide=AddonGuide.load(api,bindings,now)
            val rows=attachAddonGuide(channels(bindings.map{it.row},emptyList(),emptyMap(),false),guide,emptyMap())
            assertEquals(198,rows.count { it.at(now)!=null && it.at(now+DAY)!=null })
            assertEquals("News 197",rows.last().at(now)?.title)
            val pages=(198+size-1)/size+1
            assertEquals(2*pages,api.calls.size)
            assertTrue(api.calls.take(pages).all { "date=2026-12-26" in it })
            assertTrue(api.calls.last().contains("skip=198."))
        }
    }

    @Test fun detectManifestHintWithoutDateExtra()=runBlocking {
        val json="""{"id":"tv","name":"TV","version":"1","types":["tv"],"catalogs":[{"type":"tv","id":"us","name":"TV"}],"behaviorHints":{"epgProvider":true}}"""
        val addon=requireNotNull(Moshi.Builder().build().adapter(AddonManifestDto::class.java).fromJson(json))
            .toDomain("https://example.invalid")
        assertEquals(true,addon.behaviorHints?.epgProvider)
        val api=Pages(5,5)
        val entries=LiveAddons.catalogs(api,listOf(addon)).entries
        assertEquals(5,AddonGuide.load(api,entries,now).size)
        assertEquals(2,api.calls.size)
        val undated=LiveAddons.catalogs(api,listOf(addon.copy(behaviorHints=null))).entries
        assertTrue(AddonGuide.load(api,undated,now).isEmpty())
        assertEquals(2,api.calls.size)
    }

    @Test fun providerThatIgnoresSkipCannotLoop()=runBlocking {
        val api=Pages(10).apply { repeatPage=true }
        val entries=LiveAddons.catalogs(api,listOf(provider)).entries
        assertEquals(10,entries.size)
        assertEquals(10,AddonGuide.load(api,entries,now).size)
        assertEquals(4,api.calls.size)
    }

    @Test fun oneTransientFailureRecovers()=runBlocking {
        val api=Pages(5,15).apply { transient=true }
        val entries=LiveAddons.catalogs(api,listOf(provider)).entries
        val guide=AddonGuide.load(api,entries,now)
        assertEquals(15,guide.size)
        assertTrue(guide.values.all { it.shows.size==2 })
        assertEquals(2,api.calls.count { "date=2026-12-26&skip=5." in it })
    }

    @Test fun interruptedCatalogAndScheduleKeepCompletedPages()=runBlocking {
        val api=Pages(10,100).apply { catalogFail=true;failedPage=10 }
        val entries=LiveAddons.catalogs(api,listOf(provider)).entries
        assertEquals(10,entries.size)
        assertEquals(10,AddonGuide.load(api,entries,now).size)
        assertEquals(6,api.calls.size)
    }

    @Test fun firstPageAvailableBeforeLaterRequestCompletes()=runBlocking {
        val api=Pages(10,50).apply { stalled=true }
        val entries=LiveAddons.catalogs(api,listOf(provider)).entries
        assertEquals(10,withTimeout(3000) { AddonGuide.pages(api,entries,now).first().size })
    }

    @Test fun snapshotIsScopedAndExcludesExpiredDataAndArtwork()=runBlocking {
        val api=Pages(1,1)
        val entries=LiveAddons.catalogs(api,listOf(provider)).entries
        val row=entries.single().row
        val stations=mapOf(row.id to Station(row.id,row.name,"https://example.invalid/private",listOf(
            Show(now-300,now-200,"Ended"),Show(now-100,now+100,"Live",artwork="https://example.invalid/private"),
            Show(now+300,now+600,"Later"))))
        val keys=mapOf(row.id to "configuration1")
        val saved=cacheStations(stations,keys,now)
        val out=ByteArrayOutputStream()
        DataOutputStream(out).use { it.writeStationGuide(saved) }
        assertFalse(out.toString("ISO-8859-1").contains("private"))
        val read=DataInputStream(out.toByteArray().inputStream()).use { it.readStationGuide() }
        assertEquals(listOf("Live","Later"),restoreStations(read,entries,keys,now)[row.id]?.shows?.map { it.title })
        assertTrue(restoreStations(read,entries,keys,now+700).isEmpty())
        assertTrue(restoreStations(read,entries,mapOf(row.id to "configuration2"),now).isEmpty())
        assertTrue(restoreStations(read,emptyList(),keys,now).isEmpty())
    }

    @Test fun xmltvFillsOnlyGapsInNativeSchedule()=runBlocking {
        val api=Pages(1,1)
        val entries=LiveAddons.catalogs(api,listOf(provider)).entries
        val native=AddonGuide.load(api,entries,now)
        val xmltv=Station("external","Channel 0",null,listOf(Show(now-10*MINUTE,now+120*MINUTE,"External")))
        val rows=channels(entries.map { it.row },listOf(xmltv),emptyMap(),false)
        val merged=attachAddonGuide(rows,native,emptyMap()).single()
        assertEquals("News 0",merged.at(now)?.title)
        assertEquals("External",merged.at(now+90*MINUTE)?.title)
        assertEquals("External",attachAddonGuide(rows,native,mapOf(merged.key to "external")).single().at(now)?.title)
    }
}
