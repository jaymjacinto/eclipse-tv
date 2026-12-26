package com.nuvio.tv

import android.content.SharedPreferences
import com.nuvio.tv.livetv.sports.*
import kotlinx.serialization.json.*

// Only display options and follows belong in this profile blob. No API keys, logo URLs,
// channel mappings, provider names, playlist addresses, stream checks or account credentials.
internal object SportsSync {
    private val config = setOf("region","hideScores","scoreDelaySeconds","scoreOnInfoBar","cornerCard",
        "pinnedScores","goalPopups","bestChannelFirst","gameAutoplay","gameAutoplayChecks","autoCheckChannels",
        "remindMyTeams","remindMinutes","autoSwitch","scoringAlerts","onlyMyChannels","videoWindow",
        "includeHiddenGroups","checkChannelsDuringPlayback","hiddenLeagues","leagueOrder","channelRegion","showHighlights","showCondensed")
    private val follows = setOf("teams","pins","unpinned","words","order","leagues","setUp","listingSources")
    private fun json(s:String) = Json.parseToJsonElement(s).jsonObject
    private fun sections(m:JsonObject, options:JsonObject) = buildJsonObject {
        put("schema",1)
        put("follows",JsonObject(m.filterKeys { it in follows }))
        put("settings",JsonObject(options.filterKeys { it in config }))
    }
    fun snapshot(mine:String?, settings:String?):JsonObject {
        val f = SportsFollows.fromJson(mine)
        val safe = f.copy(teams=f.teams.map { it.copy(logo=null) })
        return sections(json(safe.toJson()),json(SportsSettings.fromJson(settings).toJson()))
    }
    fun parse(raw:String):JsonObject {
        require(raw.length <= 64000)
        val doc=json(raw)
        require(doc["schema"]==JsonPrimitive(1))
        val normalized = snapshot(doc.getValue("follows").jsonObject.toString(),doc.getValue("settings").jsonObject.toString())
        val oldSettings = doc.getValue("settings").jsonObject
        val expected = normalized.getValue("settings").jsonObject
        val optional = setOf("includeHiddenGroups","checkChannelsDuringPlayback")
        require(normalized==JsonObject(doc + ("settings" to JsonObject(expected.filterKeys {it in optional}+oldSettings))))
        return normalized
    }
    private fun JsonElement.identity() = if(this is JsonObject) this["l"].toString()+"/"+this["id"] else toString()
    fun merge(previous:JsonObject?, here:JsonObject, there:JsonObject?):JsonObject {
        if(there==null) return here
        val old=previous ?: snapshot(null,null)
        fun combine(part:String):JsonObject {
            val a=old.getValue(part).jsonObject
            val b=here.getValue(part).jsonObject
            val c=there.getValue(part).jsonObject
            return buildJsonObject {
                for(key in b.keys+c.keys) {
                    val mine=b[key]
                    val remote=c[key]
                    val base=a[key]
                    val result=when {
                        mine==base -> remote
                        remote==base || mine==remote -> mine
                        mine is JsonArray && remote is JsonArray && base is JsonArray -> {
                            // Both devices edited this list. Keep distinct additions and respect removals.
                            val shared=mine.map{it.identity()}.toSet().intersect(remote.map{it.identity()}.toSet())
                            val before=base.map{it.identity()}.toSet()
                            JsonArray((mine+remote).distinctBy{it.identity()}.filter{it.identity() !in before || it.identity() in shared})
                        }
                        else -> mine
                    }
                    if(result!=null) put(key,result)
                }
            }
        }
        val f=combine("follows")
        val pins=f["pins"] as? JsonArray ?: JsonArray(emptyList())
        val unpinned=(f["unpinned"] as? JsonArray).orEmpty().filterNot { it in pins }
        return sections(JsonObject(f+("unpinned" to JsonArray(unpinned))),combine("settings"))
    }
    fun applyLocal(p:SharedPreferences, doc:JsonObject, mine:String?, settings:String?) {
        val existing=SportsFollows.fromJson(mine)
        val logos=existing.teams.associate { it.key to it.logo }
        val updated=SportsFollows.fromJson(JsonObject(json(existing.toJson())+doc.getValue("follows").jsonObject).toString())
        val options=JsonObject(json(SportsSettings.fromJson(settings).toJson()).filterKeys{it !in config}+doc.getValue("settings").jsonObject)
        p.edit().putString("hub_config",SportsSettings.fromJson(options.toString()).toJson())
            .putString("hub_follows",updated.copy(teams=updated.teams.map { it.copy(logo=logos[it.key]) }).toJson())
            .putString("hub_sync_base",doc.toString()).apply()
    }
}
