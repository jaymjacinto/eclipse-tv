package com.nuvio.tv.ui.screens.collection

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.nuvio.tv.EclipseChoice
import com.nuvio.tv.Lagoon
import com.nuvio.tv.LocalViewerId

private var revision by mutableIntStateOf(0)

@Composable
internal fun collectionLayout(ids: List<String>): CollectionLayout {
    val viewer = LocalViewerId.current
    val eclipseStyle = com.nuvio.tv.LocalStyle.current
    val prefs = eclipseStyle.prefs
    return remember(viewer, ids, revision, eclipseStyle, eclipseStyle.revision) {
        val mode = CardFormat.entries.find { it.name == prefs.getString("layout", null) }
        val base = mode ?: CardFormat.AUTO

        CollectionLayout(base, ids.associateWith { id ->
            val format = prefs.getString("format_${com.nuvio.tv.styleId(id)}", null)
            val size = prefs.getString("size_${com.nuvio.tv.styleId(id)}", null)
            RowLayout(CardFormat.entries.find { it.name == format && it != CardFormat.CUSTOM } ?: CardFormat.POSTER,
                CardSize.entries.find { it.name == size } ?: CardSize.STANDARD)
        })
    }
}

private fun CollectionLayout.save(prefs: SharedPreferences) {
    val edit = prefs.edit().putString("layout", mode.name)
    rows.forEach { (id, layout) ->
        edit.putString("format_${com.nuvio.tv.styleId(id)}", layout.format.name).putString("size_${com.nuvio.tv.styleId(id)}", layout.size.name)
    }
    edit.apply()
    revision++
}

@Composable
internal fun CollectionLayoutDialog(close: () -> Unit) {
    val viewer = LocalViewerId.current
    val eclipseStyle = com.nuvio.tv.LocalStyle.current
    val prefs = eclipseStyle.prefs
    val vm: CollectionManagementViewModel = hiltViewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val groups = remember(state.collections) {
        state.collections.associateBy { it.id }.values.filter { it.folders.isNotEmpty() }
    }
    val saved = collectionLayout(groups.map { it.id })
    var mode by remember(viewer) { mutableStateOf(saved.mode) }
    var edits by remember(viewer) { mutableStateOf(emptyMap<String, RowLayout>()) }
    val initial = remember { FocusRequester() }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color(0xff0F0F12)).padding(36.dp,24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Collections",Modifier.weight(1f),color = Color.White,fontSize = 26.sp,fontWeight = FontWeight.Bold)
                EclipseChoice("Cancel",action = close)
                EclipseChoice("Save",selected = true) {
                    CollectionLayout(mode, saved.rows + edits).save(prefs)
                    close()
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CardFormat.entries.forEach { format ->
                    EclipseChoice(format.label, if (format == saved.mode) Modifier.focusRequester(initial) else Modifier,
                        selected = mode == format) { mode = format }
                }
            }
            Text(when (mode) {
                CardFormat.AUTO -> "Match each cover’s orientation as the artwork loads."
                CardFormat.BANNER -> "Show every row as wide 16∶9 banners. Use the folder backdrop when available."
                CardFormat.POSTER -> "Show every row as vertical 2∶3 posters."
                CardFormat.CUSTOM -> "Choose a format and size for each row. Save applies your choices to this profile."
            },color = Color.LightGray,fontSize = 15.sp)
            var previewId by remember(viewer) { mutableStateOf<String?>(null) }
            val preview = groups.find { it.id == previewId } ?: groups.firstOrNull()
            val context = LocalContext.current
            val low = com.nuvio.tv.ui.screens.home.EclipsePreferences.mode(context) == 1 ||
                (context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice
            if (preview == null) {
                Text(if (state.isLoading) "Loading…" else "Sync your Xperience collections to preview rows.",
                    color = Color.White,fontSize = 15.sp)
            } else Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                if (mode == CardFormat.CUSTOM) LazyColumn(Modifier.width(325.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    itemsIndexed(groups, key = { _, group -> group.id }) { i, group ->
                        val id = group.id
                        val row = edits[id] ?: saved.rows.getValue(id)
                        val track = Modifier.onFocusChanged { if (it.isFocused) previewId = id }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(rowHeading(group.title,i),color = if (id == preview.id) Lagoon else Color.White,
                                fontWeight = FontWeight.Bold,fontSize = 17.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                CardFormat.entries.filter { it != CardFormat.CUSTOM }.forEach { f ->
                                    EclipseChoice(f.label,track,selected = row.format == f) {
                                        edits = edits + (id to row.copy(format = f))
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                CardSize.entries.forEach { size ->
                                    EclipseChoice(size.label,track,selected = row.size == size) {
                                        edits = edits + (id to row.copy(size = size))
                                    }
                                }
                            }
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    CollectionPreview(preview,CollectionLayout(mode, saved.rows + edits).resolve(preview.id),low)
                }
            }
        }
        LaunchedEffect(viewer) { initial.requestFocus() }
    }
}
