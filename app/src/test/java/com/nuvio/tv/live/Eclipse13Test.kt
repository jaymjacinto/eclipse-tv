package com.nuvio.tv.live

import com.nuvio.tv.*
import com.nuvio.tv.core.image.RevalidationWindow
import com.nuvio.tv.livetv.ui.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class Eclipse13Test {
    private val rows = List(2000) { i ->
        val stream=Stream("Station $i","Group ${i%5}",if(i==12) "12345" else "","s$i",null,"test")
        Channel("s$i",stream,setOf(stream.group),listOf(stream),
            Station("s$i",stream.name,null,listOf(Show(0,100,"Series ${i%2}"))))
    }
    private val cfg=Choices(channelNumbers=mapOf("s100" to 55555),channelNames=mapOf("s22" to "Example"))
    private val group=Group("all","All channels",rows)
    @Test fun lazyMatchesKeepOrderNumbersAndNames(){
        val results=searchRows(group,cfg,"Series 0",0){}
        assertEquals(1000,results.size)
        assertEquals(50,results.position("s100"))
        assertEquals(-1,results.position("s99"))
        assertEquals(-1,results.position(null))
        assertEquals(55555,results[50].number)
        assertEquals("Example",results[11].name)
        assertEquals("s22",searchRows(group,cfg,"example",0){}.single().key)
        assertEquals(1999,results.last().number)
        assertTrue(searchRows(group,cfg,"",0){}.isEmpty())
    }
    @Test fun numberLookupMatchesRenderedLabels(){
        val list=ChannelRows(group,cfg,27)
        for(n in listOf(-1,0,28,33,12345,55555,2027,2028)) {
            assertEquals(list.firstOrNull{it.number==n},list.numbered(n))
        }
        assertEquals("s100",searchRows(group,cfg,"55555",0){}.single().key)
    }
    @Test fun cancelStaleSearch() {
        var calls=0
        assertThrows(CancellationException::class.java) {
            searchRows(group,cfg,"Station",0){ if(++calls==2)throw CancellationException() }
        }
        assertEquals(2,calls)
    }
    @Test fun shortcutsRespectHiddenAndMovedRows() {
        val prefs=cfg.copy(order=listOf("s88","s4","s1"),hidden=setOf("s4"),
            custom=mapOf("Hits" to listOf("s1","s4","s88")),favorites=listOf("s4","s88"))
        val menu=groups(rows,prefs,listOf("s1","s4"),1)
        assertEquals(listOf("favorites","recent","all","sports","custom:Hits"),menu.take(5).map{it.key})
        assertEquals("s88",menu[0].rows.single().key)
        assertEquals("s1",menu[1].rows.single().key)
        assertEquals(listOf("s88","s1","s0"),menu[2].rows.take(3).map{it.key})
        assertEquals(listOf("s1","s88"),menu[4].rows.map{it.key})
    }
    @Test fun backgroundChecksBoundedAndRetryable(){
        val w=RevalidationWindow(100,2,2)
        assertTrue(w.tryStart("a",0))
        assertFalse(w.tryStart("a",1))
        assertTrue(w.tryStart("b",1))
        assertFalse(w.tryStart("c",2))
        w.finish("a",3)
        assertFalse(w.tryStart("a",102))
        assertTrue(w.tryStart("c",4))
        w.finish("b",5)
        w.finish("c",6)
        assertTrue(w.tryStart("a",7))
        assertTrue(w.tryStart("b",105))
    }
    @Test fun releaseFitsLegacyFeed(){
        // The feed limits length, while the announcement policy allows short updates.
        assertTrue(eclipseReleaseNotes.isNotBlank() && eclipseReleaseNotes.length <= 4000)
        assertTrue(eclipseReleaseNotes.startsWith("Eclipse TV 1.3.1 Beta 5"))
        assertTrue(eclipseReleaseNotes.contains("https://github.com/jaymjacinto/eclipse-tv/tree/beta/1.3.1-1161"))
        assertTrue(releasePages.all { it.title.isNotBlank() && it.body.isNotBlank() })
        assertTrue(shouldShowRelease(10,11,1133,1150))
        assertTrue(shouldShowRelease(10,11,1143,1149))
        assertFalse(shouldShowRelease(10,11,1150,1150))
        assertFalse(shouldShowRelease(10,10,0,1150))
    }
}
