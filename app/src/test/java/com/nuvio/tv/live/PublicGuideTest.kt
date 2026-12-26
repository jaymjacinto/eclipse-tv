package com.nuvio.tv.live

import org.junit.Assert.*
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.*
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

class PublicGuideTest {
    private val now = GuideTimes().read("20261226121500 +0000")!!
    private val row = Stream("📺 TV: A&E HD RAW 60fps","PenguPlay · US | ENTERTAINMENT","","addon-1",
        "https://example.org/logo", ADDON_REF+"1")
    private val station = Station("A.and.E.HD.East.us2","A&E East",null,
        listOf(Show(now-HALF,now+HALF,"Public")))

    @Test fun publicXmltvWorksWithoutAnyPlaylistAndRejectsMissingTimes() {
        val xml = """<tv>
            <channel id="A.and.E.HD.East.us2"><display-name>A&amp;E East</display-name>
            <icon src="https://example.org/other"/></channel>
            <programme channel="A.and.E.HD.East.us2" start="20261226040000 -0800" stop="20261226043000 -0800">
            <title>Show 1</title><desc>Ignored</desc><icon src="https://example.org/image"/></programme>
            <programme channel="A.and.E.HD.East.us2" start="20261226123000 +0000"><title>No stop</title></programme>
            <programme channel="A.and.E.HD.East.us2" stop="20261226150000 +0000"><title>No start</title></programme>
            </tv>"""
        val bytes = ByteArrayOutputStream()
        GZIPOutputStream(bytes).use { it.write(xml.toByteArray()) }
        val stations = GZIPInputStream(bytes.toByteArray().inputStream()).use {
            guide(it,KXmlParser(),now,requireNotNull(RegionalGuide.feed("US")),publicFeed=true)
        }
        val show = stations.single().shows.single()
        assertEquals("Show 1",show.title)
        assertTrue(show.artwork.isEmpty() && show.description.isEmpty())
        assertNull(stations.single().icon)
        val cache = ByteArrayOutputStream()
        DataOutputStream(cache).use { it.writeStationGuide(stations) }
        val saved = DataInputStream(cache.toByteArray().inputStream()).use { it.readStationGuide() }
        val match = publicMatches(listOf(row),"US",saved,now)
        val raw = channels(listOf(row),emptyList(),emptyMap(),false)
        val result = attachPublicGuide(raw,match,emptyMap())
        assertEquals(1,result.addedNow(now))
        assertEquals(0,result.addedNow(show.end))
        assertEquals("Show 1",result.rows.single().at(now)?.title)
        assertEquals(row.logo,result.rows.single().logo)
        assertSame(row,result.rows.single().main)
        assertTrue(raw.single().shows.isEmpty())
        assertTrue(publicMatches(listOf(row),"US",saved,show.end).isEmpty())
        val reset = attachListings(result.rows,emptyList(),emptyMap())
        assertTrue(attachPublicGuide(reset,emptyMap(),emptyMap()).rows.single().shows.isEmpty())
    }

    @Test fun nativeThenConfiguredThenPublicAndNeverOverrideManual() {
        val xml = station.copy(shows=listOf(Show(now,now+10*MINUTE,"Configured")))
        val raw = channels(listOf(row),listOf(xml),emptyMap(),false)
        assertEquals("Configured",raw.single().at(now)?.title)
        val native = mapOf(row.id to station.copy(shows=listOf(Show(now,now+5*MINUTE,"Native"))))
        val privateRows = attachAddonGuide(raw,native,emptyMap())
        val matches = mapOf(row.id to station)
        val merged = attachPublicGuide(privateRows,matches,emptyMap())
        assertEquals("Native",merged.rows.single().at(now)?.title)
        assertEquals("Configured",merged.rows.single().at(now+6*MINUTE)?.title)
        assertEquals("Public",merged.rows.single().at(now+11*MINUTE)?.title)
        assertEquals(0,merged.addedNow(now))
        assertEquals(1,merged.addedNow(now+11*MINUTE))
        val assignments = mapOf(raw.single().key to xml.id)
        val manual = attachPublicGuide(attachAddonGuide(raw,native,assignments),matches,assignments)
        assertEquals(raw,manual.rows)
        assertEquals(0,manual.addedNow(now))
    }

    @Test fun regionAndOffApplyOnlyToAddons() {
        val uk = row.copy(name="UK: A&E")
        val ca = row.copy(name="CA: A&E")
        val other = row.copy(name="FR: A&E")
        val iptv = row.copy(url="https://example.org/live")
        val labels = listOf(row,uk,uk,ca,other,iptv)
        assertEquals(listOf("GB","US"),regionalRows(labels,0,"CA").keys.toList())
        assertEquals(listOf(row),regionalRows(labels,1,"GB").getValue("US"))
        assertTrue(regionalRows(labels,publicModes.lastIndex,"US").isEmpty())
        assertTrue(regionalRows(listOf(row.copy(group="TV")),0,"DE").isEmpty())
        assertEquals("US",regionalRows(listOf(row.copy(group="TV")),1,"DE").keys.single())
        val raw = channels(listOf(iptv),emptyList(),emptyMap(),false)
        assertEquals(raw,attachPublicGuide(raw,mapOf(row.id to station),emptyMap()).rows)
    }
}
