package com.nuvio.tv.core.profile

internal data class StartupChoice(
    val activeId: Int,
    val ids: List<Int>,
    val selectedBefore: Boolean,
    val remember: Boolean,
    val skipSingle: Boolean
) {
    fun eligible() = activeId in ids && ((skipSingle && ids.size == 1) || (remember && selectedBefore))

    // An absent entry, incomplete response or failed request never authorizes automatic entry.
    fun permits(locks: Map<Int, Boolean>?) = eligible() && locks?.get(activeId) == false &&
        (remember && selectedBefore || locks.keys == ids.toSet())
}
