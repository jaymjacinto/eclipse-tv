package com.nuvio.tv.live

import org.junit.Assert.*
import org.junit.Test
import java.io.*

class OpeningGuideTest {
    private fun fixture(n:Int) = List(n) { i ->
        Stream("Local $i","Local","${i+1}","id$i",null,"https://example.org/$i.ts",
            headers=mapOf("User-Agent" to "test"))
    }
    @Test fun firstRowsBeforeEnd() {
        val text = fixture(200).joinToString("\n") { "#EXTINF:-1,${it.name}\n${it.url}" }
        var early=emptyList<Stream>()
        val input=text.byteInputStream()
        val list=playlist(input,"https://example.org/"){ early=it;assertTrue(input.available()>0) }
        assertEquals(24,early.size)
        assertEquals(list.streams.take(24),early)
        assertEquals(200,list.streams.size)
    }
    @Test fun roundTripAtEdges(){
        val rows=channels(fixture(1000),listOf(Station("id550","Test",null,
            listOf(Show(0,HALF,"Now"),Show(HALF,2*HALF,"Next")))),emptyMap(),true)
        val group=Group("list:Local","Local",rows)
        for(i in listOf(0,550,999)) {
            val page=OpeningGuide.capture(group,i,0)
            val bytes=ByteArrayOutputStream().also{page.writeTo(DataOutputStream(it))}.toByteArray()
            val copy=OpeningGuide.readFrom(DataInputStream(bytes.inputStream()))
            assertEquals(page,copy)
            assertEquals(25,copy.rows.size)
            assertEquals(rows[i],copy.rows[i-copy.offset])
            assertTrue(runCatching {OpeningGuide.readFrom(DataInputStream(bytes.copyOf(30).inputStream()))}.isFailure)
        }
    }
    @Test fun hideAndRestore(){
        val rows=channels(fixture(25),emptyList(),emptyMap(),true)
        val cfg=Choices(hiddenGroups=setOf("list:Local"),favorites=listOf(rows.last().key))
        val list=groups(rows,cfg,emptyList(),0L)
        assertFalse(list.any{it.key=="list:Local"})
        assertEquals(list.first().rows.first(),rows.last())
        assertEquals(25,groups(rows,cfg.copy(hiddenGroups=emptySet()),emptyList(),0).first{it.key=="list:Local"}.rows.size)
    }
    @Test fun measureRestore(){
        val streams=fixture(20000)
        val data=ByteArrayOutputStream()
        val out=DataOutputStream(data)
        streams.forEach{out.writeStream(it)}
        val bytes=data.toByteArray()
        val selected=channels(streams, emptyList(),emptyMap(),true)[18000].key
        fun full():Group{
            val input=DataInputStream(bytes.inputStream())
            val rows=channels(List(streams.size){input.readStream()},emptyList(),emptyMap(),true)
            return groups(rows,Choices(),emptyList(),0L).first{it.key=="all"}
        }
        val page=OpeningGuide.capture(full(),18000,0)
        val small=ByteArrayOutputStream().also{page.writeTo(DataOutputStream(it))}.toByteArray()
        fun fast()=OpeningGuide.readFrom(DataInputStream(small.inputStream())).asGroups().first()
        val a=mutableListOf<Long>()
        val b=mutableListOf<Long>()
        repeat(12) {
            a.add(kotlin.system.measureNanoTime { assertEquals(18000,full().index(selected)) })
            b.add(kotlin.system.measureNanoTime { assertEquals(12,fast().index(selected)) })
        }
        println("20,000 channels, host decode and index only, medians after 3 warmups: full ${a.drop(3).sorted()[4]/1e6} ms (${bytes.size} bytes), opening ${b.drop(3).sorted()[4]/1e6} ms (${small.size} bytes)")
    }
}
