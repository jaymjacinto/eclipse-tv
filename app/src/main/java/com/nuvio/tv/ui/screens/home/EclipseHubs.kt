package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.Lagoon
import com.nuvio.tv.LocalEclipseMenu
import com.nuvio.tv.domain.model.CatalogRow

private data class Hub(val name:String, val ink:Color, val pattern:Regex)
private val services = listOf(
    Hub("NETFLIX", Color(0xFFFF4656), Regex("""\bnetflix\b""")),
    Hub("Disney+",Color(0xFFA3DFFF),Regex("""\bdisney""")),
    Hub("prime video",Color(0xFF56C9FF),Regex("""\b(amazon|prime video|primevideo)\b""")),
    Hub("HBO Max",Color(0xFFE1CBFF),Regex("""\bhbo\b|^max\b""")),
    Hub("hulu", Color(0xFF52F29C), Regex("""\bhulu\b""")),
    Hub("Apple TV+",Color.White,Regex("""\bapple ?tv""")),
    Hub("Paramount+",Color(0xFF9EBBFF),Regex("""\bparamount""")),
    Hub("peacock",Color(0xFFFFDD91),Regex("""\bpeacock\b""")),
    Hub("BBC iPlayer",Color(0xFFFF8ABA),Regex("""\b(bbc|iplayer)\b"""))
)
private fun service(row:CatalogRow):Hub? {
    val label = row.catalogName.lowercase().trim()
    return services.firstOrNull { it.pattern.containsMatchIn(label) }
}
internal fun hubMatch(row:CatalogRow, key:String?) =
    key != null && service(row)?.let { "hub/"+it.name == key } == true

private data class Shortcut(val key:String, val title:String, val tint:Color)

@Composable
internal fun EclipseHubs(rows:List<CatalogRow>, item:()->ModernCarouselItem?,
    requester:FocusRequester, content:FocusRequester, modifier:Modifier,
    choose:(ModernPayload)->Unit) {
    val menu = LocalEclipseMenu.current
    val shortcuts = remember(rows) {
        val loaded = rows.filter { it.items.isNotEmpty() }
        val brands = loaded.mapNotNull { service(it) }.distinct()
        val hubs = brands.map { Shortcut("hub/"+it.name,it.name,it.ink) }
        val extras = loaded.filter { service(it)==null }.map {
            Shortcut(catalogRowKey(it),it.catalogName + " · " + it.apiType,Color.White)
        }.distinctBy { it.key }
        hubs + extras.take((6-hubs.size).coerceAtLeast(0))
    }
    val payload = item()?.payload
    Row(modifier.fillMaxWidth().onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) false else when(e.key) {
            Key.DirectionUp -> { menu?.invoke(); true }
            Key.DirectionDown -> { content.requestFocus(); true }
            else -> false
        }
    }.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        val primary = when(payload) {
            is ModernPayload.ContinueWatching -> "▶  Continue"
            is ModernPayload.Catalog -> "Details"
            is ModernPayload.CollectionFolder -> "Open"
            null -> "Browse"
        }
        HubTile(primary, Lagoon, Modifier.focusRequester(requester), true) {
            if (payload == null) EclipseBrowse.start() else choose(payload)
        }
        HubTile("Movies",Color.White) { EclipseBrowse.start(kind="Movies") }
        HubTile("Series",Color.White) { EclipseBrowse.start(kind="Series") }
        shortcuts.forEach { tile ->
            key(tile.key) { HubTile(tile.title, tile.tint) { EclipseBrowse.start(tile.key) } }
        }
        HubTile("All catalogs",Lagoon) { EclipseBrowse.start() }
    }
}

@Composable
private fun HubTile(title:String,tint:Color,modifier:Modifier = Modifier,primary:Boolean=false,action:()->Unit) {
    var focus by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(if (primary) 19.dp else 13.dp)
    Box(modifier.height(37.dp).widthIn(min=88.dp,max=147.dp)
        .onFocusChanged { focus = it.isFocused }
        .background(if (focus) Color.White else if (primary) Lagoon else Color(0xED101922),shape)
        .border(if (focus) 2.dp else 1.dp,if (focus) Lagoon else Color(0x20FFFFFF),shape)
        .clickable(onClick=action).padding(horizontal=12.dp),contentAlignment=Alignment.Center) {
        Text(title, color=if (focus || primary) Color(0xFF07131B) else tint, fontSize=14.sp,
            fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}
