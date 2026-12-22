package com.nuvio.tv.live

import com.nuvio.tv.livetv.ui.ChannelRows
import com.nuvio.tv.livetv.ui.Listings
import com.nuvio.tv.livetv.ui.position
import org.junit.Assert.*
import org.junit.Test

class LivePortTest {
    private val main=Stream("Local","City","31","city",null,"https://example.org/a.ts",headers=mapOf("User-Agent" to "Fixture"))
    private val alt=main.copy(url="https://example.org/b.m3u8")
    private val station=Station("city","City TV",null,listOf(Show(0,1000,"Morning"),Show(1000,2000,"Afternoon")))
    @Test fun dualFeedsAndListings(){
        val group=Group("all","All",channels(listOf(main,alt),listOf(station),emptyMap(),true))
        val list=ChannelRows(group,Choices())
        assertEquals(1,list.size)
        val c=list.single()
        assertEquals(31,c.number)
        assertEquals(main.url,c.url)
        assertEquals(main.headers,c.headers)
        assertEquals(alt.url,c.alternates.single().first)
        assertEquals(0,list.position(c.key))
        val nowNext=Listings(group)[c.key]!!
        assertEquals("Morning",nowNext.single{it.isLive(999)}.title)
        assertEquals("Afternoon",nowNext.single{it.isLive(1000)}.title)
    }
    @Test fun remoteSelectionAndMissingListings(){
        val rows=channels(List(20000){i->main.copy(name="Station $i",number="",id="id$i",url="https://example.org/$i.ts")},emptyList(),emptyMap(),true)
        val group=Group("all","All",rows)
        val list=ChannelRows(group,Choices())
        val guide=Listings(group)
        repeat(10000) { i ->
            val idx=(i*239)%list.size
            val c=list[idx]
            assertEquals(idx,list.position(c.key))
            assertTrue(guide[c.key]!!.isEmpty())
            assertEquals(idx+1,c.number)
        }
        val page=OpeningGuide.capture(group,19995,0)
        val early=ChannelRows(page.asGroups().first(),Choices(),page.offset)
        assertEquals(list[19995],early[early.position(page.selection)])
        assertEquals(19995,list.position(page.selection))
    }
}
