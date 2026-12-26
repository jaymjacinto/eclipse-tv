package com.nuvio.tv.ui.screens.search

import com.nuvio.tv.eclipseGlass
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.Lagoon
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.LocalSidebarExpanded
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.components.*
import com.nuvio.tv.ui.screens.home.HeroBackdropState
import com.nuvio.tv.ui.util.localizedContentType
import com.nuvio.tv.ui.util.localizedGenreLabel
import kotlinx.coroutines.delay

@Composable
internal fun CinematicDiscover(
    uiState: SearchUiState, posterCardStyle: PosterCardStyle,
    watchedMovieIds: Set<String>, watchedSeriesIds: Set<String>,
    firstItemFocusRequester: FocusRequester, focusedItemIndex: Int,
    shouldRestoreFocusedItem: Boolean, onRestoreFocusedItemHandled: () -> Unit,
    onNavigateToDetail: (String, String, String) -> Unit, onDiscoverItemFocused: (Int) -> Unit,
    onSelectType: (String) -> Unit, onSelectCatalog: (String) -> Unit, onSelectGenre: (String?) -> Unit,
    onLoadMore: () -> Unit, onItemLongPress: (MetaPreview, String) -> Unit, metadata: Meta? = null
) {
    val catalogs = uiState.discoverCatalogs
    val type = uiState.selectedDiscoverType
    val catalog = remember(catalogs, uiState.selectedDiscoverCatalogKey) {
        catalogs.firstOrNull { it.key == uiState.selectedDiscoverCatalogKey }
    }
    val choices = remember(catalogs, type) {
        val matching = catalogs.filter { it.type == type }
        val names = matching.groupingBy { it.catalogName }.eachCount()
        matching.map { it.key to if (names[it.catalogName] == 1) it.catalogName else "${it.catalogName} · ${it.addonName}" }
    }
    val genre = uiState.selectedDiscoverGenre
    val items = uiState.discoverResults
    val index = focusedItemIndex.coerceIn(0, items.lastIndex.coerceAtLeast(0))
    val context = LocalContext.current
    val header = remember { FocusRequester() }
    var inGrid by remember { mutableStateOf(false) }
    val sidebar = LocalSidebarExpanded.current
    val content = LocalContentFocusRequester.current
    val catalogKey = "$type|${catalog?.key}|$genre"
    var restoreOnEntry by remember { mutableStateOf(focusedItemIndex > 0) }
    val restoring = shouldRestoreFocusedItem || restoreOnEntry
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(sidebar, catalogKey, items.isNotEmpty(), restoring) {
        if (sidebar || entered || (restoring && items.isNotEmpty())) {
            if (restoring && items.isNotEmpty()) entered = true
            return@LaunchedEffect
        }
        repeat(2) { withFrameNanos { } }
        if (items.isNotEmpty()) entered = runCatching { firstItemFocusRequester.requestFocus() }.getOrDefault(false)
        if (!entered) runCatching { header.requestFocus() }
    }
    BackHandler(inGrid && !sidebar) { header.requestFocus() }
    Box(Modifier.fillMaxSize().background(browseCanvas())) {
        val preview = items.getOrNull(index)
        if (preview != null) {
            var settled by remember(catalogKey) { mutableStateOf(preview) }
            LaunchedEffect(preview) {
                if (settled.id != preview.id) delay(85)
                settled = preview
            }
            Crossfade(settled, Modifier.fillMaxHeight().fillMaxWidth(.46f),
                animationSpec = tween(com.nuvio.tv.ui.screens.home.Look.duration(155)), label = "Discover artwork") { DiscoverFeature(it, metadata) }
        }
        Column(Modifier.fillMaxWidth(.58f).fillMaxHeight().align(Alignment.CenterEnd)
            .padding(top = 59.dp, end = 18.dp, bottom = 9.dp)) {
            Row(Modifier.fillMaxWidth().height(48.dp).eclipseGlass(RoundedCornerShape(16.dp),opacity=.58f).padding(horizontal=6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                BrowsePicker(stringResource(R.string.discover_filter_catalog),
                    catalog?.catalogName ?: stringResource(R.string.discover_select_catalog),
                    choices, catalog?.key, Modifier.weight(1.35f).focusRequester(header)
                        .then(if (content != FocusRequester.Default) Modifier.focusRequester(content) else Modifier),
                    onSelect = onSelectCatalog)
                BrowsePicker(stringResource(R.string.discover_filter_type), localizedContentType(context, type),
                    remember(catalogs, context) { catalogs.map { it.type }.distinct().map { it to localizedContentType(context, it) } },
                    type, Modifier.weight(.91f), onSelect = onSelectType)
                val default = stringResource(R.string.discover_genre_default)
                val genres = catalog?.genres.orEmpty()
                if (genres.isNotEmpty() || genre != null) {
                    BrowsePicker(stringResource(R.string.discover_filter_genre),
                        genre?.let { localizedGenreLabel(it) } ?: stringResource(R.string.browse_filters),
                        listOf("" to default) + genres.map { it to localizedGenreLabel(it) },
                        genre.orEmpty(), Modifier.widthIn(max = 145.dp),
                        Icons.Default.Tune) { onSelectGenre(it.ifBlank { null }) }
                }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().onFocusChanged { inGrid = it.hasFocus }) {
                when {
                    items.isNotEmpty() -> {
                        val width = (maxWidth - 40.dp) / 4
                        val height = minOf(width * 1.58f, (maxHeight - 20.dp) / 2)
                        CompositionLocalProvider(LocalLandscapePosterMode provides false) {
                            key(catalogKey) {
                                DiscoverGrid(
                                    items = items, cinematic = true,
                                    posterCardStyle = posterCardStyle.copy(width = width, height = height,
                                        focusedScale = 1.015f, focusedBorderWidth = 3.dp, cornerRadius = 8.dp),
                                    watchedMovieIds = watchedMovieIds, watchedSeriesIds = watchedSeriesIds,
                                    focusResults = true, firstItemFocusRequester = firstItemFocusRequester,
                                    focusedItemIndex = focusedItemIndex, shouldRestoreFocusedItem = restoring && !sidebar,
                                    onRestoreFocusedItemHandled = {
                                        restoreOnEntry = false
                                        onRestoreFocusedItemHandled()
                                    },
                                    onItemFocused = onDiscoverItemFocused, pendingCount = uiState.pendingDiscoverResults.size,
                                    canLoadMore = uiState.discoverHasMore, isLoadingMore = uiState.discoverLoadingMore,
                                    onLoadMore = onLoadMore, onItemClick = { _, item ->
                                        HeroBackdropState.update(item.backdropUrl)
                                        onNavigateToDetail(item.id, item.apiType, catalog?.addonBaseUrl.orEmpty())
                                    }, onItemLongPress = { onItemLongPress(it, catalog?.addonBaseUrl.orEmpty()) },
                                    filterKey = catalogKey
                                )
                            }
                        }
                    }
                    uiState.discoverLoading || !uiState.discoverInitialized -> Box(Modifier.align(Alignment.Center)) { LoadingIndicator() }
                    else -> Text(stringResource(if (catalog == null) R.string.discover_empty_no_catalog_title
                        else R.string.discover_empty_no_content_title), Modifier.align(Alignment.Center), color = Color.White)
                }
            }
            if (items.isNotEmpty()) Row(Modifier.fillMaxWidth().height(26.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${index + 1} / ${items.size}", color = Color.White, fontSize = 13.sp)
                Box(Modifier.weight(1f).height(4.dp).background(Color.White.copy(.18f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth((index + 1f) / items.size).background(Lagoon))
                }
                Text(catalog?.addonName.orEmpty(), Modifier.widthIn(max = 155.dp), fontSize = 12.sp,
                    color = Color.White.copy(.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun DiscoverFeature(item: MetaPreview, metadata: Meta?) {
    val context = LocalContext.current
    val meta = metadata?.takeIf { it.id == item.id && it.apiType == item.apiType }
    val backdrop = item.background ?: meta?.backdropUrl ?: item.backdropUrl
    val logo = item.logo ?: meta?.logo
    var missingLogo by remember(logo) { mutableStateOf(false) }
    val base = lerp(Color(0xff141416), Lagoon, .04f)
    Box(Modifier.fillMaxSize()) {
        AsyncImage(backdrop, null, Modifier.fillMaxWidth().fillMaxHeight(.78f), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color.Black.copy(.34f), .25f to Color.Transparent, .54f to base.copy(.25f), .76f to base)))
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
            .46f to Color.Transparent, .91f to base.copy(.89f), 1f to base)))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 27.dp, end = 50.dp, bottom = 22.dp)) {
            if (!logo.isNullOrBlank() && !missingLogo) {
                AsyncImage(model = logo, contentDescription = item.name,
                    modifier = Modifier.widthIn(max = 290.dp).height(65.dp), alignment = Alignment.CenterStart,
                    contentScale = ContentScale.Fit, onError = { missingLogo = true })
            } else Text(item.name, fontSize = 29.sp, fontWeight = FontWeight.Bold, color = Color.White,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            val details = listOfNotNull(item.releaseInfo ?: meta?.releaseInfo, item.runtime ?: meta?.runtime,
                (item.imdbRating ?: meta?.imdbRating)?.takeIf { it > 0 }?.let { "★ $it" })
            if (details.isNotEmpty()) Text(details.joinToString("     "), fontSize = 14.sp, color = Color.White, maxLines = 1)
            val genres = item.genres.ifEmpty { meta?.genres.orEmpty() }
            if (genres.isNotEmpty()) Text(genres.take(3).joinToString("  /  ") { localizedGenreLabel(context, it) },
                fontSize = 14.sp, color = Color.White.copy(.82f), maxLines = 1)
            Spacer(Modifier.height(6.dp))
            Text(item.description ?: meta?.description.orEmpty(), color = Color.White, fontSize = 15.sp, lineHeight = 19.sp,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Hint("OK", stringResource(R.string.browse_details))
                Hint(stringResource(R.string.browse_hold), stringResource(R.string.browse_options))
            }
        }
    }
}

@Composable
private fun Hint(key: String, caption: String) {
    Text(key, Modifier.border(1.dp, Color.White.copy(.75f), RoundedCornerShape(5.dp))
        .padding(horizontal = 6.dp), fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
    Text(caption, fontSize = 13.sp, color = Color.White)
}
