package com.nuvio.tv.live

import com.nuvio.tv.ui.screens.collection.*
import com.nuvio.tv.updater.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Executors

class BetaThreeTest {
    private fun src(i: Int) = Source("List $i","https://example.org/$i.m3u")
    @Test fun sendReviewEditAndSave() {
        val original = listOf(src(0))
        val batch = PhoneBatch(original)
        val guide = src(3).copy(onlyGuide = true)
        val xtream = src(2).copy(user="example", password="sample")
        listOf(src(1),xtream,guide).forEach { assertTrue(batch.offer(it).startsWith("Sent")) }
        assertFalse(batch.offer(guide).startsWith("Sent"))
        assertFalse(batch.offer(src(0)).startsWith("Sent"))
        assertFalse(batch.revise(src(1),xtream))
        assertTrue(batch.revise(src(1),src(5)))
        assertTrue(batch.revise(xtream,null))
        assertEquals(listOf(src(5),guide),batch.pending.value)
        assertTrue(batch.beginSave(batch.pending.value))
        assertFalse(batch.beginSave(batch.pending.value))
        assertFalse(batch.offer(src(6)).startsWith("Sent"))
        assertFalse(batch.revise(guide,null))
        batch.retry()
        assertTrue(batch.beginSave(batch.pending.value))
    }
    @Test fun cannotSaveUnreviewedAddition() {
        val batch=PhoneBatch(emptyList())
        assertFalse(batch.beginSave(emptyList()))
        batch.offer(src(1))
        val reviewed=batch.pending.value
        batch.offer(src(2))
        assertFalse(batch.beginSave(reviewed))
        batch.stopReceiving()
        assertFalse(batch.offer(src(3)).startsWith("Sent"))
        assertTrue(batch.beginSave(listOf(src(1),src(2))))
    }
    @Test fun simultaneousSubmissionsAreBoundedAndDeduplicated() {
        val batch=PhoneBatch((0..92).map(::src))
        val pool=Executors.newFixedThreadPool(4)
        try {
            val sent=(1..60).map { n -> pool.submit<Boolean> { batch.offer(src(100+n%6)).startsWith("Sent") } }
            assertEquals(3,sent.count {it.get()})
            assertEquals(3,batch.pending.value.distinct().size)
        } finally {pool.shutdownNow()}
    }
    @Test fun invalidEntriesNeverReachSave() {
        val batch=PhoneBatch(emptyList())
        assertFalse(batch.offer(src(1).copy(address="ftp://example.org/list")).startsWith("Sent"))
        assertFalse(batch.offer(src(2).copy(user="name")).startsWith("Sent"))
        assertTrue(batch.pending.value.isEmpty())
    }
    @Test fun transitionsFollowDirectionAndHandleReplacedGroups() {
        assertEquals(-1,groupTravel(3,2))
        assertEquals(1,groupTravel(1,2))
        assertEquals(0,groupTravel(-1,2))
        assertEquals(0,groupTravel(2,2))
        for (size in 1..32) for (pos in -50..50) {
            val center=rowPosition(pos,size)
            val slot=carouselIndex(center,size)
            assertTrue(slot in 0 until size)
            assertTrue(center in carouselSlots(center,size))
            assertEquals(0f,slotOffset(center,center.toFloat(),List(size){100f+it},10f),.001f)
        }
    }
    @Test fun betaOnlyUpgrade() {
        val version="1.3.1-beta.3"
        assertTrue(VersionUtils.isRemoteNewer(version,"1.3.1-beta.2"))
        assertTrue(VersionUtils.isRemoteNewer("1.3.1",version))
        assertTrue(validRelease(version,1159,160_000_000,"a".repeat(64),UpdateChannel.BETA))
        assertFalse(validRelease(version,1159,160_000_000,"a".repeat(64),UpdateChannel.STABLE))
    }
}
