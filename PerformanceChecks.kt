package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.ui.screens.collection.coverWidth
import com.nuvio.tv.updater.VersionUtils

fun main() {
    check(heroArtwork("  ", "placeholder://empty", "a", "a", " b ") == listOf("a","b"))
    check(heroArtwork(null,null,null,null,null).isEmpty())
    check(heroArtwork("a","b","c","d","e") == listOf("a","b","c","d","e"))
    check(heroSettleMs(0,1) == 145L)
    check(heroSettleMs(100,100) == 260L)
    check(heroSettleMs(100,279) == 260L)
    check(heroSettleMs(100,280) == 145L)
    check(heroSettleMs(100,90) == 145L)
    check(artworkKey("url",120,180) == "url_120x180_v0")
    check(artworkKey("url",120,180,1) == "url_120x180_v1")
    check(nextArtworkIndex(-1,-1,0,10) == null)
    check(nextArtworkIndex(2,5,1,10) == 6)
    check(nextArtworkIndex(2,5,3,10) == 1)
    check(nextArtworkIndex(0,3,1,10) == null)
    check(nextArtworkIndex(5,9,4,10) == null)
    check(nextArtworkIndex(0,0,0,0) == null)
    for (w in 1..4096) {
        val target = coverWidth(w)
        check(target in 160..440)
        check(target >= minOf(w,440))
        check(target * 3 / 2 <= 660)
        check(target >= coverWidth(w-1))
    }
    check(VersionUtils.isRemoteNewer("1.1.2-rc.2","1.1.2-rc.1"))
    println("Passed RC2 focus timing, prefetch bounds, cache keys, cover sizes and upgrade ordering")
}
