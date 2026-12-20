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
    val owner = LocalStyle.current.account?.let(::styleId) ?: "guest"
    val historyName = "eclipse_rows_${owner}_$viewer"
    val history = remember(context, historyName) { context.getSharedPreferences(historyName, 0) }
    var activeId by remember(history) { mutableStateOf(history.getString("group", null)) }
    val folders = remember(rows) { rows.associate { row -> row.first().parent to row.map { it.folder.id } } }
    val ids = remember(rows) { rows.map { it.first().parent } }
    val pending = remember(history) { mutableMapOf<String, String>() }
    var positions by remember(history, folders) {
        mutableStateOf(folders.mapValues { (group, cards) ->
            restoreCard(cards, pending["folder_$group"] ?: history.getString("folder_$group", null))
        })
    }
    val layout = collectionLayout(ids)
    val active = rowIndex(ids, activeId)
    // Batch D-pad repeats. Keep pending writes scoped to the outgoing viewer.
    val lastMove = remember(history) { longArrayOf(0L) }
    fun flush() {
        if (pending.isEmpty()) return
        val editor = history.edit()
        pending.forEach { (key, value) -> editor.putString(key, value) }
        editor.apply()
        pending.clear()
    }
    DisposableEffect(pending, history) { onDispose { flush() } }
    LaunchedEffect(history, activeId, positions, ids) {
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
            if (event.type == KeyEventType.KeyDown && (event.key == Key.DirectionLeft ||
                    event.key == Key.DirectionRight || event.key == Key.DirectionUp || event.key == Key.DirectionDown)) {
                val press = event.nativeKeyEvent
                if (press.repeatCount > 0 && press.eventTime - lastMove[0] < 75L) return@onPreviewKeyEvent true
                lastMove[0] = press.eventTime
            }
            // Use current state even for two remote events within one frame.
            val active = rowIndex(ids, activeId)
            val slides = rows.getOrNull(active).orEmpty()
            val pos = rowPosition(ids.getOrNull(active)?.let { positions[it] } ?: 0, slides.size)
            val current = slides.getOrNull(carouselIndex(pos, slides.size))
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
                        activeId = ids[active + 1].also { pending["group"] = it }
                    true
                }
                Key.DirectionUp -> {
                    if (event.type == KeyEventType.KeyDown) {
                        if (active > 0) activeId = ids[active - 1].also { pending["group"] = it } else menu?.invoke()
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
        val viewport = maxHeight * .70f
        val heights = remember(ids, layout, viewport) { ids.map { id ->
            val style = layout.resolve(id)
            val fraction = when {
                rows.size == 1 && layout.mode == CardFormat.POSTER -> .70f
                rows.size == 1 -> .58f
                style.format == CardFormat.BANNER -> .30f
                layout.mode == CardFormat.CUSTOM -> .40f
                else -> .55f
            }
            minOf(viewport, maxHeight * (fraction * style.size.scale))
        } }
        // Leave the previous row in view at the end whenever both fit together.
        val anchor = if (active > 0 && active == ids.lastIndex &&
            heights[active - 1] + heights[active] <= viewport) active - 1 else active
        val list = rememberLazyListState(initialFirstVisibleItemIndex = anchor)
        val still = Look.read("speed") == 0
        LaunchedEffect(anchor, ids, viewer, still, layout) {
            if (still || low || abs(list.firstVisibleItemIndex - anchor) > 1) list.scrollToItem(anchor)
            else list.animateScrollToItem(anchor)
        }
        LazyColumn(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(viewport),
            state = list, userScrollEnabled = false,
            contentPadding = PaddingValues(bottom = viewport - heights.last())
        ) {
            items(rows.size, key = { ids[it] }) { i ->
                val row = rows[i]
                CollectionRow(row, rowPosition(positions[ids[i]] ?: 0, row.size),
                    i == active && focused, low, layout.resolve(ids[i]), heights[i])
            }
        }
    }
}

@Composable
internal fun CollectionPreview(group: com.nuvio.tv.domain.model.Collection, style: RowLayout, low: Boolean) {
    val slides = remember(group) {
        group.folders.map { Slide(group.id, group.title, it, group.backdropImageUrl) }
    }
    val middle = if (slides.size < 5) (slides.size - 1) / 2 else 0
    BoxWithConstraints(Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(Color(0xff03090d))
        .padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        val factor = if (style.format == CardFormat.BANNER) .60f else .82f
        CollectionRow(slides, middle, true, low, style, maxHeight * factor * style.size.scale, preview = true)
    }
}

@Composable
private fun CollectionRow(slides: List<Slide>, pos: Int, focused: Boolean, low: Boolean,
                          style: RowLayout, rowHeight: Dp, preview: Boolean = false) {
    val count = slides.size
    val index = carouselIndex(pos, count)
    val current = slides[index]
    val displayDensity = androidx.compose.ui.platform.LocalDensity.current
    val automatic = style.format == CardFormat.AUTO
    val banner = style.format == CardFormat.BANNER
    val ratios = remember(slides) { mutableStateMapOf<String, Float>() }
    val heightLimit = minOf(rowHeight * .76f, (rowHeight - 32.dp).coerceAtLeast(1.dp))
    val dimensions = remember(slides, style, heightLimit) {
        derivedStateOf {
            slides.map { slide ->
                val ratio = when {
                    banner -> 16f/9
                    automatic -> ratios[slide.folder.id] ?: slide.folder.tileShape.aspectRatio()
                    else -> 2f/3
                }
                val h = if (automatic && ratio > 1f) heightLimit * .75f else heightLimit
                h * ratio to h
            }
        }
    }.value
    val widths = remember(dimensions, displayDensity) {
        with(displayDensity) { dimensions.map { it.first.toPx() } }
    }
    // Keep the request stable while Automatic learns the decoded image dimensions.
    val target = with(displayDensity) { heightLimit.roundToPx() }
    val artWidth = when {
        automatic -> target.coerceIn(240, if (low) 420 else 640)
        banner -> (target * 16 / 9).coerceIn(240, if (low) 480 else 800)
        else -> coverWidth(target * 2 / 3)
    }
    val artHeight = when {
        automatic -> artWidth
        banner -> artWidth * 9 / 16
        else -> artWidth * 3 / 2
    }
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
            val cardIndex = carouselIndex(slot, count)
            val slide = slides[cardIndex]
            val (width, height) = dimensions[cardIndex]
            key(slot, slide.parent, slide.folder.id) {
                val selected = slot == pos && focused
                Box(Modifier.offset(y = maxOf(0.dp, 24.dp - (rowHeight - height) / 2)).size(width, height)
                    .zIndex(-abs(slot - pos).toFloat() + 4f)
                    .graphicsLayer {
                        val d = (slot - position.value).coerceIn(-3f, 3f)
                        val distance = abs(d)
                        translationX = slotOffset(slot, position.value, widths)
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
                    val options = if (banner) slide.art.ambient else slide.art.cards
                    var attempt by com.nuvio.tv.ui.rememberArtworkAttempt(options, slide.folder.id)
                    val image = options.getOrNull(attempt)
                    val cover = image != null && image == slide.art.cover
                    val animation = focusArtwork(slide.folder.focusGifUrl, slide.folder.focusGifEnabled, selected, low || preview)
                    Box(Modifier.fillMaxSize().clip(shape).background(Color(0xff10191a))
                        .then(if (selected) Modifier.border(2.dp, Lagoon, shape) else Modifier),
                        contentAlignment = Alignment.Center) {
                        val mark = slide.art.overlay(image)
                        var loaded by remember(options, image) { mutableStateOf(false) }
                        var logoLoaded by remember(mark) { mutableStateOf(false) }
                        if (image != null) key(image) {
                            Art(image, artWidth, artHeight, Modifier.fillMaxSize(),
                                ContentScale.Crop,
                                dimensions = { w, h ->
                                    if (automatic) ratios[slide.folder.id] = artworkRatio(w, h, slide.folder.tileShape.aspectRatio())
                                }, ready = { loaded = true }) {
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
                dimensions: ((Int, Int) -> Unit)? = null, ready: () -> Unit = {}, failed: () -> Unit = {}) {
    val context = LocalContext.current
    val request = remember(context, url, w, h) {
        ImageRequest.Builder(context).data(url).size(w,h).build()
    }
    AsyncImage(model = request, contentDescription = null, modifier = modifier,
        contentScale = scale, onSuccess = {
            dimensions?.invoke(it.result.image.width, it.result.image.height)
            ready()
        }, onError = { failed() })
}
