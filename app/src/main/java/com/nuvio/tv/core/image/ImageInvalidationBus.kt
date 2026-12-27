package com.nuvio.tv.core.image

import androidx.compose.runtime.MutableIntState

/** Only visible and prefetched copies of the changed artwork need a new Coil key. */
object ImageInvalidationBus {
    private val observers = HashMap<String, MutableSet<MutableIntState>>()

    @Synchronized
    internal fun subscribe(url: String, version: MutableIntState) {
        observers.getOrPut(url) { mutableSetOf() }.add(version)
    }

    @Synchronized
    internal fun unsubscribe(url: String, version: MutableIntState) {
        val bucket = observers[url] ?: return
        bucket.remove(version)
        if (bucket.isEmpty()) observers.remove(url)
    }

    @Synchronized
    fun notifyInvalidated(url: String) {
        observers[url]?.forEach { it.intValue++ }
    }
}
