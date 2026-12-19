package com.nuvio.tv.ui.screens.home

internal fun artworkCandidates(vararg urls: String?): List<String> =
    urls.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }.distinct()

internal fun heroArtwork(primary: String?, frozen: String?, backdrop: String?, image: String?, poster: String?) =
    artworkCandidates(primary, frozen, backdrop, image, poster)
        .filterNot { it.startsWith("placeholder:") }
