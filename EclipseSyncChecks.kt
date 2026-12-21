package com.nuvio.tv

import kotlinx.serialization.json.*

fun main() {
    val row = styleId("sample")
    val local = mapOf("accent" to "1","view_speed" to "0")
    val remote = mapOf("accent" to "3","view_speed" to "1")
    val base = mapOf("accent" to "1","view_speed" to "1")
    val plan = StyleRules::reconcile
    check(plan(null,local,null,SyncAction.MERGE)==local)
    check(plan(null,local,remote,SyncAction.MERGE)==remote)
    check(plan(base,local,remote,SyncAction.MERGE)==mapOf("accent" to "3","view_speed" to "0"))
    check(plan(base,emptyMap(),base,SyncAction.MERGE).isEmpty())
    check(plan(base,local,remote,SyncAction.UPLOAD)==local)
    check(plan(base,local,remote,SyncAction.RESTORE)==remote)
    check(runCatching { plan(base,local,null,SyncAction.MERGE) }.exceptionOrNull() is StyleConflict)
    val settings = mapOf(SyncPart.HOME to mapOf("home_$row" to "Large","shape_$row" to "1","@films" to "Cinematic"),
        SyncPart.COLLECTIONS to mapOf("format_$row" to "AUTO","size_$row" to "SMALL","layout" to "CUSTOM"),
        SyncPart.COLORS to mapOf("gradient_profiles" to "3","accent" to "4"),
        SyncPart.MOTION to mapOf("view_idle" to "1","introMotion" to "true"))
    check(decodeStyle(Json.parseToJsonElement(encodeStyle(settings).toString()).jsonObject)==settings)
    for ((k,v) in listOf("access_token" to "token","accent" to "5","home_raw" to "Large",
        "view_speed" to "-1","size_$row" to "OTHER","layout" to "unsupported","_auto" to "true","smart" to "true")) {
        check(!StyleRules.valid(k,v))
    }
    check(runCatching { decodeStyle(encodeStyle(mapOf(SyncPart.HOME to mapOf("accent" to "1")))) }.isFailure)
    check(runCatching { decodeStyle(buildJsonObject { put("features",JsonObject(emptyMap())) }) }.isFailure)
    val options = listOf(emptyMap<String,String>()) + (0..4).map { mapOf("accent" to it.toString()) }
    for (b in options) for (l in options) for (r in options) {
        val result = runCatching { plan(b,l,r,SyncAction.MERGE) }
        if (l != b && r != b && l != r) check(result.exceptionOrNull() is StyleConflict)
        else check(result.getOrThrow() == (if (l == b) r else l))
    }
    val all = SyncPart.entries.toList()
    val initial = StyleRules.plan(all,emptyMap(),local,emptyMap(),settings,SyncAction.RESTORE)
    check(initial.accepted == settings && initial.cloud.isEmpty() && initial.baseline.isEmpty())
    val colors = SyncPart.COLORS
    val current = mapOf(colors to mapOf("accent" to "2"))
    val partial = StyleRules.plan(all,emptyMap(),local,current,settings,SyncAction.RESTORE)
    check(partial.accepted == settings + current && partial.cloud == current && partial.baseline == current)
    val newTV = StyleRules.plan(listOf(colors),emptyMap(),local,emptyMap(),settings,SyncAction.MERGE)
    check(newTV.cloud == mapOf(colors to settings.getValue(colors)) && newTV.accepted == newTV.cloud)
    val edited = StyleRules.plan(listOf(colors),initial.baseline,local,emptyMap(),settings,SyncAction.MERGE,initial.accepted.keys)
    check(edited.cloud == mapOf(colors to mapOf("accent" to "1")))
    val preserved = StyleRules.plan(listOf(SyncPart.HOME),emptyMap(),local,current,settings,SyncAction.MERGE)
    check(preserved.cloud == current + mapOf(SyncPart.HOME to settings.getValue(SyncPart.HOME)))
    check(!StyleRules.needsLegacy(all,emptyMap(),settings,SyncAction.MERGE))
    check(!StyleRules.needsLegacy(all,emptyMap(),emptyMap(),SyncAction.UPLOAD))
    check(StyleRules.plan(all,emptyMap(),local,emptyMap(),emptyMap(),SyncAction.RESTORE).accepted.isEmpty())
    println("Read-only migration, current profile priority, partial restore and post-import edits passed")
    println("216 merge combinations, first sync, deletion, restore, upload, validation and JSON round trip passed")
}
