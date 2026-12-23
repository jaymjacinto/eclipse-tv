package com.nuvio.tv

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text

internal val LocalAboutRequest = staticCompositionLocalOf<MutableState<Boolean>?> { null }
internal val LocalSettingsHome = compositionLocalOf { 0 }
internal val LocalEclipseMenu = staticCompositionLocalOf<(() -> Unit)?> { null }
internal val LocalViewerId = staticCompositionLocalOf { 1 }
internal val LocalViewer = staticCompositionLocalOf { "" }
internal val accents = listOf(Spotlight.mint, Color(0xFF8CD6FF),Color(0xFFCCAAFF),Color(0xFFFF8989),Color(0xFFFFD279))
internal var Lagoon by mutableStateOf(accents.first())
@Composable
internal fun EclipseChoice(label: String, modifier: Modifier = Modifier, selected: Boolean = false, action: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(modifier.onFocusChanged { focused = it.isFocused }
        .background(androidx.compose.ui.graphics.lerp(Color(0xFF26262A),Lagoon,if(focused).32f else if(selected).14f else 0f),RoundedCornerShape(12.dp))
        .border(1.5.dp,if(focused)Lagoon else Color.Transparent,RoundedCornerShape(12.dp))
        .clickable(onClick = action).padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center) {
        Text(label, color = if (focused) Color.White else if (selected) Lagoon else Color.White,
            fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun EclipseTopBar(items: List<DrawerItem>, selected: String?, requesters: Map<String, FocusRequester>,

    enabled: Boolean, opacity: () -> Float, onProfile: () -> Unit,
    onClose: () -> Unit, onAbout: () -> Unit, onSelect: (String) -> Unit) {
    val lastStep = remember { longArrayOf(0L) }
    val manager = androidx.compose.ui.platform.LocalFocusManager.current
    val hide = com.nuvio.tv.ui.screens.home.Look.read("hide") == 1 && !enabled &&
        selected == com.nuvio.tv.ui.navigation.Screen.Home.route
    val visibility = androidx.compose.animation.core.animateFloatAsState(if (hide) 0f else 1f,
        androidx.compose.animation.core.tween(com.nuvio.tv.ui.screens.home.Look.duration(180)),label = "Home navigation")
    val look=navigationLook()
    val transparent=look.style==NavStyle.TRANSPARENT || (look.style.adjustable && look.opacity==0)
    val light=if(look.style==NavStyle.ADAPTIVE) barBrightness(selected) else .5f
    val veil = if(transparent || look.style==NavStyle.SOLID) 0f else look.alpha(light)*when (com.nuvio.tv.ui.screens.home.Look.read("veil")) {
        0 -> 0f
        2 -> .90f
        3 -> 1f
        else -> .58f
    }
    var inside by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().graphicsLayer { alpha = opacity() * visibility.value }
        .background(androidx.compose.ui.graphics.Brush.verticalGradient(
            listOf(Spotlight.ink.copy(alpha = veil),
                Spotlight.ink.copy(alpha = if (veil == 1f) veil else veil * .7f),
                Spotlight.ink.copy(alpha = if (veil == 1f) veil else 0f))))
        .padding(horizontal = 28.dp, vertical = 10.dp)
        .onFocusChanged { inside = it.hasFocus }.focusGroup()
        .onPreviewKeyEvent { e ->
            if (!enabled || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            if (e.key == Key.DirectionLeft || e.key == Key.DirectionRight) {
                val press = e.nativeKeyEvent
                if (press.repeatCount > 0 && press.eventTime - lastStep[0] < 75L) return@onPreviewKeyEvent true
                lastStep[0] = press.eventTime
            }
            when (e.key) {
                Key.DirectionUp -> true
                Key.DirectionDown -> { onClose(); true }
                Key.DirectionLeft -> { manager.moveFocus(FocusDirection.Left); true }
                Key.DirectionRight -> { manager.moveFocus(FocusDirection.Right); true }
                else -> false
            }
        }, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        // The brand belongs to the bar and must remain visible independently of D-pad focus.
        var brandFocus by remember { mutableStateOf(false) }
        Box(Modifier.width(131.dp).height(36.dp).focusProperties { canFocus=enabled }
            .onFocusChanged { brandFocus=it.isFocused }
            .background(if(brandFocus)Lagoon.copy(.15f) else Color.Transparent,RoundedCornerShape(9.dp))
            .border(2.dp,if(brandFocus)Lagoon else Color.Transparent,RoundedCornerShape(9.dp))
            .clickable(onClickLabel="About Eclipse",onClick=onAbout),contentAlignment=Alignment.Center) {
            com.nuvio.tv.ui.components.BrandWordmark(Modifier.width(125.dp).height(35.dp))
        }
        Spacer(Modifier.width(12.dp))
        Row(
            Modifier.weight(1f)
                .barSurface(look,light,Lagoon)
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            val settings = com.nuvio.tv.ui.navigation.Screen.Settings.route
            items.filterNot { it.route == settings }.forEach { item ->
                EclipseTab(transparent,item.label, Modifier.weight(if (item.route == com.nuvio.tv.ui.navigation.Screen.CollectionHub.route) 1.37f else 1f).focusRequester(requesters.getValue(item.route))
                    .focusProperties { canFocus = enabled }, !inside && selected == item.route) { onSelect(item.route) }
            }
            items.firstOrNull { it.route == settings }?.let { item ->
                EclipseTab(transparent,item.label, Modifier.weight(if (item.route == com.nuvio.tv.ui.navigation.Screen.CollectionHub.route) 1.37f else 1f).focusRequester(requesters.getValue(item.route))
                    .focusProperties { canFocus = enabled }, !inside && selected == item.route) { onSelect(item.route) }
            }
            EclipseTab(transparent,"Profiles", Modifier.weight(1f).focusProperties { canFocus = enabled }, action = onProfile)
        }
        QuickGear(enabled,transparent) { onSelect(com.nuvio.tv.ui.navigation.Screen.Settings.route) }
        val clock by produceState(initialValue = "") {
            val format = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
            while (true) {
                value = format.format(java.util.Date())
                kotlinx.coroutines.delay(60000 - System.currentTimeMillis() % 60000)
            }
        }
        Text(clock, color = Spotlight.white, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, modifier = Modifier.padding(start = 2.dp))
    }
}

@Composable
private fun EclipseTab(clear:Boolean,label: String, modifier: Modifier, selected: Boolean = false, action: () -> Unit) {
    var focus by remember { mutableStateOf(false) }
    val lit = focus || selected
    val tint = Lagoon
    val intensity = androidx.compose.animation.core.animateFloatAsState(
        if (focus) 1f else if (selected) .25f else 0f, androidx.compose.animation.core.tween(
            com.nuvio.tv.ui.screens.home.Look.duration(110)), label = "Spotlight")
    Box(modifier.onFocusChanged { focus = it.isFocused }
        .drawBehind {
            val a = intensity.value
            if(clear && lit) {
                val w=size.width*.47f
                val h=2.dp.toPx()
                drawRoundRect(tint, androidx.compose.ui.geometry.Offset((size.width-w)/2,size.height-h),
                    androidx.compose.ui.geometry.Size(w,h), androidx.compose.ui.geometry.CornerRadius(h))
            } else if (a > 0f && !clear) {
                for (layer in 1..4) {
                    val outset = layer * 1.5.dp.toPx()
                    drawRoundRect(tint.copy(alpha = a * .065f),
                        androidx.compose.ui.geometry.Offset(-outset, -outset),
                        androidx.compose.ui.geometry.Size(size.width + outset * 2, size.height + outset * 2),
                        androidx.compose.ui.geometry.CornerRadius(size.height / 2 + outset))
                }
            }
        }
        .background(if (focus) tint else if (selected && !clear) tint.copy(.19f) else Color.Transparent, RoundedCornerShape(50))
        .clickable(onClick = action).padding(horizontal = 1.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center) {
        Text(label, color = if (focus) Color.Black else if (selected) tint else Spotlight.white,
            style = androidx.compose.ui.text.TextStyle(shadow = if(clear && !focus)
                androidx.compose.ui.graphics.Shadow(Color.Black.copy(.82f),androidx.compose.ui.geometry.Offset(0f,1f),3f) else null),
            fontWeight = if (lit) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun QuickGear(enabled: Boolean, clear:Boolean, allSettings: () -> Unit) {
    val gear = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    var returning by remember { mutableStateOf(false) }
    Box(Modifier.padding(start = 6.dp).size(38.dp).focusRequester(gear).focusProperties { canFocus = enabled }
        .onFocusChanged { focused = it.isFocused }
        .background(if (focused) Lagoon else if(clear) Color.Transparent else Color(0x99202023), androidx.compose.foundation.shape.CircleShape)
        .clickable { open = true }, contentAlignment = Alignment.Center) {
        androidx.tv.material3.Icon(Icons.Outlined.Settings, contentDescription = "Quick settings",
            tint = if (focused) Color.Black else Color.White, modifier = Modifier.size(23.dp))
    }
    if (open) com.nuvio.tv.ui.screens.home.QuickPanel(allSettings = { open = false; allSettings() }) {
        returning = true
        open = false
    }
    LaunchedEffect(returning, enabled, open) {
        if (returning && !open) {
            if (enabled) {
                withFrameNanos { }
                gear.requestFocus()
            }
            returning = false
        }
    }
}
