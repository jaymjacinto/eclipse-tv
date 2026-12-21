package com.nuvio.tv.ui.screens.collection

fun main() {
    val full = CollectionArt(" cover ", "hero", "group", "logo")
    check(full.cards == listOf("cover", "hero", "group"))
    check(full.ambient == listOf("hero", "cover", "group"))
    check(full.overlay("cover") == null)
    check(full.overlay("hero") == "logo")
    check(full.overlay("group") == "logo")
    check(full.overlay(null) == "logo")
    val sparse = CollectionArt(null, "  ", "group", " logo ")
    check(sparse.cards == listOf("group"))
    check(sparse.overlay("group") == "logo")
    check(CollectionArt("cover", null, "group", null).ambient == listOf("cover", "group"))
    check(CollectionArt("a", " a ", "a", null).cards == listOf("a"))
    check(CollectionArt(" ",null,null,null).cards.isEmpty())
    check(CollectionArt(null,null,null,"logo").overlay(null) == "logo")
    for (enabled in listOf(true, false)) for (focused in listOf(true, false)) for (preview in listOf(true, false)) {
        val url = "https://media.example/asset?variant=motion"
        val expected = if (enabled && focused && !preview) url else null
        check(focusArtwork(" $url ", enabled, focused, preview) == expected)
        for (bad in listOf(null,"","  ")) check(focusArtwork(bad, enabled, focused, preview) == null)
    }
    check(focusArtwork("loop.gif", true, true, preview = false) == "loop.gif")
    check(focusArtwork("loop.gif", true, false, preview = false) == null)
    check(focusArtwork("loop.gif", true, true, preview = false) == "loop.gif")
    println("Passed cover, backdrop, logo, fallback and animation checks")
}
