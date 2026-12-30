package com.nuvio.tv.livetv.player

/** A READY callback can be followed by a drop a few frames later. Only a sustained
 * period of playback renews the budget. Keep this policy independent of Android. */
/** The provider's answers for too many viewers on one login. It can need a while to notice that one left. */
internal val connectionLimitCodes = setOf(429, 456, 458, 509)

internal class LiveRecovery {
    var attempts=0
        private set
    private var lastStall:Long?=null
    private var stalls=0
    fun reset() { attempts=0; lastStall=null; stalls=0 }
    fun next():Int { stalls=0; return ++attempts }
    fun stalled(now:Long):Boolean {
        val previous=lastStall
        stalls=if(previous!=null && now-previous in 0L..25_000L)stalls+1 else 1
        lastStall=now
        return stalls>=3 && attempts<3
    }
    fun delayMs(attempt:Int,busy:Boolean=false)=if(busy) when(attempt){1->4_000L;2->8_000L;else->15_000L}
        else when(attempt){1->750L;2->2000L;else->4500L}
}
