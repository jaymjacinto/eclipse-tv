package com.nuvio.tv.live

import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.data.remote.dto.*
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.livetv.ui.toLive
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response

class LiveAddonsTest {
    private val catalog=CatalogDescriptor(ContentType.TV,id="News & TV",name="Channels",extraSupported=listOf("skip"))
    private val addon=Addon(id="demo",name="Test TV",version="1",description=null,logo=null,
        baseUrl="https://example.invalid/config/manifest.json?token=sample",catalogs=listOf(catalog),
        types=listOf(ContentType.TV),resources=emptyList())
    private class Fixture:AddonApi {
        override suspend fun getTvGuide(url:String):Response<TvGuideResponseDto> = error("unexpected")
        var catalogs=0
        var tunes=0
        var fail=false
        override suspend fun getCatalog(catalogUrl:String):Response<CatalogResponseDto> {
            catalogs++
            if(fail)error("offline")
            val rows=listOf(MetaPreviewDto(id="SEA/5",name="Seattle 5",type="tv"),
                MetaPreviewDto(id="film",name="Movie",type="movie"),null)
            return Response.success(CatalogResponseDto(rows))
        }
        override suspend fun getStreams(streamUrl:String):Response<StreamResponseDto> {
            tunes++
            assertTrue(streamUrl.contains("/stream/tv/SEA%2F5.json?token=sample"))
            val headers=ProxyHeadersDto(request=mapOf("Referer" to "https://test.invalid/","Host" to "ignored"))
            val one=StreamDto(url="https://example.invalid/main.m3u8",behaviorHints=BehaviorHintsDto(proxyHeaders=headers))
            return Response.success(StreamResponseDto(listOf(StreamDto(url="file:///bad"),one,one,
                StreamDto(url="https://example.invalid/backup.m3u8"))))
        }
        override suspend fun getManifest(manifestUrl:String):Response<AddonManifestDto> = error("unexpected")
        override suspend fun getMeta(metaUrl:String):Response<MetaResponseDto> = error("unexpected")
        override suspend fun getSubtitles(subtitleUrl:String):Response<SubtitleResponseDto> = error("unexpected")
    }
    @Test fun keepConfigAndEncodePathSegments() {
        assertEquals("https://example.invalid/config/catalog/tv/News%20%26%20TV/skip=100.json?token=sample",
            LiveAddons.endpoint(addon,"catalog","tv",catalog.id,mapOf("skip" to "100")))
    }
    @Test fun ignoreMoviesDisabledAndSearchOnly()=runBlocking {
        val api=Fixture()
        val unsupported=addon.copy(catalogs=listOf(catalog.copy(rawType="movie"),catalog.copy(extraRequired=listOf("search"))))
        val result=LiveAddons.catalogs(api,listOf(unsupported,addon.copy(enabled=false)))
        assertTrue(result.entries.isEmpty())
        assertEquals(0,api.catalogs)
    }
    @Test fun lazyTuneIncludesHeadersAndFallbackWithoutPersistingSecrets()=runBlocking {
        val api=Fixture()
        val result=LiveAddons.catalogs(api,listOf(addon))
        assertEquals(2,api.catalogs)
        assertEquals(0,api.tunes)
        val binding=result.entries.single()
        assertFalse(binding.row.toString().contains("sample"))
        val entry=channels(listOf(binding.row),emptyList(),emptyMap(),true).single().toLive(0,Choices())
        assertTrue(entry.url.startsWith(ADDON_REF))
        val tuned=requireNotNull(LiveAddons.resolve(api,binding,entry))
        assertEquals(1,api.tunes)
        assertEquals(entry.key,tuned.key)
        assertEquals("https://example.invalid/main.m3u8",tuned.url)
        assertEquals(mapOf("Referer" to "https://test.invalid/"),tuned.headers)
        assertEquals("https://example.invalid/backup.m3u8",tuned.alternates.single().first)
        assertNull(LiveAddons.resolve(api,binding,entry.copy(url="wrong")))
    }
    @Test fun failedCatalogRemainsIsolated()=runBlocking {
        val api=Fixture().apply { fail=true }
        assertEquals(1,LiveAddons.catalogs(api,listOf(addon)).failures)
    }
}
