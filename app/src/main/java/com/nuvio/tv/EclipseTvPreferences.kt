package com.nuvio.tv

import com.nuvio.tv.live.Choices
import kotlinx.serialization.json.*

/** Three-way merge using the last verified per-profile document. Preserve deletions on either device. */
internal object TvPreferences {
    private val sportsId = Regex("[a-zA-Z0-9+/]{43}=")
    private val complete = Json { encodeDefaults=true }
    private fun tree(c:Choices) = complete.encodeToJsonElement(c).jsonObject
    fun read(doc:JsonObject):Choices {
        require(doc.toString().length<=64000)
        return Json.decodeFromJsonElement<Choices>(doc).also { require(it.valid()) }
    }
    fun merge(base:Choices?, local:Choices, remote:Choices?):Choices {
        if(remote==null) return local
        val original = base ?: Choices()
        if (local == original) return remote.also { require(it.valid()) }
        if (local == remote || remote == original) return local.also { require(it.valid()) }
        val result=combine(tree(original),tree(local),tree(remote))!!.jsonObject
        return Json.decodeFromJsonElement<Choices>(result).also { require(it.valid()) }
    }
    fun combine(base:JsonElement?, local:JsonElement?, remote:JsonElement?):JsonElement? = when {
        local==base -> remote
        remote==base || local==remote -> local
        local is JsonObject && remote is JsonObject -> buildJsonObject {
            for (key in local.keys + remote.keys) {
                combine((base as? JsonObject)?.get(key),local[key],remote[key])?.let { put(key,it) }
            }
        }
        local is JsonArray && remote is JsonArray -> {
            val before=(base as? JsonArray).orEmpty().toHashSet()
            val common=local.toSet().intersect(remote.toSet())
            JsonArray((local+remote).distinct().filter { it !in before || it in common })
        }
        else -> local
    }
    val layoutDefaults=mapOf("hub_start" to "auto","hub_order" to "all,mine,tables,networks","hub_shortcuts" to "on")
    fun layout(values:Map<String,String>,ids:Set<String>):JsonObject {
        val start=values["hub_start"] ?: "auto"
        val tabs=values["hub_order"] ?: layoutDefaults.getValue("hub_order")
        val shortcuts=values["hub_shortcuts"] ?: "on"
        require(start in setOf("auto","all","mine") && shortcuts in setOf("on","off"))
        require(tabs.split(',').sorted()==listOf("all","mine","networks","tables"))
        require(ids.size<=256 && ids.all(sportsId::matches))
        return buildJsonObject {
            put("hub_start",start);put("hub_order",tabs);put("hub_shortcuts",shortcuts)
            put("sportsOnly",JsonArray(ids.sorted().map { JsonPrimitive(it) }))
        }
    }
    fun validateLayout(doc:JsonObject):JsonObject {
        val checked=layout(layoutDefaults.keys.associateWith {doc.getValue(it).jsonPrimitive.content},
            doc.getValue("sportsOnly").jsonArray.map {it.jsonPrimitive.content}.toSet())
        require(checked.keys==doc.keys && checked.getValue("sportsOnly").jsonArray.size==doc.getValue("sportsOnly").jsonArray.size)
        return checked
    }
}
