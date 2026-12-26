package com.nuvio.tv.live

import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.ContentType
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class VisibleGuideTest {
    private val addon=Addon(id="test",name="TV",version="1",description=null,logo=null,
        baseUrl="https://example.invalid/",catalogs=emptyList(),types=listOf(ContentType.TV),resources=emptyList())
    private val entries=(1..6).map { i ->
        TvBinding(addon,"tv","$i",Stream("TV $i","Test","","addon-$i",null,ADDON_REF+i))
    }
    private fun reply(binding:TvBinding,from:Long=1,to:Long=100) =
        AddonGuide.Lookup(Station(binding.row.id,binding.row.name,null,listOf(Show(from,to,"News"))))

    @Test fun movingFocusKeepsCompletedPairsAndAllowsImmediateRetryOfUnfinishedOnes()=runBlocking {
        val completed=linkedMapOf<TvBinding,AddonGuide.Lookup>()
        val waiting=CompletableDeferred<Unit>()
        val first=launch {
            scanVisibleGuide(entries,{true},{ binding ->
                if(binding.id.toInt()>4) {
                    waiting.complete(Unit)
                    awaitCancellation()
                }
                reply(binding)
            },{ completed.putAll(it) })
        }
        withTimeout(5000) { waiting.await() }
        first.cancelAndJoin()
        assertEquals(entries.take(4).toSet(),completed.keys)
        val retry=entries.filterNot { it in completed }
        assertEquals(listOf("5","6"),retry.map { it.id })
        scanVisibleGuide(retry,{true},{reply(it)},{ completed.putAll(it) })
        assertEquals(6,completed.size)
        assertTrue(completed.values.all { it.station!=null })
    }

    @Test fun replacementCatalogRejectsOldPendingResults()=runBlocking {
        var current=true
        val committed=mutableListOf<TvBinding>()
        val waiting=CompletableDeferred<Unit>()
        val job=launch {
            scanVisibleGuide(entries,{current},{ binding ->
                if(binding.id.toInt()>4) {
                    waiting.complete(Unit)
                    awaitCancellation()
                }
                reply(binding)
            },{ committed.addAll(it.keys) })
        }
        withTimeout(5000) { waiting.await() }
        current=false
        job.cancelAndJoin()
        assertEquals(entries.take(2).toSet(),committed.toSet())
    }

    @Test fun rateLimitStopsTheNextPairButPreservesItsNeighbor()=runBlocking {
        val replies=mutableMapOf<TvBinding,AddonGuide.Lookup>()
        scanVisibleGuide(entries,{true},{ binding ->
            if(binding.id=="1")AddonGuide.Lookup(status="Guide HTTP 429",rateLimited=true)
            else reply(binding)
        },{ replies.putAll(it) })
        assertEquals(entries.take(2).toSet(),replies.keys)
        assertTrue(replies.getValue(entries.first()).rateLimited)
        assertNotNull(replies.getValue(entries[1]).station)
    }

    @Test fun distinguishesLiveUpcomingExpiredAndMissingWithoutCountingOtherPlaylists() {
        val stream=entries.first().row
        val current=reply(entries[0])
        val later=reply(entries[1],55,120)
        val old=reply(entries[2],5,50)
        assertEquals("Current program received",current.describe(50))
        assertEquals("Upcoming programs only",later.describe(50))
        assertEquals("Past programs only",old.describe(50))
        assertEquals("Guide timed out",AddonGuide.Lookup(status="Guide timed out").describe(50))
        val rows=listOf(current.station,later.station,old.station,null).mapIndexed { i,s ->
            val row=entries[i].row
            Channel(row.id,row,setOf("Test"),listOf(row),s)
        }
        val playlist=rows[0].copy(main=stream.copy(url="https://example.invalid/iptv"))
        val text=guideCoverage(rows+playlist,50)
        assertTrue(text.contains("1 of 4"))
        assertTrue(text.contains("Later only · 1"))
        assertTrue(text.contains("No current or upcoming listing · 2"))
        assertTrue(guideCoverage(listOf(playlist),50).isEmpty())
    }
}
