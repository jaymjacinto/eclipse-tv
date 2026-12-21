package com.nuvio.tv.ui.screens.collection

import com.nuvio.tv.ui.screens.home.artworkCandidates

// Keep card and ambient art independent. A collection-wide backdrop is a last resort.
internal class CollectionArt(coverUrl: String?, heroUrl: String?, groupUrl: String?, logoUrl: String?) {
    val cover = artworkCandidates(coverUrl).firstOrNull()
    val logo = artworkCandidates(logoUrl).firstOrNull()
    val cards = artworkCandidates(cover, heroUrl, groupUrl)
    val ambient = artworkCandidates(heroUrl, cover, groupUrl)
    fun overlay(image: String?) = logo?.takeUnless { it == image || (image != null && image == cover) || it in cards }
}

// Eligibility is per folder. Row names, artwork layers and device tier must
// never veto a GIF that the user enabled in Xperience.
internal fun focusArtwork(url: String?, enabled: Boolean, focused: Boolean, preview: Boolean): String? {
    if (!enabled || !focused || preview) return null
    return url?.trim()?.takeIf { it.isNotEmpty() }
}
