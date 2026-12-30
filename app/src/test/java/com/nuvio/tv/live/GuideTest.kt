package com.nuvio.tv.live

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.kxml2.io.KXmlParser

class GuideTest {
    private val base = "https://example.org/xml/list.m3u"
    private val now = GuideTimes().read("20261221191500 -0800")!!
    private val text = """#EXTM3U url-tvg="guide.xml.gz"
        |#EXTINF:-1 tvg-id="k9" tvg-logo="playlist.png" tvg-chno="9" group-title="Seattle, WA",KCTS HD
        |#EXTVLCOPT:http-user-agent=Eclipse
        |channel.ts
        |#EXTINF:-1 tvg-id="K9" group-title="Backup",KCTS SD
        |https://two.example.org/alt.m3u8
        |#EXTINF:-1 tvg-id="KING",KING 5
        |https://one.example.org/feed
        |#EXTINF:-1,Movie
        |https://one.example.org/movie/user/pw/movie.mp4
        |#EXTINF:-1,Local
        |file:///invalid
        """.trimMargin()
    private val p = playlist(text.byteInputStream(),base)
    private fun xml(extra: String="") = guide(("""<?xml version="1.0"?>
        <tv><channel id="K9"><display-name>Channel nine</display-name><icon src="logos/9.png"/></channel>
        <channel id="seattle"><display-name>KING 5 HD</display-name></channel>
        <programme channel="K9" start="20261221200000 -0800" stop="20261221210000 -0800"><title>NOVA</title></programme>
        <programme channel="K9" start="20261221190000 -0800" stop="20261221200000 -0800"><title>Nature</title><sub-title>A &amp; B</sub-title></programme>
        <programme channel="seattle" start="20261222030000 +0000" stop="20261222040000 +0000"><title>Live tennis</title><category>Sports</category></programme>
        $extra</tv>""").byteInputStream(),KXmlParser(),now,base)
    private val rows get() = channels(p.streams,xml(),emptyMap(),true)
    @Test fun imports() {
        assertEquals(3,p.streams.size)
        assertEquals("Seattle, WA",p.streams.first().group)
        assertEquals("Eclipse",p.streams.first().headers["User-Agent"])
        assertEquals("https://example.org/xml/channel.ts",p.streams.first().url)
        assertEquals(listOf("https://example.org/xml/guide.xml.gz"),p.guides)
        assertNull(web("file:///nowhere"))
    }
    @Test fun guideAndLogo() {
        val row = rows.first()
        assertEquals("https://example.org/xml/logos/9.png",row.logo)
        assertEquals("https://example.org/xml/playlist.png",row.copy(station=null).logo)
        assertEquals("A & B",row.at(now)?.episode)
        assertEquals("NOVA",row.at(row.at(now)!!.end)?.title)
        assertEquals("Live tennis",rows.last().at(now)?.title)
        assertNull(row.at(now+DAY))
    }
    @Test fun noAmbiguousNameMatch() {
        val ambiguous = xml("<channel id=\"duplicate\"><display-name>King 5</display-name></channel>")
        assertNull(channels(p.streams,ambiguous,emptyMap(),true).last().station)
        val choice = mapOf(rows.last().key to "seattle")
        assertEquals("seattle",channels(p.streams,ambiguous,choice,true).last().station?.id)
    }
    @Test fun timeZonesAndGaps() {
        val parser=GuideTimes()
        assertEquals(now,parser.read("202612220315 +0000"))
        assertEquals(now,parser.read("20261221201500 -07:00"))
        assertNull(parser.read("broken"))
        val cells=gridShows(listOf(Show(10,40,"A"),Show(30,55,"B"),Show(70,130,"C")),0,100)
        assertEquals(listOf(0L,10L,40L,55L,70L),cells.map { it.start })
        assertEquals(100L,cells.sumOf { it.end-it.start })
        assertEquals("No listings",gridShows(emptyList(),0,10).single().title)
    }
    @Test fun backupAndSeparateAffiliates() {
        assertEquals(2,rows.first().sources.size)
        assertEquals(3,channels(p.streams,xml(),emptyMap(),false).size)
        assertEquals(3,channels(p.streams+p.streams.first().copy(name="Different city"),xml(),emptyMap(),true).size)
    }
    @Test fun groupOrderAndSports() {
        val data=rows
        val a=data.first().key
        val b=data.last().key
        val config=Choices(favorites=listOf(b,a),custom=mapOf("Me" to listOf(a)))
        val g=groups(data,config,listOf(b),now).associateBy { it.key }
        assertEquals(listOf(b,a),g.getValue("favorites").rows.map { it.key })
        assertEquals(b,g.getValue("sports").rows.single().key)
        assertEquals(a,g.getValue("custom:Me").rows.single().key)
        assertEquals(listOf(a,b),config.favorites.move(a,-1))
        assertFalse(groups(data,config.copy(hidden=setOf(a)),emptyList(),now).any { it.rows.contains(data.first()) })
    }
    @Test fun syncDoesNotContainPlaybackUrls() {
        val config=Choices(favorites=rows.map { it.key },density=2,logos=false)
        assertTrue(config.valid())
        val encoded=Json.encodeToString(config)
        assertFalse(encoded.contains("https"))
        assertEquals(config,Json.decodeFromString<Choices>(encoded))
        assertFalse(config.copy(sort=15).valid())
    }
    @Test fun xtream() {
        val src=Source("A","https://example.org:8000","t+st","a&b")
        assertTrue(src.valid())
        assertEquals("https://example.org:8000/get.php?username=t%2Bst&password=a%26b&type=m3u_plus&output=ts",src.playlistUrl(1))
        assertTrue(src.guides(null).single().contains("/xmltv.php?"))
        assertFalse(src.copy(password="").valid())
        assertFalse(src.toString().contains("a&b"))
    }
    @Test fun channelHeadersStayWithTheirChannel() {
        val rows = playlist("""#EXTM3U
            |#EXTVLCOPT:http-user-agent=First
            |#EXTINF:-1,One
            |https://example.org/1.ts
            |#EXTINF:-1 user-agent="Second",Two
            |https://example.org/2.ts
            |#EXTINF:-1,Three
            |#EXTHTTP:{"User-Agent":"Third","referer":"https://example.org/"}
            |https://example.org/3.ts
            |#EXTHTTP:broken
            |#EXTINF:-1,Four
            |https://example.org/4.ts
            """.trimMargin().byteInputStream(),base).streams
        assertEquals(listOf("First","Second","Third",null),rows.map { it.headers["User-Agent"] })
        assertEquals("https://example.org/",rows[2].headers["Referer"])
        assertTrue(rows[3].headers.isEmpty())
    }
}
