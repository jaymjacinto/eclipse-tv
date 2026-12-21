package com.nuvio.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.Lagoon
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.contentTextDirection

@Composable
internal fun EclipseHeading(title: String, modifier: Modifier = Modifier, note: String = "") {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.width(4.dp).height(24.dp).background(Lagoon, RoundedCornerShape(2.dp)))
        Text(title, Modifier.weight(1f), fontSize = 23.sp, color = Color.White,
            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (note.isNotEmpty()) EclipseBadge(note)
    }
}

@Composable
internal fun EclipseBadge(label: String, modifier: Modifier = Modifier) {
    Text(label, modifier.widthIn(max = 210.dp).background(lerp(Color(0xFF07101B), Lagoon, .14f),
        RoundedCornerShape(9.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
        color = Lagoon, fontWeight = FontWeight.SemiBold, fontSize = 12.sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun EclipseFilterFace(label: String, value: String, focused: Boolean, expanded: Boolean, hint: String) {
    val ink = Color(0xFF061420)
    val text = if (focused) ink else NuvioTheme.colors.TextPrimary
    Row(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                color = if (focused) ink.copy(.78f) else Lagoon, overflow = TextOverflow.Ellipsis)
            Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                style = androidx.tv.material3.MaterialTheme.typography.titleMedium.copy(textDirection = value.contentTextDirection()),
                color = text, overflow = TextOverflow.Ellipsis)
        }
        Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = hint, modifier = Modifier.size(19.dp), tint = text)
    }
}

// A single drawing pass for any list length, including large personal collections.
@Composable
internal fun EclipsePosition(index: Int, count: Int, modifier: Modifier = Modifier) {
    if (count < 2) return
    val accent = Lagoon
    androidx.compose.foundation.Canvas(modifier.width(66.dp).height(4.dp)) {
        val thumb = (size.width / count).coerceAtLeast(size.height * 2).coerceAtMost(size.width)
        val offset = (size.width - thumb) * index.coerceIn(0, count - 1) / (count - 1)
        val radius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
        drawRoundRect(Color.White.copy(.20f), cornerRadius = radius)
        drawRoundRect(accent, androidx.compose.ui.geometry.Offset(offset, 0f),
            androidx.compose.ui.geometry.Size(thumb, size.height), radius)
    }
}

// Keep focus changes local to the counter, independent of the artwork row.
@Composable
internal fun EclipseRowPosition(selected: androidx.compose.runtime.State<Int>, count: Int, color: Color) {
    if (count <= 1) return
    val index = selected.value.coerceIn(0, count - 1)
    Row(Modifier.padding(end = 44.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        EclipsePosition(index, count)
        Text("${index + 1} / $count", color = color, fontSize = 13.sp, maxLines = 1)
    }
}
