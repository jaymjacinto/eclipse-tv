package com.nuvio.tv.live

import com.nuvio.tv.livetv.ui.toLive
import java.io.File
import org.junit.Test
import org.junit.Assert.*

class StationLogosTest {
    private val logos by lazy {
        val path="src/main/assets/live-station-index.bin"
        val file=listOf(File(path),File("app/$path"),File("Eclipse/app/$path")).first { it.isFile }
        StationLogos(file.readBytes())
    }
    @Test fun eastAndWestKeepTheirScheduleButShareBrand(){
        val original=logos.lookup(listOf("oxygen.us"),listOf("Oxygen"))
        assertTrue(original.first().endsWith("oxygen-true-crime-us.png"))
        assertEquals(original,logos.lookup(emptyList(),listOf("OXYGEN WEST HD")))
        assertEquals(original,logos.lookup(emptyList(),listOf("US: OXYGEN HD")))
        assertTrue(logos.lookup(listOf("usanetwork.us"),listOf("USA Network 4K")).first().endsWith("usa-us.png"))
        assertTrue(logos.lookup(listOf("klrt.us"),listOf("FOX 16 Little Rock AR")).first().contains("klrt"))
        assertTrue(logos.lookup(emptyList(),listOf("Nonexistent 435444 TV")).isEmpty())
    }
    @Test fun numberedFeedsAndLocalAffiliates(){
        fun first(name:String)=logos.lookup(emptyList(),listOf(name)).first()
        assertTrue(first("NBC 5 KING Seattle Tacoma").endsWith("/nbc-us.png"))
        assertTrue(first("US (ESPN+ 001) | Football").contains("espn-plus"))
        assertTrue(first("(FLSP 001) | Match").endsWith("/flosports.png"))
        assertTrue(first("US (Peacock 003) | Soccer").contains("peacock"))
        assertTrue(first("(US) (BTN+ 003) | Soccer").contains("btn"))
        assertTrue(first("Paramount+ 002: Soccer").contains("paramount-plus"))
        assertTrue(logos.lookup(listOf("unrelated.mx"),listOf("NBC 5 Random")).isEmpty())
        assertTrue(logos.lookup(emptyList(),listOf("Films about FOX 55")).isEmpty())
    }
    @Test fun githubDirectImagePreservesOriginalAndEncoding(){
        val url="https://github.com/example/repo/blob/main/image%20a.png?raw=true"
        assertEquals(listOf("https://raw.githubusercontent.com/example/repo/main/image%20a.png",url),logoVariants(listOf(url,url)))
        val signed="https://github.com/example/repo/blob/main/img.png?token=secret"
        assertEquals(listOf(signed),logoVariants(listOf(signed)))
    }
    @Test fun playlistLogoSurvivesGuideOverride(){
        val src=Stream("Local","US: Locals","5","king.us","https://example.org/playlist.png","https://example.org/tv")
        val second=src.copy(logo="https://example.org/other.png",url="https://example.org/alt")
        val station=Station("king.us","KING","https://example.org/guide.png",emptyList())
        val channel=channels(listOf(src,second),listOf(station),emptyMap(),true).single().toLive(0,Choices())
        assertEquals(station.icon,channel.logo)
        assertEquals(listOf(src.logo,second.logo),channel.logoBackups)
        assertEquals("king.us",channel.stationId)
    }
}
