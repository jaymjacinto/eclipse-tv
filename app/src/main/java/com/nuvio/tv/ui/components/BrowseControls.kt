package com.nuvio.tv.ui.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.Lagoon

@Composable
internal fun browseCanvas(): Brush {
    val accent = Lagoon
    return remember(accent) {
        val base = Color(0xff141416)
        Brush.linearGradient(listOf(lerp(base, accent, .105f), lerp(base, accent, .035f), base))
    }
}

@Composable
internal fun BrowseButton(
    label: String, modifier: Modifier = Modifier, icon: ImageVector? = null,
    active: Boolean = false, iconOnly: Boolean = false, count: Int? = null,
    dropdown: Boolean = false, onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val accent = Lagoon
    val shape = RoundedCornerShape(7.dp)
    val fill = when {
        focused -> lerp(Color(0xff161618), accent, .37f)
        active -> accent.copy(.18f)
        else -> Color.Transparent
    }
    Box(modifier.height(34.dp).clip(shape).background(fill)
        .then(if (focused) Modifier.border(2.dp, accent, shape) else Modifier)
        .onFocusChanged { focused = it.isFocused }.clickable(onClick = onClick)) {
        if (active) Box(Modifier.align(Alignment.CenterStart).width(3.dp).fillMaxHeight().background(accent))
        Row(Modifier.fillMaxHeight().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (icon != null) Icon(icon, if (iconOnly) label else null, Modifier.size(18.dp), tint = Color.White)
            if (!iconOnly) Text(label, Modifier.weight(1f, fill = count != null), color = Color.White,
                fontSize = 15.sp, fontWeight = if (active || focused) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!iconOnly && count != null) Text(count.toString(), color = Color.White.copy(.75f), fontSize = 12.sp)
            if (dropdown) Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(15.dp), tint = Color.White)
        }
    }
}

@Composable
internal fun BrowsePicker(
    title: String, value: String, options: List<Pair<String, String>>, selected: String?,
    modifier: Modifier = Modifier, icon: ImageVector? = null, onSelect: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val anchor = remember { FocusRequester() }
    BrowseButton(value, modifier.focusRequester(anchor), icon, dropdown = icon == null) {
        open = options.isNotEmpty()
    }
    if (!open || options.isEmpty()) return
    val current = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val request = remember { FocusRequester() }
    val close = { open = false; runCatching { anchor.requestFocus() }; Unit }
    Dialog(onDismissRequest = close) {
        Column(Modifier.width(370.dp).heightIn(max = 380.dp)
            .background(Color(0xff212125), RoundedCornerShape(15.dp)).padding(16.dp)) {
            Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            val state = rememberLazyListState(current)
            LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(options) { i, option ->
                    BrowseButton(option.second, Modifier.fillMaxWidth()
                        .then(if (i == current) Modifier.focusRequester(request) else Modifier),
                        active = i == current) { close(); onSelect(option.first) }
                }
            }
            LaunchedEffect(current) {
                state.scrollToItem(current)
                withFrameNanos { }
                runCatching { request.requestFocus() }
            }
        }
    }
}
