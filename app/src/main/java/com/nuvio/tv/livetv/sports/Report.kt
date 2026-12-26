// Eclipse TV Sports port, 2026-12-24. See SPORTS-HUB.md for attribution and modifications.
package com.nuvio.tv.livetv.model
internal object LiveTvLoadReport {
    private val history=ArrayDeque<String>()
    @Synchronized fun add(text:String) { if(history.size>=64) history.removeFirst();history.add(text.take(256)) }
}
