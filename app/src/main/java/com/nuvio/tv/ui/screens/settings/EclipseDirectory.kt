package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.*
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.nuvio.tv.*
import com.nuvio.tv.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.input.key.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.EclipseChoice
import com.nuvio.tv.Lagoon
import com.nuvio.tv.LocalViewer

// A remote selection can replace the current subtree before the next frame.
// Retry only while the requesting screen is still in composition.
internal fun FocusRequester.trySettingsFocus():Boolean = try {
    requestFocus()
} catch(_:IllegalStateException){ false }

private val paper = Color(0xFFF4F7FC)
private val muted = Color(0xFFADBDCB)
private val ink = Color(0xFF141416)

private fun SettingsCategory.hint() = when(this) {
    SettingsCategory.APPEARANCE -> "Colors, artwork & motion"
    SettingsCategory.LAYOUT -> "Home rows & navigation"
    SettingsCategory.CONTENT_DISCOVERY -> "Add-ons, plugins & catalogs"
    SettingsCategory.MEDIA_SERVERS -> "Jellyfin & Emby"
    SettingsCategory.PLAYBACK -> "Smart Play, audio & subtitles"
    SettingsCategory.TRACKING -> "History & watchlists"
    SettingsCategory.WATCH_PARTY -> "Watch with friends"
    SettingsCategory.INTEGRATION -> "Metadata & linked services"
    SettingsCategory.LIVE_TV -> "Channels, guide & playback"
    SettingsCategory.ACCOUNT -> "Sign-in & sync"
    SettingsCategory.ECLIPSE_SYNC -> "Sync this profile’s appearance"
    SettingsCategory.PROFILES -> "Manage viewers"
    SettingsCategory.STARTUP -> "Launch, profiles & exit"
    SettingsCategory.ADVANCED -> "Network & diagnostics"
    SettingsCategory.ABOUT -> "Updates, credits & licenses"
    SettingsCategory.DEBUG -> "Developer tools"
    SettingsCategory.EXPERIENCE -> "Interface mode"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun EclipseSettingsFrame(header: Boolean, detail: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides SettingsScroll) {
        Box(Modifier.fillMaxSize()) {
            // Keep the static backdrop independent of scrolling and focus paint.
            Box(Modifier.fillMaxSize().graphicsLayer {}) {
                com.nuvio.tv.ui.components.TotalityBackdrop()
                val shade = remember(detail) {
                    Brush.verticalGradient(0f to ink.copy(.73f), .22f to ink.copy(if (detail) .80f else .23f),
                        .63f to ink.copy(.66f), 1f to ink.copy(.91f))
                }
                Spacer(Modifier.fillMaxSize().background(shade))
            }
            Box(Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp,
                top = if (header) 26.dp else 71.dp, bottom = 18.dp)) {
                content()
            }
        }
    }
}

private fun graphic(name:String) = when(name) {
    "Appearance" -> Icons.Outlined.Palette to "Theme, cards & layout"
    "Live TV" -> Icons.Outlined.LiveTv to "Playlists, guide & playback"
    "Playback" -> Icons.Outlined.PlayCircleOutline to "Video, audio & subtitles"
    "Home & Collections" -> Icons.Outlined.Layers to "Rows & artwork"
    "Accounts" -> Icons.Outlined.PeopleOutline to "Profiles & sync"
    "Connections" -> Icons.Outlined.Hub to "Media servers, metadata & trackers"
    else -> Icons.Outlined.Settings to "Updates & diagnostics"
}

@Composable
internal fun EclipseDirectory(sections: List<SettingsSectionSpec>, last: String?, open: (SettingsCategory) -> Unit) {
    val byId = sections.associateBy { it.category }
    val groups = eclipseGroups(byId.keys)
    val menu = LocalEclipseMenu.current
    val content = LocalContentFocusRequester.current
    var nested by rememberSaveable(LocalSettingsHome.current,LocalViewerId.current) { mutableStateOf("") }
    var anchor by rememberSaveable { mutableStateOf("") }
    val parent = groups.firstOrNull { it.first == nested }
    BackHandler(parent != null) { nested = "" }
    val first = remember(parent?.first) { FocusRequester() }
    val expanded = LocalSidebarExpanded.current
    val entry = Modifier.focusRequester(first).then(if (content != FocusRequester.Default) Modifier.focusRequester(content) else Modifier)
    val up = Modifier.onPreviewKeyEvent { e ->
        if (menu != null && e.key == Key.DirectionUp) {
            if (e.type == KeyEventType.KeyDown) menu()
            true
        } else false
    }
    if (parent?.first == "Appearance") {
        AppearanceStudio(entry.then(up)) { open(SettingsCategory.APPEARANCE) }
    } else {
        val destinations = parent?.second
        val count = destinations?.size ?: groups.size
        val selected = if (destinations == null) groups.indexOfFirst { it.first == anchor }
            else destinations.indexOfFirst { it.name == last }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(78.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(parent?.first ?: "Settings", fontSize = 46.sp, color = paper, fontWeight = FontWeight.Bold,
                    style = androidx.compose.ui.text.TextStyle(shadow = Shadow(Color.Black.copy(.72f), blurRadius = 8f)),
                    modifier = Modifier.weight(1f), maxLines = 1)
                if (parent == null) {
                    val name = LocalViewer.current
                    if (name.isNotBlank()) {
                        Box(Modifier.size(32.dp).background(Lagoon.copy(.18f), androidx.compose.foundation.shape.CircleShape),
                            contentAlignment = Alignment.Center) { Text(name.take(1).uppercase(),color = Lagoon,fontWeight=FontWeight.Bold) }
                        Spacer(Modifier.width(10.dp))
                        Text(name, color = paper, fontSize = 17.sp, maxLines = 1, modifier = Modifier.widthIn(max = 200.dp),overflow=TextOverflow.Ellipsis)
                    }
                } else EclipseChoice("‹  All settings") { nested = "" }
            }
            Spacer(Modifier.height(16.dp))
            val cols = if(count <= 2 || count == 4) 2 else 3
            val scroll = key(parent?.first) { rememberScrollState() }
            key(parent?.first) {
            Column(Modifier.weight(1f).verticalScroll(scroll)) {
            repeat((count + cols - 1) / cols) { r ->
                if(r > 0) Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth().height(154.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(cols) { c ->
                        val i = r*cols+c
                        if(i >= count) Spacer(Modifier.weight(1f)) else {
                            val spec = destinations?.getOrNull(i)?.let { byId[it] }
                            val name = spec?.title ?: groups.getOrNull(i)?.first.orEmpty()
                            val art = if (spec == null && name == "Accounts" && SettingsCategory.ACCOUNT !in byId)
                                Icons.Outlined.PeopleOutline to "Profile sync" else graphic(name)
                            DashboardTile(name, spec?.category?.hint() ?: art.second, spec?.icon ?: art.first,
                                Modifier.weight(1f).fillMaxHeight()
                                    .then(if (i == selected.coerceAtLeast(0)) entry else Modifier)
                                    .then(if (r == 0 && parent == null) up else Modifier)) {
                                if (spec != null) open(spec.category) else {
                                    anchor = name
                                    if (!opensSettingsGroup(name, groups[i].second.size)) open(groups[i].second.first())
                                    else nested = name
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            }
            }
            if (count > 6) {
                val more by remember(scroll) { derivedStateOf { scroll.canScrollForward } }
                Text(if (more) "↓   More settings" else "↑   Previous settings",
                    color = muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
    LaunchedEffect(first,expanded) {
        if(!expanded) repeat(4) {
            withFrameNanos { }
            if(first.trySettingsFocus())return@LaunchedEffect
        }
    }
}

@Composable
private fun DashboardTile(name:String, subtitle:String, icon:androidx.compose.ui.graphics.vector.ImageVector,
                          modifier:Modifier, action:()->Unit) {
    var focused by remember { mutableStateOf(false) }
    val fg = paper
    val shape = RoundedCornerShape(14.dp)
    val accent = Lagoon
    val amount = animateFloatAsState(if (focused) 1f else 0f, tween(110), label = "Dashboard focus")
    Row(modifier.onFocusChanged { focused = it.isFocused }
        .graphicsLayer()
        .drawWithCache {
            val outline = shape.createOutline(size,layoutDirection,this)
            val idle = Brush.linearGradient(listOf(Color(0xFF2C2C30),Color(0xFF222226)))
            val highlight = Brush.linearGradient(listOf(lerp(settingsCharcoal,accent,.24f),lerp(settingsCharcoal,accent,.40f)))
            val fine = Stroke(1.dp.toPx())
            val ring = Stroke(2.dp.toPx())
            onDrawBehind {
                val t = amount.value
                drawOutline(outline,idle)
                if(t<1f) drawOutline(outline,fg.copy(.09f * (1f-t)), style=fine)
                if(t>0f) {
                    drawOutline(outline,highlight,alpha=t)
                    drawOutline(outline,accent,alpha=t,style=ring)
                }
            }
        }
        .clickable(interactionSource=null,indication=null,onClick=action)
        .padding(horizontal = 16.dp),verticalAlignment=Alignment.CenterVertically) {
        Icon(icon,null,Modifier.size(42.dp),tint = fg)
        Spacer(Modifier.width(11.dp))
        Box(Modifier.width(1.dp).height(61.dp).background(fg.copy(.64f)))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(name, fontWeight=FontWeight.Bold,fontSize=22.sp,lineHeight=24.sp,
                color=fg,maxLines=2,overflow=TextOverflow.Ellipsis)
            Spacer(Modifier.height(5.dp))
            Text(subtitle,fontSize=15.sp,lineHeight=18.sp,color=fg.copy(.92f),maxLines=2,overflow=TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun EclipseTopic(spec: SettingsSectionSpec, group: String, close: () -> Unit, detail: @Composable () -> Unit) {
    val entry = remember { FocusRequester() }
    var entered by remember(spec.category) { mutableStateOf(false) }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.width(184.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            EclipseChoice("‹  All settings") { close() }
            Spacer(Modifier.height(16.dp))
            spec.icon?.let { Icon(it, null, Modifier.size(36.dp), tint = Lagoon) }
            Text(group.uppercase(), color = Lagoon, fontSize = 12.sp, letterSpacing = 1.6.sp)
            Text(spec.category.hint(), fontSize = 19.sp, lineHeight = 25.sp, color = paper)
        }
        Box(Modifier.weight(1f).fillMaxHeight().onFocusChanged { entered = it.hasFocus }
            .focusRequester(entry).focusGroup()) { detail() }
    }
    val barOpen=LocalSidebarExpanded.current
    LaunchedEffect(spec.category,barOpen) {
        if(barOpen)return@LaunchedEffect
        repeat(8) {
            withFrameNanos { }
            if (entered || entry.trySettingsFocus()) return@LaunchedEffect
        }
    }
}
