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
internal val accents = listOf(Spotlight.mint, Color(0xFF8CD6FF),Color(0xFFCCAAFF),Color(0xFFFF8989),Color(0xFFFFD279),Color(0xFFC8CBCE))
/** New profiles start with this accent. A profile without a saved accent is an older one and stays mint. */
internal const val GRAPHITE = 5
internal var Lagoon by mutableStateOf(accents.first())
@Composable
internal fun EclipseChoice(label: String, modifier: Modifier = Modifier, selected: Boolean = false, action: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(modifier.onFocusChanged { focused = it.isFocused }
        .eclipseGlass(RoundedCornerShape(12.dp), focused=focused, selected=selected)
        .clickable(onClick = action).padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center) {
        Text(label, color = if (focused) Color.White else if (selected) Lagoon else Color.White,
            fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** How the bar shares its width: the type size, the room around each name and whether the full wordmark fits. */
internal data class BarFit(val size: Int, val pad: Float, val wordmark: Boolean)

/**
 * Picks the largest type that shows every name in full. [names] gives the total width of the names at a type
 * size, and [room] the width left for the tabs with or without the full wordmark, all in dp. Names never shorten:
 * a tight screen gives up the wordmark's lettering first, then type size.
 */
internal fun fitBar(count: Int, names: (Int) -> Float, room: (Boolean) -> Float): BarFit {
    for (size in 14 downTo 9) for (wordmark in if (size == 14) listOf(true, false) else listOf(false)) {
        val pad = (room(wordmark) - names(size)) / count
        if (pad >= if (size > 11) 14f else 8f) return BarFit(size, pad, wordmark)
    }
    return BarFit(9, ((room(false) - names(9)) / count).coerceAtLeast(0f), false)
}

private val WORDMARK = 131.dp
private val DISC = 44.dp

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
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(64)
    val type = androidx.tv.material3.LocalTextStyle.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val settings = com.nuvio.tv.ui.navigation.Screen.Settings.route
    val tabs = items.filterNot { it.route == settings } + items.filter { it.route == settings }
    val names = tabs.map { it.label } + "Profiles"
    // The tabs draw with the plain system type, the clock with the theme's.
    fun width(text: String, size: Int, weight: FontWeight, base: androidx.compose.ui.text.TextStyle = androidx.compose.ui.text.TextStyle.Default) = with(density) {
        measurer.measure(text, base.merge(androidx.compose.ui.text.TextStyle(fontSize = size.sp, fontWeight = weight)),
            maxLines = 1, softWrap = false).size.width.toDp().value + 1f
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    // Reserve the widest time, so the tabs never shift when the hour gains a digit.
    val clockWidth = remember(density, type) {
        val late = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 22); set(java.util.Calendar.MINUTE, 58) }
        width(java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(late.time), 14, FontWeight.SemiBold, type)
    }
    val fit = remember(names, maxWidth, density, type, clockWidth) {
        // Side padding, gear and gaps around the tabs.
        val fixed = 28f * 2 + 12f + 4f * 4 + 44f + 2f + clockWidth + 8f + 2f * names.size
        fitBar(names.size, { size -> names.sumOf { width(it, size, FontWeight.Bold).toDouble() }.toFloat() },
            { wordmark -> maxWidth.value - fixed - (if (wordmark) WORDMARK else DISC).value })
    }
    // Measured once per layout, not each time the focus or the clock moves.
    val tabWidths = remember(names, fit, density) { names.associateWith { (width(it, fit.size, FontWeight.Bold) + fit.pad).dp } }
    fun tab(label: String) = Modifier.width(tabWidths.getValue(label))
    Row(Modifier.fillMaxWidth().graphicsLayer { alpha = opacity() * visibility.value }
        .then(if (veil == 0f) Modifier else Modifier.background(
            androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(Spotlight.ink.copy(alpha = veil),
                    Spotlight.ink.copy(alpha = if (veil == 1f) veil else veil * .7f),
                    Spotlight.ink.copy(alpha = if (veil == 1f) veil else 0f))
            )
        ))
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
        Box(Modifier.width(if (fit.wordmark) WORDMARK else DISC).height(36.dp).focusProperties { canFocus=enabled }
            .onFocusChanged { brandFocus=it.isFocused }
            .background(if(brandFocus)Lagoon.copy(.15f) else Color.Transparent,RoundedCornerShape(9.dp))
            .border(2.dp,if(brandFocus)Lagoon else Color.Transparent,RoundedCornerShape(9.dp))
            .clickable(onClickLabel="About Eclipse",onClick=onAbout),contentAlignment=Alignment.Center) {
            if (fit.wordmark) com.nuvio.tv.ui.components.BrandWordmark(Modifier.width(125.dp).height(35.dp))
            else com.nuvio.tv.ui.components.BrandDisc(Modifier.size(35.dp))
        }
        Spacer(Modifier.width(12.dp))
        Row(
            Modifier.weight(1f)
                .barSurface(look,light,Lagoon)
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            tabs.forEach { item ->
                EclipseTab(transparent,item.label, fit.size, tab(item.label).focusRequester(requesters.getValue(item.route))
                    .focusProperties { canFocus = enabled }, !inside && selected == item.route) { onSelect(item.route) }
            }
            EclipseTab(transparent,"Profiles", fit.size, tab("Profiles").focusProperties { canFocus = enabled }, action = onProfile)
        }
        QuickGear(enabled,transparent) { onSelect(com.nuvio.tv.ui.navigation.Screen.Settings.route) }
        val clock by produceState(initialValue = "") {
            val format = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
            while (true) {
                value = format.format(java.util.Date())
                kotlinx.coroutines.delay(60000 - System.currentTimeMillis() % 60000)
            }
        }
        Text(clock, color = Spotlight.white, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, modifier = Modifier.padding(start = 2.dp).widthIn(min = clockWidth.dp))
    }
    }
}

@Composable
private fun EclipseTab(clear:Boolean,label: String, type: Int, modifier: Modifier, selected: Boolean = false, action: () -> Unit) {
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
            } else if (!clear && a > 0f) {
                val w = size.width * .40f * a
                drawRoundRect(tint.copy(a), androidx.compose.ui.geometry.Offset((size.width-w)/2,size.height),
                    androidx.compose.ui.geometry.Size(w,2.dp.toPx()),androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
            }
        }
        .then(if (focus || (selected && !clear))
            Modifier.eclipseGlass(RoundedCornerShape(50), tint, focus, selected, solidFocus=true)
            else Modifier)
        .clickable(onClick = action).padding(horizontal = 1.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center) {
        Text(label, color = if (focus) Color.Black else if (selected) tint else Spotlight.white,
            style = androidx.compose.ui.text.TextStyle(shadow = if(clear && !focus)
                androidx.compose.ui.graphics.Shadow(Color.Black.copy(.82f),androidx.compose.ui.geometry.Offset(0f,1f),3f) else null),
            fontWeight = if (lit) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = type.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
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
