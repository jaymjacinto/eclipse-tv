package com.nuvio.tv.live

import com.nuvio.tv.FrameBudget
import com.nuvio.tv.livetv.sports.localDayDiff
import com.nuvio.tv.ui.screens.home.*
import com.nuvio.tv.livetv.sports.dayDiff
import java.util.Calendar
import java.util.TimeZone
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class Preview21Test {
    @Test fun defaultsRespectExplicitRowControlsAndSync() {
        val fresh = homeArt(emptyMap<String,Int>())
        assertEquals(ArtStyle.BANNERS,fresh.mode)
        assertEquals(CinemaSize.Standard,fresh.size(true))
        assertEquals(CinemaSize.Standard,fresh.size(false))
        assertEquals(HomeArt(ArtStyle.ROWS,0,0),homeArt(mapOf("art_style" to 0,"art_banner" to 0,"art_poster" to 0)))
        assertEquals(HomeArt(ArtStyle.ROWS,0,0),homeArt(mapOf("shape_ab" to 1, FILMS to "Large")))
        assertEquals(HomeArt(ArtStyle.POSTERS,3,1),homeArt(mapOf("art_style" to "2","art_banner" to "3","art_poster" to "1")))
    }

    @Test fun frameBudgetAt80() {
        val budget = FrameBudget()
        budget.record(12_500_000,0)
        budget.record(12_500_001,0)
        assertTrue(budget.report(true).contains("100% within 16.7 ms · 50% within 12.5 ms"))
    }

    @Test fun sportsDaysFollowLocalMidnightAcrossClockChanges() {
        val zone = TimeZone.getTimeZone("America/New_York")
        fun diff(a: String,b: String) = localDayDiff(Instant.parse(a).toEpochMilli(), Instant.parse(b).toEpochMilli(),zone)
        assertEquals(1,diff("2026-03-09T04:00:00Z","2026-03-08T05:00:00Z"))
        assertEquals(-1,diff("2026-11-01T04:00:00Z","2026-11-02T05:00:00Z"))
        assertEquals(0,diff("2026-11-01T05:30:00Z","2026-11-01T06:30:00Z"))
    }

    @Test fun scheduleDaysMatchPreview20() {
        // Host-only comparison. Wall clock time varies, so assert correctness only.
        fun midnight(t: Long) = Calendar.getInstance().apply {
            timeInMillis = t
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val now = Instant.parse("2026-10-30T12:00:00Z").toEpochMilli()
        val schedule = LongArray(4096) { now + (it - 2048) * 600_000L }
        val prior = IntArray(schedule.size)
        val current = IntArray(schedule.size)
        val times = List(9) {
            val old = kotlin.system.measureNanoTime {
                schedule.forEachIndexed { i, start ->
                    prior[i] = Math.round((midnight(start) - midnight(now)) / 86_400_000.0).toInt()
                }
            }
            val updated = kotlin.system.measureNanoTime {
                schedule.forEachIndexed { i, start -> current[i] = dayDiff(start, now) }
            }
            assertArrayEquals(prior, current)
            old to updated
        }.drop(4)
        println("4096 Sports day labels, JVM median in ms, Preview 20 ${times.map { it.first }.sorted()[2]/1e6}, Preview 21 ${times.map { it.second }.sorted()[2]/1e6}")
    }
}
