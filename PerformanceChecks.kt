package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.core.logging.*
import com.nuvio.tv.ui.components.remainingTimeMs
import com.nuvio.tv.ui.screens.collection.coverWidth
import com.nuvio.tv.updater.VersionUtils

fun main() {
    check(selectedBackdrop("original", "enriched", true) == "original")
    check(selectedBackdrop(null, "real-background", true) == "real-background")
    check(selectedBackdrop(null, "unrelated", false) == null)
    check(selectedBackdrop("placeholder://empty", null, true) == null)
    check(originalBackdrop("  ", "poster", "thumbnail") == null)
    check(originalBackdrop("thumbnail", "poster", "thumbnail") == null)
    check(originalBackdrop("poster","poster") == null)
    check(originalBackdrop(" backdrop ", "poster", "thumbnail") == "backdrop")
    check(backdropCacheKey("film",1280,720) != artworkKey("film",1280,720))
    check(backdropCacheKey("film",1280,720) != backdropCacheKey("other",1280,720))
    check(backdropCacheKey("film",1280,720) != backdropCacheKey("film",1920,1080))
    check(cardCandidates(false, true, true, "ep", "wide", "wide", "poster", "raw") == listOf("ep","wide","poster","raw"))
    check(cardCandidates(false, false, true, "spoiler", " ", "movie", "poster", "poster") == listOf("movie","poster"))
    check(cardCandidates(true, false, true, "spoiler", "wide", "bg", "poster", null) == listOf("poster","bg"))
    check(cardCandidates(false, true, false, "ep", null, "bg", "poster", null) == listOf("bg","poster","ep"))
    check(cardCandidates(false, true, true, null, "placeholder://missing", null, null, "original") == listOf("original"))

    check(artworkCandidates("placeholder://empty", " ", null).isEmpty())
    check(remainingTimeMs(120000, 30000, 95f) == 90000L)
    check(remainingTimeMs(120000, 0, 25f) == 90000L)
    check(remainingTimeMs(120000, 200000, null) == 0L)
    check(remainingTimeMs(0, 0, 99f) == null)
    check(remainingTimeMs(30000, 0, Float.NaN) == 30000L)
    val secret = "private-test-value"
    check(listOf(secret.rawForLog(), secret.urlForLog(), secret.bodySnippetForLog(),
        Exception(secret, Exception(secret)).diagnosticSummary()).none { secret in it })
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
