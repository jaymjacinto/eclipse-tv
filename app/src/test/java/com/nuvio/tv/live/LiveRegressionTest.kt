package com.nuvio.tv.live

import com.nuvio.tv.live.SelectGesture.Action.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.File

class LiveRegressionTest {
    private val key=SelectGesture(500)
    @Test fun noRepeats() {
        assertTrue(key.down(100,false))
        assertEquals(NONE,key.check(599))
        assertEquals(HOLD,key.check(600))
        assertEquals(NONE,key.release(630,false))
        assertEquals(NONE,key.release(640,false))
    }
    @Test fun rapidSelect() {
        repeat(10000) {
            val t=it*1000L
            assertTrue(key.down(t,false))
            assertFalse(key.down(t,true))
            assertEquals(TAP,key.release(t+50,false))
            assertEquals(NONE,key.check(t+1000))
        }
    }
    @Test fun holdThenRepeatThenRelease() {
        key.down(1,false)
        assertEquals(HOLD,key.check(400,true))
        assertFalse(key.down(1,true))
        assertEquals(NONE,key.check(800,true))
        assertEquals(NONE,key.release(900,false))
    }
    @Test fun delayedTimer() {
        key.down(1,false)
        assertEquals(HOLD,key.release(700,false))
        assertEquals(NONE,key.check(801))
    }
    @Test fun cancelOnFocusLoss() {
        key.down(1,false)
        key.cancel()
        assertEquals(NONE,key.release(850,false))
        key.down(1500,false)
        assertEquals(NONE,key.release(2300,true))
    }
    @Test fun legacyPreferences() {
        val old=Json.decodeFromString<Choices>("""{"density":2,"preview":false}""")
        assertTrue(old.valid() && old.auto && !old.preview && old.density==2)
        assertFalse(old.copy(duration=-1).valid())
        val p=old.copy(startup=2,logoSize=2,pinned=true,auto=false)
        assertEquals(p,Json.decodeFromString<Choices>(Json.encodeToString(p)))
    }
    @Test fun stationBoundaries() {
        val shows=List(400){Show(it*100L,it*100L+80,"Show $it")}
        for(t in 0L..39899 step 37){
            val cells=gridShows(shows,t,t+101)
            assertEquals(t,cells.first().start)
            assertEquals(t+101,cells.last().end)
            assertTrue(cells.zipWithNext().all{it.first.end==it.second.start})
            assertTrue(cells.all{it.start<it.end})
        }
    }
    @Test fun badFeeds() {
        assertTrue(runCatching{playlist("a".repeat(70000).byteInputStream(),"https://example.org/")}.isFailure)
        for(bad in listOf("<html>denied</html>","<tv/>","<tv><programme>")){
            assertTrue(runCatching{guide(bad.byteInputStream(),KXmlParser(),0L,"https://example.org/")}.isFailure)
        }
    }
    @Test fun largePlaylist() {
        val f=File.createTempFile("test",".m3u")
        try {
            f.bufferedWriter().use { out ->
                out.appendLine("#EXTM3U")
                repeat(20000){out.appendLine("#EXTINF:-1 group-title=\"G${it%25}\",Local $it\nhttps://example.org/$it.ts")}
            }
            val data=f.inputStream().use{playlist(it,"https://example.org/list")}
            assertEquals(20000,data.streams.size)
            val rows=channels(data.streams,emptyList(),emptyMap(),true)
            val last=rows.last().key
            val cfg=Choices(order=listOf(last),hidden=setOf(rows[0].key),categoryOrder=listOf("list:G3"))
            val result=groups(rows,cfg,emptyList(),0L)
            assertEquals(listOf("favorites","recent","all","sports"),result.take(4).map{it.key})
            assertEquals("list:G3",result.first{it.key.startsWith("list:")}.key)
            val all=result.first{it.key=="all"}
            assertEquals(19999,all.rows.size)
            assertEquals(0,all.index(last))
            assertEquals(-1,all.index(rows[0].key))
        } finally { f.delete() }
    }
    @Test fun largeXml() {
        val f=File.createTempFile("guide",".xml")
        try {
            f.bufferedWriter().use {out ->
                out.appendLine("<tv>")
                repeat(2500){i->
                    repeat(48){j->
                        val date="20261221"+(j/2).toString().padStart(2,'0')+if(j%2==0)"0000" else "3000"
                        out.appendLine("<programme start=\"$date +0000\" channel=\"c$i\"><title>Test $j</title></programme>")
                    }
                }
                out.appendLine("</tv>")
            }
            val now=GuideTimes().read("20261221000000 +0000")!!
            val stations=f.inputStream().use{guide(it,KXmlParser(),now,"https://example.org/")}
            assertEquals(120000,stations.sumOf{it.shows.size})
        } finally {f.delete()}
    }
}
