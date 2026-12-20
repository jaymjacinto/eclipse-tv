package com.nuvio.tv.ui.screens.home

internal fun artworkCandidates(vararg urls: String?): List<String> =
    urls.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }.filterNot { it.startsWith("placeholder:") }.distinct()

// Only the dedicated background field is eligible. Older progress rows sometimes
// persisted a poster or episode still in the backdrop slot.
internal fun originalBackdrop(background: String?, vararg cardOnly: String?): String? =
    background?.trim()?.takeUnless { url ->
        url.isEmpty() || url.startsWith("placeholder:") || cardOnly.any { it?.trim() == url }
    }

internal fun selectedBackdrop(original: String?, enriched: String?, sameTitle: Boolean): String? =
    originalBackdrop(original) ?: if (sameTitle) originalBackdrop(enriched) else null

internal fun cardCandidates(compact: Boolean, episodes: Boolean, aired: Boolean, thumbnail: String?,
                            landscape: String?, backdrop: String?, poster: String?, original: String?): List<String> {
    val still = thumbnail.takeIf { episodes }
    return when {
        compact -> artworkCandidates(still, poster, backdrop, original)
        !aired -> artworkCandidates(landscape, backdrop, poster, original, still)
        else -> artworkCandidates(still, landscape, backdrop, poster, original)
    }
}

internal fun backdropCacheKey(url: String, width: Int, height: Int) =
    "eclipse:home:backdrop:${width}x${height}:$url"
