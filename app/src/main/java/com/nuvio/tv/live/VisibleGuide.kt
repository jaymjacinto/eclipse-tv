package com.nuvio.tv.live

import kotlinx.coroutines.*

// Caller owns the store on Main. Record each reply there, independently of
// its partner. Moving focus cancels outstanding work, never a completed reply.
internal suspend fun scanVisibleGuide(
    entries:List<TvBinding>,
    active:()->Boolean,
    fetch:suspend (TvBinding)->AddonGuide.Lookup,
    commit:(Map<TvBinding,AddonGuide.Lookup>)->Unit
) {
    val ready=linkedMapOf<TvBinding,AddonGuide.Lookup>()
    fun flush() {
        if(ready.isNotEmpty() && active())commit(ready.toMap())
        ready.clear()
    }
    try {
        for((index,pair) in entries.chunked(2).withIndex()) {
            if(!active())break
            coroutineScope {
                for(binding in pair) launch {
                    val reply=withContext(Dispatchers.IO) { fetch(binding) }
                    ready[binding]=reply
                }
            }
            val limited=ready.values.any { it.rateLimited }
            if(index==0)flush()
            if(limited)break
        }
    } finally {
        // Synchronous and guarded by the original account/catalog identity.
        // Only committed results should start a per-channel retry cooldown.
        flush()
    }
}

internal fun guideCoverage(rows:List<Channel>,now:Long):String {
    var current=0
    var future=0
    var total=0
    for(channel in rows) {
        if(!channel.main.url.startsWith(ADDON_REF))continue
        total++
        if(channel.at(now)!=null)current++
        else if(channel.shows.lastOrNull()?.start?.let { it>now }==true)future++
    }
    if(total==0)return ""
    return "On now · $current of $total add-on channels have listings\n"+
        "Later only · $future     No current or upcoming listing · ${total-current-future}"
}

internal fun AddonGuide.Lookup.describe(now:Long):String {
    val programs=station?.shows ?: return status
    return when {
        programs.any { it.contains(now) } -> "Current program received"
        programs.any { it.start>now } -> "Upcoming programs only"
        else -> "Past programs only"
    }
}
