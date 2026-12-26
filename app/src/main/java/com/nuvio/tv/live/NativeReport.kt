package com.nuvio.tv.live

import java.net.URLDecoder

// Keep only counts and fixed error descriptions in the UI. No provider URLs,
// identifiers, request headers or exception messages.
internal class NativeReport {
    private val timed = hashSetOf<String>()
    private val matched = hashSetOf<String>()
    private var pages = 0
    private var videos = false
    private var error: String? = null
    @Volatile var blocked = false
        private set

    @Synchronized fun fail(message: String, stop: Boolean = false) {
        if (error == null || stop) error = message
        if (stop) blocked = true
    }
    @Synchronized fun received() { pages++ }
    @Synchronized fun record(id: String, hasVideos: Boolean, valid: Boolean, row: Stream?) {
        videos = videos || hasVideos
        if (!valid) return
        timed.add(id)
        if (row != null) matched.add(row.id)
    }
    @Synchronized fun summary(): String {
        val status = when {
            timed.isNotEmpty() -> "${timed.size} timed channels · ${matched.size} matched"
            videos -> "No usable program times"
            pages > 0 -> "No program times returned"
            error != null -> "Guide request failed"
            else -> "No daily guide requested"
        }
        return "$pages pages · $status" + (error?.let { " · $it" } ?: "")
    }
}

// Preserve literal '+' and punctuation in provider IDs. Only undo one transport
// encoding layer when exact matching fails. Never merge feeds by display name.
internal fun decodedGuideId(id: String): String {
    if ('%' !in id) return id
    return try { URLDecoder.decode(id.replace("+", "%2B"), "UTF-8") }
    catch (_: IllegalArgumentException) { id }
}

internal class NativeRows(entries: List<TvBinding>) {
    private val exact = entries.associate { it.id to it.row }
    private val decoded = entries.groupBy { decodedGuideId(it.id) }
        .mapValues { (_, group) -> group.singleOrNull()?.row }
    operator fun get(id: String) = exact[id] ?: decoded[decodedGuideId(id)]
}

internal fun penguCoverage(entries: Collection<TvBinding>, native: Map<String, Station>, now: Long): String {
    val providers = entries.groupBy { it.addon.baseUrl }.values.filter { it.first().addon.isPengu() }.flatten()
    if (providers.isEmpty()) return ""
    val current = providers.count { native[it.row.id]?.shows?.any { show -> show.contains(now) } == true }
    return "PenguPlay native guide · $current of ${providers.size} on now"
}
