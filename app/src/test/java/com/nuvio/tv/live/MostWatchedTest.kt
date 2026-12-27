package com.nuvio.tv.live

import com.nuvio.tv.livetv.player.LivePlaybackState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MostWatchedTest {
    private val rows = List(6) { i ->
        val stream = Stream("Station $i","Local","$i","$i",null,"https://example.invalid/$i")
        Channel("s$i",stream,setOf(stream.group),listOf(stream),null)
    }
    private val opts = Choices(favorites=listOf("s5","s3","s4","s2","s1"), hidden=setOf("s4"),
        order=listOf("s2","s1"), custom=mapOf("List" to listOf("s2","s3","s0")))
    private val visits = mapOf("s4" to 25, "gone" to 9, "s1" to 3, "s2" to 3, "s3" to 6)
    private val base = groups(rows,opts,listOf("s1","s3"),0)
    private fun menu(cfg: DirectoryOptions) = base.withWatchOrder(cfg,visits).associate { g ->
        g.key to g.rows.map { it.key }
    }

    @Test fun shortcutRespectsVisibilityAndManualTies() {
        val current = menu(opts.directory)
        assertEquals(listOf("s3","s2","s1"),current[MOST_WATCHED])
        assertEquals(listOf("s1","s3"),current["recent"])
        assertEquals(listOf("s2","s1","s0","s3","s5"),current["all"])
        assertTrue(opts.directory.visible(MOST_WATCHED))
        assertFalse(opts.directory.copy(mostWatched=false).visible(MOST_WATCHED))
        assertTrue(base.withWatchOrder(opts.directory,emptyMap()).single { it.key==MOST_WATCHED }.rows.isEmpty())
    }

    @Test fun automaticAndFavoritesOnlyPreserveManualPositions() {
        val manual = menu(opts.directory)
        val sorted = menu(opts.directory.copy(watchOrder=true))
        assertEquals(listOf("s3","s2","s1","s0","s5"),sorted["all"])
        assertEquals(listOf("s3","s1","s2","s0","s5"),sorted["list:Local"])
        assertEquals(listOf("s3","s2","s0"),sorted["custom:List"])
        assertEquals(listOf("s3","s2","s1","s5"),sorted["favorites"])
        assertEquals(manual["recent"],sorted["recent"])
        val only = menu(opts.directory.copy(watchFavorites=true))
        assertEquals(sorted["favorites"],only["favorites"])
        assertEquals(manual["all"],only["all"])
        assertEquals(listOf("s5","s3","s2","s1"),menu(opts.directory)["favorites"])
        assertEquals(manual,menu(opts.directory))
    }

    @Test fun tuneChangesAndReconnects() = runTest {
        val state = MutableStateFlow(LivePlaybackState())
        val log = mutableListOf<String>()
        backgroundScope.launch { state.trackVisits { log.add(it) } }
        fun play(key: String) = LivePlaybackState(channelKey=key,isPlaying=true)
        state.value = play("quick")
        advanceTimeBy(WATCH_MS - 1)
        state.value = play("a")
        advanceTimeBy(5000)
        state.value = state.value.copy(isBuffering=true)
        advanceTimeBy(20000)
        state.value = play("a")
        advanceTimeBy(WATCH_MS - 1)
        assertTrue(log.isEmpty())
        state.value = state.value.copy(videoWidth=1920)
        advanceTimeBy(2)
        assertEquals(listOf("a"),log)
        state.value = state.value.copy(isPlaying=false)
        advanceTimeBy(1000)
        state.value = play("a")
        advanceTimeBy(30000)
        assertEquals(listOf("a"),log)
        state.value = play("archive").copy(catchupTitle="Replay")
        advanceTimeBy(20000)
        state.value = play("failed").copy(error="No stream")
        advanceTimeBy(20000)
        state.value = play("b")
        advanceTimeBy(WATCH_MS+1)
        state.value = play("a")
        advanceTimeBy(WATCH_MS+1)
        assertEquals(listOf("a","b","a"),log)
    }
}
