package com.nuvio.tv.ui.screens.home

import android.content.SharedPreferences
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.EclipseChoice

internal val CinemaMint: Color get() = com.nuvio.tv.Lagoon
internal object CinemaHome {
    // Catalogue samples belong to the account as well as the profile number.
    private var owner: SharedPreferences? = null
    private var rows: List<CinemaRow> = emptyList()

    fun samples(prefs: SharedPreferences, items: List<CinemaRow>) {
        if (items.isNotEmpty() || owner !== prefs) {
            owner = prefs
            rows = items
        }
    }

    fun choices(prefs: SharedPreferences, art: HomeArt): List<CinemaRow> {
        val samples = if (owner === prefs) rows else emptyList()
        val catalogs = samples.filter { it.group != RESUME }.distinctBy { it.key }.map { row ->
            if (row.wide == null) row else row.copy(
                wide = art.mode.landscape(if (row.group == FILMS) "movie" else "series", row.wide)
            )
        }
        val groups = listOf(FILMS to "Movies", SHOWS to "Series", RESUME to "Continue Watching").map { (key, title) ->
            val first = catalogs.firstOrNull { it.group == key && it.wide != null }
            val wide = if (key == RESUME) null else (
                first?.wide ?: art.mode.landscape(if (key == FILMS) "movie" else "series", key == FILMS)
            )
            CinemaRow(key, title, key, first?.images.orEmpty(), wide)
        }
        return listOf(CinemaRow(ALL_HOME, "All Home cards", ALL_HOME, groups.first().images, true)) + groups + catalogs
    }

    fun read(prefs: android.content.SharedPreferences) = prefs.all.filterKeys { it.startsWith("home_") || it.startsWith("@") }.mapNotNull { (key,value) ->
        CinemaSize.entries.find { it.name == value }?.let { key to it }
    }.toMap()
    fun load(prefs: SharedPreferences) = HomeSizes(
        HomeArt(ArtStyle.entries.getOrElse(prefs.getInt("art_style", 0)) { ArtStyle.ROWS },
            prefs.getInt("art_banner", 0), prefs.getInt("art_poster", 0)), read(prefs)
    )

    fun save(prefs: SharedPreferences, plan: HomeSizes) {
        val values = plan.rows
        val changes = prefs.edit()
            .putInt("art_banner", plan.art.banner)
            .putInt("art_poster", plan.art.poster)
        val previous = read(prefs)
        previous.keys.filterNot { it in values }.forEach { changes.remove(it) }
        values.forEach { (key, size) -> if (previous[key] != size) changes.putString(key, size.name) }
        changes.apply()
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
    val style = com.nuvio.tv.LocalStyle.current
    val prefs = style.prefs
    var draft by remember(style) { mutableStateOf(CinemaHome.load(prefs)) }
    val choices = remember(style) { CinemaHome.choices(prefs, draft.art) }
    var selected by remember(style) { mutableStateOf(choices.first()) }
    val common = remember(draft, choices) { draft.common(choices) }
    val all = selected.key == ALL_HOME
    val current = if (all) common ?: draft.rows.sizeFor(RESUME, RESUME) else draft.effective(selected)
    val initial = remember { FocusRequester() }
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Column(Modifier.fillMaxSize().background(Color(0xFF141416)).padding(horizontal=38.dp,vertical=24.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("Cinematic Home",color=Color.White,fontSize=26.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                EclipseChoice("Reset all") { draft=HomeSizes(draft.art.copy(banner=0, poster=0), emptyMap()) }
                Spacer(Modifier.width(8.dp))
                EclipseChoice("Cancel",action=close)
                Spacer(Modifier.width(8.dp))
                EclipseChoice("Save",selected=true) { CinemaHome.save(prefs, draft); close() }
            }
            val hint = when {
                all -> "Set one size for Home or choose Row settings to use your saved row sizes."
                selected.wide?.let { draft.art.size(it) } != null ->
                    "Editing this size switches " + (if (selected.wide == true) "banners" else "posters") + " back to row settings."
                else -> "Choose a row, then press right to adjust. Save applies changes to this profile."
            }
            Text(hint, fontSize=14.sp, color=Color.LightGray)
            Row(Modifier.fillMaxWidth().weight(1f),horizontalArrangement=Arrangement.spacedBy(20.dp)) {
                LazyColumn(Modifier.width(276.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    items(choices,key={it.key}) { row ->
                        val size = if (row.key == ALL_HOME) common else draft.effective(row)
                        val label = size?.let { "${(it.factor * 100).toInt()}%" } ?: "Custom"
                        EclipseChoice(row.title + "  ·  " + label,
                            Modifier.fillMaxWidth().then(if (row.key==ALL_HOME) Modifier.focusRequester(initial) else Modifier)
                                .onFocusChanged { if(it.isFocused) selected=row },selected.key==row.key) { selected=row }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight(),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                    Text(selected.title,color=CinemaMint,fontSize=18.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    val portrait=selected.wide == false
                    val w=(if(portrait) 87.dp else 164.dp)*current.factor
                    Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(11.dp)).background(Color(0xFF141416)),
                        contentAlignment=Alignment.CenterStart) {
                        Row(Modifier.wrapContentWidth(Alignment.Start,unbounded=true).padding(start=14.dp), horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                            repeat(5) { index ->
                                val shape=RoundedCornerShape(8.dp)
                                Box(Modifier.width(w).aspectRatio(if(portrait) 2f/3 else 16f/9)
                                    .clip(shape).background(if(index%2==0) CinemaMint.copy(alpha = .2f) else Color(0xFF2E2E31))
                                    .then(if(index==0) Modifier.border(2.dp,CinemaMint,shape) else Modifier),
                                    contentAlignment=Alignment.Center) {
                                    com.nuvio.tv.ui.components.BrandWordmark(Modifier.fillMaxWidth(.76f))
                                    selected.images.getOrNull(index)?.let { url ->
                                        AsyncImage(url,null,Modifier.fillMaxSize().padding(if(index==0) 2.dp else 0.dp),
                                            contentScale=ContentScale.Fit)
                                    }
                                }
                            }
                        }
                    }
                    Text(if (all && common == null) "Custom sizes  ·  Select a row to preview" else "Live preview  ·  ${current.label}  ·  ${(current.factor*100).toInt()}%",color=Color.White,fontSize=14.sp)
                    val buttons: List<CinemaSize?> = CinemaSize.entries.toList() + listOf<CinemaSize?>(null)
                    buttons.chunked(3).forEach { line ->
                        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            line.forEach { size ->
                                val label = size?.label ?: when {
                                    all -> "Row settings"
                                    selected.group == selected.key -> "Default"
                                    else -> "Inherit"
                                }
                                val picked = when {
                                    all -> if (draft.art.banner == 0 && draft.art.poster == 0) size == null else size != null && size == common
                                    else -> (selected.wide?.let { draft.art.size(it) } ?: draft.rows[selected.key]) == size
                                }
                                EclipseChoice(label, Modifier.weight(1f), picked) {
                                    draft = draft.edit(selected, size, choices)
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

@Composable
internal fun rememberHomeSizes(): HomeSizes {
    val style = com.nuvio.tv.LocalStyle.current
    return remember(style, style.revision) { CinemaHome.load(style.prefs) }
}

internal fun HomeArt.orientation(row: HeroCarouselRow, legacyWide:Boolean, style:com.nuvio.tv.EclipseStyle):Int {
    if(row.catalogId==null) return 0
    if(mode==ArtStyle.ROWS) return style.shape(row.key)
    return if(mode.landscape(row.apiType,legacyWide)) 2 else 1
}
internal fun HomeArt.zoom(row: HeroCarouselRow,wide:Boolean,sizes: Map<String,CinemaSize>):Float {
    return resolveSize(row.cinemaKey(), row.cinemaGroup(), wide.takeIf { row.catalogId != null }, sizes).factor
}

// Classic and Grid use the same saved row IDs, with their original base scale
// until the profile actually specifies a size.
internal fun HomeSizes.catalogSize(key: String, type: String?, wide: Boolean): CinemaSize {
    val group = if (eclipseWideRow(true, type)) FILMS else SHOWS
    return art.resolveSize("home_" + com.nuvio.tv.styleId(key), group, wide, rows, CinemaSize.Standard)
}
