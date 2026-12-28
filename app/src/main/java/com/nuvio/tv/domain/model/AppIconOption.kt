package com.nuvio.tv.domain.model

enum class AppIconOption(val key: String) {
    ORIGINAL("original"),
    ARCTIC_BLUE("arctic_blue"),
    EMERALD("emerald"),
    ROSE_GOLD("rose_gold"),
    COPPER("copper"),
    GRAPHITE("graphite");

    companion object {
        /** The icon the manifest enables until someone picks one. */
        val DEFAULT = GRAPHITE
    }
}
