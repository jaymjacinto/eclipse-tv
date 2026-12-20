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

// A local default exists even before Nuvio has any profile rows. Only accept this
// case after both authenticated reads confirm no rows and no saved PIN is known.
internal fun StartupChoice.permitsDefault(
    locks: Map<Int, Boolean>?,
    remoteProfiles: Map<Int, Boolean>?,
    knownPin: Boolean
): Boolean = skipSingle && activeId == 1 && ids == listOf(1) &&
    locks?.isEmpty() == true && remoteProfiles?.isEmpty() == true && !knownPin
