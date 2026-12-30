package com.nuvio.tv.live

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.*
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList

class XtreamTest {
    private val requests=CopyOnWriteArrayList<String>()
    private fun serve(reply:(String)->Pair<Int,String>, test:(Source)->Unit) {
        val http=MockWebServer()
        http.dispatcher=object:Dispatcher(){
            override fun dispatch(request:RecordedRequest):MockResponse {
                val path=request.path.orEmpty()
                requests.add(path)
                val result=if (request.getHeader("User-Agent")=="TVTest") reply(path) else 403 to ""
                return MockResponse().setResponseCode(result.first).setBody(result.second)
            }
        }
        http.start(InetAddress.getByName("127.0.0.1"),0)
        try {
            test(Source("","127.0.0.1:${http.port}/portal/player_api.php?discard=true","a+b","p&/ss",agent="TVTest").cleaned())
        } finally {http.shutdown()}
    }
    private val live="""[{"stream_id":"33","name":"KING","epg_channel_id":"king.us","num":5,"stream_icon":"/logo.png","category_id":4,"ignored":[1,2]}]"""
    @Test fun providerConnections()=serve({ 200 to """{"user_info":{"auth":1,"active_cons":"2","max_connections":"4"}}""" }) { src ->
        assertEquals("4 allowed, 2 counted",src.connections()?.text)
        // The same login, taken from the channels of a playlist link.
        val host=src.address.toHttpUrl().run { "$scheme://$host:$port" }
        fun stream(url:String)=Stream("One","All","","",null,url)
        val list=Source("My list","https://lists.example/mine.m3u",agent="TVTest")
        val login=list.login(listOf(stream("$host/live/me/pw/1.ts"),stream("$host/me/pw/2"),stream("https://other.example/a/b/3.m3u8")))
        assertEquals("me" to "pw",login?.user to login?.password)
        assertEquals("4 allowed, 2 counted",login?.connections()?.text)
        assertNull(list.login(listOf(stream("https://cdn.example/news/index.m3u8"))))
    }
    @Test fun savedPlaylistsAlsoStartWithHls() {
        fun stream(url:String,name:String="One")=Stream(name,"All","","id",null,url)
        val saved=listOf(stream("http://h/live/a/b/1.ts"),stream("http://h/live/a/b/1.m3u8"),
            stream("http://h/live/a/b/2.ts"),stream("http://h/live/a/b/2.m3u8"),stream("http://h/other.m3u8"))
        val now=channels(saved,emptyList(),emptyMap(),true).single()
        assertEquals(listOf("1.m3u8","1.ts","2.m3u8","2.ts","other.m3u8"),now.sources.map { it.url.substringAfterLast('/') })
        assertEquals(now.sources.first(),now.main)
        // The same channel for favorites and hidden channels.
        assertEquals(channels(saved.reversed(),emptyList(),emptyMap(),true).single().key,now.key)
    }
    @Test fun playlistLinksGetADirectStreamToo() {
        fun stream(url:String)=Stream("One","All","","id",null,url)
        fun result(vararg urls:String)=withDirect(urls.map(::stream)).map { it.url }
        assertEquals(listOf("http://h:80/live/a/b/1.m3u8","http://h:80/live/a/b/1.ts"),result("http://h:80/live/a/b/1.m3u8"))
        assertEquals(listOf("http://h/a/b/1.m3u8","http://h/a/b/1.ts"),result("http://h/a/b/1.m3u8"))
        for(other in listOf("http://h/a/b/1","http://h/a/b/1.ts","https://cdn/x/news/index.m3u8","https://cdn/a/b/1.m3u8?token=2"))
            assertEquals(listOf(other),result(other))
        assertEquals(2,result("http://h/a/b/1.m3u8","http://h/a/b/1.ts").size)
    }
    @Test fun formatsOfOneChannelStayOneChannelWithoutMerging() {
        fun stream(url:String)=Stream("One","All","","id",null,url)
        val before=channels(listOf(stream("http://h/a/b/1.m3u8"),stream("http://h/a/b/2.m3u8")),emptyList(),emptyMap(),false)
        val now=channels(withDirect(before.map { it.main }),emptyList(),emptyMap(),false)
        assertEquals(before.map { it.key },now.map { it.key })
        assertEquals("http://h/a/b/1.m3u8",now.first().main.url)
    }
    @Test fun connectionsWithoutAnAnswer()=serve({ 500 to "" }) { src -> assertNull(src.connections()) }
    @Test fun aProviderThatCountsZeroOnlyShowsTheLimit()=serve({ 200 to """{"user_info":{"auth":1,"active_cons":"0","max_connections":"4"}}""" }) { src ->
        assertEquals("4 allowed",src.connections()?.text)
    }
    @Test fun unlistedConnections()=serve({ 200 to """{"user_info":{"auth":1,"max_connections":null}}""" }) { src ->
        assertEquals("Not listed",src.connections()?.text)
    }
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
