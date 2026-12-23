package com.nuvio.tv.live

import com.nuvio.tv.FrameBudget
import com.nuvio.tv.livetv.ui.ProgramList
import com.nuvio.tv.livetv.ui.atTime
import com.nuvio.tv.livetv.ui.firstAfter
import com.nuvio.tv.livetv.ui.guideScrollTop
import com.nuvio.tv.livetv.ui.inWindow
import com.nuvio.tv.ui.screens.settings.settingsScrollDistance
import com.nuvio.tv.updater.UpdateChannel
import com.nuvio.tv.updater.VersionUtils
import com.nuvio.tv.updater.validRelease
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class BetaTwoTest {
    private val baby = Stream("Baby TV", "Kids", "1", "baby", null, "https://example.org/baby")
    private val morning = Show(480,510,"Magic")
    private val next = Show(510,540,"Imagination Playground")
    private val shorts = List(20) { Show(480L+it*3,483L+it*3,"Short $it") }

    @Test fun conflictingSourcesDoNotStack() {
        val shows = listOf(morning,next)
        val a = Station("baby","Baby TV",null,shows)
        val b = Station("BABY","Baby TV","logo",shorts)
        val c = Station("Baby","Baby TV",null,listOf(next.copy(artwork="art")))
        val row = channels(listOf(baby), listOf(a,b,c),emptyMap(),true).single()
        assertEquals(listOf(morning,next.copy(artwork="art")),row.shows)
        assertEquals("logo",row.logo)
        assertEquals(next.title,row.at(510)?.title)
        assertEquals(morning,row.at(509))
        assertEquals(shorts,channels(listOf(baby),listOf(b,a),emptyMap(),true).single().shows)
    }

    @Test fun duplicatesAndAlternateArtwork() {
        val original = next.copy(episode="E1", artwork="a")
        val wrong = original.copy(episode="E2", artwork="b")
        assertEquals(listOf(original),mergeSchedule(listOf(original),listOf(wrong)))
        val right = wrong.copy(episode="E1")
        assertEquals("b",mergeSchedule(listOf(original),listOf(right)).first().alternateArt)
    }

    @Test fun fallbackFillsOnlyTheMissingIntervals() {
        val extra=Show(450,610,"Fallback")
        val priority=listOf(morning,Show(530,560,"Another"))
        assertEquals(listOf(extra.copy(end=480),morning,extra.copy(start=510,end=530),
            priority.last(),extra.copy(start=560)),mergeSchedule(priority,listOf(extra)))
        assertSame(priority,mergeSchedule(priority,emptyList()))
    }

    @Test fun manyDifferentSourceBoundaries() {
        val rng = Random(1158)
        repeat(500) {
            fun timeline(name: String): List<Show> = buildList {
                var t = rng.nextLong(0,5)
                while (t < 150) {
                    val end = t + rng.nextLong(1,19)
                    add(Show(t,end,"$name$t"))
                    t = end + rng.nextLong(0,8)
                }
            }
            val feeds = listOf(timeline("one"), timeline("two"), timeline("three"))
            val merged = feeds.reduce(::mergeSchedule)
            assertTrue(merged.all { it.start < it.end })
            assertTrue(merged.zipWithNext().all { (a,b) -> a.end <= b.start })
            val programs = ProgramList(merged)
            for (t in 0L until 170L) {
                val expected = feeds.firstNotNullOfOrNull { it.firstOrNull { show -> show.contains(t) } }
                assertEquals(expected?.title, programs.atTime(t)?.title)
            }
        }
    }

    @Test fun onlyMaterializesTheWindowAndHandlesExactEdges() {
        var accesses=0
        val large = object : AbstractList<Show>() {
            override val size = 100000
            override fun get(index:Int): Show {
                accesses++
                return Show(index*10L,index*10L+9,"$index")
            }
        }
        val programs=ProgramList(large)
        assertEquals(0,accesses)
        assertEquals(listOf("90000","90001"),programs.inWindow(900000,900020).map { it.title })
        assertTrue(accesses<35)
        assertNull(programs.atTime(900009))
        assertEquals("90001",programs.atTime(900010)?.title)
        assertTrue(programs.inWindow(999999,1000010).isEmpty())
        assertEquals(0,ProgramList(emptyList()).firstAfter(4))
        assertSame(programs[3],programs[3])
        assertEquals("35",programs[35].title)
        assertEquals("3",programs[3].title)
    }

    @Test fun movementAndDirectionReversals() {
        assertEquals(0,guideScrollTop(0,7,6,false))
        assertEquals(1,guideScrollTop(0,7,7,false))
        assertEquals(2,guideScrollTop(0,7,8,true))
        assertEquals(0,guideScrollTop(0,7,0,true))
        assertEquals(0,guideScrollTop(5000,7,0,false))
        assertEquals(49993,guideScrollTop(0,7,49999,false))
        for (rows in 1..12) for (first in 0..40) for (target in 0..50) {
            val top=guideScrollTop(first,rows,target,true)
            assertTrue(top >= 0 && target in top until top+rows)
        }
    }

    @Test fun settingsEdgeScrolling() {
        assertEquals(0f, settingsScrollDistance(190f,80f,400f),.001f)
        assertEquals(0f, settingsScrollDistance(110f,80f,400f),.001f)
        assertEquals(-34f, settingsScrollDistance(-20f,80f,400f),.001f)
        assertEquals(34f, settingsScrollDistance(340f,80f,400f),.001f)
        assertEquals(0f, settingsScrollDistance(0f,0f,400f),.001f)
        assertEquals(0f, settingsScrollDistance(0f,400f,400f),.001f)
    }

    @Test fun measuredBudgetWithoutCountingLostSamplesAsFrames() {
        val budget=FrameBudget()
        budget.record(-1,0)
        assertEquals("Scroll to measure",budget.report())
        repeat(95) { budget.record(16_666_667,0) }
        repeat(5) { budget.record(21_000_000,0) }
        assertEquals("100 frames · 95% within 16.7 ms · p95 17 ms",budget.report())
        budget.record(101_500_000,3)
        assertTrue(budget.report().contains("p95 21 ms · 3 samples lost"))
    }

    @Test fun betaOnly() {
        val version = "1.3.1-beta.2"
        assertTrue(VersionUtils.isRemoteNewer(version,"1.3.1-beta.1"))
        assertTrue(VersionUtils.isRemoteNewer("1.3.1",version))
        assertTrue(validRelease(version,1158,160_000_000,"b".repeat(64),UpdateChannel.BETA))
        assertFalse(validRelease(version,1158,160_000_000,"b".repeat(64),UpdateChannel.STABLE))
    }
}
