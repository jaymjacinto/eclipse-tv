package com.nuvio.tv

import java.security.MessageDigest

internal enum class SyncPart(val title: String) {
    COLORS("Colors & backgrounds"), HOME("Home cards"), COLLECTIONS("Collections"), MOTION("Navigation & motion")
}
internal enum class SyncAction { MERGE, RESTORE, UPLOAD }
internal typealias StyleValues = Map<String,String>
internal class StyleConflict : Exception()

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
    val limits = mapOf("accent" to 4, "gradient_profiles" to 4, "gradient_collections" to 4,
        "view_palette" to 1, "view_idle" to 3, "view_veil" to 3, "view_hide" to 1,
        "view_speed" to 2, "view_shade" to 3, "view_corners" to 3, "view_sort" to 1)
    val flags = setOf("ambient","introMotion","introChime","cinema")
    private val scoped = Regex("(format|size|home|shape)_[0-9a-f]{64}")
    private val homeKeys = setOf("@films","@shows","@resume")
    private val formats = setOf("AUTO","BANNER","POSTER")
    fun part(k: String): SyncPart? = when {
        k == "accent" || k == "view_palette" || k.startsWith("gradient_") -> SyncPart.COLORS
        k == "layout" || k.startsWith("format_") || k.startsWith("size_") || k == "view_sort" -> SyncPart.COLLECTIONS
        k in homeKeys || k.startsWith("home_") || k.startsWith("shape_") || k == "cinema" -> SyncPart.HOME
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
            k.startsWith("size_") -> v in setOf("SMALL","STANDARD","LARGE")
            k.startsWith("shape_") -> v in setOf("0","1","2")
            else -> v in setOf("Compact","Standard","Large","Cinematic","Extra")
        }
    }

    // A missing baseline means a new TV. Prefer the existing cloud snapshot in that case.
    fun reconcile(base: StyleValues?, local: StyleValues, cloud: StyleValues?, action: SyncAction): StyleValues {
        if (action == SyncAction.RESTORE) return requireNotNull(cloud)
        if (action == SyncAction.UPLOAD) return local
        if (cloud == null) {
            if (base != null) throw StyleConflict()
            return local
        }
        if (base == null) return cloud
        return buildMap {
            for (key in base.keys + local.keys + cloud.keys) {
                val value = when {
                    local[key] == cloud[key] -> local[key]
                    local[key] == base[key] -> cloud[key]
                    cloud[key] == base[key] -> local[key]
                    else -> throw StyleConflict()
                }
                if (value != null) put(key,value)
            }
        }
    }
}
