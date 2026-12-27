package com.nuvio.tv

import android.app.Application
import androidx.compose.runtime.mutableIntStateOf
import com.nuvio.tv.core.image.ImageInvalidationBus
import com.nuvio.tv.live.Choices
import com.nuvio.tv.livetv.player.*
import com.nuvio.tv.livetv.sports.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class)
class Performance29Test {
    private fun key(id: Int) = id.toString(16).padStart(64,'0')

    @Test fun onlyAttachedCopiesOfChangedArtworkRefresh() {
        val states = List(250) { mutableIntStateOf(0) }
        val other = mutableIntStateOf(0)
        val bus = ImageInvalidationBus
        states.forEachIndexed { index, state -> bus.subscribe("poster-$index",state) }
        bus.subscribe("poster-12",other)
        try {
            bus.notifyInvalidated("poster-12")
            assertEquals(1,other.intValue)
            assertEquals(1,states[12].intValue)
            assertEquals(1,states.sumOf { it.intValue })
            bus.unsubscribe("poster-12",other)
            repeat(64) { bus.notifyInvalidated("poster-12") }
            assertEquals(1,other.intValue)
            assertEquals(65,states[12].intValue)
            assertEquals(65,states.sumOf { it.intValue })
        } finally {
            states.forEachIndexed { index, state -> bus.unsubscribe("poster-$index",state) }
            bus.unsubscribe("poster-12",other)
        }
        bus.notifyInvalidated("poster-12")
        assertEquals(65,states[12].intValue)
    }

    @Test fun receiptWritesAreIndependentOfAppearance() {
        val style = EclipseStyle(RuntimeEnvironment.getApplication(), "fixture", 1)
        val p = style.prefs
        p.registerOnSharedPreferenceChangeListener(style.listener)
        try {
            val rev = style.revision
            p.edit().putString("hub_base_v2","{}").putString("live_options_base","{}")
                .putLong("_last",42).putBoolean("_auto",false).apply()
            assertEquals(rev,style.revision)
            assertFalse(style.enabled())
            assertEquals(0,style.changed)
            p.edit().putInt("nav_opacity",47).putString("size_"+key(1),"STANDARD")
                .putString("shape_"+key(2),"invalid").apply()
            assertTrue(style.revision > rev)
            assertTrue(style.changed > 0)
            val values = style.snapshot()
            assertEquals("47",values["nav_opacity"])
            assertEquals("STANDARD",values["size_"+key(1)])
            assertFalse(values.containsKey("shape_"+key(2)))
            assertTrue(values.keys.none { it.startsWith("_") || it.endsWith("_base") || it.startsWith("hub_") })
        } finally {
            p.unregisterOnSharedPreferenceChangeListener(style.listener)
        }
    }

    @Test fun fastMergesMatchThreeWayReferenceAndPreserveDeletions() {
        val original = Choices(favorites = List(200, ::key))
        val local = original.copy(favorites=original.favorites.drop(1),logos=false)
        val remote = original.copy(favorites=original.favorites + key(300),sort=2)
        val encoder = Json { encodeDefaults=true }
        fun tree(c: Choices) = encoder.encodeToJsonElement(c)
        for (a in listOf(original,local,remote)) for (b in listOf(original,local,remote)) {
            val expected = TvPreferences.combine(tree(original),tree(a),tree(b))!!
            assertEquals(expected,tree(TvPreferences.merge(original,a,b)))
        }
        val merged = TvPreferences.merge(original,local,remote)
        assertFalse(key(0) in merged.favorites)
        assertTrue(key(300) in merged.favorites)
        assertFalse(merged.logos)
        assertEquals(2,merged.sort)
        assertTrue(runCatching { TvPreferences.merge(original,original,original.copy(sort=9)) }.isFailure)
    }

    @Test fun keyValidationMaintainsAggregateBudgetAcrossLists() {
        val full = Choices(favorites=List(1497,::key),hidden=setOf(key(1)),
            custom=mapOf("Custom" to listOf(key(2))),matches=mapOf(key(3) to "name"))
        assertTrue(full.valid())
        assertFalse(full.copy(hidden=full.hidden+key(4)).valid())
        assertFalse(full.copy(custom=mapOf("Custom" to listOf("invalid"))).valid())
        val ids = (0..255).map { it.toString().padStart(43,'a')+"=" }.toSet()
        val doc = TvPreferences.layout(emptyMap(),ids)
        assertEquals(doc,TvPreferences.validateLayout(doc))
        assertTrue(runCatching { TvPreferences.layout(emptyMap(),setOf("invalid")) }.isFailure)
    }

    @Test fun sportsRestoreKeepsDeviceLogoAndLocalReminders() {
        val team = FollowedTeam("nfl","12","Testers","TST",null,"https://example.invalid/local.png")
        val reminder = SportsReminder("game","Test",1_900_000_000_000L)
        val mine = SportsFollows(teams=listOf(team),reminders=listOf(reminder))
        val remote = mine.copy(words=listOf("World Cup"),reminders=emptyList())
        val doc = SportsSync.snapshot(remote.toJson(),SportsSettings(hideScores=true).toJson())
        assertFalse(doc.toString().contains("local.png"))
        val restored = SportsSync.prepareLocal(doc,mine.toJson(),null)
        val result = SportsFollows.fromJson(restored.follows)
        assertEquals(team.logo,result.teams.single().logo)
        assertEquals(mine.reminders,result.reminders)
        assertEquals(remote.words,result.words)
        assertTrue(SportsSettings.fromJson(restored.config).hideScores)
        assertEquals(doc,SportsSync.snapshot(restored.follows,restored.config))
    }

    @Test fun replayClampsToDataStillAvailableInMemory() {
        val range = 8_200L..32_200L
        assertEquals(LiveSeek.Unavailable,localSeek(30_000,-SKIP_MS,null))
        assertEquals(LiveSeek.Position(20_000),localSeek(30_000,-SKIP_MS,range))
        assertEquals(LiveSeek.Position(8_200),localSeek(10_000,-SKIP_MS,range))
        assertEquals(LiveSeek.AtStart,localSeek(8_200,-SKIP_MS,range))
        assertEquals(LiveSeek.Position(32_200),localSeek(30_000,SKIP_MS,range))
        assertEquals(LiveSeek.AtLive,localSeek(32_300,SKIP_MS,range))
    }
}
