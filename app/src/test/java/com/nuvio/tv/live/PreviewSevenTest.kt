package com.nuvio.tv.live

import com.nuvio.tv.livetv.ui.Listings
import org.junit.Test
import org.junit.Assert.*
import org.kxml2.io.KXmlParser
import java.io.*

class PreviewSevenTest {
    private val base="https://test.invalid/data/epg.xml"
    private val header="""<channel id="1"><display-name>Comedy</display-name><icon src="logo.png"/></channel>"""
    private fun parse(xml:String)=guide("<tv>$header$xml</tv>".byteInputStream(),KXmlParser(),1000L,base)
    private fun listing(content:String,title:String="South Park",id:String="1",start:String="0000")=
        """<programme channel="$id" start="19700101$start +0000" stop="197001012359 +0000"><title>$title</title>$content</programme>"""
    private fun streams(n:Int)=List(n){i->Stream("Station $i","Group ${i/2}","$i",(i+1).toString(),null,"https://test.invalid/$i.ts")}
    @Test fun posterOverLogoAndRating(){
        val station=parse(listing("""<rating><icon src="badge.png"/></rating><icon src="logo.png"/>
            <icon src="still.jpg"/><image type="POSTER"><![CDATA[/art/series.jpg]]></image>""")).single()
        assertEquals("https://test.invalid/data/logo.png",station.icon)
        val show=station.shows.single()
        assertEquals("https://test.invalid/art/series.jpg",show.artwork)
        assertEquals("https://test.invalid/data/still.jpg",show.alternateArt)
    }
    @Test fun nestedAndLongUrlsSurviveCacheAndMapping(){
        val path="https://test.invalid/poster?id=1&sig="+"x".repeat(1100)
        val data=parse(listing("""<images><image type="poster" url="${path.replace("&","&amp;")}"/><image>backup.jpg</image></images>"""))
        val group=Group("all","All",channels(streams(1),data,emptyMap(),true))
        val buffer=ByteArrayOutputStream()
        OpeningGuide.capture(group,0,1).writeTo(DataOutputStream(buffer))
        val cached=OpeningGuide.readFrom(DataInputStream(buffer.toByteArray().inputStream())).asGroups().first()
        val program=Listings(cached)[group.rows.first().key]!!.single()
        assertEquals(path,program.icon)
        assertEquals("https://test.invalid/data/backup.jpg",program.alternateArt)
    }
    @Test fun sameStartDuplicatesAndComplementaryFeeds(){
        val first=parse(listing("")+listing("<poster>show.jpg</poster>"))
        val second=parse(listing("<icon href='alternate.jpg'/>"))
        val result=channels(streams(1),first+second,emptyMap(),true).single().shows.single()
        assertTrue(result.artwork.endsWith("show.jpg"))
        assertTrue(result.alternateArt.endsWith("alternate.jpg"))
        val other=parse(listing("<poster>wrong.jpg</poster>","Different title"))
        assertTrue(channels(streams(1),parse(listing(""))+other,emptyMap(),true).single().shows.single().artwork.isBlank())
    }
    @Test fun ignoreInvalidAndNonProgramImages(){
        assertEquals("",parse(listing("""<rating><icon src="badge.png"/></rating><poster>file:///invalid</poster><icon src="logo.png"/>""")).single().shows.single().artwork)
    }
    @Test fun largeGuideKeepsLateStationArtwork(){
        val ref="https://test.invalid/"+"x".repeat(512)
        val doc=buildString {
            repeat(8500){append(listing("<icon src='$ref$it'/>",id="future$it",start="0030"))}
            append(listing("<icon src='last.jpg'/>"))
        }
        assertTrue(parse(doc).first { it.id=="1" }.shows.single().artwork.endsWith("last.jpg"))
    }
    @Test fun hideRemovesRowsAndRestoresSavedMemberships(){
        val shows=listOf(listOf(Show(0,100,"Live")),emptyList(),listOf(Show(100,200,"Later")),listOf(Show(0,100,"No listings")))
        val entries=shows.mapIndexed { i,s->Station((i+1).toString(),"TV",null,s) }
        val data=channels(streams(4),entries,emptyMap(),true)
        val keys=data.map { it.key }
        val config=Choices(hideNoListings=true,favorites=keys,custom=mapOf("Mine" to keys))
        val filtered=groups(data,config,keys,1).associateBy {it.key}
        for(key in listOf("recent","favorites","all","custom:Mine","list:Group 0")) {
            assertEquals(listOf(keys.first()),filtered.getValue(key).rows.map { it.key })
        }
        assertTrue(filtered.getValue("list:Group 1").rows.isEmpty())
        assertEquals(keys[2],groups(data,config,keys,100).first{it.key=="all"}.rows.single().key)
        val restored=groups(data,config.copy(hideNoListings=false),keys,1)
        assertEquals(keys,restored.first{it.key=="favorites"}.rows.map{it.key})
        assertEquals(keys,restored.first{it.key=="all"}.rows.map{it.key})
    }
    @Test fun guideCacheStoresRepeatedArtOnce(){
        val link="https://test.invalid/"+"x".repeat(1500)
        val rows=listOf(Station("a","Local",null,List(1000){
            Show(it*10L,it*10L+10,"Test",artwork=link,alternateArt="https://test.invalid/second")
        }))
        val buffer=ByteArrayOutputStream()
        DataOutputStream(buffer).writeStationGuide(rows)
        assertTrue(buffer.size()<60000)
        val restored=DataInputStream(buffer.toByteArray().inputStream()).readStationGuide()
        assertEquals(rows,restored)
        assertSame(restored.first().shows.first().artwork,restored.first().shows.last().artwork)
    }
    @Test fun previewSixGuideCacheStillDecodes(){
        val buffer=ByteArrayOutputStream()
        with(DataOutputStream(buffer)){
            writeInt(-2);writeInt(1);writeUTF("1");writeUTF("Local");writeUTF("");writeInt(1)
            writeLong(0);writeLong(5000);writeUTF("Test");writeUTF("");writeUTF("")
            writeUTF("Story");writeUTF("https://test.invalid/old")
        }
        val show=DataInputStream(buffer.toByteArray().inputStream()).readStationGuide().single().shows.single()
        assertEquals("https://test.invalid/old",show.artwork)
        assertEquals("",show.alternateArt)
    }
}
