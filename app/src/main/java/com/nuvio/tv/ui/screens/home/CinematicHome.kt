package com.nuvio.tv.ui.screens.home

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.EclipseChoice
import com.nuvio.tv.LocalViewerId

internal val CinemaMint: Color get() = com.nuvio.tv.Lagoon
internal data class CinemaRow(val key:String, val title:String, val group:String, val images:List<String> = emptyList())

internal object CinemaHome {
    var revision by mutableIntStateOf(0)
    var rows = emptyList<CinemaRow>()
    var owner = -1
    fun read(prefs: android.content.SharedPreferences) = prefs.all.filterKeys { it.startsWith("home_") || it.startsWith("@") }.mapNotNull { (key,value) ->
        CinemaSize.entries.find { it.name == value }?.let { key to it }
    }.toMap()
    fun save(prefs:android.content.SharedPreferences,values:Map<String,CinemaSize>) {
        val changes = prefs.edit()
        read(prefs).keys.forEach { changes.remove(it) }
        values.forEach { (key,size) -> changes.putString(key,size.name) }
        changes.apply()
        revision++
    }
}

internal fun HeroCarouselRow.cinemaGroup() = when {
    key == MODERN_CONTINUE_WATCHING_ROW_KEY || key == MODERN_UPCOMING_ROW_KEY -> RESUME
    !eclipseWideRow(true,apiType) -> SHOWS
    else -> FILMS
}
internal fun HeroCarouselRow.cinemaKey() = if (cinemaGroup()==RESUME) RESUME else "home_"+com.nuvio.tv.styleId(key)

@Composable
internal fun CinemaSettings(close:()->Unit) {
    val id = LocalViewerId.current
    val context = LocalContext.current
    val choices = remember(id) {
        val rows = CinemaHome.rows.takeIf { CinemaHome.owner==id }.orEmpty()
        listOf(FILMS to "Movie banners", SHOWS to "Series posters", RESUME to "Continue Watching").map { (group,name) ->
            CinemaRow(group,name,group,rows.firstOrNull { it.group==group }?.images.orEmpty())
        } + rows.filter { it.group!=RESUME }.distinctBy { it.key }
    }
    val eclipseStyle = com.nuvio.tv.LocalStyle.current
    var draft by remember(eclipseStyle) { mutableStateOf(CinemaHome.read(eclipseStyle.prefs)) }
    var selected by remember(id) { mutableStateOf(choices.first()) }
    val current = draft.sizeFor(selected.key,selected.group)
    val initial = remember { FocusRequester() }
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Column(Modifier.fillMaxSize().background(Color(0xFF020203)).padding(horizontal=38.dp,vertical=24.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("Cinematic Home",color=Color.White,fontSize=26.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                EclipseChoice("Reset all") { draft=emptyMap() }
                Spacer(Modifier.width(8.dp))
                EclipseChoice("Cancel",action=close)
                Spacer(Modifier.width(8.dp))
                EclipseChoice("Save",selected=true) { CinemaHome.save(eclipseStyle.prefs,draft); close() }
            }
            Text("Choose a row, then press right to adjust. Save applies changes to this profile.",fontSize=14.sp,color=Color.LightGray)
            Row(Modifier.fillMaxWidth().weight(1f),horizontalArrangement=Arrangement.spacedBy(20.dp)) {
                LazyColumn(Modifier.width(276.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    items(choices,key={it.key}) { row ->
                        val size=draft.sizeFor(row.key,row.group)
                        EclipseChoice(row.title + "  ·  " + (size.factor*100).toInt() + "%",
                            Modifier.fillMaxWidth().then(if (row.key==FILMS) Modifier.focusRequester(initial) else Modifier)
                                .onFocusChanged { if(it.isFocused) selected=row },selected.key==row.key) { selected=row }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight(),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                    Text(selected.title,color=CinemaMint,fontSize=18.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    val portrait=selected.group==SHOWS
                    val w=(if(portrait) 87.dp else 164.dp)*current.factor
                    Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(11.dp)).background(Color(0xFF091016)),
                        contentAlignment=Alignment.CenterStart) {
                        Row(Modifier.wrapContentWidth(Alignment.Start,unbounded=true).padding(start=14.dp), horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                            repeat(5) { index ->
                                val shape=RoundedCornerShape(8.dp)
                                Box(Modifier.width(w).aspectRatio(if(portrait) 2f/3 else 16f/9)
                                    .clip(shape).background(if(index%2==0) CinemaMint.copy(alpha = .2f) else Color(0xFF243037))
                                    .then(if(index==0) Modifier.border(2.dp,CinemaMint,shape) else Modifier),
                                    contentAlignment=Alignment.Center) {
                                    com.nuvio.tv.ui.components.BrandWordmark(Modifier.fillMaxWidth(.76f))
                                    selected.images.getOrNull(index)?.let { url ->
                                        AsyncImage(url,null,Modifier.fillMaxSize().padding(if(index==0) 2.dp else 0.dp),
                                            contentScale=ContentScale.Crop)
                                    }
                                }
                            }
                        }
                    }
                    Text("Live preview  ·  ${current.label}  ·  ${(current.factor*100).toInt()}%",color=Color.White,fontSize=14.sp)
                    val buttons: List<CinemaSize?> = CinemaSize.entries.toList() + listOf<CinemaSize?>(null)
                    buttons.chunked(3).forEach { line ->
                        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            line.forEach { size ->
                                EclipseChoice(size?.label ?: if(selected.group==selected.key) "Default" else "Inherit",
                                    Modifier.weight(1f),draft[selected.key]==size) {
                                    draft=if(size==null) draft-selected.key else draft+(selected.key to size)
                                }
                            }
                        }
                    }
                }
            }
            LaunchedEffect(Unit) { withFrameNanos { }; initial.requestFocus() }
        }
    }
}
