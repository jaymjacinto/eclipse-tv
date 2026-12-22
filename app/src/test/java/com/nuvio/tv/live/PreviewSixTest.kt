package com.nuvio.tv.live

import com.nuvio.tv.livetv.ui.pictureFrame
import com.nuvio.tv.styleId
import org.junit.Test
import org.junit.Assert.*
import org.kxml2.io.KXmlParser

class PreviewSixTest {
    private val streams=List(5){ Stream("Channel $it HD","Group $it","$it","$it",null,"https://example.org/$it.ts") }
    @Test fun pinnedAfterReorder() {
        val rows=channels(streams,emptyList(),emptyMap(),true)
        val config=Choices(categoryOrder=listOf("list:Group 4","list:Group 3","recent"),hiddenGroups=setOf("list:Group 0","list:Group 1"))
        assertEquals(listOf("favorites","recent","all","sports","list:Group 4","list:Group 3","list:Group 2"),groups(rows,config,emptyList(),0).map{it.key})
    }
    @Test fun multiMove(){
        val ids=listOf("a","b","c","d","e")
        val picked=setOf("d","b")
        assertEquals(listOf("b","d","a","c","e"),moveProviders(ids,picked,-1))
        assertEquals(listOf("a","c","e","b","d"),moveProviders(ids,picked,10))
    }
    @Test fun fitZoomStretch(){
        assertEquals(720f to 540f,pictureFrame(960f,540f,4f/3,0))
        assertEquals(960f to 720f,pictureFrame(960f,540f,4f/3,1))
        assertEquals(960f to 540f,pictureFrame(960f,540f,4f/3,2))
        assertTrue(pictureFrame(960f,540f,16f/9,1).first>960f)
    }
    @Test fun oldIdentifierAndNewGuide(){
        val rows=channels(streams,emptyList(),emptyMap(),true)
        val stations=streams.map { Station(it.id,it.name,null,listOf(Show(0,1,"News"))) }
        val mapped=attachListings(rows,stations,emptyMap())
        assertEquals(channels(streams,stations,emptyMap(),true),mapped)
        mapped.forEachIndexed { i,c->assertEquals(styleId("$i|channel$i"),c.key) }
        assertSame(mapped.first(),attachListings(mapped,stations,emptyMap()).first())
    }
    @Test fun posterTag() {
        val xml="""<tv><programme channel="1" start="19700101000000 +0000" stop="19700101010000 +0000"><title>Voyager</title><image type="poster">/art/show.jpg</image></programme></tv>"""
        assertEquals("https://example.org/art/show.jpg",guide(xml.byteInputStream(),KXmlParser(),10,"https://example.org/guide.xml").single().shows.single().artwork)
    }
}
