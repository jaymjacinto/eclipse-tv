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
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

@Composable
internal fun EclipseSyncDialog(close: () -> Unit) {
    val style = LocalStyle.current
    val profiles by LocalEclipseCloud.current.profiles.collectAsState()
    val name = profiles.firstOrNull { it.id == style.id }?.name?.takeIf { it.isNotBlank() }
        ?: "Profile ${style.id}"
    key(style) { SyncPanel(style, name, close) }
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
            .background(Color(0xff141417),RoundedCornerShape(20.dp))
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp,vertical = 17.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Eclipse Sync",fontWeight = FontWeight.Bold,fontSize = 24.sp,color = Color.White)
                Text(if (signedIn) "$name  ·  Profile ${style.id}" else "Guest",Modifier.weight(1f),
                    color = Lagoon,fontSize = 15.sp,maxLines = 1,overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (signedIn && action == null) {
                    EclipseChoice("Refresh") { if (!style.busy) scope.launch { service.inspect(style) } }
                }
                EclipseChoice(if (action == null) "Close" else "Back",if (signedIn) Modifier else Modifier.focusRequester(start)) { back() }
            }
            if (!signedIn) {
                Text("Open Accounts → Account on the main profile to sign in. Use the same Nuvio account and profile on both TVs.",color = soft,fontSize = 16.sp)
            } else {
                val source = when {
                    copy?.code == null -> if (copy == null) "Checking backup" else "No backup"
                    copy.current.isEmpty() -> "Older backup"
                    copy.sender == style.tvCode || (copy.stamp != null && copy.stamp == prefs.getString("_sent",null)) -> "From this TV"
                    copy.sender != null -> "From TV ${copy.sender}"
                    else -> "Source unavailable"
                }
                val date = copy?.let { it.time ?: it.legacyTime }?.let {
                    runCatching { DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT)
                        .format(Date.from(java.time.OffsetDateTime.parse(it).toInstant())) }.getOrNull()
                }
                Text(listOfNotNull("This TV  ${style.tvCode}",source,date,copy?.code?.let { "Copy $it" }).joinToString("   ·   "),
                    color = soft,fontSize = 13.sp,maxLines = 1)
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
                    val fill = if (focused) Lagoon else if (included) Color(0xff2A2A2D) else Color(0xff1C1C1F)
                    val select = if (action != null) Modifier else Modifier.clickable {
                        if (!style.busy) {
                            prefs.edit().putBoolean("_sync_$part",!included).apply()
                            style.message = if (included) "Skipped on this TV. Saved settings stay in the cloud."
                                else "Included. Choose Save or Restore to apply."
                        }
                    }
                    Row(Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                        .background(fill,RoundedCornerShape(9.dp)).then(select)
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
        .background(if (focused) Lagoon else Color(0xff323235),RoundedCornerShape(12.dp))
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
        SyncPart.HOME -> com.nuvio.tv.ui.screens.home.ArtStyle.entries[read("art_style")].label +
            " · " + listOf("art_banner","art_poster").joinToString("/") { key ->
                listOf("Row","S","M","L","C","XL")[read(key)]
            }
        SyncPart.COLLECTIONS -> (data["layout"] ?: "AUTO").lowercase().replaceFirstChar { it.uppercase() } +
            " · " + listOf("Small","Medium","Large")[read("collection_banner",read("collection_scale",1))]
        SyncPart.MOTION -> NavStyle.entries[read("nav_style",1)].label + " · " + read("nav_opacity",86) + "%"
    }
}
