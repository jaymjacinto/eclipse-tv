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

@Composable
internal fun EclipseSyncEntry(button: (@Composable (() -> Unit) -> Unit)? = null) {
    val style = LocalStyle.current
    if (style.account == null) return
    val profiles by LocalEclipseCloud.current.profiles.collectAsState()
    val name = profiles.firstOrNull { it.id == style.id }?.name?.takeIf { it.isNotBlank() }
        ?: "Profile ${style.id}"
    style.syncRevision
    var open by remember(style) { mutableStateOf(false) }
    if (button != null) button { open = true } else com.nuvio.tv.ui.screens.settings.SettingsActionRow("Eclipse Sync",
        "Appearance and card layouts for $name",if (style.enabled()) "Automatic" else "Manual",
        onClick = { open = true })
    if (open) key(style) { SyncPanel(style, name) { open = false } }
}

@Composable
private fun SyncPanel(style: EclipseStyle, name: String, close: () -> Unit) {
    val service = LocalEclipseCloud.current
    val scope = rememberCoroutineScope()
    val start = remember { FocusRequester() }
    var confirm by remember { mutableStateOf<SyncAction?>(null) }
    style.syncRevision
    val prefs = style.prefs
    val last = prefs.getLong("_last",0)
    fun run(action: SyncAction) {
        if (!style.busy) scope.launch { service.sync(style,action) }
    }
    Dialog(onDismissRequest = { if (confirm != null) confirm = null else close() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.width(680.dp).background(Color(0xff091218),RoundedCornerShape(18.dp))
            .verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Eclipse Sync",Modifier.weight(1f),fontSize = 25.sp,color = Color.White,fontWeight = FontWeight.Bold)
                EclipseChoice("Close",action = close)
            }
            Text("Restore uses this profile’s saved Eclipse TV settings, including synced 1.2.2 categories when no newer copy exists. Automatic sync is optional on each TV.",
                color = Color.LightGray,fontSize = 14.sp)
            if (confirm == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EclipseChoice("Automatic  ·  " + if (style.enabled()) "On" else "Off",Modifier.focusRequester(start),style.enabled()) {
                        if (!style.busy) prefs.edit().putBoolean("_auto",!style.enabled()).apply()
                    }
                    EclipseChoice("Sync now") { run(SyncAction.MERGE) }
                    EclipseChoice("Restore") { if (!style.busy) confirm = SyncAction.RESTORE }
                    EclipseChoice("Upload") { if (!style.busy) confirm = SyncAction.UPLOAD }
                }
                Text("Categories",color = Color.White,fontSize = 16.sp,fontWeight = FontWeight.Bold)
                SyncPart.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { part ->
                            val on = part in style.parts()
                            EclipseChoice(part.title + if (on) "  ·  On" else "  ·  Off",Modifier.weight(1f),on) {
                                if (!style.busy) {
                                    prefs.edit().putBoolean("_sync_$part",!on).apply()
                                    style.changed++
                                }
                            }
                        }
                    }
                }
            } else {
                val restore = confirm == SyncAction.RESTORE
                Text(if (restore) "Restore the selected settings for $name on this TV from the cloud?"
                     else "Replace the selected cloud settings for $name with this TV’s choices? Other TVs using this profile may receive these changes.",
                     color = Color.White,fontSize = 16.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EclipseChoice("Cancel",Modifier.focusRequester(start)) { confirm = null }
                    EclipseChoice(if (restore) "Restore from cloud" else "Upload this TV’s settings") {
                        val action = confirm
                        confirm = null
                        if (action != null) run(action)
                    }
                }
            }
            Text(style.message.ifBlank { "Sync now to check this profile’s settings" },color = Lagoon,fontSize = 14.sp)
            Text("Last confirmed sync  ·  " + if (last > 0) DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(Date(last)) else "Never",
                color = Color.LightGray,fontSize = 13.sp)
        }
        LaunchedEffect(confirm) { start.requestFocus() }
    }
}
