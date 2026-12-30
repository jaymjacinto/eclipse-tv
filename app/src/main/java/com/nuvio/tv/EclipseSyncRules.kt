package com.nuvio.tv

import java.security.MessageDigest

internal enum class SyncPart(val title: String) {
    COLORS("Colors & backgrounds"), HOME("Home cards"), COLLECTIONS("Collections"), MOTION("Navigation & motion")
}
internal enum class SyncAction { MERGE, RESTORE, UPLOAD }
internal typealias StyleValues = Map<String,String>

// A row is measured repeatedly while scrolling. Cache only digests of recently used IDs.
private val rowIds = object : LinkedHashMap<String, String>(128, .75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String,String>?) = size > 256
}
internal fun styleId(raw: String): String = synchronized(rowIds) {
    rowIds.getOrPut(raw) { digestStyleId(raw) }
}
private fun digestStyleId(raw: String): String {
    val hex = "0123456789abcdef"
    return buildString {
        for (b in MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())) {
            append(hex[(b.toInt() and 255) shr 4])
            append(hex[b.toInt() and 15])
        }
    }
}

internal object StyleRules {
    val limits = mapOf("collection_scale" to 2, "collection_banner" to 2, "art_style" to 4, "art_banner" to 5, "art_poster" to 5,
        "nav_style" to 3, "nav_opacity" to 100, "accent" to 5, "gradient_profiles" to 8, "gradient_collections" to 8,
        "gradient_profiles_tint" to 7, "gradient_collections_tint" to 7,
        "view_palette" to 1, "view_idle" to 3, "view_veil" to 3, "view_hide" to 1,
        "view_speed" to 2, "view_shade" to 3, "view_corners" to 3, "view_sort" to 1)
    val flags = setOf("ambient","introMotion","introChime","cinema")
    private val scoped = Regex("(format|size|home|shape)_[0-9a-f]{64}")
    private val homeKeys = setOf("@films","@shows","@resume")
    private val formats = setOf("AUTO","BANNER","POSTER")
    private val sizes = setOf("SMALL","STANDARD","LARGE")
    private val shapes = setOf("0","1","2")
    private val homeSizes = setOf("Compact","Standard","Large","Cinematic","Extra")
    fun part(k: String): SyncPart? = when {
        k == "accent" || k == "view_palette" || k.startsWith("gradient_") -> SyncPart.COLORS
        k == "collection_banner" || k == "collection_scale" || k == "layout" || k.startsWith("format_") || k.startsWith("size_") || k == "view_sort" -> SyncPart.COLLECTIONS
        k.startsWith("art_") || k in homeKeys || k.startsWith("home_") || k.startsWith("shape_") || k == "cinema" -> SyncPart.HOME
        k in limits || k in flags -> SyncPart.MOTION
        else -> null
    }
    fun valid(k: String, v: String): Boolean {
        if (v.length > 16 || k.length > 72) return false
        if (k in limits) return v.toIntOrNull()?.let { it in 0..limits.getValue(k) } == true
        if (k in flags) return v == "true" || v == "false"
        if (k == "layout") return v in formats || v == "CUSTOM"
        if (k !in homeKeys && !scoped.matches(k)) return false
        return when {
            k.startsWith("format_") -> v in formats
            k.startsWith("size_") -> v in sizes
            k.startsWith("shape_") -> v in shapes
            else -> v in homeSizes
        }
    }

    data class SyncPlan(
        val accepted: Map<SyncPart,StyleValues>,
        val cloud: Map<SyncPart,StyleValues>,
        val baseline: Map<SyncPart,StyleValues>
    )

    fun needsLegacy(selected: List<SyncPart>, base: Map<SyncPart,StyleValues>,
                    current: Map<SyncPart,StyleValues>, action: SyncAction) =
        action != SyncAction.UPLOAD && selected.any { it !in current && it !in base }

    /**
     * A new profile can take a deleted one's id. A cloud group that still equals the deleted profile's
     * baseline is its leftover, so the new profile's values replace it. Any other baseline is dropped:
     * then the cloud copy was made for the new profile, or there is none yet.
     */
    fun leftOver(base: Map<SyncPart,StyleValues>, current: Map<SyncPart,StyleValues>) =
        base.filter { (group,values) -> current[group] == values }

    fun plan(selected: List<SyncPart>, base: Map<SyncPart,StyleValues>, local: StyleValues,
             current: Map<SyncPart,StyleValues>, legacy: Map<SyncPart,StyleValues>,
             action: SyncAction, importedBefore: Set<SyncPart> = emptySet(),
             localNewer: Boolean = false): SyncPlan {
        val accepted = mutableMapOf<SyncPart,StyleValues>()
        val updated = current.toMutableMap()
        val baseline = base.toMutableMap()
        for (group in selected) {
            // An imported group has no remote baseline in the new namespace until
            // its first upload. During a merge retain changes made since the import.
            val imported = group !in current && group !in base && group in legacy
            val source = if (imported && (action == SyncAction.RESTORE || group !in importedBefore))
                legacy[group] else current[group]
            if (action == SyncAction.RESTORE && source == null) continue
            val values = local.filterKeys { part(it) == group }
            val result = reconcile(base[group],values,source,action,localNewer)
            accepted[group] = result
            if (action != SyncAction.RESTORE) updated[group] = result
            if (group in updated) baseline[group] = result
        }
        return SyncPlan(accepted,updated,baseline)
    }

    /**
     * A missing baseline means a new TV. Prefer the existing cloud snapshot in that case.
     * When both devices changed the same setting, the later change wins. Never stop here: one
     * undecided setting would keep every category from syncing until someone chose by hand.
     */
    fun reconcile(base: StyleValues?, local: StyleValues, cloud: StyleValues?, action: SyncAction,
                  localNewer: Boolean = false): StyleValues {
        if (action == SyncAction.RESTORE) return requireNotNull(cloud)
        if (action == SyncAction.UPLOAD) return local
        if (cloud == null) return local
        if (base == null) return cloud
        return buildMap {
            for (key in base.keys + local.keys + cloud.keys) {
                val value = when {
                    local[key] == cloud[key] -> local[key]
                    local[key] == base[key] -> cloud[key]
                    cloud[key] == base[key] -> local[key]
                    localNewer -> local[key]
                    else -> cloud[key]
                }
                if (value != null) put(key,value)
            }
        }
    }
}

/** False when either time is unknown, so the copy the other devices already share is kept. */
internal fun editedAfter(edited: Long, cloud: String?): Boolean = edited > 0 && cloud != null &&
    runCatching { edited > java.time.OffsetDateTime.parse(cloud).toInstant().toEpochMilli() }.getOrDefault(false)

internal typealias StyleGroups = Map<SyncPart,StyleValues>

internal fun StyleValues.group(part: SyncPart) = filterKeys { StyleRules.part(it) == part }

internal fun StyleValues.differences(other: StyleValues) =
    (keys + other.keys).count { this[it] != other[it] }

// Source labels are advisory only. A matching revision is required even when two
// different saves contain the same values. No hardware or account IDs are sent.
internal data class StyleCopy(
    val current: StyleGroups,
    val time: String?,
    val legacy: StyleGroups = emptyMap(),
    val legacyTime: String? = null,
    val sender: String? = null
) {
    val available = legacy + current
    val stamp = time?.let { stampOf(it, current) }
    val code = stamp?.take(6)?.uppercase()
        ?: legacyTime?.let { stampOf(it, legacy).take(6).uppercase() }

    private fun stampOf(time: String, values: StyleGroups) = digestStyleId(buildString {
        append(time)
        SyncPart.entries.forEach { part ->
            values[part]?.let { data ->
                append('|').append(part.name)
                data.toSortedMap().forEach { (k, v) -> append('|').append(k).append('=').append(v) }
            }
        }
    })
}

internal data class SyncReview(
    val copy: StyleCopy,
    val local: StyleValues,
    val selected: List<SyncPart>
) {
    fun stillCurrent(fresh: StyleCopy, now: StyleValues, parts: List<SyncPart>): Boolean =
        selected == parts && local == now && copy.copy(sender = null) == fresh.copy(sender = null)
}

internal fun syncSummary(action: SyncAction, selected: List<SyncPart>, accepted: StyleGroups,
                         local: StyleValues, current: StyleGroups): String {
    val skipped = selected.filterNot { it in accepted }
    val changes = accepted.entries.sumOf { (part, data) -> local.group(part).differences(data) }
    val saved = accepted.count { (part, data) -> data != current[part] }
    val status = when {
        accepted.isEmpty() -> "No backup for these categories. Save on the other TV first."
        action == SyncAction.UPLOAD && saved > 0 -> "Saved and verified ${accepted.size} categories in the cloud."
        action == SyncAction.MERGE && saved > 0 -> "Verified ${accepted.size} categories. Updated $changes settings on this TV."
        changes > 0 -> "Applied and verified $changes " + (if (changes == 1) "setting." else "settings.")
        else -> "Already matched. No changes needed."
    }
    return if (skipped.isEmpty() || accepted.isEmpty()) status
        else "$status No backup for " + skipped.joinToString { it.title } + "."
}
