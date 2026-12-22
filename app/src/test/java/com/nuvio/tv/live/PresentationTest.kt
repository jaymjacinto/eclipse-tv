package com.nuvio.tv.live

import com.nuvio.tv.livetv.ui.Listings
import com.nuvio.tv.livetv.ui.toLive
import java.io.*
import org.junit.Assert.*
import org.junit.Test
import org.kxml2.io.KXmlParser

class PresentationTest {
    private val now = GuideTimes().read("20261221191500 -0800")!!
    private val stream = Stream("US: AMC HD","US| MOVIES RAW 60fps","2455","amc",null,"https://test.invalid/feed")
    private fun station()=guide("""<tv>
        <channel id="amc"><display-name>AMC</display-name><icon src="amc.png"/></channel>
        <programme channel="amc" start="20261221190000 -0800" stop="20261221200000 -0800">
        <title>Feature</title><desc>A &amp; B</desc><icon src="art/feature.jpg"/></programme>
        <programme channel="amc" start="20261221200000 -0800" stop="20261221210000 -0800">
        <title>Next</title><icon src="file:///etc/invalid"/></programme></tv>""".byteInputStream(),
        KXmlParser(),now,"https://test.invalid/list.xml").single()
    @Test fun metadataAndMissingDetails(){
        val s=station()
        assertEquals("https://test.invalid/amc.png",s.icon)
        val g=Group("all","All",channels(listOf(stream),listOf(s),emptyMap(),true))
        val p=Listings(g)[g.rows.first().key]!!
        assertEquals("A & B",p.first().description)
        assertEquals("https://test.invalid/art/feature.jpg",p.first().icon)
        assertNull(p.last().icon)
        assertNull(p.last().description)
    }
    @Test fun cachedArtworkAndDescription(){
        val g=Group("all","All",channels(listOf(stream),listOf(station()),emptyMap(),true))
        val page=OpeningGuide.capture(g,0,now)
        val out=ByteArrayOutputStream()
        page.writeTo(DataOutputStream(out))
        assertEquals(page,OpeningGuide.readFrom(DataInputStream(out.toByteArray().inputStream())))
    }
    @Test fun preview4Opening(){
        val out=ByteArrayOutputStream()
        DataOutputStream(out).apply{
            writeUTF("all");writeUTF("All");writeUTF("key");writeInt(0);writeInt(1);writeInt(1)
            writeUTF("key");writeInt(1);writeStream(stream);writeBoolean(true);writeUTF("amc")
            writeUTF("AMC");writeUTF("");writeInt(1);writeLong(0);writeLong(3600)
            writeUTF("Film");writeUTF("");writeUTF("")
        }
        val old=OpeningGuide.readFrom(DataInputStream(out.toByteArray().inputStream()))
        assertEquals(Show(0,3600,"Film"),old.rows.single().shows.single())
    }
    @Test fun displayOnly(){
        val c=channels(listOf(stream),listOf(station()),emptyMap(),true).single()
        assertEquals("AMC HD",c.toLive(0,Choices()).name)
        assertEquals("US: AMC HD",c.main.name)
        assertEquals("USA Network",displayLabel("USA Network"))
        assertEquals("AMC PLUS",displayLabel("US: AMC PLUS"))
        assertEquals("US: Mine",c.toLive(0,Choices(channelNames=mapOf(c.key to "US: Mine"))).name)
        assertEquals("MOVIES",displayLabel(stream.group,true))
    }
    @Test fun roundedTimes(){
        assertEquals(73L,minutesRemaining(73*MINUTE,1000L))
        assertEquals(72L,minutesRemaining(73*MINUTE,MINUTE))
        assertEquals(1L,minutesRemaining(1,0))
        assertEquals(0L,minutesRemaining(1,2))
    }
}
