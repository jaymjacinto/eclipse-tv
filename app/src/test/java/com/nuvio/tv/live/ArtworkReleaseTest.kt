package com.nuvio.tv.live

import com.nuvio.tv.livetv.model.EpgProgram
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ArtworkReleaseTest {
    private val now=12*HALF
    private val program=EpgProgram(now,now+HALF,"Live: The Situation Room ᴸᶦᵛᵉ")
    private val image="https://images.example.org/the-show.jpg"
    private val show=Show(now,now+HALF,"The Situation Room",artwork=image)
    private val station=Station("a.us","Local HD",null,listOf(show))
    private val query=posterQuery(program)!!

    @Test fun preferLiveThenNext() {
        val window=ScheduleWindow(now,2)
        window.add("a",show.copy(start=now+DAY,end=now+DAY+HALF))
        window.add("b",show.copy(start=now+HALF,end=now+2*HALF))
        window.add("c",show)
        window.add("d",show.copy(start=now+DAY,end=now+DAY+HALF))
        assertEquals(setOf("b","c"),window.listings.keys)
        window.add("late",show)
        assertEquals(setOf("late","c"),window.listings.keys)
    }

    @Test fun directCoverageDoesNotCountAStationLogoOrBorrowedArt() {
        val s=station.copy(icon=image,shows=listOf(show.copy(artwork=""),show.copy(start=now+HALF,end=now+2*HALF)))
        assertEquals(Coverage(1,0,2,1),coverage(listOf(s),now))
    }

    @Test fun nameOnlyRequiresMatchingTimeRegionAndUniqueAffiliate() {
        fun test(vararg rows:Station)=PosterGuide(rows.toList()).candidates("b.us","Local 4K",program,null)
        assertEquals(listOf(image),test(station))
        assertTrue(test(station.copy(id="a.ca")).isEmpty())
        assertTrue(test(station,station.copy(id="c.us")).isEmpty())
        assertTrue(test(station.copy(shows=listOf(show.copy(start=now+6*MINUTE)))).isEmpty())
    }

    @Test fun seriesArtCanComeFromAnotherEpisodeButStillsCannot() {
        val next=show.copy(title="South Park - Episode B",start=now+HALF,end=now+2*HALF,alternateArt="https://host/episodes/2.jpg")
        val g=PosterGuide(listOf(station.copy(shows=listOf(next))))
        assertEquals(listOf(image),g.candidates("A.us",null,program.copy(title="South Park - Episode A"),null))
        assertTrue(g.candidates("A.us",null,program.copy(title="South Park - Episode A"),image).isEmpty())
        assertTrue(g.candidates("A.us",null,program.copy(title="South Park - Episode A",category="Movie"),null).isEmpty())
    }

    @Test fun genericNamesAndSameTitleDifferentYear() {
        for((one,two) in listOf("News" to "News","The Thing (1982)" to "The Thing (2011)")){
            val g=PosterGuide(listOf(station.copy(shows=listOf(show.copy(title=two)))))
            assertTrue(g.candidates("a.us",null,program.copy(title=one),null).isEmpty())
        }
    }

    @Test fun brokenUrlCooldownExpiresAndCanBeCleared() {
        val h=PosterHealth()
        h.failed(image,0)
        assertFalse(h.usable(image,MINUTE))
        assertTrue(h.usable(image,5*MINUTE))
        h.failed(image,10*MINUTE)
        h.clear()
        assertTrue(h.usable(image,10*MINUTE))
    }

    @Test fun cleanAndEncodeOnlySearchTitle() {
        assertEquals("The Situation Room",query.title)
        assertEquals("search/multi?include_adult=false&query=The%20Situation%20Room",query.tmdbPath(null))
        assertEquals("The Situation Room",cleanTitle("[HD] The Situation Room (Live) (New)"))
        assertEquals("Impractical Jokers: Inside Jokes",posterQuery(program.copy(title="Impractical Jokers: Inside Jokes - Test"))?.title)
    }

    @Test fun rejectAmbiguityUnexpectedPathWrongYearAndAdult() {
        val q=posterQuery(program.copy(title="Arrival (2016)",category="Movie"))!!
        val row="""{"media_type":"movie","title":"Arrival","release_date":"2016","poster_path":"/ok.jpg","adult":false}"""
        fun lookup(rows:String)=q.tmdbImage("""{"results":[$rows]}""")
        assertEquals("https://image.tmdb.org/t/p/w342/ok.jpg",lookup(row))
        assertNull(lookup(row+","+row.replace("ok","other")))
        assertNull(lookup(row.replace("2016","2015")))
        assertNull(lookup(row.replace("false","true")))
        assertNull(lookup(row.replace("ok","../ok")))
    }

    @Test fun optInAndBrokenImageFallback() = runBlocking {
        val folder=Files.createTempDirectory("covers").toFile()
        try {
            val paths=mutableListOf<String>()
            val library=PosterLibrary(folder,{it.size==3},metadata={ path->
                paths.add(path)
                """{"tv_results":[{"name":"The Situation Room","poster_path":"/ok.jpg"}]}"""
            }){url,_ -> when {
                url.startsWith("https://v3-") -> """{"metas":[{"name":"The Situation Room","type":"series","id":"tt1234567","poster":"https://images.metahub.space/bad.jpg"}]}""".toByteArray()
                url.endsWith("/ok.jpg") -> byteArrayOf(1,2,3)
                else -> byteArrayOf()
            }}
            val settings=ArtworkOptions(true,false,false,false,true)
            assertNull(library.resolve(query,settings))
            val cin=settings.copy(cinemeta=true)
            assertNull(library.resolve(query,cin))
            assertTrue(paths.isEmpty())
            assertNotNull(library.resolve(query,cin.copy(tmdb=true)))
            assertEquals(listOf("find/tt1234567?external_source=imdb_id"),paths)
            assertNull(library.cached(query,cin))
        } finally {folder.deleteRecursively()}
    }
    @Test fun onlyPortraitPicturesArePosters() {
        assertTrue(posterShaped(400,600)); assertTrue(posterShaped(450,600)); assertTrue(posterShaped(210,295))
        assertFalse(posterShaped(640,360)); assertFalse(posterShaped(500,500)); assertFalse(posterShaped(758,140))
        assertFalse(posterShaped(100,400)); assertFalse(posterShaped(0,0))
        val health=PosterHealth()
        health.notPoster("wide"); health.failed("down",0)
        assertFalse(health.usable("wide",Long.MAX_VALUE))
        assertTrue(health.usable("down",Long.MAX_VALUE))
        health.clear(); assertTrue(health.usable("wide"))
    }
}
