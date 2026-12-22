package com.nuvio.tv.live

import com.nuvio.tv.livetv.model.EpgProgram
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

class PreviewNineTest {
    private val episode="Impractical Jokers: Inside Jokes - Wrapper's Delight"
    private val title="Impractical Jokers: Inside Jokes"
    private val url="https://images.metahub.space/poster/small/tt6422944/img"
    private val maze="https://static.tvmaze.com/uploads/cover.jpg"
    private val body="""{"metas":[{"name":"$title","type":"series","poster":"$url"}]}"""
    private val fallback="""[{"show":{"name":"$title","image":{"medium":"$maze"}}}]"""
    private fun query(s:String, type:String?=null) = posterQuery(EpgProgram(0,1000,s,category=type))!!

    @Test fun episodeAndSeriesUseSamePoster() {
        val q=query(episode)
        assertEquals(title,q.title)
        assertEquals(q.key,query("$title - More Jokes").key)
        assertEquals(q.key,query(title).key)
        assertEquals(url,q.match(Catalog.SERIES,body))
        assertEquals(maze,q.match(Catalog.TVMAZE,fallback))
    }

    @Test fun episodeFormats() {
        for(suffix in listOf(" S03E04"," - S3E4 - Episode"," 3x04"," Season 3, Episode 4"," – The Show"," [HD]"))
            assertEquals("Breaking Bad",query("Breaking Bad$suffix").title)
        assertEquals("Seinfeld",query("Seinfeld - The Clip Show").title)
        assertEquals("Spider-Man: Homecoming",query("Spider-Man: Homecoming").title)
        assertEquals("Movie - Part 1",query("Movie - Part 1","Film").title)
    }

    @Test fun noSecretsOrBlankListings(){
        for(t in listOf("https://example.org","x@x.net","No listings","a?password=sample",""))
            assertNull(posterQuery(EpgProgram(1,2,t)))
    }

    @Test fun punctuationAndAmbiguity(){
        val q=query("Law & Order: Special Victims Unit")
        assertTrue(q.endpoint(Catalog.SERIES).contains("%26"))
        assertNull(q.match(Catalog.SERIES,body))
        assertNull(query(title).match(Catalog.SERIES,body.replace("https://","http://")))
        assertNull(query(title).match(Catalog.SERIES,body.replace("images.metahub.space","example.net")))
        val remakes="""{"metas":[{"name":"The Polar Express","releaseInfo":"1990","poster":"$url/other"},{"name":"The Polar Express","releaseInfo":"2004","poster":"$url"}]}"""
        assertNull(query("The Polar Express").match(Catalog.MOVIE,remakes))
        val film=query("The Polar Express (2004)")
        assertEquals(Catalog.MOVIE,film.catalogs.first())
        assertEquals(url,film.match(Catalog.MOVIE,remakes))
        assertNull(query("The Polar Express (2005)").match(Catalog.MOVIE,remakes))
    }

    @Test fun concurrentCacheAndColdRead() = runBlocking {
        val dir=Files.createTempDirectory("art").toFile()
        try {
            val calls=AtomicInteger()
            val q=query(episode)
            val library=PosterLibrary(dir,{true}) { path,_ ->
                calls.incrementAndGet()
                delay(5)
                if(path==url) byteArrayOf(1) else body.toByteArray()
            }
            val all=List(12){async { library.resolve(q,true) }}.awaitAll()
            assertTrue(all.all { it?.isFile==true })
            assertEquals(2,calls.get())
            val cold=PosterLibrary(dir,{true}) { _,_ -> error("cache miss") }
            assertEquals(all.first(),cold.resolve(query("$title - Second"),true))
            cold.clear()
            assertNull(cold.cached(q))
        } finally { dir.deleteRecursively() }
    }

    @Test fun failedImageUsesMazeOnlyWithConsent() = runBlocking {
        val dir=Files.createTempDirectory("art").toFile()
        try {
            val requests=mutableListOf<String>()
            val library=PosterLibrary(dir,{ it.first()==42.toByte() }) { path,_ ->
                requests.add(path)
                when {
                    path==url -> byteArrayOf(1)
                    path==maze -> byteArrayOf(42)
                    path.contains("api.tvmaze.com") -> fallback.toByteArray()
                    else -> body.toByteArray()
                }
            }
            val q=query(episode)
            assertNull(library.resolve(q,false))
            assertFalse(requests.any { "tvmaze.com" in it })
            assertArrayEquals(byteArrayOf(42),library.resolve(q,true)!!.readBytes())
        } finally { dir.deleteRecursively() }
    }

    @Test fun abandonedSearchDoesNotPoisonCache() = runBlocking {
        val dir=Files.createTempDirectory("art").toFile()
        try {
            val started=CompletableDeferred<Unit>()
            val library=PosterLibrary(dir,{true}) { path,_ ->
                if(started.complete(Unit)) awaitCancellation()
                if(path==url)byteArrayOf(7) else body.toByteArray()
            }
            val q=query(episode)
            val job=launch { library.resolve(q,true) }
            withTimeout(2500){started.await()}
            job.cancelAndJoin()
            assertNull(library.cached(q))
            assertNotNull(library.resolve(q,true))
        } finally { dir.deleteRecursively() }
    }
}
