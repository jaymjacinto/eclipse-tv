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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.tv.material3.Icon
import com.nuvio.tv.barSurface
import com.nuvio.tv.navigationLook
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
    val look = navigationLook()
    // The charcoal field is known. Adaptive can use its header brightness without
    // another PixelCopy request or sampling the selected tab's highlight.
    val light = remember(tint) {
        val top = sportsCharcoal(tint).first()
        top.red * .213f + top.green * .715f + top.blue * .072f
    }
    Row(modifier.height(48.dp).barSurface(look, light, tint).padding(horizontal = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), state = state, horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            items(tabs, key = { it }) { id ->
                val active = page == id
                var focused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(10.dp)
                val anchor = if (id == CHIP_ALL) Modifier.focusRequester(first) else Modifier
                val target = if (active) anchor.focusRequester(current) else anchor
                Row(target.height(38.dp).sportsPulse(focused).clip(shape)
                    .background(if (focused) tint else if (active) tint.copy(.16f) else Color.Transparent)
                    .drawBehind {
                        if (active) {
                            val y = size.height - 3.dp.toPx()
                            val inset = size.width * .32f
                            drawLine(if (focused) Color.White else tint,
                                Offset(inset, y), Offset(size.width - inset, y), 2.dp.toPx(), StrokeCap.Round)
                        }
                    }
                    .semantics { selected = active; role = Role.Tab }
                    .onFocusChanged { focused = it.isFocused }.clickable { pick(id) }
                    .padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    val ink = when {
                        focused -> NuvioTheme.colors.OnSecondary
                        active -> tint
                        else -> SportsLook.Dim
                    }
                    Icon(when (id) {
                        CHIP_ALL -> Icons.Outlined.CalendarToday
                        CHIP_MINE -> Icons.Outlined.Star
                        "tables" -> Icons.Outlined.Leaderboard
                        else -> Icons.Outlined.LiveTv
                    }, null, Modifier.size(16.dp), tint = ink)
                    Spacer(Modifier.width(5.dp))
                    LiveText(titles.getValue(id), color = ink,
                        weight = FontWeight.Bold, size = 14.sp)
                }
            }
        }
        Box(Modifier.width(1.dp).height(20.dp).background(SportsLook.Border))
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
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
    Row(Modifier.height(38.dp).sportsPulse(focused).background(if (focused) accent else Color.Transparent, shape)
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
            NightHeading("Sports controls")
            SportsMenuRow("Recent channels", Modifier.focusRequester(first), onClick = recent)
            SportsMenuRow("Spoiler-free", detail = if (hidden) "On" else "Off", onClick = toggle)
            SportsMenuRow("Sports settings", onClick = settings)
        }
        LaunchedEffect(Unit) { first.requestFocus() }
    }
}
