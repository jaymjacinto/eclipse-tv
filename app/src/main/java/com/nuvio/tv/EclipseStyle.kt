package com.nuvio.tv

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import com.nuvio.tv.ui.screens.home.EclipseBrowse

/** Profiles made on this TV and not opened yet. Ids are reused, so the first opening clears what a deleted profile left. */
internal object NewProfiles {
    private fun waiting(context: Context) = context.getSharedPreferences("eclipse_new_profiles",0)
    fun add(context: Context, id: Int) = waiting(context).edit().putBoolean("$id",true).apply()
    fun remove(context: Context, id: Int) = waiting(context).edit().remove("$id").apply()
    fun clear(context: Context) = waiting(context).edit().clear().apply()
    fun take(context: Context, id: Int) = waiting(context).getBoolean("$id",false).also { if (it) remove(context,id) }
}

internal val LocalStyle = staticCompositionLocalOf<EclipseStyle> { error("Eclipse profile unavailable") }

internal class EclipseStyle(context: Context, val account: String?, val id: Int) {
    private val owner = account?.let(::styleId) ?: "guest"
    val prefs: SharedPreferences = context.getSharedPreferences("eclipse12_${owner}_$id",0)
    var revision by mutableIntStateOf(0)
    var applyingCloud = false
    var reviewing by mutableStateOf(false)
    var verified = false
    var cloudCopy by mutableStateOf<StyleCopy?>(null)
    val tvCode: String by lazy {
        prefs.getString("_tvCode",null) ?: java.util.UUID.randomUUID().toString().take(6).uppercase().also {
            prefs.edit().putString("_tvCode",it).apply()
        }
    }
    fun refreshAppearance() {
        Lagoon = accents.getOrElse(prefs.getInt("accent",0)) { accents.first() }
        EclipseBrowse.revision++
        revision++
    }
    var syncRequest by mutableIntStateOf(0)
    var syncRevision by mutableIntStateOf(0)
    var busy by mutableStateOf(false)
    var message by mutableStateOf("")
    var changed by mutableIntStateOf(0)
    // The switch belongs to this account, profile and installation. Keep explicit opt-outs.
    fun enabled() = account != null && prefs.getBoolean("_auto",true)
    fun parts() = SyncPart.entries.filter { prefs.getBoolean("_sync_$it",true) }
    fun snapshot(): StyleValues = buildMap {
        for ((k,v) in prefs.all) {
            if (StyleRules.part(k) == null) continue
            val value = v.toString()
            if (StyleRules.valid(k,value)) put(k,value)
        }
    }
    fun shape(key: String) = prefs.getInt("shape_"+styleId(key),0)
    fun set(editor: SharedPreferences.Editor, k: String, value: String) {
        require(StyleRules.valid(k,value))
        when {
            k in StyleRules.limits || k.startsWith("shape_") -> editor.putInt(k,value.toInt())
            k in StyleRules.flags -> editor.putBoolean(k,value.toBooleanStrict())
            else -> editor.putString(k,value)
        }
    }
    val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key != null && key.startsWith("_")) {
            syncRevision++
        } else if (key != null && key != "hub_base_v2" && key != "live_options_base" && key != "hub_sync_base") {
            revision++
            if (!applyingCloud && StyleRules.part(key) != null) {
                changed++
                message = ""
            }
            if (key.startsWith("shape_")) EclipseBrowse.revision++
            if (key == "accent") Lagoon = accents.getOrElse(prefs.getInt("accent",0)) { accents.first() }
        }
    }
    init {
        if (NewProfiles.take(context,id)) {
            val edit = prefs.edit()
            prefs.all.keys.filter { StyleRules.part(it) != null }.forEach { edit.remove(it) }
            edit.putInt("accent",GRAPHITE).putBoolean("_created",true).putBoolean("_migrated",true).apply()
        } else if (!prefs.contains("_migrated")) {
            val legacy = context.getSharedPreferences("eclipse_rows",0)
            val claimed = legacy.getString("_firstOwner",null)
            if (account != null && claimed == null) legacy.edit().putString("_firstOwner",owner).apply()
            val edit = prefs.edit()
            fun copy(k:String, value:Any?) {
                if (value != null && StyleRules.valid(k,value.toString())) set(edit,k,value.toString())
            }
            if (claimed == null || claimed == owner) {
                val colors = context.getSharedPreferences("eclipse_profiles",0)
                val sky = context.getSharedPreferences("halo_scenery",0)
                val upgraded = colors.all.isNotEmpty() || sky.all.isNotEmpty() ||
                    legacy.all.keys.any { it in StyleRules.limits || it in StyleRules.flags }
                copy("accent",colors.getInt("spotlight_accent_$id",colors.getInt("accent_$id",if (upgraded) 0 else GRAPHITE)))
                copy("gradient_profiles",sky.getInt("gradient_profiles",5))
                copy("gradient_collections",sky.getInt("gradient_collections",5))
                legacy.all.forEach { (k,v) ->
                    if (k in StyleRules.limits || k in StyleRules.flags) copy(k,v)
                    else if (v is Int && k.contains('_') && !k.startsWith("view_")) copy("shape_"+styleId(k),v)
                }
                context.getSharedPreferences("cinema_home_$id",0).all.forEach { (k,v) ->
                    copy(if (k.startsWith("row:")) "home_"+styleId(k.removePrefix("row:")) else k,v)
                }
                context.getSharedPreferences("eclipse_rows_$id",0).all.forEach { (k,v) ->
                    when {
                        k == "layout" -> copy(k,v)
                        k.startsWith("size_") || k.startsWith("format_") ->
                            copy(k.substringBefore('_')+"_"+styleId(k.substringAfter('_')),v)
                    }
                }
            } else edit.putInt("accent",GRAPHITE)
            edit.putBoolean("_migrated",true).apply()
        }
    }
}
