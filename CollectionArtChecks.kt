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
    for (enabled in listOf(true, false)) for (focused in listOf(true, false)) for (lite in listOf(true, false)) {
        check(focusArtwork(" gif ",enabled,focused,lite) == if (enabled && focused && !lite) "gif" else null)
    }
    check(focusArtwork(" ",true,true,false) == null)
    println("Passed cover, backdrop, logo, fallback and animation checks")
}
