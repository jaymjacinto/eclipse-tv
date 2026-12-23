package com.nuvio.tv.live

import com.nuvio.tv.livetv.ui.ChannelRows
import com.nuvio.tv.livetv.player.LiveRecovery
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class DirectoryReleaseTest {
    private val a=Stream("US: KIRO HD","Seattle","74","kiro",null,"https://example.org/1")
    private val b=a.copy(name="KOMO",number="23",id="komo",url="https://example.org/2")
    private val c=b.copy(name="Oxygen",group="Cable",id="ox",url="https://example.org/3")
    private val lineup=channels(listOf(a,b,c),emptyList(),emptyMap(),true)
    @Test fun matchingCountsDistinctProgramsPerSource(){
        val station=Station("KIRO","KIRO",null,listOf(Show(0,20,"Morning"),Show(20,40,"Weather")))
        val feed2=listOf(station.copy(shows=station.shows.take(1)),station.copy(id="other"))
        val rows=channels(listOf(a,a.copy(url="https://example.org/4")),listOf(station),emptyMap(),false)
        assertEquals(2,rows.size)
        assertEquals(mapOf("a" to 2,"b" to 1,"none" to 0),matchedPrograms(rows,mapOf("a" to listOf(station),"b" to feed2,"none" to emptyList())))
    }
    @Test fun preservePersonalChoices(){
        val old=Json.decodeFromString<Choices>("""{"profileTint":true,"hideNoListings":true}""")
        assertTrue(old.profileTint && old.hideNoListings)
        assertTrue(Choices().profileTint)
        val explicitNeutral=Json.decodeFromString<Choices>("""{"profileTint":false}""")
        assertFalse(explicitNeutral.profileTint)
        assertEquals(explicitNeutral,Json.decodeFromString<Choices>(Json.encodeToString(explicitNeutral)))
        val opts=DirectoryOptions(cleanChannels=false,words="HD, FHD",counts=false,checks=2,all=false)
        val cfg=old.copy(directory=opts)
        assertEquals(cfg,Json.decodeFromString<Choices>(Json.encodeToString(cfg)))
        assertEquals("Discovery",opts.channel("Discovery HD"))
        assertEquals("USA Network",opts.channel("USA Network"))
        assertFalse(opts.visible("all"))
        assertFalse(opts.copy(all=true,icons=false,counts=true,checks=0,sequential=true).requiresIndex(opts))
        assertTrue(opts.copy(hideStrays=true).requiresIndex(opts))
        assertTrue(opts.visible("recent"))
        assertFalse(opts.copy(words="x".repeat(513)).valid())
    }
    @Test fun groupCopiesOrderAndNumbersStayLocal(){
        val key="list:Seattle"
        val copied=lineup[2].key
        val options=DirectoryOptions(copies=mapOf(key to listOf(copied)),order=mapOf(key to listOf(copied,lineup[1].key)),sequential=true)
        val cfg=Choices(directory=options)
        assertTrue(cfg.valid())
        val groups=groups(lineup,cfg,emptyList(),0)
        val local=ChannelRows(groups.first {it.key==key},cfg)
        assertEquals(listOf("Oxygen","KOMO","KIRO"),local.map{it.name})
        assertEquals("KOMO",local.numbered(2)?.name)
        assertEquals(1,groups.first{it.key=="list:Cable"}.rows.size)
        assertEquals(3,groups.first { it.key=="all" }.rows.size)
        assertTrue(groups(lineup,cfg.copy(hidden=setOf(copied)),emptyList(),0).none{it.index(copied)>=0})
    }
    @Test fun straysAndPlaylistHeaders(){
        val episode=a.copy(name="Movie S02E02",group="Show",id="")
        val legitimate=a.copy(name="Series S01E01",group="News",id="station")
        val rows=channels(listOf(episode,legitimate),emptyList(),emptyMap(),true)
        assertEquals(legitimate,rows.omitStrays().single().main)
        val id="list:North"+PLAYLIST_BREAK+"Seattle"
        assertEquals("North",playlistPart(id))
        assertEquals("Seattle",Choices().groupLabel(id))
    }
    @Test fun briefPlaybackCannotResetRetryBudget(){
        val r=LiveRecovery()
        assertFalse(r.stalled(0));assertFalse(r.stalled(8000));assertTrue(r.stalled(15000))
        assertEquals(listOf(1,2,3,4),List(4){r.next()})
        assertFalse(r.stalled(16000));assertFalse(r.stalled(18000));assertFalse(r.stalled(19000))
        r.reset()
        assertEquals(0,r.attempts)
        assertFalse(r.stalled(20000));assertFalse(r.stalled(53000));assertFalse(r.stalled(54000))
    }
    @Test fun largeGuide(){
        val providers=List(50000){i->a.copy(id="id$i",name="Station $i",group="Group ${i%200}")}
        val rows=channels(providers,emptyList(),emptyMap(),true)
        val times=List(5){
            val t=System.nanoTime()
            val result=groups(rows,Choices(),emptyList(),0)
            assertEquals(204,result.size)
            assertEquals(49999,result[2].index(rows.last().key))
            (System.nanoTime()-t)/1_000_000
        }
        println("50k synthetic directory, elapsed ms: $times")
    }
}
