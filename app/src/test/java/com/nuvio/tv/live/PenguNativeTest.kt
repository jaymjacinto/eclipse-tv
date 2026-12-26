package com.nuvio.tv.live

import com.nuvio.tv.core.di.NetworkModule
import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.domain.model.*
import java.net.InetAddress
import java.time.Instant
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

class PenguNativeTest {
    private val now = Instant.parse("2026-12-26T19:30:00Z").toEpochMilli()

    private fun checkServer(
        reply:(String) -> MockResponse,
        test:suspend (AddonApi, Addon) -> Unit
    ) = runBlocking {
        val server=MockWebServer()
        server.dispatcher=object:Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path=request.path.orEmpty()
                if(!path.startsWith("/account/") || !path.endsWith(".json?config=test%2B1"))
                    return MockResponse().setResponseCode(403)
                return reply(path.substringAfter("/account/").substringBefore(".json"))
            }
        }
        server.start(InetAddress.getByName("127.0.0.1"),0)
        try {
            val base="http://127.0.0.1:${server.port}/"
            val api=Retrofit.Builder().baseUrl(base)
                .addConverterFactory(MoshiConverterFactory.create(NetworkModule.provideMoshi()))
                .build().create(AddonApi::class.java)
            val installed=Addon(id="com.penguplay", name="PenguPlay", version="1", description=null,
                logo=null,baseUrl=base+"account/manifest.json?config=test%2B1",
                catalogs=listOf(CatalogDescriptor(ContentType.TV,id="us",name="US")),
                types=listOf(ContentType.TV),resources=emptyList())
            test(api,installed)
        } finally { server.shutdown() }
    }

    private fun body(text:String)=MockResponse().setHeader("Content-Type","application/json").setBody(text)
    private val one="""{"metas":[{"id":"pp-live:a+b","type":"tv","name":"Local"}]}"""
    private val timed="""[false,{"title":"Bad","startTime":[]},{"title":"News","startTime":1798311600,"endTime":1798315200,"thumbnail":{}}]"""

    @Test fun eightCatalogsWithNoPlaylistOrXmltv() = checkServer({ path ->
        if(path=="manifest") {
            val cats=(0..7).joinToString(",") {
                """{"type":"tv","id":"us$it","name":"US $it","extraSupported":["skip","limit","date"]}"""
            }
            body("""{"id":"com.penguplay","name":"PenguPlay","version":"2","types":["tv"],"catalogs":[$cats],"behaviorHints":{"epgProvider":true}}""")
        } else {
            val group=path.substringAfter("catalog/tv/us").take(1).toInt()
            val date=path.substringAfter("date=","").take(10)
            val offset=path.substringAfter("skip=","0").substringBefore("&").toInt()
            val count=if(group<4)143 else 142
            val rows=(offset until minOf(count,offset+37)).joinToString(",") { i ->
                val id="pp-live:$group:$i"
                if(date.isEmpty()) """{"id":"$id","name":"TV $group.$i","type":"tv"}"""
                else """{"id":"$id","videos":[null,{"startTime":{}},{"title":"Game $group.$i","startTime":"${date}T19:00:00Z","endTime":"${date}T20:00:00Z","thumbnail":{}}]}"""
            }
            if(date.isEmpty())body("""{"metas":[$rows]}""")
            else if(!path.contains("date=$date&skip=$offset&limit=100"))MockResponse().setResponseCode(400)
            else body("""{"metasDetailed":[$rows]}""")
        }
    }) { api,addon ->
        val entries=LiveAddons.catalogs(api,listOf(addon)).entries
        assertEquals(1140,entries.size)
        val report=NativeReport()
        val guide=mutableMapOf<String,Station>()
        AddonGuide.pages(api,entries,now,report).collect { AddonGuide.mergeInto(guide,it) }
        val grid=attachAddonGuide(channels(entries.map{it.row},emptyList(),emptyMap(),true),guide,emptyMap())
        assertEquals(1140,grid.count { it.at(now)!=null && it.at(now+DAY)!=null })
        assertEquals("Game 7.141",grid.last().at(now)?.title)
        assertEquals("PenguPlay native guide · 1140 of 1140 on now",penguCoverage(entries,guide,now))
        assertTrue(report.summary(),report.summary().contains("1140 matched"))
    }

    @Test fun missingHintsAndEscapedIds() = checkServer({ path ->
        when {
            path=="manifest" -> MockResponse().setResponseCode(503)
            !path.contains("date=") -> body(one)
            path.contains("skip=") -> body("""{"metasDetailed":[]}""")
            else -> body("""{"metasDetailed":[{"id":"pp-live%3Aa+b","videos":$timed}]}""")
        }
    }) { api,addon ->
        val entries=LiveAddons.catalogs(api,listOf(addon)).entries
        val station=AddonGuide.load(api,entries,now).values.single()
        assertEquals("News",station.shows.single().title)
        assertTrue(station.shows.single().contains(now))
    }

    @Test fun readsInlineGuideWhenDatedCatalogIsEmpty() = checkServer({ path ->
        when {
            path=="manifest" -> MockResponse().setResponseCode(404)
            "date=" in path || "skip=" in path -> body("""{"metasDetailed":[]}""")
            else -> body("""{"metas":[{"id":"pp-live:a+b","name":"Local","videos":$timed}]}""")
        }
    }) { api,addon ->
        val entries=LiveAddons.catalogs(api,listOf(addon)).entries
        assertEquals(1,AddonGuide.load(api,entries,now).size)
    }

    @Test fun emptyProviderCannotGetCreditForExternalPrograms() = checkServer({ path ->
        if(path=="manifest") MockResponse().setResponseCode(404) else body(one)
    }) { api,addon ->
        val entries=LiveAddons.catalogs(api,listOf(addon)).entries
        val report=NativeReport()
        AddonGuide.pages(api,entries,now,report).collect { fail("unexpected schedule") }
        assertTrue(report.summary().contains("No program times returned"))
        val external=Station("external","Local",null,listOf(Show(now-5000,now+5000,"External")))
        val channels=channels(entries.map { it.row },listOf(external),emptyMap(),true)
        assertTrue(guideCoverage(channels,now).contains("1 of 1"))
        assertTrue(penguCoverage(entries,emptyMap(),now).contains("0 of 1"))
    }

    @Test fun wrongIdsNeverGetMappedByName() = checkServer({ path ->
        when {
            path=="manifest" -> MockResponse().setResponseCode(404)
            "date=" in path -> body("""{"metasDetailed":[{"id":"other","name":"Local","videos":$timed}]}""")
            else -> body(one)
        }
    }) { api,addon ->
        val entries=LiveAddons.catalogs(api,listOf(addon)).entries
        val report=NativeReport()
        AddonGuide.pages(api,entries,now,report).collect { fail("wrong channel") }
        assertTrue(report.summary().contains("1 timed channels · 0 matched"))
    }

    @Test fun rateLimitStopsFurtherRequests() = checkServer({ path ->
        when {
            path=="manifest" -> MockResponse().setResponseCode(503)
            "date=" in path -> MockResponse().setResponseCode(429)
            else -> body(one)
        }
    }) { api,addon ->
        val entries=LiveAddons.catalogs(api,listOf(addon)).entries
        val report=NativeReport()
        AddonGuide.pages(api,entries,now,report).collect { fail("unexpected schedule") }
        assertTrue(report.blocked)
        assertEquals("0 pages · Guide request failed · HTTP 429",report.summary())
    }
}
