package com.nuvio.tv.live

import com.sun.net.httpserver.HttpServer
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

class XtreamTest {
    private val requests=CopyOnWriteArrayList<String>()
    private fun serve(reply:(String)->Pair<Int,String>, test:(Source)->Unit) {
        val http=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        http.createContext("/") { exchange ->
            val path=exchange.requestURI.toString()
            requests.add(path)
            val result=if (exchange.requestHeaders.getFirst("User-Agent")=="TVTest") reply(path) else 403 to ""
            val bytes=result.second.toByteArray()
            exchange.sendResponseHeaders(result.first,bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        http.start()
        try {
            test(Source("","127.0.0.1:${http.address.port}/portal/player_api.php?discard=true","a+b","p&/ss",agent="TVTest").cleaned())
        } finally {http.stop(0)}
    }
    private val live="""[{"stream_id":"33","name":"KING","epg_channel_id":"king.us","num":5,"stream_icon":"/logo.png","category_id":4,"ignored":[1,2]}]"""
    @Test fun directApiWithoutM3u()=serve({ path -> when {
        path.contains("get_live_categories") -> 200 to """[{"category_id":"4","category_name":"Seattle"}]"""
        path.contains("get_live_streams") -> 200 to live
        path.contains("player_api.php") -> 200 to """{"user_info":{"auth":1,"status":"Active","allowed_output_formats":["ts"]}}"""
        else -> 404 to ""
    }}) { src ->
        val c=src.fetch(0).streams.single()
        assertEquals("127.0.0.1",src.label)
        assertEquals("Seattle",c.group)
        assertEquals("king.us",c.id)
        assertEquals("5",c.number)
        assertTrue(c.url.endsWith("/portal/live/a+b/p&%2Fss/33.ts"))
        assertEquals("TVTest",c.headers["User-Agent"])
        assertTrue(requests.all { it.startsWith("/portal/player_api.php?username=a%2Bb&password=p%26%2Fss") })
        assertTrue(src.guides(null).single().contains("/portal/xmltv.php?"))
    }
    @Test fun missingCategoriesStillPlays()=serve({ if("get_live_streams" in it) 200 to live else 404 to "" }) { src ->
        val c=src.fetch(0).streams
        assertEquals(2,c.size)
        assertTrue(c.first().url.endsWith("33.m3u8"))
        assertTrue(c.last().url.endsWith("33.ts"))
        assertEquals("Other",c.first().group)
    }
    @Test fun playlistOnlyProvider()=serve({
        if("/get.php" in it && "output=ts" in it) 200 to "#EXTM3U\n#EXTINF:-1,Test\nhttps://example.org/live.ts"
        else 404 to ""
    }) { src -> assertEquals("Test",src.fetch(0).streams.single().name) }
    @Test fun explicitAuthFailureStops()=serve({200 to """{"user_info":{"auth":0}}"""}) { src ->
        try { src.fetch(0); fail() } catch(e:SourceProblem) {assertTrue(e.note.contains("rejected"))}
        assertEquals(1,requests.size)
    }
    @Test fun expiredStops()=serve({200 to """{"user_info":{"auth":0,"status":"Expired"}}"""}) { src ->
        try { src.fetch(0); fail() } catch(e:SourceProblem) {assertTrue(e.note.contains("expired"))}
        assertEquals(1,requests.size)
    }
    @Test fun manualFormatWins()=serve({if("get_live_streams" in it) 200 to live else 200 to "{}"}){src->
        assertTrue(src.fetch(1).streams.single().url.endsWith("33.ts"))
        assertTrue(src.fetch(2).streams.single().url.endsWith("33.m3u8"))
    }
}
