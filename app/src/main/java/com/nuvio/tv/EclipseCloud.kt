package com.nuvio.tv

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.live.LiveAccountVault
import com.nuvio.tv.live.SourceIssue
import com.nuvio.tv.live.SourceSyncFailure
import com.nuvio.tv.live.recoverWithSession
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.remote.supabase.SupabaseProfileSettingsBlob
import io.github.jan.supabase.postgrest.Postgrest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import javax.inject.Inject

// The stock "tv" snapshot is replaced wholesale. Never write to it or fall back to it.
// Older clients reject newer style fields. Only read their snapshot for migration.
private const val SOURCES = "eclipse_tv_sources_1"
private const val SOURCE_ARCHIVE = "eclipse_tv_hold_1"
private fun accountSlot(platform:String)=platform==SOURCES || platform==SOURCE_ARCHIVE
private const val PLATFORM = "eclipse_tv_2"
private const val LEGACY_PLATFORM = "eclipse_tv"
private const val FORMAT = "eclipse.styles.v1"
private class InvalidStyles : Exception()

/**
 * A cloud copy as this version understands it. Settings a newer Eclipse added stay in [kept],
 * so they are written back untouched and never stop the rest from syncing.
 */
internal class StyleDoc(val known: Map<SyncPart,StyleValues>, val kept: JsonObject?) {
    val keptKeys: Set<String> = (kept?.get("groups") as? JsonObject)?.values
        ?.flatMap { (it as? JsonObject)?.keys.orEmpty() }?.toSet().orEmpty()
}

internal fun encodeStyle(parts: Map<SyncPart,StyleValues>, kept: JsonObject? = null): JsonObject = buildJsonObject {
    kept?.forEach { (k,v) -> put(k,v) }
    put("schema",FORMAT)
    val extra = kept?.get("groups") as? JsonObject
    put("groups",buildJsonObject {
        extra?.forEach { (name,raw) -> put(name,raw) }
        parts.forEach { (part,values) ->
            put(part.name,buildJsonObject {
                values.forEach { (k,v) -> put(k,v) }
                (extra?.get(part.name) as? JsonObject)?.forEach { (k,v) -> put(k,v) }
            })
        }
    })
}

internal fun decodeStyle(data: JsonObject): StyleGroups = readStyle(data).known

internal fun readStyle(data: JsonObject): StyleDoc {
    if (data["schema"] != JsonPrimitive(FORMAT) || data.toString().length > 65536) throw InvalidStyles()
    val groups = data["groups"] as? JsonObject ?: throw InvalidStyles()
    val known = mutableMapOf<SyncPart,StyleValues>()
    val unknown = mutableMapOf<String,JsonElement>()
    for ((name,raw) in groups) {
        val part = SyncPart.entries.find { it.name == name }
        val obj = raw as? JsonObject
        if (part == null || obj == null) { unknown[name] = raw; continue }
        val (good,other) = obj.entries.partition { (k,v) ->
            v is JsonPrimitive && v.isString && StyleRules.part(k) == part && StyleRules.valid(k,v.content)
        }
        known[part] = good.associate { it.key to (it.value as JsonPrimitive).content }
        if (other.isNotEmpty()) unknown[name] = JsonObject(other.associate { it.key to it.value })
    }
    val rest = data - setOf("schema","groups")
    val kept = if (rest.isEmpty() && unknown.isEmpty()) null
        else JsonObject(rest + ("groups" to JsonObject(unknown)))
    return StyleDoc(known,kept)
}

private const val SENDER_PLATFORM = "eclipse_tv_2_sender"
private class Changed : Exception()
private class Unverified : Exception()
private class TooLarge : Exception()
private class StorageFailure(val parts: Set<SyncPart>) : Exception()

class EclipseCloud @Inject constructor(
    private val auth: AuthManager,
    private val profile: ProfileManager,
    private val api: Postgrest
) {
    internal val profiles get() = profile.profiles

    private fun checkSession(style: EclipseStyle) {
        if (style.account == null || auth.currentUserId != style.account || !profile.activeProfileReady.value ||
            profile.activeProfileId.value != style.id || style.id !in 1..ProfileManager.MAX_PROFILES) throw Changed()
    }

    // Use the same expired-session recovery as the Nuvio profile service.
    private suspend fun <T> request(style: EclipseStyle, block: suspend () -> T): T {
        checkSession(style)
        val response = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            checkSession(style)
            if (!auth.refreshSessionIfJwtExpired(e)) throw e
            checkSession(style)
            block()
        }
        checkSession(style)
        return response
    }

    private fun identity(style: EclipseStyle, platform: String) = buildJsonObject {
        put("p_profile_id",if(accountSlot(platform)) 1 else style.id)
        put("p_platform",platform)
    }

    private suspend fun pull(style: EclipseStyle, platform: String): SupabaseProfileSettingsBlob? {
        val rows = request(style) {
            api.rpc("sync_pull_profile_settings_blob",identity(style,platform))
                .decodeList<SupabaseProfileSettingsBlob>()
        }
        if (rows.size > 1 || rows.any { it.profileId != (if(accountSlot(platform)) 1 else style.id) || it.updatedAt.isNullOrBlank() }) throw InvalidStyles()
        return rows.firstOrNull()
    }

    private suspend fun push(style: EclipseStyle, platform: String, doc: JsonObject, expected: String?) {
        val args = buildJsonObject {
            identity(style,platform).forEach { (k,v) -> put(k,v) }
            put("p_settings_json",doc)
            put("p_expected_updated_at",expected?.let { JsonPrimitive(it) } ?: JsonNull)
        }
        request(style) { api.rpc("sync_push_profile_settings_blob_guarded",args) }
    }

    // 1.2.3 requires exactly schema + groups. Keep the optional sender receipt
    // separate and bind it to the server timestamp and canonical contents.
    private suspend fun sender(style: EclipseStyle, copy: StyleCopy, save: Boolean): String? {
        val stamp = copy.stamp ?: return null
        return try {
            withTimeoutOrNull(3200L) {
                val receipt = pull(style,SENDER_PLATFORM)
                if (save) {
                    val info = buildJsonObject { put("stamp",stamp); put("sender",style.tvCode) }
                    push(style,SENDER_PLATFORM,info,receipt?.updatedAt)
                    style.tvCode
                } else {
                    val info = receipt?.settingsJson ?: return@withTimeoutOrNull null
                    if (info["stamp"] != JsonPrimitive(stamp)) return@withTimeoutOrNull null
                    (info["sender"] as? JsonPrimitive)?.content?.takeIf { it.matches(Regex("[A-F0-9]{6}")) }
                }
            }
        } catch (e: CancellationException) { throw e }
          catch (e: Changed) { throw e }
          catch (_: Exception) { null }
    }

    // Independent namespace keeps 1.2.x appearance snapshots readable. Keep encrypted sources separate
    // from appearance, viewing history and the device visibility toggle.
    // One slot per authenticated account. request() still validates the active viewer.
    internal suspend fun sourceCopy(style:EclipseStyle):SupabaseProfileSettingsBlob? = withContext(Dispatchers.IO) {
        request(style) {
            val owner = auth.getEffectiveUserId(false) ?: throw SourceSyncFailure(SourceIssue.OWNER)
            if (owner != style.account) throw SourceSyncFailure(SourceIssue.LINKED)
        }
        pull(style,SOURCES)
    }
    internal suspend fun sourceVault(style:EclipseStyle,action:String,data:String):String? = request(style){
        val id=requireNotNull(style.account)
        if (!auth.supportsSourceRecovery) throw SourceSyncFailure(SourceIssue.SERVER)
        recoverWithSession(
            token = { auth.officialSourceToken(id) },
            renew = { rejected -> auth.renewedSourceToken(id, rejected) }
        ) { token ->
            checkSession(style)
            LiveAccountVault.exchange(id,token,action,data)
        }
    }
    internal suspend fun saveSources(style:EclipseStyle,doc:JsonObject,expected:String?) = withContext(Dispatchers.IO) {
        push(style,SOURCES,doc,expected)
        check(pull(style,SOURCES)?.settingsJson==doc)
    }

    // Only after explicit confirmation and a fresh owner-checked pull. Never
    // replace an earlier safety copy, even when a prior attempt was interrupted.
    internal suspend fun archiveSources(style:EclipseStyle,doc:JsonObject) = withContext(Dispatchers.IO) {
        val existing=pull(style,SOURCE_ARCHIVE)
        if(existing==null)push(style,SOURCE_ARCHIVE,doc,null)
        check((existing ?: pull(style,SOURCE_ARCHIVE))?.settingsJson==doc)
    }

    internal suspend fun syncSports(style:EclipseStyle, tv:com.nuvio.tv.live.LiveStore) = withContext(Dispatchers.IO) {
        val p=style.prefs
        val platform="eclipse_sports_2"
        fun layout()=TvPreferences.layout(TvPreferences.layoutDefaults.mapValues { (key,default) ->
            p.getString(key,default) ?: default
        },tv.sportsOnlyIds)
        val remote=pull(style,platform)
        val before=remote?.settingsJson
        val old=p.getString("hub_base_v2",null)?.let {Json.parseToJsonElement(it).jsonObject}
        val legacy=if(remote==null && old==null)
            pull(style,"eclipse_sports_1")?.settingsJson else null
        val there=before?.getValue("sports")?.let { SportsSync.parse(it.toString()) }
            ?: legacy?.let { SportsSync.parse(it.toString()) }
        val previous=if (old != null && old == before) there else old?.getValue("sports")?.let { SportsSync.parse(it.toString()) }
        val (mine,settings)=synchronized(p) {p.getString("hub_follows",null) to p.getString("hub_config",null)}
        val here=SportsSync.snapshot(mine,settings)
        val localLayout=layout()
        val defaults=TvPreferences.layout(emptyMap(),emptySet())
        val remoteLayout=before?.let { TvPreferences.validateLayout(it.getValue("layout").jsonObject) }
        val mergedLayout=if(remoteLayout==null) localLayout else TvPreferences.validateLayout(
            TvPreferences.combine(old?.get("layout") ?: defaults,localLayout,remoteLayout)!!.jsonObject)
        val merged=SportsSync.merge(previous,here,there)
        val doc=buildJsonObject {put("sports",merged);put("layout",mergedLayout)}
        if(before==null && legacy==null && old==null && here==SportsSync.snapshot(null,null) && localLayout==defaults) {
            return@withContext
        }
        if(!p.getBoolean("hub_sync",true))return@withContext
        val encoded = if (doc != before || doc != old) doc.toString() else null
        if(doc!=before){
            require(checkNotNull(encoded).length<=64000)
            push(style,platform,doc,remote?.updatedAt)
            check(pull(style,platform)?.settingsJson==doc)
        }
        val restore = if (merged != here) SportsSync.prepareLocal(merged,mine,settings) else null
        withContext(Dispatchers.Main.immediate) {
            checkSession(style)
            synchronized(p) {
                if(p.getBoolean("hub_sync",true) && mine==p.getString("hub_follows",null) &&
                    settings==p.getString("hub_config",null) && layout()==localLayout) {
                    restore?.let {
                        p.edit().putString("hub_config",it.config).putString("hub_follows",it.follows).apply()
                    }
                    if(mergedLayout!=localLayout) {
                        val edit=p.edit()
                        TvPreferences.layoutDefaults.keys.forEach {edit.putString(it,mergedLayout.getValue(it).jsonPrimitive.content)}
                        edit.apply()
                        tv.applySportsOnly(mergedLayout.getValue("sportsOnly").jsonArray.map {it.jsonPrimitive.content}.toSet())
                    }
                    if(doc!=old)p.edit().putString("hub_base_v2",checkNotNull(encoded)).apply()
                }
            }
        }
    }

    internal suspend fun syncLiveOptions(style:EclipseStyle,tv:com.nuvio.tv.live.LiveStore)=withContext(Dispatchers.IO) {
        val platform="eclipse_live_prefs_1"
        val p=style.prefs
        val saved=p.getString("live_options_base",null)
        val base=saved?.let { TvPreferences.read(Json.parseToJsonElement(it).jsonObject) }
        val local=tv.options
        val before=pull(style,platform)
        val remote=before?.settingsJson?.let { TvPreferences.read(it) }
        if (remote != null && remote == local && local == base) return@withContext
        if(remote==null && base==null && local==com.nuvio.tv.live.Choices())return@withContext
        val merged=TvPreferences.merge(base,local,remote)
        val doc=Json.encodeToJsonElement(merged).jsonObject
        val encoded=doc.toString()
        if(encoded.length>64000) throw TooLarge()
        if(tv.options!=local || !tv.autoSettingsSync)return@withContext
        if(merged!=remote){
            push(style,platform,doc,before?.updatedAt)
            check(pull(style,platform)?.settingsJson==doc)
        }
        withContext(Dispatchers.Main.immediate){
            checkSession(style)
            if(tv.autoSettingsSync && tv.options==local && p.getString("live_options_base",null)==saved) {
                if(merged!=local) tv.change(merged)
                if(saved!=encoded) p.edit().putString("live_options_base",encoded).apply()
            }
        }
    }

    internal suspend fun livePreferences(style: EclipseStyle, upload: com.nuvio.tv.live.Choices?): com.nuvio.tv.live.Choices {
        val platform = "eclipse_live_prefs_1"
        val before = pull(style,platform)
        if (upload != null) {
            require(upload.valid())
            val json = Json.encodeToJsonElement(upload).jsonObject
            require(json.toString().length <= 64000)
            push(style,platform,json,before?.updatedAt)
            check(pull(style,platform)?.settingsJson == json)
            return upload
        }
        val doc = before?.settingsJson ?: throw NoSuchElementException()
        require(doc.toString().length <= 64000)
        return Json.decodeFromJsonElement<com.nuvio.tv.live.Choices>(doc).also { require(it.valid()) }
    }

    internal suspend fun inspect(style: EclipseStyle) = execute(style,null,null)

    internal suspend fun sync(style: EclipseStyle, action: SyncAction = SyncAction.MERGE,
                              review: SyncReview? = null) = execute(style,action,review)

    private suspend fun execute(style: EclipseStyle, action: SyncAction?, review: SyncReview?) {
        if (style.busy || style.account == null) return
        style.verified = false
        val selected = style.parts()
        if (action != null && selected.isEmpty()) { style.message = "Choose a category first."; return }
        val prefs = style.prefs
        val generation = style.changed
        val local = style.snapshot()
        val auto = style.enabled()
        val imported = SyncPart.entries.filter { prefs.getBoolean("_imported_$it",false) }.toSet()
        val previous = prefs.getString("_baseline",null)
        // Settings from a newer version. This TV leaves its own value alone.
        var held = emptySet<String>()
        fun unchanged() {
            checkSession(style)
            if (generation != style.changed || selected != style.parts() || auto != style.enabled()) throw Changed()
        }
        style.busy = true
        style.message = when (action) {
            SyncAction.UPLOAD -> "Saving this TV and checking the cloud copy…"
            SyncAction.RESTORE -> "Checking and applying the backup…"
            else -> "Checking the cloud copy…"
        }
        try {
            val (copy,plan,planBefore) = withTimeout(25000L) {
                withContext(Dispatchers.IO) {
                    val saved = previous?.let {
                        // Without a readable base this TV starts over from the cloud copy.
                        try { readStyle(Json.parseToJsonElement(it).jsonObject).known }
                        catch (_: Exception) { emptyMap() }
                    }.orEmpty()
                    val remote = pull(style,PLATFORM)
                    val cloud = remote?.let { readStyle(it.settingsJson) }
                    val current = cloud?.known.orEmpty()
                    held = cloud?.keptKeys.orEmpty()
                    val created = prefs.getBoolean("_created",false)
                    val base = if (created) StyleRules.leftOver(saved,current) else saved
                    // An explicit review must see the same legacy candidates as the
                    // subsequent action. Never let an old backup replace a newer group.
                    val candidates = when {
                        action == null || review != null -> SyncPart.entries.toList()
                        action == SyncAction.UPLOAD -> emptyList()
                        action == SyncAction.MERGE -> if (created) emptyList() else selected - imported
                        else -> selected
                    }.filter { it !in current && it !in base }
                    val old = if (candidates.isNotEmpty()) pull(style,LEGACY_PLATFORM) else null
                    val legacy = old?.let { readStyle(it.settingsJson).known.filterKeys { k -> k in candidates } }.orEmpty()
                    val fresh = StyleCopy(current,remote?.updatedAt,legacy,old?.updatedAt.takeIf { legacy.isNotEmpty() })
                    if (review != null && !review.stillCurrent(fresh,local,selected)) throw Changed()
                    if (action == null) return@withContext Triple(fresh.copy(sender = sender(style,fresh,false)),null,current)
                    val planned = StyleRules.plan(selected,base,local - held,current,legacy,action,imported,
                        editedAfter(prefs.getLong("_edited",0L),remote?.updatedAt))
                    var result = fresh
                    if (action != SyncAction.RESTORE && planned.cloud != current) {
                        val doc = encodeStyle(planned.cloud,cloud?.kept)
                        if (readStyle(doc).known != planned.cloud) throw InvalidStyles()
                        withContext(Dispatchers.Main.immediate) { unchanged() }
                        push(style,PLATFORM,doc,remote?.updatedAt)
                        val verified = pull(style,PLATFORM) ?: throw Unverified()
                        if (verified.settingsJson != doc) throw Unverified()
                        result = StyleCopy(planned.cloud,verified.updatedAt,legacy - planned.cloud.keys,
                            fresh.legacyTime.takeIf { (legacy.keys - planned.cloud.keys).isNotEmpty() })
                        sender(style,result,true)
                        result = result.copy(sender = style.tvCode)
                    } else if (review != null) result = fresh.copy(sender = review.copy.sender)
                    Triple(result,planned,current)
                }
            }
            unchanged()
            style.cloudCopy = copy
            if (action == null || plan == null) {
                style.message = when {
                    copy.available.isEmpty() -> "No backup yet. Save on the TV with your preferred settings first."
                    selected.isEmpty() -> "Select at least one category below."
                    selected.any { it !in copy.available } -> "Some categories have no backup. Restore leaves them alone."
                    selected.all { local.group(it) == copy.available[it] } -> "This TV matches the selected cloud settings."
                    else -> "Choose which settings to keep. Review changes before saving or restoring."
                }
                return
            }
            val accepted = plan.accepted
            if (accepted.isEmpty()) {
                style.message = "No backup for these categories. Save on the other TV first."
                return
            }
            val baseline = withContext(Dispatchers.Default) { encodeStyle(plan.baseline).toString() }
            unchanged()
            val next = accepted.values.flatMap { it.entries }.associate { it.key to it.value }
            // Publish on Main so Android delivers the preference callbacks synchronously.
            // A separate disk commit waits for pending writes without blocking the TV UI.
            if (action != SyncAction.UPLOAD && accepted.any { (part,data) -> (local - held).group(part) != data }) {
                val edit = prefs.edit()
                local.keys.filter { StyleRules.part(it) in accepted && it !in next && it !in held }.forEach { edit.remove(it) }
                next.forEach { (k,v) -> if (local[k] != v) style.set(edit,k,v) }
                style.applyingCloud = true
                try { edit.apply() } finally { style.applyingCloud = false }
            }
            fun verifyLocal(): StyleValues {
                unchanged()
                val actual = style.snapshot() - held
                val failed = accepted.filter { (part,data) -> actual.group(part) != data }.keys
                if (failed.isNotEmpty()) throw StorageFailure(failed)
                return actual
            }
            val localChanged = local - held != verifyLocal()
            if (action != SyncAction.UPLOAD && (review != null || localChanged)) style.refreshAppearance()
            if (review != null || baseline != previous || localChanged || !imported.containsAll(accepted.keys - plan.baseline.keys)) {
                // Do not advance the merge base or last-success time on an unverified restore.
                val durable = withContext(Dispatchers.IO) {
                    prefs.edit().putString("_diskCheck",java.util.UUID.randomUUID().toString()).commit()
                }
                if (!durable) throw StorageFailure(accepted.keys)
                verifyLocal()
                val receipt = prefs.edit()
                (accepted.keys - plan.baseline.keys).forEach { receipt.putBoolean("_imported_$it",true) }
                if (copy.current != planBefore && copy.sender == style.tvCode) receipt.putString("_sent",copy.stamp!!)
                receipt.remove("_created").putString("_baseline",baseline).putLong("_last",System.currentTimeMillis()).apply()
            }
            style.verified = true
            style.message = syncSummary(action,selected,accepted,local - held,planBefore)
        } catch (e: TimeoutCancellationException) {
            style.cloudCopy = null
            style.message = "Timed out. Refresh to check the cloud copy before trying again."
        } catch (e: CancellationException) {
            style.cloudCopy = null
            style.message = "Sync interrupted. Refresh to check the backup."
            throw e
        } catch (_: Changed) {
            style.cloudCopy = null
            style.message = "The profile or settings changed. Refresh before continuing."
        } catch (e: StorageFailure) {
            style.message = "Could not verify on this TV · " + e.parts.joinToString { it.title } + ". Retry Restore."
        } catch (_: InvalidStyles) {
            style.cloudCopy = null
            style.message = "The cloud copy is from a newer Eclipse. Update Eclipse on this TV."
        } catch (_: Unverified) {
            style.cloudCopy = null
            style.message = "Cloud save could not be verified. Refresh before trying again."
        } catch (_: Exception) {
            style.cloudCopy = null
            style.message = "Could not confirm the backup. Check your connection and sign-in, then refresh."
        } finally {
            style.busy = false
        }
    }
}

internal val LocalEclipseCloud = staticCompositionLocalOf<EclipseCloud> { error("Missing sync service") }

@Composable
internal fun EclipseCloudHost(auth: AuthManager, profiles: ProfileManager, service: EclipseCloud,
                              content: @Composable () -> Unit) {
    val state by auth.authState.collectAsState()
    val account = (state as? com.nuvio.tv.domain.model.AuthState.FullAccount)?.userId
    val id by profiles.activeProfileId.collectAsState()
    val ready by profiles.activeProfileReady.collectAsState()
    val context = LocalContext.current
    val style = remember(account,id) { EclipseStyle(context,account,id) }
    DisposableEffect(style) {
        Lagoon = accents.getOrElse(style.prefs.getInt("accent",0)) { accents.first() }
        style.prefs.registerOnSharedPreferenceChangeListener(style.listener)
        onDispose { style.prefs.unregisterOnSharedPreferenceChangeListener(style.listener) }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Receipt timestamps only interest the Sync panel. Keep them out of the app root.
    val autoSync by remember(style) {
        derivedStateOf(structuralEqualityPolicy()) { style.syncRevision; style.enabled() }
    }
    val enabled = ready && autoSync
    // First merge restores existing cloud groups and seeds missing ones. An explicit
    // opt-out stops all automatic style transfers, including the first restore.
    LaunchedEffect(style,enabled,lifecycle) {
        if (enabled) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val edits = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
            launch {
                var seen = style.changed
                snapshotFlow { style.changed to style.syncRequest }.collect { (changed,_) ->
                    // Remember when this TV last changed, to settle a setting changed on two devices.
                    if (changed != seen) {
                        seen = changed
                        style.prefs.edit().putLong("_edited",System.currentTimeMillis()).apply()
                    }
                    edits.trySend(Unit)
                }
            }
            while (isActive) {
                withTimeoutOrNull(if(style.verified)90000L else 25000L) { edits.receive() }
                delay(1800L)
                // Keep pending edits while the comparison dialog is open.
                snapshotFlow { !style.busy && !style.reviewing }.first { it }
                while (edits.tryReceive().isSuccess) ensureActive()
                if (style.enabled() && style.parts().isNotEmpty()) service.sync(style)
            }
        }
    }
    val live = remember(style) { com.nuvio.tv.live.LiveStore(context.applicationContext, style) }
    LaunchedEffect(live,ready,lifecycle) {
        if(ready && account!=null) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            live.ensure(false)
            // Conflate edits during a network call, then use a short delay to group
            // rapid local changes. Resume immediately when returning to the foreground.
            val changes=kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
            launch { snapshotFlow { live.sourceRevision to style.syncRequest }.collect { changes.trySend(Unit) } }
            while(isActive) {
                withTimeoutOrNull(live.sourcePollMs) { changes.receive() }
                delay(200)
                while(changes.tryReceive().isSuccess) { ensureActive() }
                if(!live.ready) live.ensure(false)
                live.syncSources(service)
            }
        }
    }
    LaunchedEffect(live,ready,lifecycle,live.autoSettingsSync) {
        if(ready && account!=null && live.autoSettingsSync) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val edits=kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
            launch { snapshotFlow { live.options to style.syncRequest }.drop(1).collect { edits.trySend(Unit) } }
            while(isActive) {
                try {
                    service.syncLiveOptions(style,live)
                    if(live.autoSettingsSync) {
                        live.liveVerified=System.currentTimeMillis()
                        style.prefs.edit().putLong("_liveVerified",live.liveVerified).apply()
                    }
                    live.settingsPending=false
                    live.settingsTooLarge=false
                } catch(c:CancellationException){throw c}
                // Trying again can't help until something is changed, so don't hurry.
                catch(_:TooLarge){live.settingsTooLarge=true;live.settingsPending=false}
                catch(_:Exception){live.settingsPending=true}
                withTimeoutOrNull(if(live.settingsPending)15_000L else 90_000L){ edits.receive() }
                delay(1700)
                while(edits.tryReceive().isSuccess) ensureActive()
            }
        }
    }
    LaunchedEffect(style,ready,lifecycle) {
        if(ready && account!=null) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val signal=kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
            val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, k ->
                if(k=="hub_follows" || k=="hub_config" || k=="hub_sync" || k in TvPreferences.layoutDefaults.keys) signal.trySend(Unit)
            }
            launch { snapshotFlow { live.sportsOnlyIds to style.syncRequest }.drop(1).collect {signal.trySend(Unit)} }
            style.prefs.registerOnSharedPreferenceChangeListener(listener)
            try {
                while(isActive) {
                    if (style.prefs.getBoolean("hub_sync",true)) {
                        try {
                            service.syncSports(style,live)
                            live.sportsPending=false
                            live.sportsVerified=System.currentTimeMillis()
                            style.prefs.edit().putLong("_sportsVerified",live.sportsVerified).apply()
                        } catch(c:CancellationException) { throw c }
                        catch(_:Exception) { live.sportsPending=true }
                    }
                    withTimeoutOrNull(if(live.sportsPending)15_000L else 120_000L) { signal.receive() }
                    delay(2000)
                    while(signal.tryReceive().isSuccess) ensureActive()
                }
            } finally { style.prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
    }
    val addonsEnabled by remember(live) {
        derivedStateOf(structuralEqualityPolicy()) { live.enabled && live.options.addonChannels }
    }
    LaunchedEffect(live,ready,addonsEnabled,lifecycle) {
        if(!ready || !addonsEnabled) {
            live.updateAddons(null,com.nuvio.tv.live.TvCatalogResult(emptyList(),0))
            return@LaunchedEffect
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val deps=dagger.hilt.android.EntryPointAccessors.fromApplication(
                context.applicationContext,com.nuvio.tv.livetv.sports.EclipseSportsDependencies::class.java)
            val api=deps.liveApi()
            combine(deps.addons().getInstalledAddons().distinctUntilChanged(),
                snapshotFlow { live.addonRefresh }) { installed,_ -> installed }
                .collectLatest { installed ->
                    val rows=try {
                        live.addonLoading=true
                        com.nuvio.tv.live.LiveAddons.catalogs(api,installed)
                    } finally { live.addonLoading=false }
                    ensureActive()
                    if(!live.enabled || !live.options.addonChannels)return@collectLatest
                    live.updateAddons(api,rows)
                    if(rows.entries.isNotEmpty()) {
                        live.restoreAddonGuide(rows)
                        coroutineScope {
                            launch {
                                snapshotFlow { live.publicGuideMode }.collectLatest { mode ->
                                    while(isActive && live.enabled && live.options.addonChannels) {
                                        live.refreshPublicGuide(rows,mode)
                                        delay(3_600_000L)
                                    }
                                }
                            }
                            while(isActive && live.enabled && live.options.addonChannels) {
                                live.refreshAddonGuide(rows)
                                delay(3_600_000L)
                            }
                        }
                    }
                }
        }
    }
    DisposableEffect(live) { onDispose { live.close() } }
    CompositionLocalProvider(LocalStyle provides style, LocalEclipseCloud provides service,
        com.nuvio.tv.live.LocalLive provides live, content = content)
}
