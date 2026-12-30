package com.nuvio.tv

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import androidx.tv.material3.Text
import com.nuvio.tv.live.LocalLive
import com.nuvio.tv.live.Line
import com.nuvio.tv.live.LiveSwitch
import com.nuvio.tv.live.Panel
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

@Composable
internal fun EclipseSyncDialog(close: () -> Unit) {
    val style = LocalStyle.current
    val profiles by LocalEclipseCloud.current.profiles.collectAsState()
    val name = profiles.firstOrNull { it.id == style.id }?.name?.takeIf { it.isNotBlank() }
        ?: "Profile ${style.id}"
    key(style) { SyncHome(style,name,close) }
}

@Composable
private fun SyncPanel(style: EclipseStyle, name: String, close: () -> Unit) {
    val service = LocalEclipseCloud.current
    val scope = rememberCoroutineScope()
    val start = remember { FocusRequester() }
    var confirm by remember { mutableStateOf<SyncAction?>(null) }
    var review by remember { mutableStateOf<SyncReview?>(null) }
    var automatic by remember { mutableStateOf(false) }
    val prefs = style.prefs
    val local = remember(style.revision) { style.snapshot() }
    val selected = remember(style.syncRevision) { style.parts() }
    val copy = style.cloudCopy
    val action = confirm
    val signedIn = style.account != null
    val canRestore = selected.any { copy?.available?.containsKey(it) == true }
    val soft = Color(0xffbbcedc)
    val last = prefs.getLong("_last",0)
    fun back() {
        if (style.busy && signedIn) return
        if (confirm != null) confirm = null else close()
    }
    fun choose(which: SyncAction, enable: Boolean = false) {
        if (style.busy) return
        if (selected.isEmpty()) { style.message = "Select a category first."; return }
        if (copy == null) { scope.launch { service.inspect(style) }; return }
        if (which == SyncAction.RESTORE && !canRestore) {
            style.message = "Nothing to restore. Save the selected categories on your other TV first."
            return
        }
        automatic = enable
        review = SyncReview(copy,local,selected)
        confirm = which
    }

    DisposableEffect(style) {
        style.reviewing = true
        onDispose { style.reviewing = false }
    }
    LaunchedEffect(style) {
        if (signedIn) {
            snapshotFlow { style.busy }.first { !it }
            service.inspect(style)
        }
    }
    Dialog(onDismissRequest = { back() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.width(788.dp).padding(vertical = 12.dp)
            .eclipseGlass(RoundedCornerShape(20.dp),opacity=.98f)
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp,vertical = 17.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Appearance & layout",fontWeight = FontWeight.Bold,fontSize = 24.sp,color = Color.White)
                Text(if (signedIn) "$name  ·  Profile ${style.id}" else "Guest",Modifier.weight(1f),
                    color = Lagoon,fontSize = 15.sp,maxLines = 1,overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (signedIn && action == null) {
                    EclipseChoice("Refresh") { if (!style.busy) scope.launch { service.inspect(style) } }
                }
                EclipseChoice(if (action == null) "Back" else "Back",if (signedIn) Modifier else Modifier.focusRequester(start)) { back() }
            }
            if (!signedIn) {
                Text("Open Accounts → Account on the main profile to sign in. Use the same Nuvio account and profile on both TVs.",color = soft,fontSize = 16.sp)
            } else {
                Text("Select the appearance categories to sync with this profile.",color=soft,fontSize=14.sp)
                if (action == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SyncButton("Save to cloud","Use this TV’s settings on other TVs",
                            Modifier.weight(1f).focusRequester(start)) { choose(SyncAction.UPLOAD) }
                        SyncButton("Restore to this TV","Use the settings saved on another TV",
                            Modifier.weight(1f)) { choose(SyncAction.RESTORE) }
                    }
                } else {
                    val question = when {
                        action == SyncAction.RESTORE -> "Apply the selected cloud settings to $name on this TV? Missing categories stay unchanged."
                        action == SyncAction.UPLOAD -> "Replace the selected cloud categories for $name with this TV’s settings? Other TVs may receive them."
                        automatic -> "Keep these settings in sync while Eclipse is open? On first sync, existing cloud settings win. Missing categories will be saved."
                        else -> "Merge changes on both sides? On first sync, existing cloud settings win. Missing categories will be saved."
                    }
                    Text(question,color = Color.White,fontSize = 15.sp,fontWeight = FontWeight.Medium)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    SyncCell("CATEGORY",.30f,soft)
                    SyncCell("THIS TV",.26f,soft)
                    SyncCell("CLOUD COPY",.26f,soft)
                    SyncCell("COMPARISON",.18f,soft)
                }
                SyncPart.entries.forEach { part ->
                    val included = part in selected
                    val left = local.group(part)
                    val right = copy?.available?.get(part)
                    val count = right?.let { left.differences(it) }
                    val diff = when {
                        !included -> "Skipped"
                        copy == null -> "—"
                        right == null -> "Not saved"
                        count == 0 -> "Matches"
                        else -> "$count different"
                    }
                    var focused by remember { mutableStateOf(false) }
                    val ink = if (focused) Color.Black else if (included) Color.White else soft
                    val select = if (action != null) Modifier else Modifier.clickable {
                        if (!style.busy) {
                            prefs.edit().putBoolean("_sync_$part",!included).apply()
                            style.message = if (included) "Skipped on this TV. Saved settings stay in the cloud."
                                else "Included. Choose Save or Restore to apply."
                        }
                    }
                    Row(Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                        .eclipseGlass(RoundedCornerShape(9.dp),focused=focused,selected=included,solidFocus=true).then(select)
                        .padding(horizontal = 12.dp,vertical = 9.dp),verticalAlignment = Alignment.CenterVertically) {
                        SyncCell((if (included) "✓   " else "○   ") + part.title,.30f,ink)
                        SyncCell(part.preview(left),.26f,ink)
                        SyncCell(if (right == null) "—" else (if (part in copy.legacy) "Old · " else "") + part.preview(right),.26f,ink)
                        SyncCell(diff,.18f,if (focused || !included || right == null) ink else Lagoon)
                    }
                }
                if (action == null) {
                    Text(style.message.ifBlank { "Select a row to include or skip it on this TV." },fontSize = 14.sp,
                        color = if (style.busy) soft else Lagoon)
                    Row(verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        EclipseChoice("Auto sync  ·  " + if (style.enabled()) "On" else "Off",selected = style.enabled()) {
                            if (!style.busy) {
                                if (style.enabled()) {
                                    prefs.edit().putBoolean("_auto",false).apply()
                                    style.message = "Auto sync is off on this TV."
                                } else choose(SyncAction.MERGE,true)
                            }
                        }
                        EclipseChoice("Merge now") { choose(SyncAction.MERGE) }
                        Text(if (last > 0) "Last verified here  ·  " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM,
                            DateFormat.SHORT).format(Date(last)) else "Choose a category to include or skip it.",
                            color = soft,fontSize = 12.sp)
                    }
                } else {
                    if (copy != null && copy.legacy.keys.any { it in selected } && action != SyncAction.UPLOAD)
                        Text("Old indicates a category from a previous Eclipse backup.",fontSize = 13.sp,color = soft)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        EclipseChoice("Cancel",Modifier.focusRequester(start)) { confirm = null }
                        EclipseChoice(when (action) {
                            SyncAction.UPLOAD -> "Save this TV’s settings"
                            SyncAction.RESTORE -> "Restore from cloud"
                            SyncAction.MERGE -> if (automatic) "Enable auto sync" else "Merge now"
                        },selected = true) {
                            val checked = review ?: return@EclipseChoice
                            if (!style.busy) {
                                confirm = null
                                scope.launch {
                                    service.sync(style,action,checked)
                                    if (automatic && style.verified) prefs.edit().putBoolean("_auto",true).apply()
                                }
                            }
                        }
                    }
                }
            }
        }
        LaunchedEffect(action) { start.requestFocus() }
    }
}

@Composable
private fun RowScope.SyncCell(label: String, fraction: Float, ink: Color) {
    Text(label,Modifier.weight(fraction),color = ink,fontSize = 13.sp,fontWeight = FontWeight.Medium,
        maxLines = 1,overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}

@Composable
private fun SyncButton(title: String, detail: String, modifier: Modifier, click: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier.onFocusChanged { focused = it.isFocused }
        .eclipseGlass(RoundedCornerShape(12.dp),focused=focused,solidFocus=true)
        .clickable(onClick = click).padding(horizontal = 14.dp,vertical = 10.dp)) {
        Text(title,color = if (focused) Color.Black else Color.White,fontSize = 17.sp,fontWeight = FontWeight.Bold)
        Text(detail,color = if (focused) Color(0xff202023) else Color(0xffc1d3df),fontSize = 13.sp)
    }
}

private fun SyncPart.preview(data: StyleValues): String {
    fun read(key: String, default: Int = 0) = data[key]?.toIntOrNull() ?: default
    if (data.isEmpty()) return "Defaults"
    return when (this) {
        SyncPart.COLORS -> accentNames[read("accent")] + " · " + sceneName(read("gradient_collections",5))
        SyncPart.HOME -> com.nuvio.tv.ui.screens.home.homeArt(data).let { art ->
            val sizes = listOf("Row","S","M","L","C","XL")
            "${art.mode.label} · ${sizes[art.banner]}/${sizes[art.poster]}"
        }
        SyncPart.COLLECTIONS -> (data["layout"] ?: "AUTO").lowercase().replaceFirstChar { it.uppercase() } +
            " · " + listOf("Small","Medium","Large")[read("collection_banner",read("collection_scale",1))]
        SyncPart.MOTION -> {
            val style = NavStyle.fromPreference(read("nav_style", NavStyle.default.ordinal))
            if (style.adjustable) style.label + " · " + read("nav_opacity", 86) + "%" else style.label
        }
    }
}

/** Resolve only the named test packages, locally, when someone visits the sync panel. */
@Composable
private fun EarlierSportsPreviews() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val earlier by produceState<List<Int>>(emptyList(), context) {
        value = withContext(Dispatchers.IO) {
            (24 downTo 17).mapNotNull { slot ->
                val id = "tv.eclipse.preview.sportshub.test$slot"
                if (id == context.packageName) return@mapNotNull null
                runCatching {
                    @Suppress("DEPRECATION")
                    val info=context.packageManager.getPackageInfo(id, 0)
                    if(info.applicationInfo?.enabled!=true)null
                    else info.versionName?.substringAfter("sportshub.", "")?.toIntOrNull() ?: slot
                }.getOrNull()
            }
        }
    }
    if (earlier.isNotEmpty()) {
        Text("Other Sports previews on this TV · " + earlier.joinToString() +
            ". Keep the app with your working channels.",
            color=Color(0xffc5c5cb),fontSize=13.sp)
    }
}

@Composable
private fun SyncHome(style:EclipseStyle,name:String,close:()->Unit) {
    val live=LocalLive.current
    val service=LocalEclipseCloud.current
    val prefs=style.prefs
    val scope=rememberCoroutineScope()
    val first=remember { FocusRequester() }
    var detail by remember { mutableStateOf("") }
    var review by remember(live) { mutableStateOf<com.nuvio.tv.live.LiveStore.SourceReview?>(null) }
    var note by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    if(detail=="appearance") {
        SyncPanel(style,name) { detail="" }
        return
    }
    val sports=remember(style.revision) { prefs.getBoolean("hub_sync",true) }
    val last=remember(style.syncRevision) { prefs.getLong("_last",0L) }
    val soft=Color(0xffc5c5cb)
    fun checkTime(time:Long)=if(time<=0L) "Awaiting first check" else
        "Last verified "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(time))
    fun state(on:Boolean,retry:Boolean,time:Long)=when {
        !on -> "Off on this device"
        retry -> "Retrying automatically · "+checkTime(time)
        else -> checkTime(time)
    }
    Dialog(onDismissRequest=close, properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Column(Modifier.width(704.dp).padding(vertical=14.dp)
            .eclipseGlass(RoundedCornerShape(20.dp),opacity=.98f)
            .verticalScroll(rememberScrollState()).padding(21.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Text("Eclipse Sync",color=Color.White,fontSize=24.sp,fontWeight=FontWeight.Bold)
                Text(if(style.account==null)"Guest" else name,Modifier.weight(1f),color=Lagoon,fontSize=16.sp,maxLines=1)
                if(style.account!=null) EclipseChoice("Check now",Modifier.focusRequester(first)) {
                    // The foreground poller conflates presses into one follow-up check.
                    live.requestSources()
                    style.syncRequest++
                }
                EclipseChoice("Close",if(style.account==null)Modifier.focusRequester(first) else Modifier,action=close)
            }
            if(style.account==null) {
                Text("Sign in under Accounts to restore your playlists and profile.",color=soft,fontSize=15.sp)
            } else {
                Column(Modifier.fillMaxWidth().background(androidx.compose.ui.graphics.lerp(Color(0xff242428),Lagoon,.09f),
                    RoundedCornerShape(12.dp)).padding(14.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text("Playlists, guides & sign-ins  ·  All profiles",color=Color.White,fontSize=16.sp,fontWeight=FontWeight.Bold)
                    Text(live.sourceStatus,color=Lagoon,fontSize=15.sp)
                    if (live.sources.any { !it.onlyGuide }) {
                        if (!live.enabled) {
                            Line("Playlists saved on this TV", "Turn on Live TV  ›") {
                                if (!live.enabled) live.toggle()
                            }
                        } else if (!live.busy && live.lineup.isEmpty()) {
                            Line("Playlists saved · No channels loaded", "Refresh channels  ›") {
                                if (!live.busy) live.refresh()
                            }
                        }
                    }
                    live.sourceReview?.let { pending ->
                        Line(if(pending.merge)"Keep both lists" else "Repair from this TV",
                            if(live.linking || live.busy)"Please wait" else "Review  ›") {
                            if(!live.linking && !live.busy)review=pending
                        }
                    }
                    Text(if(live.lastSourceSync==0L)"No verified playlist sync yet" else checkTime(live.lastSourceSync),
                        color=soft,fontSize=12.sp)
                    if (BuildConfig.APPLICATION_ID.startsWith("tv.eclipse.preview.sportshub.") &&
                        (!live.recoveryReady || live.sources.none { !it.onlyGuide })) EarlierSportsPreviews()
                }
                Text("This profile",color=Lagoon,fontSize=15.sp,fontWeight=FontWeight.Bold)
                LiveSwitch("Live TV · Favorites, guide & playback",live.autoSettingsSync,live::enableSettingsSync)
                Text(if(live.autoSettingsSync && live.settingsTooLarge)"Saved on this TV only. Too many hidden channels to sync. Hide whole groups instead."
                    else state(live.autoSettingsSync,live.settingsPending,live.liveVerified),color=soft,fontSize=12.sp)
                LiveSwitch("Sports · Follows, scores & layout",sports) { prefs.edit().putBoolean("hub_sync",it).apply() }
                Text(state(sports,live.sportsPending,live.sportsVerified),color=soft,fontSize=12.sp)
                Line("Appearance, Home, Collections & navigation",if(style.enabled())"On   ›" else "Off   ›"){detail="appearance"}
                Text(if(style.busy)"Checking appearance…" else if(style.enabled() && !style.verified && style.message.isNotBlank())
                    style.message else state(style.enabled(),false,last),color=soft,fontSize=12.sp)
                Text("Live TV and Sports tab visibility stays on this device.",color=soft,fontSize=13.sp)
                Line("Manage Live TV preferences","Advanced   ›") { if(!saving) detail="preferences" }
                if(note.isNotEmpty()) Text(note,color=Lagoon,fontSize=14.sp)
            }
        }
        LaunchedEffect(Unit){ first.requestFocus() }
    }
    review?.let { pending ->
        Panel(if(pending.merge)"Keep both lists?" else "Repair playlist sync?",{review=null}) {
            val count=pending.local.local.count { !it.onlyGuide }
            Text("This TV · $count playlists",color=Lagoon,fontSize=15.sp)
            Text(when {
                pending.merge -> "Combine this TV’s playlists and guides with the account list. Other devices may see previously removed playlists again."
                pending.remote==null -> "Create a new account backup from this TV’s playlists, guides and sign-ins for all profiles."
                else -> "Save a separate copy of the unreadable backup, then replace the active account backup with this TV’s playlists, guides and sign-ins for all profiles. Other devices will use this TV’s list."
            },color=Color.White,fontSize=15.sp)
            Line("Cancel","") { review=null }
            Line(if(pending.merge)"Combine lists" else "Use this TV’s list","") {
                review=null
                scope.launch { live.syncSources(service,pending) }
            }
        }
    }
    if(detail=="preferences") {
        Panel("Live TV preferences",{detail=""}) {
            Text("Only favorites, guide and playback settings change. Playlists and sign-ins sync automatically.",color=soft,fontSize=14.sp)
            Line("Cancel","") { detail="" }
            Line("Save preferences") { detail="save" }
            Line("Restore preferences") { detail="restore" }
        }
    } else if(detail=="save" || detail=="restore") {
        val upload=detail=="save"
        Panel(if(upload)"Replace cloud preferences?" else "Replace local preferences?",{detail=""}) {
            Line("Cancel","") { detail="" }
            Line("Confirm","") {
                val original=live.options
                detail=""
                saving=true
                note="Checking preferences…"
                scope.launch {
                    try {
                        val result=service.livePreferences(style,original.takeIf { upload })
                        check(live.options==original)
                        if(!upload) live.change(result)
                        live.liveVerified=System.currentTimeMillis()
                        prefs.edit().putLong("_liveVerified",live.liveVerified).apply()
                        note=if(upload)"Live TV preferences saved." else "Live TV preferences restored."
                    } catch(e:kotlinx.coroutines.CancellationException){throw e}
                    catch(_:NoSuchElementException){note="No saved Live TV preferences yet."}
                    catch(_:Exception){note="Could not verify preferences. Check your account and try again."}
                    finally {saving=false}
                }
            }
        }
    }
}
