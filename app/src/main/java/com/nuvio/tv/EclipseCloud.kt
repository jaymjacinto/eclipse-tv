package com.nuvio.tv

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.remote.supabase.SupabaseProfileSettingsBlob
import io.github.jan.supabase.postgrest.Postgrest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import javax.inject.Inject

// The stock "tv" snapshot is replaced wholesale. Never write to it or fall back to it.
// Older clients reject newer style fields. Only read their snapshot for migration.
private const val PLATFORM = "eclipse_tv_2"
private const val LEGACY_PLATFORM = "eclipse_tv"
private const val FORMAT = "eclipse.styles.v1"
private class MissingStyles : Exception()
private class InvalidStyles : Exception()

internal fun encodeStyle(parts: Map<SyncPart,StyleValues>): JsonObject = buildJsonObject {
    put("schema",FORMAT)
    put("groups",buildJsonObject {
        parts.forEach { (part,values) ->
            put(part.name,buildJsonObject { values.forEach { (k,v) -> put(k,v) } })
        }
    })
}

internal fun decodeStyle(data: JsonObject): Map<SyncPart,StyleValues> {
    if (data.keys != setOf("schema","groups") || data["schema"] != JsonPrimitive(FORMAT) ||
        data.toString().length > 65536) throw InvalidStyles()
    val groups = data["groups"] as? JsonObject ?: throw InvalidStyles()
    return groups.entries.associate { (name,raw) ->
        val part = SyncPart.entries.find { it.name == name } ?: throw InvalidStyles()
        val obj = raw as? JsonObject ?: throw InvalidStyles()
        part to obj.mapValues { (k,v) ->
            if (v !is JsonPrimitive || !v.isString || StyleRules.part(k) != part ||
                !StyleRules.valid(k,v.content)) throw InvalidStyles()
            v.content
        }
    }
}

class EclipseCloud @Inject constructor(
    private val auth: AuthManager,
    private val profile: ProfileManager,
    private val api: Postgrest
) {
    internal val profiles get() = profile.profiles

    internal suspend fun sync(style: EclipseStyle, action: SyncAction = SyncAction.MERGE) {
        if (style.busy || style.account == null) return
        val selected = style.parts()
        if (selected.isEmpty()) { style.message = "Choose a category first."; return }
        fun checkSession() {
            check(auth.currentUserId == style.account && profile.activeProfileReady.value &&
                profile.activeProfileId.value == style.id && style.id in 1..ProfileManager.MAX_PROFILES)
        }
        val local = style.snapshot()
        val prefs = style.prefs
        val previous = prefs.getString("_baseline",null)
        val imported = SyncPart.entries.filter { prefs.getBoolean("_imported_$it",false) }.toSet()
        val generation = style.changed
        val auto = style.enabled()
        fun unchanged() {
            checkSession()
            check(generation == style.changed && selected == style.parts() && auto == style.enabled())
        }
        style.busy = true
        style.message = "Checking this profile…"
        try {
            val result = withTimeout(25000L) {
                withContext(Dispatchers.IO) {
                    val base = previous?.let { decodeStyle(Json.parseToJsonElement(it).jsonObject) }.orEmpty()
                    fun identity(platform: String) = buildJsonObject {
                        put("p_profile_id",style.id)
                        put("p_platform",platform)
                    }
                    suspend fun pull(platform: String = PLATFORM): SupabaseProfileSettingsBlob? {
                        checkSession()
                        val list = api.rpc("sync_pull_profile_settings_blob",identity(platform))
                            .decodeList<SupabaseProfileSettingsBlob>()
                        checkSession()
                        check(list.size <= 1 && list.all { it.profileId == style.id && !it.updatedAt.isNullOrBlank() })
                        return list.firstOrNull()
                    }
                    val remote = pull()
                    val current = remote?.let { decodeStyle(it.settingsJson) }.orEmpty()
                    val legacy = if (StyleRules.needsLegacy(if (action == SyncAction.MERGE) selected - imported else selected,base,current,action)) {
                        pull(LEGACY_PLATFORM)?.let { decodeStyle(it.settingsJson) }.orEmpty()
                    } else emptyMap()
                    val plan = StyleRules.plan(selected,base,local,current,legacy,action,imported)
                    val updated = plan.cloud
                    if (action == SyncAction.RESTORE && plan.accepted.isEmpty()) throw MissingStyles()
                    if (action != SyncAction.RESTORE && updated != current) {
                        val doc = encodeStyle(updated)
                        check(decodeStyle(doc) == updated)
                        val request = buildJsonObject {
                            identity(PLATFORM).forEach { (k,v) -> put(k,v) }
                            put("p_settings_json",doc)
                            put("p_expected_updated_at",remote?.updatedAt?.let { JsonPrimitive(it) } ?: JsonNull)
                        }
                        withContext(Dispatchers.Main.immediate) { unchanged() }
                        checkSession()
                        api.rpc("sync_push_profile_settings_blob_guarded",request)
                        val verified = pull() ?: error("Update unavailable")
                        check(verified.settingsJson == doc)
                    }
                    Triple(plan.accepted,encodeStyle(plan.baseline).toString(),plan.accepted.keys - plan.baseline.keys)
                }
            }
            unchanged()
            val edit = prefs.edit()
            val accepted = result.first
            result.third.forEach { edit.putBoolean("_imported_$it",true) }
            val next = accepted.values.flatMap { it.entries }.associate { it.key to it.value }
            local.keys.filter { StyleRules.part(it) in accepted.keys && it !in next }.forEach { edit.remove(it) }
            next.forEach { (k,v) -> if (local[k] != v) style.set(edit,k,v) }
            // Main-thread preference callbacks must refresh the UI without triggering a second upload.
            style.applyingCloud = true
            try {
                edit.putString("_baseline",result.second).putLong("_last",System.currentTimeMillis()).apply()
            } finally {
                style.applyingCloud = false
            }
            style.message = if (action == SyncAction.RESTORE) "Restored available cloud settings." else "In sync"
        } catch (e: TimeoutCancellationException) {
            style.message = "Sync timed out. Try again."
        } catch (e: CancellationException) {
            style.message = "Sync paused."
            throw e
        } catch (_: StyleConflict) {
            style.message = "Changes conflict. Choose Restore or Upload to resolve."
        } catch (_: MissingStyles) {
            prefs.edit().putBoolean("_checkedImport",true).apply()
            style.message = "No cloud copy for these categories."
        } catch (_: InvalidStyles) {
            style.message = "Unsupported settings data. Local choices kept."
        } catch (_: Exception) {
            style.message = "Sync unconfirmed. Check the connection or server support and retry."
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
    style.syncRevision
    val enabled = ready && account != null && style.enabled()
    // On a new TV import once, read-only, without enabling background uploads.
    // Local edits or a profile change during the request veto application of the result.
    LaunchedEffect(style,ready) {
        if (ready && account != null && !style.enabled() && !style.prefs.contains("_baseline") &&
            !style.prefs.contains("_checkedImport") && style.changed == 0) {
            service.sync(style,SyncAction.RESTORE)
        }
    }
    LaunchedEffect(style,enabled,lifecycle) {
        if (enabled) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            launch {
                delay(1800)
                while (isActive) {
                    service.sync(style)
                    delay(180000)
                }
            }
            launch {
                @OptIn(kotlinx.coroutines.FlowPreview::class)
                snapshotFlow { style.changed }.drop(1).debounce(1800L).collect {
                    while (style.busy) delay(250)
                    service.sync(style)
                }
            }
        }
    }
    CompositionLocalProvider(LocalStyle provides style, LocalEclipseCloud provides service, content = content)
}
