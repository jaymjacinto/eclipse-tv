package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.nuvio.tv.EclipseChoice
import androidx.compose.ui.input.key.*
import kotlinx.coroutines.launch
import com.nuvio.tv.Lagoon
import com.nuvio.tv.domain.model.*
import com.nuvio.tv.ui.util.asStable

internal object EclipseBrowse {
    var quick by mutableStateOf(false)
    var lastInput = android.os.SystemClock.elapsedRealtime()
    var open by mutableStateOf(false)
    var initialCatalog: String? = null
    var initialKind: String = "All"
    fun start(catalog: String? = null, kind: String = "All") {
        initialCatalog = catalog
        initialKind = kind
        open = true
    }
    var revision by mutableIntStateOf(0)
    fun prefs(c: android.content.Context) = c.getSharedPreferences("eclipse_rows", 0)
    fun shape(c: android.content.Context, key: String): Int = prefs(c).getInt(key,0)
}

internal fun HeroCarouselRow.withShape(wide: Boolean): HeroCarouselRow =
    copy(items = items.list.map { card ->
        val meta = card.metaPreview
        if (meta == null) card else card.copy(imageUrl = if (wide)
            meta.landscapePoster ?: meta.backdropUrl ?: meta.poster else meta.poster ?: meta.backdropUrl,
            metaPreview = if (wide) meta else meta.copy(posterShape = PosterShape.POSTER))
    }.asStable())

private val runtimePattern = Regex("""(?:(\d+)\s*h(?:ours?)?\s*)?(?:(\d+)\s*(?:m|min|minutes?)?)?""")
internal fun eclipseMinutes(value: String?): Int? {
    val bits = runtimePattern.matchEntire(value?.trim()?.lowercase() ?: return null) ?: return null
    return ((bits.groupValues[1].toIntOrNull() ?: 0) * 60 +
        (bits.groupValues[2].toIntOrNull() ?: 0)).takeIf { it in 1..1440 }
}

@Composable
internal fun EclipseBrowseSheet(rows: List<CatalogRow>, detail: (String,String,String) -> Unit) {
    var density by remember { mutableIntStateOf(5) }
    val context = LocalContext.current
    val eclipseStyle = com.nuvio.tv.LocalStyle.current
    var cinema by remember(eclipseStyle,eclipseStyle.revision) { mutableStateOf(eclipseStyle.prefs.getBoolean("cinema", false)) }
    val initial = remember { FocusRequester() }
    var source by remember { mutableStateOf(EclipseBrowse.initialCatalog) }
    var kind by remember { mutableStateOf(EclipseBrowse.initialKind) }
    var genre by remember { mutableStateOf("Any genre") }
    var minutes by remember { mutableIntStateOf(0) }
    val populated = remember(rows) { rows.filter { it.items.isNotEmpty() }.distinctBy { catalogRowKey(it) } }
    val viewerId = com.nuvio.tv.LocalViewerId.current
    // Preserve alternate images from duplicate catalog entries when titles are deduplicated.
    fun identity(item: MetaPreview) = item.apiType to (item.imdbId?.takeIf { it.isNotBlank() } ?: item.id)
    val variants = remember(populated, viewerId) {
        populated.asSequence().flatMap { it.items.asSequence() }.groupBy { identity(it) }
    }
    val chosen = populated.find { catalogRowKey(it) == source }
    val titles = remember(populated, chosen, kind, source) {
        (chosen?.let { listOf(it) } ?: populated.filter { source == null || hubMatch(it,source) }).flatMap { row ->
            row.items.filter { kind == "All" || (kind == "Movies" && it.type == ContentType.MOVIE) ||
                (kind == "Series" && it.type in listOf(ContentType.SERIES, ContentType.TV)) }
                .map { it to row.addonBaseUrl }
        }.distinctBy { identity(it.first) }
    }
    val genres = remember(titles) { listOf("Any genre") + titles.flatMap { it.first.genres }.filter { it.isNotBlank() }.distinct().sorted() }
    val matches = remember(titles,genre,minutes) {
        titles.filter { (item,_) ->
            (genre == "Any genre" || genre in item.genres) && (minutes == 0 ||
                (item.type == ContentType.MOVIE && (eclipseMinutes(item.runtime) ?: Int.MAX_VALUE) <= minutes))
        }
    }
    fun choose(pick: Pair<MetaPreview,String>) {
        EclipseBrowse.open = false
        detail(pick.first.id,pick.first.apiType,pick.second)
    }
    var panel by remember { mutableStateOf("") }
    var selected by remember(matches) { mutableStateOf(matches.firstOrNull()?.first) }
    val viewer = com.nuvio.tv.LocalViewer.current
    val hour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    val greeting = when (hour) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" }
    val mode = EclipsePreferences.mode(context)
    val oled = mode == 4
    var recent by remember { mutableStateOf(false) }
    val filtered = remember(matches,recent,populated) {
        if (!recent) matches else {
            val additions = populated.filter { row -> listOf("new","latest","recent").any { row.catalogName.contains(it,true) } }
                .flatMap { it.items }.map { it.apiType to it.id }.toSet()
            matches.filter { (it.first.apiType to it.first.id) in additions }
        }
    }
    val results = filtered
    LaunchedEffect(results) { selected = results.firstOrNull()?.first }
    val tabs = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val filterFocus = remember { FocusRequester() }
    fun closeFilter() {
        panel = ""
        scope.launch { tabs.scrollToItem(0); withFrameNanos { }; runCatching { initial.requestFocus() } }
    }
    fun reset() {
        recent = false
        source = null
        genre = "Any genre"
        minutes = 0
        kind = "All"
        closeFilter()
    }
    Dialog(onDismissRequest = { if (panel.isEmpty()) EclipseBrowse.open = false else closeFilter() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.BottomCenter) {
            val hero = selected
            val image = hero?.backdropUrl
            var settled by remember { mutableStateOf(image) }
            LaunchedEffect(image) {
                kotlinx.coroutines.delay(105)
                settled = image
            }
            val low = (context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice
            val budget = eclipseBackdrop(mode,low)
            val model = remember(settled,budget) { coil3.request.ImageRequest.Builder(context).data(settled)
                .size(budget.width,budget.height).build() }
            androidx.compose.animation.Crossfade(targetState = model,
                animationSpec = androidx.compose.animation.core.tween(budget.fadeMs), label = "Picks artwork") { artwork ->
                AsyncImage(artwork,null,Modifier.fillMaxSize(),contentScale = ContentScale.Crop)
            }
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(
                if (oled) Color.Black else Color(0xEC0C0C0F),Color(0x850C0C0F),Color.Transparent)))
                .background(Brush.verticalGradient(0f to Color(0xA0000000), .31f to Color.Transparent,
                    .54f to Color(0x42000000), .75f to Color(0xEA000000),1f to Color.Black)))
            Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = 34.dp,vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically) {
                com.nuvio.tv.ui.components.BrandWordmark(Modifier.width(92.dp).height(22.dp))
                Text("   /   Picks",color = Lagoon,fontSize = 17.sp)
                Spacer(Modifier.weight(1f))
                Text(if (viewer.isBlank()) greeting else "$greeting, $viewer",color = Color.White,fontSize = 14.sp,maxLines = 1)
            }
            if (hero != null) Column(Modifier.align(Alignment.CenterStart).offset(y = (-62).dp)
                .padding(start = 34.dp).fillMaxWidth(.53f),verticalArrangement = Arrangement.spacedBy(9.dp)) {
                var failed by remember(hero.logo) { mutableStateOf(false) }
                if (!hero.logo.isNullOrBlank() && !failed) AsyncImage(model = hero.logo,contentDescription = hero.name,
                    modifier = Modifier.width(310.dp).height(77.dp),alignment = Alignment.CenterStart,
                    contentScale = ContentScale.Fit,onError = { failed = true })
                else Text(hero.name,color = Color.White,fontSize = 35.sp,fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    maxLines = 2,overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(hero.releaseInfo,hero.genres.firstOrNull(),hero.runtime,hero.imdbRating?.let { "IMDb $it" })
                    .joinToString("   •   "),color = Lagoon,fontSize = 15.sp,maxLines = 1)
                Text(hero.description.orEmpty(),color = Color.White,fontSize = 15.sp,lineHeight = 21.sp,
                    maxLines = if (panel.isEmpty()) 3 else 2,overflow = TextOverflow.Ellipsis)
            }
            Column(Modifier.fillMaxWidth().padding(start = 32.dp,end = 32.dp,bottom = 23.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (recent) "Recently added" else "Quick Picks",color = Lagoon,fontSize = 17.sp,
                        modifier = Modifier.widthIn(max = 630.dp),maxLines = 1,overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.weight(1f))
                    Text("${results.size} titles",color = Color.LightGray,fontSize = 13.sp)
                }
                LazyRow(state = tabs,horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    item { PickTab(chosen?.catalogName ?: "Catalog",Modifier.focusRequester(initial), source != null) { panel = "catalog" } }
                    item { PickTab(kind) { panel = "type" } }
                    item { PickTab(genre) { panel = "genre" } }
                    item { PickTab(if (minutes == 0) "Runtime" else "≤ $minutes min") { panel = "time" } }
                    item { PickTab("Tonight’s pick") { panel = "tonight" } }
                    item { PickTab("New",selected = recent) { recent = !recent } }
                    item { PickTab("⇄ Shuffle") { results.randomOrNull()?.let { choose(it) } } }
                    item { PickTab("Cards · $density") { density = if (density == 7) 4 else density+1 } }
                    item { PickTab("Reset") { reset() } }
                    item { PickTab("Cinema",selected = cinema) {
                        cinema = !cinema
                        eclipseStyle.prefs.edit().putBoolean("cinema",cinema).apply()
                    } }
                    if (chosen != null) item { PickTab("Row") { panel = "row" } }
                }
                if (panel.isNotEmpty()) key(panel) {
                    val options = when (panel) {
                        "catalog" -> listOf("All catalogs") + populated.map { it.catalogName + " · " + it.apiType }
                        "type" -> listOf("All","Movies","Series")
                        "genre" -> genres
                        "tonight" -> listOf("Choose by genre","Under 90 min","Under 120 min","Under 150 min","Pick for me")
                        "time" -> listOf("Any runtime","90 min","120 min","150 min")
                        else -> listOf("Auto","Portrait","Wide")
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(options) { i, label ->
                            EclipseChoice(label, if (i == 0) Modifier.focusRequester(filterFocus) else Modifier) {
                                when (panel) {
                                    "catalog" -> { source = populated.getOrNull(i-1)?.let { catalogRowKey(it) }; genre = "Any genre" }
                                    "type" -> { kind = label; minutes = 0; genre = "Any genre" }
                                    "genre" -> genre = label
                                    "tonight" -> {
                                        if (i == 0) { panel = "genre"; return@EclipseChoice }
                                        if (i == 4) results.randomOrNull()?.let { choose(it) }
                                        else { minutes = 60 + 30*i; kind = "Movies" }
                                    }
                                    "time" -> { minutes = listOf(0,90,120,150)[i]; if (i > 0) kind = "Movies" }
                                    "row" -> chosen?.let {
                                        eclipseStyle.prefs.edit().putInt("shape_"+com.nuvio.tv.styleId(catalogRowKey(it)),i).apply()
                                        EclipseBrowse.revision++
                                    }
                                }
                                closeFilter()
                            }
                        }
                    }
                    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { filterFocus.requestFocus() } }
                }
                if (results.isEmpty()) Text("No matches. Reset filters or try another catalog.", color = Color.White,
                    modifier = Modifier.height(72.dp).padding(top = 15.dp))
                else key(source,kind,genre,minutes,recent) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val tile = (maxWidth - ((density-1)*8).dp) / density
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(results) { pick ->
                                val item = pick.first
                                var focused by remember { mutableStateOf(false) }
                                val shape = RoundedCornerShape(9.dp)
                                Box(Modifier.width(tile).aspectRatio(16f/9).clip(shape).background(Color(0xFF18181B))
                                    .onFocusChanged {
                                        focused = it.isFocused
                                        if (focused) selected = item
                                    }.border(if (focused) 3.dp else 0.dp, if (focused) Lagoon else Color.Transparent, shape)
                                    .clickable { choose(pick) }) {
                                    val versions = variants[identity(item)].orEmpty()
                                    val urls = remember(item, viewerId, versions) {
                                        val sources = listOf(item) + versions
                                        val wide = sources.flatMap { listOf(it.background, it.landscapePoster) }
                                        val posters = sources.flatMap { listOf(it.poster, it.rawPosterUrl) }
                                        artworkCandidates(*(wide + posters).toTypedArray())
                                    }
                                    key(viewerId, item.apiType, item.id, urls) {
                                        var attempt by remember { mutableIntStateOf(0) }
                                        val index = attempt
                                        urls.getOrNull(index)?.let { url ->
                                            AsyncImage(model = url, contentDescription = null,
                                                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                                                onError = { if (attempt == index) attempt = index + 1 })
                                        }
                                    }
                                    Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White,
                                        fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                                            .background(Brush.verticalGradient(listOf(Color.Transparent,Color.Black)))
                                            .padding(start = 7.dp,end = 7.dp,top = 12.dp,bottom = 6.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        LaunchedEffect(Unit) { withFrameNanos { }; runCatching { initial.requestFocus() } }
    }
}

@Composable
private fun PickTab(label:String, modifier:Modifier = Modifier, selected:Boolean = false, action:()->Unit) {
    var focus by remember { mutableStateOf(false) }
    Text(label,modifier.widthIn(max = 127.dp).onFocusChanged { focus = it.isFocused }
        .clip(RoundedCornerShape(7.dp)).background(if (focus) Lagoon else Color.Transparent)
        .clickable(onClick = action).padding(horizontal = 10.dp,vertical = 8.dp),
        color = if (focus) Color.Black else if (selected) Lagoon else Color.White,
        fontSize = 14.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun EclipseCountdown(name:String, close:()->Unit, start:()->Unit) {
    val action by rememberUpdatedState(start)
    val focus = remember { FocusRequester() }
    var seconds by remember { mutableIntStateOf(3) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            com.nuvio.tv.ui.components.BrandWordmark(Modifier.width(205.dp).height(44.dp))
            Spacer(Modifier.height(24.dp))
            Text(name, color = Color.White, fontSize = 26.sp, maxLines = 1)
            Text(seconds.toString(), color = Lagoon, fontSize = 54.sp)
            Spacer(Modifier.height(16.dp))
            EclipseChoice("Skip countdown",Modifier.focusRequester(focus)) { action() }
        }
        LaunchedEffect(Unit) {
            focus.requestFocus()
            repeat(3) {
                kotlinx.coroutines.delay(1000)
                seconds--
            }
            action()
        }
    }
}
