package com.nuvio.tv.livetv.sports

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.tv.material3.Icon
import com.nuvio.tv.eclipseGlass
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.ui.theme.NuvioTheme

/** Keep the active page marker visible while focus moves into the schedule. */
@Composable
internal fun ArenaBar(
    modifier: Modifier, tabs: List<String>, titles: Map<String,String>, page: String,
    state: LazyListState, first: FocusRequester, current: FocusRequester,
    pick: (String) -> Unit, live: () -> Unit, multi: () -> Unit,
    follow: () -> Unit, more: () -> Unit, hidden: Boolean
) {
    val tint = NuvioTheme.colors.Secondary
    Row(modifier.height(45.dp), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), state = state, horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            items(tabs, key = { it }) { id ->
                val active = page == id
                var focused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(10.dp)
                val anchor = if (id == CHIP_ALL) Modifier.focusRequester(first) else Modifier
                val target = if (active) anchor.focusRequester(current) else anchor
                Box(target.height(41.dp).sportsPulse(focused).clip(shape)
                    .background(if (focused) tint else Color.Transparent)
                    .semantics { selected = active }
                    .onFocusChanged { focused = it.isFocused }.clickable { pick(id) }
                    .padding(horizontal = 11.dp), contentAlignment = Alignment.Center) {
                    LiveText(titles.getValue(id), color = when {
                        focused -> NuvioTheme.colors.OnSecondary
                        active -> tint
                        else -> Color(0xffc1c2cf)
                    }, weight = if (active || focused) FontWeight.Bold else FontWeight.Medium, size = 16.sp)
                    if (active && !focused) Box(Modifier.align(Alignment.BottomCenter).width(25.dp)
                        .height(3.dp).background(tint, RoundedCornerShape(50)))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            ArenaButton("Live now", Icons.Outlined.SettingsInputAntenna, live)
            ArenaButton("Multiview", Icons.Outlined.GridView, multi)
            ArenaButton("Follow", Icons.Outlined.Add, follow)
            ArenaButton("More", if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.MoreHoriz, more)
        }
    }
}

@Composable
private fun ArenaButton(label: String, icon: ImageVector, action: () -> Unit) {
    val accent = NuvioTheme.colors.Secondary
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(11.dp)
    Row(Modifier.height(35.dp).sportsPulse(focused).eclipseGlass(shape, accent, focused, false, solidFocus = true)
        .clip(shape).onFocusChanged { focused = it.isFocused }.clickable(onClick = action)
        .padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        val ink = if (focused) NuvioTheme.colors.OnSecondary else Color.White
        Icon(icon, null, Modifier.size(16.dp), tint = if (focused) ink else accent)
        LiveText(label, color = ink, size = 13.sp, weight = FontWeight.SemiBold)
    }
}

@Composable
internal fun ArenaTools(hidden: Boolean, dismiss: () -> Unit, recent: () -> Unit,
                        toggle: () -> Unit, settings: () -> Unit) {
    val first = remember { FocusRequester() }
    SportsDialog(dismiss, width = 380.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LiveText("More in Sports", color = Color.White, size = 20.sp, weight = FontWeight.Bold)
            SportsMenuRow("Recent channels", Modifier.focusRequester(first), onClick = recent)
            SportsMenuRow("Spoiler-free", detail = if (hidden) "On" else "Off", onClick = toggle)
            SportsMenuRow("Sports settings", onClick = settings)
        }
        LaunchedEffect(Unit) { first.requestFocus() }
    }
}
