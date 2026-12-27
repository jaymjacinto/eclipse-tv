package com.nuvio.tv.livetv.player

import org.junit.Assert.*
import org.junit.Test

class AddonPlaybackPolicyTest {
    @Test fun fullscreenKeepsPendingOrPreparedTuneButAllowsManualRetry() {
        for (phase in 0..3) {
            fun keep(same: Boolean, failed: Boolean) = AddonPlaybackPolicy.keepTune(
                same, failed, phase == 0, phase == 1, phase == 2, phase == 3)
            assertTrue(keep(true,false))
            assertFalse(keep(false,false))
            assertFalse(keep(true,true))
        }
        assertFalse(AddonPlaybackPolicy.keepTune(true,false,false,false,false,false))
    }

    @Test fun shortStartNeverReducesTheRecoveryBufferOrRawHeadStart() {
        assertTrue(AddonPlaybackPolicy.fastStart(true,false,850_000))
        assertFalse(AddonPlaybackPolicy.fastStart(true,false,849_999))
        assertFalse(AddonPlaybackPolicy.fastStart(false,false,1_200_000))
        assertFalse(AddonPlaybackPolicy.fastStart(true,true,3_500_000))
    }

    @Test fun aBufferThatGrowsIsNotThrownAwayWhenTheOldTimerExpires() {
        val watch = AddonBufferWatch(0,0,backup=true,repeated=true)
        for (second in 1..6) assertFalse(watch.stalled(second*1000L,second*800L))
        assertFalse(watch.stalled(9_999,4_800))
        assertTrue(watch.stalled(10_000,4_800))
    }

    @Test fun deadBackupAndSingleSourceHaveDifferentDeadlines() {
        val multi = AddonBufferWatch(10,0,true,false)
        val single = AddonBufferWatch(10,0,false,true)
        assertFalse(multi.stalled(8_009,0))
        assertTrue(multi.stalled(8_010,0))
        assertFalse(single.stalled(8_010,0))
        assertTrue(single.stalled(14_010,0))
        val stuck = AddonBufferWatch(0,0,false,false)
        for (n in 1..24) assertFalse(stuck.stalled(n*1000L,n*201L))
        assertTrue(stuck.stalled(25_000,6_000))
    }

    @Test fun downgradeUsesTheNextPlayableRateAndRespectsConstraints() {
        val rates = listOf(-1,0,700,1300,3000,5000,7000)
        assertEquals(3000,AddonPlaybackPolicy.lowerRate(5000,7000,0,rates))
        assertEquals(1300,AddonPlaybackPolicy.lowerRate(5000,3000,0,rates))
        assertNull(AddonPlaybackPolicy.lowerRate(3000,5000,2500,rates))
        assertNull(AddonPlaybackPolicy.lowerRate(5000,7000,0,listOf(5000)))
        assertNull(AddonPlaybackPolicy.lowerRate(-1,7000,0,rates))
    }

    @Test fun onlyFirstReadyBackupGetsFasterRetry() {
        assertEquals(180L,AddonPlaybackPolicy.retryWait(1,true,750L))
        assertEquals(750L,AddonPlaybackPolicy.retryWait(1,false,750L))
        assertEquals(2000L,AddonPlaybackPolicy.retryWait(2,true,2000L))
    }
}
