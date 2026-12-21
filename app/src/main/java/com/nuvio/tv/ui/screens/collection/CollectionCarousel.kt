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
import coil3.gif.repeatCount
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.nuvio.tv.*
import com.nuvio.tv.domain.model.CollectionFolder
import com.nuvio.tv.ui.screens.home.Look
import com.nuvio.tv.ui.screens.home.restoreCard
import kotlinx.coroutines.delay
import kotlin.math.abs

private data class Slide(val parent: String, val group: String, val folder: CollectionFolder,
                         val backdrop: String?) {
    val service = serviceMark(group,folder.title,folder.titleLogoUrl)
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
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x63031122), .35f to Color(0x52031021), .68f to Color(0x99010A19), 1f to Color(0xE0020811))))
        val activeRow = rows[active]
        val prefs=LocalStyle.current.prefs
        val oldSize=prefs.getInt("collection_scale",1)
        val actual = layout.displayRow(ids[active], oldSize)
        val bannerSize=if(layout.mode==CardFormat.CUSTOM) actual.size else
            CardSize.entries.getOrElse(prefs.getInt("collection_banner",oldSize)){CardSize.STANDARD}
        Row(Modifier.align(Alignment.TopStart).padding(start=39.dp,end=39.dp,top=maxHeight*.14f).fillMaxWidth(),
            verticalAlignment=Alignment.CenterVertically) {
            Text("Collections", color=Color.White,fontWeight=FontWeight.Bold,fontSize=35.sp)
            Spacer(Modifier.width(28.dp))
            Text(current.group,Modifier.weight(1f),color=Color.White.copy(.86f),fontSize=18.sp,
                maxLines=1,overflow=TextOverflow.Ellipsis)
            if(rows.size>1) Text("↑   ${active+1} / ${rows.size}   ↓",fontSize=15.sp,color=Color.White)
        }
        val height=maxHeight*.63f
        val pos=rowPosition(positions[ids[active]] ?: 0,activeRow.size)
        Column(Modifier.align(Alignment.Center).offset(y=maxHeight*.058f),
            horizontalAlignment=Alignment.CenterHorizontally){
            key(ids[active]) { CollectionRow(activeRow,pos,focused,low,actual,height,bannerSize=bannerSize) }
            Spacer(Modifier.height(13.dp))
            Text(current.folder.title,Modifier.fillMaxWidth(.82f),color=Color.White,fontWeight=FontWeight.SemiBold,
                fontSize=21.sp,textAlign=androidx.compose.ui.text.style.TextAlign.Center,maxLines=1,overflow=TextOverflow.Ellipsis)
            Spacer(Modifier.height(7.dp))
            val idx=carouselIndex(pos,activeRow.size)
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(11.dp)){
                val start=pageStart(idx,activeRow.size)
                repeat(minOf(5,activeRow.size)) { dot ->
                    val activeDot=start+dot==idx
                    Box(Modifier.size(if(activeDot) 19.dp else 6.dp,6.dp)
                        .background(if(activeDot)Lagoon else Color.White.copy(.45f),androidx.compose.foundation.shape.CircleShape))
                }
                Text("${idx+1} / ${activeRow.size}",fontSize=13.sp,color=Color.White)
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
                          style: RowLayout, rowHeight: Dp, preview: Boolean = false, bannerSize: CardSize = style.size) {
    val count = slides.size
    val index = carouselIndex(pos, count)
    val current = slides[index]
    val displayDensity = androidx.compose.ui.platform.LocalDensity.current
    val automatic = style.format == CardFormat.AUTO
    val banner = style.format == CardFormat.BANNER
    val ratios = remember(slides) { mutableStateMapOf<String, Float>() }
    val heightLimit = if(preview) rowHeight*.79f else rowHeight*(.82f*style.size.scale).coerceAtMost(.99f)
    val dimensions = remember(slides, style, heightLimit, bannerSize, rowHeight) {
        derivedStateOf {
            slides.map { slide ->
                val ratio = when {
                    banner || (automatic && slide.service!=null) -> 16f/9
                    automatic -> ratios[slide.folder.id] ?: slide.folder.tileShape.aspectRatio()
                    else -> 2f/3
                }
                val wide=ratio>1.3f
                val h = when {
                    !wide -> heightLimit / ACTIVE_SCALE
                    preview -> heightLimit * .8f * bannerSize.bannerRatio / ACTIVE_SCALE
                    else -> rowHeight * bandHeight(bannerSize)
                }
                h * (if(wide) 16f/9 else ratio) to h
            }
        }
    }.value
    val widths = remember(dimensions, displayDensity) {
        with(displayDensity) { dimensions.map { it.first.toPx() } }
    }
    // Keep the request stable while Automatic learns the decoded image dimensions.
    val target = with(displayDensity) {
        (if(banner && !preview) rowHeight * bandHeight(bannerSize) else heightLimit).roundToPx()
    }
    val artWidth = when {
        automatic -> target.coerceIn(240, if (low) 420 else 640)
        banner -> (target * 16 / 9).coerceIn(240, if (low) 640 else 1200)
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
    val allocated = if(preview) rowHeight else
        (dimensions.maxOfOrNull { it.second } ?: heightLimit) * ACTIVE_SCALE + 10.dp
    val gap = with(displayDensity) { (if(preview) 6.dp else 10.dp).toPx() }
    Box(Modifier.fillMaxWidth().height(allocated), contentAlignment = Alignment.Center) {
        if(preview) Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = 42.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(current.group, Modifier.weight(1f), color = if (focused) Lagoon else Color.White,
                fontSize = 16.sp, letterSpacing = 0.2.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (focused) com.nuvio.tv.ui.components.EclipsePosition(index, count, Modifier.padding(end = 12.dp))
            Text("${index + 1} / $count", color = if (focused) Lagoon else Color(0xFFB9C9C6), fontSize = 13.sp)
        }
        val position = key(count, slides) { animateFloatAsState(pos.toFloat(), tween(if (low) 0 else Look.duration(158), easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "Collection position") }
        for (slot in carouselSlots(pos, count)) {
            val cardIndex = carouselIndex(slot, count)
            val slide = slides[cardIndex]
            val (width, height) = dimensions[cardIndex]
            key(slot, slide.parent, slide.folder.id) {
                val selected = slot == pos && focused
                Box(Modifier.offset(y = if(preview) 12.dp else 0.dp).size(width, height)
                    .zIndex(-abs(slot - pos).toFloat() + 4f)
                    .graphicsLayer {
                        val d = (slot - position.value).coerceIn(-3f, 3f)
                        val distance = abs(d)
                        translationX = slotOffset(slot, position.value, widths,gap)
                        // One uniform transform around the middle of the whole plate.
                        // Reserve the same gap on either side throughout the rotation.
                        val lift = if(focused) .04f else 0f
                        val travel = distance.coerceAtMost(1f)
                        val scale = 1f + lift * (1f - travel) - .135f * travel -
                            .035f * (distance - 1f).coerceIn(0f, 1f)
                        scaleX = scale
                        scaleY = scale
                        // Keep the viewing angle consistent across resolutions and sizes.
                        // The reference 572 px plate used a camera distance of 30.
                        cameraDistance = maxOf(4f, size.width / 19f)
                        rotationY = -21f * d.coerceIn(-1f, 1f)
                        alpha = (1f - .065f * distance) * (3f - distance).coerceIn(0f,1f)
                    }) {
                    if (selected && !low) {
                        val accent=Lagoon
                        Box(Modifier.fillMaxSize().graphicsLayer {
                            scaleX = 1.03f
                            scaleY = 1.03f
                        }.background(accent.copy(alpha = .11f), shape))
                    }
                    val plate = slide.service
                    val border = when {
                        selected -> Modifier.border(1.5.dp, Lagoon, shape)
                        plate != null -> Modifier.border(.7.dp, Color.White.copy(.18f), shape)
                        else -> Modifier
                    }
                    Box(
                        Modifier.fillMaxSize().clip(shape).background(Color(0xff10191a)).then(border),
                        contentAlignment = Alignment.Center
                    ) {
                        if (plate != null) {
                            ServicePlate(plate, slide.folder.title)
                        } else {
                            val options = if (banner && slide.art.logo!=null) slide.art.ambient else slide.art.cards
                            var attempt by com.nuvio.tv.ui.rememberArtworkAttempt(options, slide.folder.id)
                            val image = options.getOrNull(attempt)
                            val cover = image != null && image == slide.art.cover
                            val mark = slide.art.logo?.takeUnless { it==image }
                            var loaded by remember(options, image) { mutableStateOf(false) }
                            var logoLoaded by remember(mark) { mutableStateOf(false) }
                            if (image != null) key(image) {
                                Art(image, artWidth, artHeight, Modifier.fillMaxSize(),
                                    if(cover || mark==null) ContentScale.Fit else ContentScale.Crop,
                                    dimensions = { w, h ->
                                        if (automatic) ratios[slide.folder.id] = artworkRatio(w, h, slide.folder.tileShape.aspectRatio())
                                    }, ready = { loaded = true }) {
                                    if (options.getOrNull(attempt) == image) attempt++
                                }
                            }
                            if (!cover || mark!=null) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0x44000000), Color(0x80000000)))))
                            if (mark != null) key(mark) {
                                Art(mark, if(low) 512 else 960, if(low) 288 else 540, Modifier.fillMaxWidth(.70f).fillMaxHeight(.55f),
                                    ContentScale.Fit, ready = { logoLoaded = true })
                            }
                            if (!logoLoaded && (!loaded || !cover || mark!=null)) {
                                Text(listOfNotNull(slide.folder.coverEmoji, slide.folder.title).joinToString(" "),
                                    Modifier.align(Alignment.BottomCenter).padding(14.dp), color = Color.White, fontSize = 19.sp,letterSpacing=1.sp,
                                    fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        // Both built-in plates and custom covers share this focus layer.
                        // Removing it on blur cancels in-flight work and stops the drawable.
                        val gif = focusArtwork(
                            slide.folder.focusGifUrl, slide.folder.focusGifEnabled,
                            focused = selected, preview = preview
                        )
                        if (gif != null) key(gif) {
                            CollectionFocusGif(gif, artWidth, artHeight, low, plate)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionFocusGif(url: String, width: Int, height: Int, low: Boolean, plate: ServiceMark?) {
    // Avoid decoding intermediate selections while the remote is repeating.
    val settled by produceState(false, low) {
        delay(if (low) 250L else 160L)
        value = true
    }
    if (!settled) return

    val context = LocalContext.current
    val request = remember(context, url, width, height, low) {
        val limit = if (low) 480 else 960
        ImageRequest.Builder(context)
            .data(url)
            .size(width.coerceAtMost(limit), height.coerceAtMost(limit))
            .scale(coil3.size.Scale.FIT)
            // Keep the encoded file in Coil's disk cache, never share a running drawable.
            .memoryCachePolicy(CachePolicy.DISABLED)
            .repeatCount(-1)
            .build()
    }
    var ready by remember(request) { mutableStateOf(false) }
    // Keep the original art until decoding succeeds. A clean matte avoids
    // drawing two logos when a transparent GIF or a different shape is used.
    val matte = if (ready) Color(plate?.ink ?: 0xff10191aL) else Color.Transparent
    AsyncImage(
        model = request,
        contentDescription = null,
        modifier = Modifier.fillMaxSize().background(matte),
        alignment = Alignment.Center,
        contentScale = ContentScale.Fit,
        onSuccess = { ready = true },
        onError = { ready = false }
    )
}

@Composable
internal fun Art(url: String?, w: Int, h: Int, modifier: Modifier, scale: ContentScale = ContentScale.Crop,
                dimensions: ((Int, Int) -> Unit)? = null, ready: () -> Unit = {}, failed: () -> Unit = {}) {
    val context = LocalContext.current
    val request = remember(context, url, w, h, scale) {
        ImageRequest.Builder(context).data(url).size(w,h)
            .scale(if(scale==ContentScale.Fit) coil3.size.Scale.FIT else coil3.size.Scale.FILL).build()
    }
    AsyncImage(model = request, contentDescription = null, modifier = modifier,
        contentScale = scale, onSuccess = {
            dimensions?.invoke(it.result.image.width, it.result.image.height)
            ready()
        }, onError = { failed() })
}
