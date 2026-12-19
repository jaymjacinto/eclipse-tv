package com.nuvio.tv.ui.screens.collection

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.nuvio.tv.*
import com.nuvio.tv.domain.model.CollectionFolder
import com.nuvio.tv.ui.screens.home.Look
import com.nuvio.tv.ui.screens.home.restoreCard
import kotlinx.coroutines.delay
import kotlin.math.abs

private data class Slide(val parent: String, val group: String, val folder: CollectionFolder,
                         val backdrop: String?) {
    val art = CollectionArt(folder.coverImageUrl, folder.heroBackdropUrl, backdrop, folder.titleLogoUrl)
}

@Composable
internal fun CollectionCarousel(open: (String, String) -> Unit) {
    val vm: CollectionManagementViewModel = hiltViewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val alphabetical = Look.read("sort") == 1
    val rows = remember(state.collections, alphabetical) {
        state.collections.associateBy { it.id }.values.filter { it.folders.isNotEmpty() }.mapIndexed { i, c ->
            val heading = rowHeading(c.title, i)
            val folders = if (alphabetical) c.folders.sortedBy { it.title.trim().lowercase() } else c.folders
            folders.map { Slide(c.id, heading, it, c.backdropImageUrl) }
        }
    }
    val context = LocalContext.current
    val mode = com.nuvio.tv.ui.screens.home.EclipsePreferences.mode(context)
    val low = mode == 1 || remember(context) {
        (context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice
    }
    val menu = LocalEclipseMenu.current
    val sidebar = LocalSidebarExpanded.current
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val viewer = LocalViewerId.current
    val history = remember(context, viewer) { context.getSharedPreferences("eclipse_rows_$viewer", 0) }
    var activeId by rememberSaveable(viewer) { mutableStateOf(history.getString("group", null)) }
    var positions by remember(viewer, rows) {
        mutableStateOf(rows.associate { row ->
            val group = row.first().parent
            group to restoreCard(row.map { it.folder.id },history.getString("folder_$group", null))
        })
    }
    val ids = remember(rows) { rows.map { it.first().parent } }
    val active = rowIndex(ids, activeId)
    // Batch D-pad repeats. Keep pending writes scoped to the outgoing viewer.
    val pending = remember(history, rows) { mutableMapOf<String, String>() }
    fun flush() {
        if (pending.isEmpty()) return
        val editor = history.edit()
        pending.forEach { (key, value) -> editor.putString(key, value) }
        editor.apply()
        pending.clear()
    }
    DisposableEffect(pending, history, rows) { onDispose { flush() } }
    LaunchedEffect(viewer, activeId, positions, rows) {
        activeId?.let { pending["group"] = it }
        delay(260)
        flush()
    }
    val slides = rows.getOrNull(active).orEmpty()
    val pos = rowPosition(ids.getOrNull(active)?.let { positions[it] } ?: 0, slides.size)
    val current = slides.getOrNull(carouselIndex(pos, slides.size))
    LaunchedEffect(sidebar) {
        if (!sidebar) {
            // An initial layout or a closing menu may still own focus for one frame.
            for (attempt in 0..2) {
                withFrameNanos { }
                if (focused || runCatching { requester.requestFocus() }.getOrDefault(false)) break
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xff010303))
        .focusRequester(LocalContentFocusRequester.current).focusRequester(requester)
        .onFocusChanged { focused = it.isFocused }
        .onPreviewKeyEvent { event ->
            when (event.key) {
                Key.DirectionLeft, Key.DirectionRight -> {
                    val delta = if (event.key == Key.DirectionRight) 1 else -1
                    if (menu == null && pos == 0 && delta < 0) false
                    else {
                        if (event.type == KeyEventType.KeyDown && current != null) {
                            val next = rowPosition(pos + delta, slides.size)
                            if (next != pos) {
                                pending["folder_${current.parent}"] = slides[carouselIndex(next, slides.size)].folder.id
                                positions = positions + (current.parent to next)
                            }
                        }
                        true
                    }
                }
                Key.DirectionDown -> {
                    if (event.type == KeyEventType.KeyDown && active < rows.lastIndex)
                        activeId = ids[active + 1]
                    true
                }
                Key.DirectionUp -> {
                    if (event.type == KeyEventType.KeyDown) {
                        if (active > 0) activeId = ids[active - 1] else menu?.invoke()
                    }
                    active > 0 || menu != null
                }
                else -> false
            }
        }.clickable {
            current?.let { open(it.parent, it.folder.id) } ?: menu?.invoke()
        }, contentAlignment = Alignment.Center) {
        HaloSky(false)
        if (current == null) {
            Text(if (state.isLoading) "Loading collections…" else
                "Add folders in Xperience and sync this profile to see them here.",
                color = Color.White, fontSize = 18.sp)
            return@BoxWithConstraints
        }
        Column(Modifier.align(Alignment.TopStart).padding(start = 42.dp, top = maxHeight * .15f).fillMaxWidth(.66f)) {
            Text("COLLECTIONS   /   " + (active + 1) + "  OF  " + rows.size, color = Lagoon, fontSize = 12.sp, letterSpacing = 2.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(current.folder.title, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val list = rememberLazyListState(initialFirstVisibleItemIndex = active)
        val viewport = maxHeight * .70f
        val rowHeight = if (rows.size == 1) viewport else maxHeight * .55f
        val cardWidth = rowHeight * .525f
        val still = Look.read("speed") == 0
        LaunchedEffect(active, ids, viewer, still) {
            if (still || low || abs(list.firstVisibleItemIndex - active) > 1) list.scrollToItem(active)
            else list.animateScrollToItem(active)
        }
        LazyColumn(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(viewport),
            state = list, userScrollEnabled = false,
            contentPadding = PaddingValues(bottom = viewport - rowHeight)
        ) {
            items(rows.size, key = { ids[it] }) { i ->
                val row = rows[i]
                CollectionRow(row, rowPosition(positions[ids[i]] ?: 0, row.size),
                    i == active && focused, low, cardWidth, rowHeight)
            }
        }
    }
}

@Composable
private fun CollectionRow(slides: List<Slide>, pos: Int, focused: Boolean, low: Boolean,
                          width: Dp, rowHeight: Dp) {
    val count = slides.size
    val index = carouselIndex(pos, count)
    val current = slides[index]
    val height = rowHeight * .76f
    val displayDensity = androidx.compose.ui.platform.LocalDensity.current
    // Match the largest visible card at this TV density. Round up to reduce size variants.
    val artWidth = with(displayDensity) { coverWidth(width.roundToPx()) }
    val artHeight = artWidth * 3 / 2
    val corners = Look.read("corners")
    val shape = remember(corners) {
        RoundedCornerShape(when (corners) {
            1 -> 0.dp
            2 -> 8.dp
            3 -> 18.dp
            else -> 14.dp
        })
    }
    Box(Modifier.fillMaxWidth().height(rowHeight), contentAlignment = Alignment.Center) {
        Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = 42.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(current.group.uppercase(java.util.Locale.getDefault()), Modifier.weight(1f), color = if (focused) Lagoon else Color.White,
                fontSize = 15.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${index + 1} / $count", color = Color(0xFFB9C9C6), fontSize = 13.sp)
        }
        val position = key(count, slides) { animateFloatAsState(pos.toFloat(), tween(if (low) 0 else Look.duration(185)), label = "Collection position") }
        for (slot in carouselSlots(pos, count)) {
            val slide = slides[carouselIndex(slot, count)]
            key(slot, slide.parent, slide.folder.id) {
                val selected = slot == pos && focused
                Box(Modifier.offset(y = rowHeight * .008f).size(width, height)
                    .zIndex(-abs(slot - pos).toFloat() + 4f)
                    .graphicsLayer {
                        val d = (slot - position.value).coerceIn(-3f, 3f)
                        val distance = abs(d)
                        translationX = size.width * (1.012f * d)
                        val scale = 1f - .085f * distance.coerceAtMost(1.65f)
                        scaleX = scale
                        scaleY = scale
                        cameraDistance = 8f * density
                        rotationY = if (low) 0f else -10f * d.coerceIn(-1f, 1f)
                        alpha = (1f - .14f * distance) * (3f - distance).coerceIn(0f,1f)
                    }) {
                    if (selected && !low) {
                        Box(Modifier.fillMaxSize().graphicsLayer {
                            scaleX = 1.038f
                            scaleY = 1.03f
                        }.background(Lagoon.copy(alpha = .06f), shape))
                    }
                    val options = slide.art.cards
                    var attempt by remember(options) { mutableIntStateOf(0) }
                    val image = options.getOrNull(attempt)
                    val cover = image != null && image == slide.art.cover
                    val animation = focusArtwork(slide.folder.focusGifUrl, slide.folder.focusGifEnabled, selected, low)
                    Box(Modifier.fillMaxSize().clip(shape).background(Color(0xff10191a))
                        .then(if (selected) Modifier.border(2.dp, Lagoon, shape) else Modifier),
                        contentAlignment = Alignment.Center) {
                        val mark = slide.art.overlay(image)
                        var loaded by remember(options, image) { mutableStateOf(false) }
                        var logoLoaded by remember(mark) { mutableStateOf(false) }
                        if (image != null) key(image) {
                            Art(image, artWidth, artHeight, Modifier.fillMaxSize(),
                                ContentScale.Crop,
                                ready = { loaded = true }) {
                                if (options.getOrNull(attempt) == image) attempt++
                            }
                        }
                        if (!cover) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0x44000000), Color(0x80000000)))))
                        if (mark != null) key(mark) {
                            Art(mark, minOf(400,artWidth), minOf(240,artHeight / 2), Modifier.fillMaxWidth(.82f).fillMaxHeight(.45f),
                                ContentScale.Fit, ready = { logoLoaded = true })
                        }
                        if (!logoLoaded && (!loaded || !cover)) {
                            Text(listOfNotNull(slide.folder.coverEmoji, slide.folder.title).joinToString(" "),
                                Modifier.padding(12.dp), color = Color.White, fontSize = 20.sp,
                                fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        if (animation != null) key(animation) {
                            val settledFocus by produceState(false, animation) { delay(300); value = true }
                            if (settledFocus) Art(animation, artWidth, artHeight, Modifier.fillMaxSize(), ContentScale.Crop)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Art(url: String?, w: Int, h: Int, modifier: Modifier, scale: ContentScale = ContentScale.Crop,
                ready: () -> Unit = {}, failed: () -> Unit = {}) {
    val context = LocalContext.current
    val request = remember(context, url, w, h) {
        ImageRequest.Builder(context).data(url).size(w,h).build()
    }
    AsyncImage(model = request, contentDescription = null, modifier = modifier,
        contentScale = scale, onSuccess = { ready() }, onError = { failed() })
}
