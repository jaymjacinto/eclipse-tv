package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.EclipseChoice
import com.nuvio.tv.Lagoon
import com.nuvio.tv.core.player.EclipseSmart
import com.nuvio.tv.domain.model.*
import kotlinx.coroutines.delay

@Composable
internal fun EclipseExtras(rows: List<CatalogRow>) {
    val context = LocalContext.current
    val eclipseStyle = com.nuvio.tv.LocalStyle.current
    val prefs = EclipseBrowse.prefs(context)
    var ambient by remember(eclipseStyle,eclipseStyle.revision) { mutableStateOf(eclipseStyle.prefs.getBoolean("ambient",false)) }
    DisposableEffect(eclipseStyle) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { settings,key ->
            if (key == "ambient") ambient = settings.getBoolean("ambient",false)
        }
        eclipseStyle.prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { eclipseStyle.prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var idle by remember { mutableStateOf(false) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val view = androidx.compose.ui.platform.LocalView.current
    if (ambient && Look.read("idle") == 0 && !EclipseBrowse.open && !EclipseBrowse.quick && rows.isNotEmpty()) {
        LaunchedEffect(Unit) {
            EclipseBrowse.lastInput = android.os.SystemClock.elapsedRealtime()
            while (true) {
                delay(5000)
                if (!view.hasWindowFocus() || !lifecycle.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                    EclipseBrowse.lastInput = android.os.SystemClock.elapsedRealtime()
                } else if (android.os.SystemClock.elapsedRealtime() - EclipseBrowse.lastInput > 120000) idle = true
            }
        }
        if (idle) {
            val pool = remember(rows) { rows.asSequence().flatMap { it.items.asSequence() }.filter { !it.background.isNullOrBlank() }.take(60).toList() }
            fun wake() { idle = false; EclipseBrowse.lastInput = android.os.SystemClock.elapsedRealtime() }
            if (pool.isNotEmpty()) Dialog(::wake,DialogProperties(usePlatformDefaultWidth = false)) {
                var index by remember { mutableIntStateOf(0) }
                LaunchedEffect(pool) { while(true) { delay(18000); index = (index+1)%pool.size } }
                val item = pool[index % pool.size]
                val focus = remember { FocusRequester() }
                Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyUp) wake()
                    true
                }) {
                    AsyncImage(item.background,null,Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    EclipseChoice(item.name,Modifier.align(Alignment.BottomStart).padding(32.dp).focusRequester(focus)) { wake() }
                }
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
        }
    }
}

@Composable
internal fun EclipseCustomize(close:()->Unit) {
    val context = LocalContext.current
    val eclipseStyle = com.nuvio.tv.LocalStyle.current
    val prefs = EclipseBrowse.prefs(context)
    var ambient by remember(eclipseStyle,eclipseStyle.revision) { mutableStateOf(eclipseStyle.prefs.getBoolean("ambient",false)) }
    val first = remember { FocusRequester() }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.width(610.dp).background(Color(0xFF141416),androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .padding(22.dp).verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Customize Eclipse",color = Lagoon,fontSize = 23.sp)
            val id = com.nuvio.tv.LocalViewerId.current
            val style = eclipseStyle.prefs
            Text("App colors",color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Spotlight", "Use profile theme").forEachIndexed { i, name ->
                    EclipseChoice(name, selected = Look.read("palette") == i) { Look.select(style, "palette", i) }
                }
            }
            Text("Eclipse accent",color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                com.nuvio.tv.accentNames.forEachIndexed { i,name ->
                    EclipseChoice(name,if (i == 0) Modifier.focusRequester(first) else Modifier,selected = Lagoon == com.nuvio.tv.accents[i]) {
                        com.nuvio.tv.Lagoon = com.nuvio.tv.accents[i]
                        style.edit().putInt("accent",i).apply()
                    }
                }
            }
            com.nuvio.tv.ScenePicker(true)
            com.nuvio.tv.ScenePicker(false)
            Look.controls()
            Text("Artwork",color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Auto","Performance","Balanced","Cinematic","OLED").forEachIndexed { i,name ->
                    EclipseChoice(name,selected = EclipsePreferences.mode(context)==i) {
                        EclipsePreferences.select(context,i)
                    }
                }
            }
            Text("Performance reduces backdrop resolution and disables carousel effects.",
                color = Color.LightGray, fontSize = 13.sp)
            EclipseChoice(if (ambient) "Ambient after 2 min · On" else "Ambient after 2 min · Off",selected = ambient) {
                ambient = !ambient
                eclipseStyle.prefs.edit().putBoolean("ambient",ambient).apply()
            }
            if (Look.read("idle") != 0) Text("Cinema Mode takes priority over Ambient.",color = Lagoon)
            var portraits by remember { mutableStateOf(prefs.getBoolean("wikiPortraits", false)) }
            EclipseChoice("Wikipedia portraits · " + if (portraits) "On" else "Off", selected = portraits) {
                portraits = !portraits
                prefs.edit().putBoolean("wikiPortraits", portraits).apply()
            }
            Text("For missing photos, send credit names to Wikipedia. Applies to all profiles.",
                color = Color.LightGray, fontSize = 14.sp)
            EclipseChoice("Done") { close() }
        }
        LaunchedEffect(Unit) { first.requestFocus() }
    }
}

@Composable
internal fun EclipseSmartPlay(close: () -> Unit) {
    val prefs = EclipseBrowse.prefs(LocalContext.current)
    val first = remember { FocusRequester() }
    var flags by remember { mutableStateOf(EclipseSmart.flags) }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.width(610.dp).background(Color(0xFF141416),androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .padding(22.dp).verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Smart Play",color = Lagoon,fontSize = 18.sp)
            Text("Enable autoplay in Playback. Preferences use stream labels and apply across profiles.",color = Color.LightGray,fontSize = 14.sp)
            listOf(listOf("4K","HDR","Dolby Vision","Atmos"),listOf("Skip CAM","Skip HEVC","Skip DV","Retry source"),listOf("Match TV","Remember source")).forEach { group ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    group.forEach { tag ->
                        EclipseChoice(tag, if (tag == "4K") Modifier.focusRequester(first) else Modifier, selected = tag in flags) {
                            flags = if (tag in flags) flags - tag else (flags + tag) - when(tag) {
                                "Skip DV" -> "Dolby Vision"; "Dolby Vision" -> "Skip DV"; else -> ""
                            }
                            EclipseSmart.flags = flags
                            prefs.edit().putStringSet("smart",flags).apply()
                        }
                    }
                }
            }
            var limit by remember { mutableIntStateOf(EclipseSmart.maxGB) }
            var audio by remember { mutableStateOf(EclipseSmart.audio) }
            Text("Maximum reported size",color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(0,5,10,20,40,80).forEach { gb ->
                    EclipseChoice(if (gb==0) "Any" else "$gb GB",selected = limit==gb) {
                        limit = gb
                        EclipseSmart.maxGB = gb
                        prefs.edit().putInt("maxGB",gb).apply()
                    }
                }
            }
            Text("Preferred language in stream labels",color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("Any","English","Spanish","Tagalog","Japanese").forEach { tag ->
                    EclipseChoice(tag,selected = audio == tag) {
                        audio = tag
                        EclipseSmart.audio = tag
                        prefs.edit().putString("audioHint",tag).apply()
                    }
                }
            }
            EclipseChoice("Done") { close() }
        }
        LaunchedEffect(Unit) { first.requestFocus() }
    }
}
