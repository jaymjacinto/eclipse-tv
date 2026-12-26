package com.nuvio.tv.live

import com.nuvio.tv.data.mapper.toDomain
import com.nuvio.tv.data.remote.api.AddonApi
import com.squareup.moshi.Moshi
import java.net.InetAddress
import java.time.Instant
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

class AddonGuideHttpTest {
    @Test fun nativeGuideFromManifestToLastChannel()=runBlocking {
        val server=MockWebServer()
        server.dispatcher=object:Dispatcher() {
            override fun dispatch(request:RecordedRequest):MockResponse {
                val path=request.path.orEmpty()
                if(!path.endsWith(".json?cfg=fixture"))return MockResponse().setResponseCode(403)
                val body=when {
                    path.startsWith("/config/manifest.json") ->
                        """{"id":"mock","name":"TV","version":"1","types":["tv"],"catalogs":[{"type":"tv","id":"us","name":"US","extra":[{"name":"skip"},{"name":"date"}]}],"behaviorHints":{"epgProvider":true}}"""
                    path.startsWith("/config/catalog/tv/us") -> {
                        val date=path.substringAfter("date=","").take(10)
                        val skip=path.substringAfter("skip=","0").substringBefore(".").toInt()
                        val items=(skip until minOf(skip+10,198)).joinToString(",") { i ->
                            val videos=if(date.isEmpty())"" else
                                ""","videos":[{"title":"Local ${i}","startTime":"${date}T10:00:00Z","endTime":"${date}T11:00:00Z"}]"""
                            """{"id":"tv:${i}","name":"Station ${i}","type":"tv"${videos}}"""
                        }
                        val field=if(date.isEmpty())"metas" else "metasDetailed"
                        """{"${field}":[${items}]}"""
                    }
                    else -> return MockResponse().setResponseCode(404)
                }
                return MockResponse().setHeader("Content-Type","application/json").setBody(body)
            }
        }
        server.start(InetAddress.getByName("127.0.0.1"),0)
        try {
            val base="http://127.0.0.1:${server.port}/"
            val api=Retrofit.Builder().baseUrl(base)
                .addConverterFactory(MoshiConverterFactory.create(Moshi.Builder().build())).build()
                .create(AddonApi::class.java)
            val url=base+"config/manifest.json?cfg=fixture"
            val addon=requireNotNull(api.getManifest(url).body()).toDomain(url)
            val entries=LiveAddons.catalogs(api,listOf(addon)).entries
            val now=Instant.parse("2026-12-26T10:45:00Z").toEpochMilli()
            val guide=AddonGuide.load(api,entries,now)
            val rows=attachAddonGuide(channels(entries.map { it.row },emptyList(),emptyMap(),true),guide,emptyMap())
            assertEquals(198,rows.size)
            assertEquals(198,rows.count { it.at(now)!=null && it.at(now+DAY)!=null })
            assertEquals("Local 197",rows.last().at(now)?.title)
            assertEquals(64,server.requestCount)
        } finally { server.shutdown() }
    }
}
