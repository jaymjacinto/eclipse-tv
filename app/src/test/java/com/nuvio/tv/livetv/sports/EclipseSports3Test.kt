package com.nuvio.tv.livetv.sports

import com.nuvio.tv.SportsSync
import com.nuvio.tv.TvPreferences
import com.nuvio.tv.live.Choices
import com.nuvio.tv.livetv.model.LiveChannel
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class EclipseSports3Test {
    private fun channel(key:String) = LiveChannel(key,"local","TV",key,null,null,null,"list:TV","TV",1,"https://example.invalid/"+key)

    @Test fun oneTilePerStream() {
        val first=channel("a")
        val next=channel("b")
        assertTrue(canAddTile(listOf(first),next,2))
        assertFalse(canAddTile(listOf(first),next.copy(url=first.url),4))
        assertFalse(canAddTile(listOf(first),next.copy(key=first.key),4))
        assertFalse(canAddTile(listOf(first,next),channel("c"),2))
    }

    @Test fun constrainTilesOnSmallDevices() {
        val mb=1024L*1024
        assertEquals(2,tileLimit(true,512*mb))
        assertEquals(2,tileLimit(false,192*mb))
        assertEquals(4,tileLimit(false,512*mb))
    }

    @Test fun newDeviceUsesExistingSettings() {
        val tv=Choices(density=2,logos=false,hiddenGroups=setOf("list:Test"))
        assertEquals(tv,TvPreferences.merge(null,Choices(),tv))
        assertEquals(tv,TvPreferences.merge(null,tv,null))
    }

    @Test fun restoreDefaultsAndKeepIndependentEdits() {
        val base=Choices(density=0,hiddenGroups=setOf("list:Remove","list:Keep"))
        val local=base.copy(density=1, hiddenGroups=setOf("list:Keep","list:Local"))
        val remote=base.copy(logos=false,hiddenGroups=base.hiddenGroups+"list:Remote")
        assertEquals(local.copy(logos=false,hiddenGroups=local.hiddenGroups+"list:Remote"),
            TvPreferences.merge(base,local,remote))
    }

    @Test fun invalidRemoteSettingsRejected() {
        for(doc in listOf(buildJsonObject {put("density",99)},buildJsonObject {put("url","private")},
            buildJsonObject {put("hiddenGroups",JsonArray(listOf(JsonPrimitive("x".repeat(64000))))) })) {
            assertTrue(runCatching{TvPreferences.read(doc)}.isFailure)
        }
    }

    @Test fun sportsLayoutMergesSeparatePreferencesAndSourceIds() {
        val a="A".repeat(43)+"="
        val b="B".repeat(43)+"="
        val base=TvPreferences.layout(emptyMap(),emptySet())
        val left=TvPreferences.layout(mapOf("hub_start" to "mine"),setOf(b))
        val right=TvPreferences.layout(mapOf("hub_shortcuts" to "off"),setOf(a))
        val merged=TvPreferences.combine(base,left,right)!!.jsonObject
        assertEquals(TvPreferences.layout(mapOf("hub_start" to "mine","hub_shortcuts" to "off"),setOf(a,b)),
            TvPreferences.validateLayout(merged))
        assertTrue(runCatching {TvPreferences.layout(emptyMap(),setOf("https://example.invalid"))}.isFailure)
        assertTrue(runCatching {TvPreferences.layout(mapOf("hub_order" to "all,all,tables,networks"),emptySet())}.isFailure)
    }

    @Test fun olderSportsProfileCanBeMigrated() {
        val doc=SportsSync.snapshot(null,null)
        val old=doc.getValue("settings").jsonObject - setOf("includeHiddenGroups","checkChannelsDuringPlayback")
        val previous=JsonObject(doc+("settings" to JsonObject(old)))
        assertEquals(doc,SportsSync.parse(previous.toString()))
        assertTrue(runCatching {SportsSync.parse(JsonObject(doc+("token" to JsonPrimitive("test"))).toString())}.isFailure)
    }
}
