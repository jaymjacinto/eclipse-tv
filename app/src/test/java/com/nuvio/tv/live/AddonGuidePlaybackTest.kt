package com.nuvio.tv.live

import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.data.remote.dto.*
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.livetv.ui.toLive
import com.squareup.moshi.Moshi
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response

class AddonGuidePlaybackTest {
    private val catalog=CatalogDescriptor(ContentType.TV,id="us",name="US Entertainment",extraSupported=listOf("date","skip"))
    private val provider=Addon(id="sample",name="Sample",version="1",description=null,logo=null,
        baseUrl="https://example.invalid/cfg/manifest.json?lang=en",catalogs=listOf(catalog),
        types=listOf(ContentType.TV),resources=emptyList())
    private val now=Instant.parse("2026-12-26T23:55:00Z").toEpochMilli()
    private class Api : AddonApi {
        val calls=CopyOnWriteArrayList<String>()
        var offline=false
        var needDefault=false
        var rawGuide:String?=null
        var brokenNextPage=false
        override suspend fun getTvGuide(url:String):Response<TvGuideResponseDto> {
            if(brokenNextPage && "skip=" in url) error("network interrupted")
            rawGuide?.let {
                calls.add(url)
                return Response.success(requireNotNull(Moshi.Builder().build().adapter(TvGuideResponseDto::class.java).fromJson(it)))
            }
            return Response.success(TvGuideResponseDto(detailed=getCatalog(url).body()?.detailed))
        }
        val adapter=Moshi.Builder().build().adapter(CatalogResponseDto::class.java)
        override suspend fun getCatalog(catalogUrl:String):Response<CatalogResponseDto> {
            calls.add(catalogUrl)
            if("skip=" in catalogUrl) return Response.success(CatalogResponseDto())
            if("date=" !in catalogUrl) return Response.success(CatalogResponseDto(listOf(
                MetaPreviewDto(id="c:123",name="📺 US: A&E",type="tv",
                    behaviorHints=MetaBehaviorHintsDto(defaultVideoId="alternate:123")))))
            if(offline)error("offline")
            val json="""{"metasDetailed":[{"id":"c:123","name":"A&E","type":"tv","videos":[
             {"id":"bad","title":"Invalid","startTime":"bad","endTime":"2026-12-26T23:01:00Z"},
             {"id":"1","title":"Night News","startTime":"2026-12-26T23:30:00Z","endTime":"2026-12-27T00:30:00Z"},
             {"id":"2","title":"Invalid","startTime":"2026-12-27T01:00:00Z","endTime":"2026-12-27T00:45:00Z"}
            ]}]}"""
            return Response.success(requireNotNull(adapter.fromJson(json)))
        }
        override suspend fun getStreams(streamUrl:String):Response<StreamResponseDto> {
            calls.add(streamUrl)
            if(needDefault && "alternate" !in streamUrl)return Response.success(StreamResponseDto())
            val proxy=ProxyHeadersDto(request=mapOf("user-agent" to "Sample TV","origin" to "https://example.invalid",
                "Host" to "wrong","X-Test" to "bad\nvalue"),response=mapOf("Content-Type" to "application/x-mpegURL"))
            return Response.success(StreamResponseDto(listOf(StreamDto(url="https://media.invalid/live/123?sig=abc|Referer=https%3A%2F%2Fexample.invalid%2F",
                behaviorHints=BehaviorHintsDto(proxyHeaders=proxy)))))
        }
        override suspend fun getManifest(manifestUrl:String):Response<AddonManifestDto> = error("unexpected")
        override suspend fun getMeta(metaUrl:String):Response<MetaResponseDto> = error("unexpected")
        override suspend fun getSubtitles(subtitleUrl:String):Response<SubtitleResponseDto> = error("unexpected")
    }
    @Test fun readsUtcPagesWithoutDuplicatingMidnightShow()=runBlocking {
        val api=Api()
        val entries=LiveAddons.catalogs(api,listOf(provider)).entries
        val row=entries.single().row
        val guides=AddonGuide.load(api,entries,now)
        val lineup=channels(listOf(row),emptyList(),emptyMap(),true)
        val matched=attachAddonGuide(lineup,guides,emptyMap()).single()
        assertEquals("Night News",matched.at(now)?.title)
        assertEquals("Night News",matched.at(now+10*MINUTE)?.title)
        assertEquals(1,matched.shows.size)
        assertEquals(lineup.single().key,matched.key)
        assertEquals(4,api.calls.count { "date=" in it })
        assertTrue(api.calls.any { "date=2026-12-27&skip=1.json?lang=en" in it })
        assertFalse(api.calls.any { "/stream/" in it })
    }
    @Test fun xmltvAliasAndManualAssignmentSurvive()=runBlocking {
        val api=Api()
        val entries=LiveAddons.catalogs(api,listOf(provider)).entries
        val guide=Station("ae","A&E",null,listOf(Show(now-1000,now+1000,"XMLTV")))
        val lineup=channels(listOf(entries.single().row),listOf(guide),emptyMap(),true)
        assertEquals("XMLTV",lineup.single().at(now)?.title)
        val guides=AddonGuide.load(api,entries,now)
        assertEquals("XMLTV",attachAddonGuide(lineup,guides,mapOf(lineup.single().key to "ae")).single().at(now)?.title)
    }
    @Test fun failedGuideDoesNotPreventChannelResolution()=runBlocking {
        val api=Api().apply { offline=true }
        val entries=LiveAddons.catalogs(api,listOf(provider)).entries
        assertTrue(AddonGuide.load(api,entries,now).isEmpty())
        val binding=entries.single()
        val ch=channels(listOf(binding.row),emptyList(),emptyMap(),true).single().toLive(0,Choices())
        val tuned=requireNotNull(LiveAddons.resolve(api,binding,ch))
        assertTrue(api.calls.last().endsWith("/stream/tv/c%3A123.json?lang=en"))
        assertEquals("https://media.invalid/live/123?sig=abc",tuned.url)
        assertTrue(tuned.url in tuned.addonHlsUrls)
        assertEquals(mapOf("User-Agent" to "Sample TV","Referer" to "https://example.invalid/",
            "Origin" to "https://example.invalid"),tuned.headers)
        assertFalse(binding.row.toString().contains("sig=abc"))
    }
    @Test fun alternateVideoIdWhenChannelHasNoDirectLinks()=runBlocking {
        val api=Api().apply { needDefault=true }
        val binding=LiveAddons.catalogs(api,listOf(provider)).entries.single()
        val ch=channels(listOf(binding.row),emptyList(),emptyMap(),true).single().toLive(0,Choices())
        assertNotNull(LiveAddons.resolve(api,binding,ch))
        assertTrue(api.calls.last().contains("alternate%3A123"))
        assertEquals(2,api.calls.count { "/stream/" in it })
        // Re-tuning should issue a single fresh request using the ID that worked.
        assertNotNull(LiveAddons.resolve(api,binding,ch))
        assertTrue(api.calls.last().contains("alternate%3A123"))
        assertEquals(3,api.calls.count { "/stream/" in it })
    }
    @Test fun mediaHintsDoNotOverrideKnownTsAndDashPaths() {
        assertTrue(addonHls("https://example.invalid/live?format=hls",false))
        assertTrue(addonHls("https://example.invalid/123",true))
        assertFalse(addonHls("https://example.invalid/123.ts?format=hls",true))
        assertFalse(addonHls("https://example.invalid/index.mpd",true))
        assertFalse(addonHls("https://example.invalid/live",false))
        assertNull(addonLink(StreamDto(url="file:///tmp/fake")))
    }

    @Test fun readsMetadataEvenWhenNoDatedCatalogIsAdvertised()=runBlocking {
        val api=Api()
        val entry=LiveAddons.catalogs(api,listOf(provider.copy(catalogs=listOf(catalog.copy(extraSupported=emptyList()))))).entries.single()
        api.rawGuide="""{"meta":{"id":"c:123","videos":[{"name":"Local news","startTime":1798326000,"endTime":"1798329600000"}]}}"""
        val station=requireNotNull(AddonGuide.channel(api,entry).station)
        assertEquals("Local news",station.shows.single().title)
        assertEquals(3600000L,station.shows.single().end-station.shows.single().start)
        assertTrue(api.calls.last().endsWith("/meta/tv/c%3A123.json?lang=en"))
        api.rawGuide=api.rawGuide!!.replace("c:123","c:987")
        assertNull(AddonGuide.channel(api,entry).station)
        api.rawGuide="""{"meta":{"id":"c:123","videos":[]}}"""
        assertEquals("No program times supplied",AddonGuide.channel(api,entry).status)
    }

    @Test fun retainsEarlierMetasPageAfterFailure()=runBlocking {
        val api=Api()
        val entries=LiveAddons.catalogs(api,listOf(provider)).entries
        api.rawGuide="""{"metas":[{"id":"c:123","videos":[{"title":"Sports","startTime":"2026-12-26T23:30:00Z","endTime":"2026-12-27T00:30:00Z"}]}]}"""
        api.brokenNextPage=true
        assertEquals("Sports",AddonGuide.load(api,entries,now).values.single().shows.single().title)
    }
}
