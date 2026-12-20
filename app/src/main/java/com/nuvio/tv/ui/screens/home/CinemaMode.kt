package com.nuvio.tv.ui.screens.home

import android.os.SystemClock
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.nuvio.tv.EclipseChoice
import com.nuvio.tv.Lagoon
import kotlinx.coroutines.delay

internal object Look {
    var revision by mutableIntStateOf(0)
    private val defaults = mapOf("speed" to 2, "shade" to 1, "veil" to 1)
    @Composable fun read(name: String): Int {
        val context = LocalContext.current
        val eclipseStyle = com.nuvio.tv.LocalStyle.current
        return remember(revision, name, eclipseStyle, eclipseStyle.revision) {
            eclipseStyle.prefs.getInt("view_$name", defaults[name] ?: 0)
        }
    }
    @Composable fun duration(ms: Int) = transitionTime(ms, read("speed"))

    fun select(prefs: android.content.SharedPreferences, name: String, i: Int) {
        prefs.edit().putInt("view_$name", i).apply()
        revision++
    }

    @Composable fun controls() {
        val context = LocalContext.current
        val eclipseStyle = com.nuvio.tv.LocalStyle.current
        val settings = listOf(
            Triple("idle","Cinema Mode",listOf("Off","10 sec","20 sec","30 sec")),
            Triple("veil","Navigation background",listOf("Clear","Soft","Dark","Solid")),
            Triple("hide","Home navigation",listOf("Always visible","Auto-hide")),
            Triple("speed","Browsing motion",listOf("Off","Fast","Normal")),
            Triple("shade","Backdrop",listOf("Light","Standard","Dark","Darker")),
            Triple("corners","Card corners",listOf("Default","Square","Soft","Rounded")),
            Triple("sort","Collection folders",listOf("Xperience order","A–Z"))
        )
        settings.forEach { (name, title, choices) ->
            val selected = read(name)
            Text(title, color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                choices.forEachIndexed { i, label ->
                    EclipseChoice(label,selected = i == selected) { select(eclipseStyle.prefs, name, i) }
                }
            }
        }
        Text("Home density",color = Color.White)
        Text("Apply a preset to all Home categories. Individual row overrides stay in place.",
            color = Color.LightGray, fontSize = 13.sp)
        val viewer = com.nuvio.tv.LocalViewerId.current
        val sizes = remember(eclipseStyle, eclipseStyle.revision) { CinemaHome.read(eclipseStyle.prefs) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(CinemaSize.Compact,CinemaSize.Standard,CinemaSize.Cinematic).forEach { size ->
                val preset = if (size == CinemaSize.Cinematic) cinemaDefaults else cinemaDefaults.mapValues { size }
                EclipseChoice(size.label,selected = preset.all { (k,v) -> sizes.sizeFor(k,k) == v }) {
                    CinemaHome.save(eclipseStyle.prefs,sizes + preset)
                }
            }
        }
    }
}

@Composable
internal fun CinemaPause(available: Boolean, ratings: Boolean, preview: () -> HeroPreview?) {
    val timeout = cinemaDelay(Look.read("idle"))
    if (!available || timeout == 0L || EclipseBrowse.open || EclipseBrowse.quick) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = LocalView.current
    val latest = rememberUpdatedState(preview)
    var item by remember { mutableStateOf<HeroPreview?>(null) }
    fun close() {
        EclipseBrowse.lastInput = SystemClock.elapsedRealtime()
        item = null
    }
    LaunchedEffect(timeout, lifecycle, view) {
        close()
        while (true) {
            delay(400)
            val now = SystemClock.elapsedRealtime()
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) close()
            else if (item == null) {
                if (!view.hasWindowFocus()) EclipseBrowse.lastInput = now
                else if (cinemaReady(timeout,now - EclipseBrowse.lastInput,true))
                    item = latest.value()?.takeIf { it.title.isNotBlank() }
            }
        }
    }
    val title = item ?: return
    Dialog(::close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val focus = remember { FocusRequester() }
        var visible by remember { mutableStateOf(false) }
        val fade = animateFloatAsState(if (visible) 1f else 0f, tween(Look.duration(360)),label = "Cinema fade")
        val context = LocalContext.current
        val candidates = remember(title) { artworkCandidates(title.backdrop,title.imageUrl,title.poster) }
        var index by remember(title) { mutableIntStateOf(0) }
        val shade = Look.read("shade")
        Box(Modifier.fillMaxSize().focusRequester(focus).onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyUp) close()
            true
        }.focusable().graphicsLayer { alpha = fade.value }.background(Color.Black)) {
            candidates.getOrNull(index)?.let { url ->
                val budget = eclipseBackdrop(EclipsePreferences.mode(context),
                    (context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice)
                val model = remember(url,budget) { ImageRequest.Builder(context).data(url)
                    .size(budget.width.coerceAtMost(1920),budget.height.coerceAtMost(1080)).build() }
                key(url) { AsyncImage(model,null,Modifier.fillMaxSize(),contentScale = ContentScale.Crop,
                    onError = { if (candidates.getOrNull(index) == url) index++ }) }
            }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = shade * .075f))
                .background(Brush.horizontalGradient(listOf(Color(0x99000000),Color.Transparent)))
                .background(Brush.verticalGradient(listOf(Color.Transparent,Color.Transparent,Color(0xec000000)))))
            com.nuvio.tv.ui.components.BrandWordmark(Modifier.padding(32.dp).width(130.dp))
            Column(Modifier.align(Alignment.BottomStart).padding(36.dp).fillMaxWidth(.61f),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                var failed by remember { mutableStateOf(false) }
                if (!failed && !title.logo.isNullOrBlank()) AsyncImage(title.logo,title.title,
                    Modifier.width(350.dp).height(94.dp),alignment = Alignment.CenterStart,
                    contentScale = ContentScale.Fit,onError = { failed = true })
                else Text(title.title,color = Color.White,fontSize = 36.sp,fontWeight = FontWeight.Bold,
                    maxLines = 2,overflow = TextOverflow.Ellipsis)
                val info = listOfNotNull(title.yearText,title.genres.firstOrNull(),title.runtimeText,
                    title.imdbText?.takeIf { ratings && it.isNotBlank() }?.let { "IMDb $it" })
                    .filter { it.isNotBlank() }.joinToString("   •   ")
                if (info.isNotEmpty()) Text(info,color = Lagoon,fontSize = 16.sp)
                title.description?.let { Text(it,color = Color.White,fontSize = 17.sp,lineHeight = 23.sp,
                    maxLines = 3,overflow = TextOverflow.Ellipsis) }
            }
        }
        LaunchedEffect(Unit) { focus.requestFocus(); visible = true }
    }
}
