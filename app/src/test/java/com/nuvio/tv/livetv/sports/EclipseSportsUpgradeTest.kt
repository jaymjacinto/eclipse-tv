package com.nuvio.tv.livetv.sports

import com.nuvio.tv.SportsSync
import com.nuvio.tv.live.*
import com.nuvio.tv.livetv.data.CatchupUrlBuilder
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class EclipseSportsUpgradeTest {
    private val team = FollowedTeam("football/nfl","26","Seahawks","SEA",null,"https://example.invalid/private")
    private val following = SportsFollows(teams=listOf(team), words=listOf("Cole"), pins=listOf("football/nfl"), setUp=true)
    private val options = SportsSettings(tsdbKey="private-key", eventChannels=mapOf("event" to "private-channel"),
        gameAutoplayChoice=SportsAutoplayMode.CHECK)
    private val cloud = SportsSync.snapshot(following.toJson(), options.toJson())

    @Test fun onlyPortablePreferencesLeaveDevice() {
        assertFalse("private" in cloud.toString())
        assertTrue("Seahawks" in cloud.toString())
        assertEquals(cloud,SportsSync.parse(cloud.toString()))
    }
    @Test fun freshDeviceRestoresProfile() {
        val doc = SportsSync.merge(null, SportsSync.snapshot(null,null), cloud)
        assertEquals(cloud,doc)
        assertEquals(SportsAutoplayMode.CHECK,SportsSettings.fromJson(doc["settings"].toString()).gameAutoplay)
    }
    @Test fun concurrentFollowsRespectRemovalsAndIndependentChanges() {
        val here = SportsSync.snapshot(following.copy(words=listOf("Ramos")).toJson(),options.toJson())
        val there = SportsSync.snapshot(following.copy(words=listOf("Cole","Jones")).toJson(),options.copy(hideScores=true).toJson())
        val merged = SportsSync.parse(SportsSync.merge(cloud,here,there).toString())
        assertEquals(setOf("Ramos","Jones"), SportsFollows.fromJson(merged["follows"].toString()).words.toSet())
        assertTrue(SportsSettings.fromJson(merged["settings"].toString()).hideScores)
    }
    @Test fun rejectsUnknownAndOversizedProfileFields() {
        assertTrue(runCatching { SportsSync.parse(cloud.toString().dropLast(1)+",\"token\":true}") }.isFailure)
        assertTrue(runCatching { SportsSync.parse(" ".repeat(65000)+cloud) }.isFailure)
    }
    @Test fun playlistArchiveSurvivesWarmStart() {
        val list = """#EXTM3U catchup="xc" catchup-days="3"
#EXTINF:-1 tvg-id="espn",Sports
https://example.invalid/live/u/p/12.ts
#EXTINF:-1 catchup="none" tvg-id="other",Other
https://example.invalid/live/u/p/13.ts
"""
        val streams=playlist(list.byteInputStream(),"https://example.invalid/guide.m3u").streams
        val bytes=ByteArrayOutputStream()
        DataOutputStream(bytes).use { out -> streams.forEach { out.writeStream(it) } }
        val restored=DataInputStream(bytes.toByteArray().inputStream()).use { input -> List(2){input.readStream()} }
        assertEquals(streams,restored)
        assertNull(restored[1].archive)
        val archive=requireNotNull(restored.first().archive)
        assertEquals(3,archive.days)
        val start=1700000000000L
        assertTrue(CatchupUrlBuilder.isAvailable(archive,start,start+86400000L))
        assertFalse(CatchupUrlBuilder.isAvailable(archive,start,start+4*86400000L))
        assertNotNull(CatchupUrlBuilder.build(restored.first().url,archive,start,start+3600000L,start+86400000L))
    }
    @Test fun invalidArchiveMetadataDoesNotEnableStartOver() {
        assertNull(archiveInfo(mapOf("catchup" to "append")))
        assertNull(archiveInfo(mapOf("catchup-days" to "0")))
        assertNull(archiveInfo(mapOf("catchup" to "unsupported")))
    }
}
