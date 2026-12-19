package com.nuvio.tv.ui.screens.home

fun main() {
    check(artworkCandidates(null, " ", "poster") == listOf("poster"))
    check(artworkCandidates(" wide ", "wide", "poster") == listOf("wide","poster"))
    check(artworkCandidates(null, null, null).isEmpty())
    check(artworkCandidates("hero", "banner", "poster") == listOf("hero","banner","poster"))
    check(eclipseWideRow(true, "movie"))
    check(eclipseWideRow(true, null))
    for (type in listOf("series", "Series", "TV", "show", "tvshow")) check(!eclipseWideRow(true, type))
    for (type in listOf("movie", "series", null)) check(!eclipseWideRow(false, type))
    check(eclipseBackdrop(0, true) == EclipseBackdrop.LITE)
    check(eclipseBackdrop(0, false) == EclipseBackdrop.BALANCED)
    for (low in listOf(true, false)) {
        check(eclipseBackdrop(1, low).fadeMs == 0)
        check(eclipseBackdrop(2, low).height == 1080)
        check(eclipseBackdrop(3, low).width == (if (low) 1920 else 3840))
    }
    val defaults = emptyMap<String,CinemaSize>()
    check(defaults.sizeFor("row:popular",FILMS).factor == 1.35f)
    check(defaults.sizeFor("row:series",SHOWS).factor == 1.2f)
    check(defaults.sizeFor(RESUME,RESUME).factor == 1.2f)
    val custom = mapOf("row:popular" to CinemaSize.Extra, FILMS to CinemaSize.Standard)
    check(custom.sizeFor("row:popular",FILMS).factor == 1.5f)
    check(custom.sizeFor("row:featured",FILMS).factor == 1f)
    check(custom.sizeFor("row:series",SHOWS).factor == 1.2f)
    check((custom - "row:popular").sizeFor("row:popular",FILMS) == CinemaSize.Standard)
    check(CinemaSize.entries.map { it.factor } == listOf(.85f,1f,1.2f,1.35f,1.5f))
    println("30 Eclipse checks passed")
}
