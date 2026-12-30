package com.nuvio.tv.live

import com.nuvio.tv.livetv.model.EpgProgram
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PreviewTenTest {
    private val q=posterQuery(EpgProgram(0,50000,"Seinfeld - The Clip Show"))!!
    private val cin="""{"metas":[{"name":"Seinfeld","type":"series","poster":"https://images.metahub.space/poster/small/tt0098904/img"}]}"""
    private val maze="""[{"show":{"name":"Seinfeld","image":{"medium":"https://static.tvmaze.com/uploads/cover.jpg"}}}]"""
    private val options=ArtworkOptions(true,true,true,true,true)
    private fun load(json:String)=Json.decodeFromString<Choices>(json)
    private fun library(folder:File,requests:MutableList<String>)=PosterLibrary(folder,{it.isNotEmpty()}){ url,_ ->
        requests.add(url)
        when {
            "cinemeta" in url -> cin.toByteArray()
            "api.tvmaze" in url -> maze.toByteArray()
            else -> byteArrayOf(12)
        }
    }

    @Test fun previewNineChoicesArePreserved() {
        // Fallback posters are on by default since 1.3.3. A choice to turn one off stays.
        assertEquals("All sources",load("{}").artwork.summary)
        assertEquals("Guide only",load("""{"cinemetaArt":false,"mazeArt":false,"tmdbArt":false}""").artwork.summary)
        val old=load("""{"posterSearch":true,"automaticPosters":true,"density":2,"numbers":false}""")
        assertEquals(options.copy(tmdb=true),old.artwork)
        assertEquals(2,old.density)
        assertFalse(old.numbers)
    }

    @Test fun allSwitchCombinationsRoundTripOnEveryOldMode(){
        for(mode in listOf("{}","""{"posterSearch":true}""","""{"posterSearch":true,"automaticPosters":true}""")){
            val old=load(mode)
            for(bits in 0..31){
                val next=old.copy(guideArt=(bits and 1)>0,cinemetaArt=(bits and 2)>0,
                    mazeArt=(bits and 4)>0,preloadArt=(bits and 8)>0,cacheArt=(bits and 16)>0,tmdbArt=false)
                assertTrue(next.valid())
                val restored=load(Json.encodeToString(next))
                assertEquals(next,restored)
                assertEquals(bits and 7 != 0,restored.artwork.enabled)
                assertEquals(bits and 6 != 0,restored.artwork.external)
            }
        }
    }

    @Test fun everyRowHeightIncreases(){
        for(px in listOf(246,270,320,376,414,535,623)){
            val heights=(0..2).map { density ->
                val old=maxOf(30,px/(9-density))
                val now=maxOf(guideMinHeight(density),px/guideSlots(density))
                assertTrue(now>old)
                now
            }
            assertTrue(heights[0]<heights[1] && heights[1]<heights[2])
        }
    }

    @Test fun disabledCatalogsNeverReceiveRequests()=runBlocking {
        val folder=Files.createTempDirectory("source-check").toFile()
        try{
            val calls=mutableListOf<String>()
            val lib=library(folder,calls)
            val neither=options.copy(maze=false,cinemeta=false)
            assertNull(lib.resolve(q,neither))
            assertTrue(calls.isEmpty())
            assertTrue(lib.resolve(q,options.copy(cinemeta=false)) is File)
            assertTrue(calls.none { "cinemeta" in it })
            assertTrue(calls.any { "api.tvmaze" in it })
            calls.clear()
            assertTrue(lib.resolve(q,options.copy(maze=false)) is File)
            assertTrue(calls.none { "tvmaze" in it })
            assertTrue(calls.any { "cinemeta" in it })
            assertTrue(lib.clear())
            assertTrue(folder.listFiles().orEmpty().isEmpty())
        }finally{folder.deleteRecursively()}
    }

    @Test fun prefetchAndDiskAreIndependent()=runBlocking {
        val folder=Files.createTempDirectory("no-save").toFile()
        try {
            val calls=mutableListOf<String>()
            val lib=library(folder,calls)
            val noSave=options.copy(save=false)
            assertNull(lib.resolve(q,noSave.copy(preload=false),prefetch=true))
            assertTrue(calls.isEmpty())
            assertTrue(lib.resolve(q,noSave,prefetch=true) is ByteArray)
            assertEquals(2,calls.size)
            assertTrue(lib.resolve(q,noSave) is ByteArray)
            assertEquals(2,calls.size)
            assertTrue(folder.listFiles().orEmpty().isEmpty())
            assertTrue(lib.clear())
            assertNull(lib.cached(q,noSave))
            assertTrue(lib.resolve(q,options.copy(preload=false)) is File)
            assertNull(lib.cached(q,noSave))
        } finally {folder.deleteRecursively()}
    }
}
