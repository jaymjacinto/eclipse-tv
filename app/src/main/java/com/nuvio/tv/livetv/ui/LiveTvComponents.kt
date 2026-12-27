// Nuvio + IPTV by homelessbrian and contributors, GPL-3.0. Eclipse integration 2026-12-21. See LIVE-TV-PORT.md.
package com.nuvio.tv.livetv.ui

import android.view.LayoutInflater
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.live.LocalLive
import com.nuvio.tv.live.logoVariants
import com.nuvio.tv.live.stationBadge
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nuvio.tv.ui.screens.ambient.LocalAmbientIdleController
import com.nuvio.tv.live.shouldKeepLiveScreenAwake
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.Brush
import com.nuvio.tv.live.minutesRemaining
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** True = focused items are filled with the accent color; false = tinted fill with an accent outline. */
internal val LocalLiveSolidHighlight = staticCompositionLocalOf { false }

/**
 * @param marquee scrolls single-line text that doesn't fit, like TiviMate does for the
 * focused program. Only turn it on for the focused item.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LiveText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = paper,
    size: TextUnit = 16.sp,
    weight: FontWeight = FontWeight.Normal,
    maxLines: Int = 1,
    align: TextAlign? = null,
    marquee: Boolean = false
) {
    Text(
        text = text,
        modifier = if (marquee && maxLines == 1) {
            modifier.basicMarquee(
                iterations = Int.MAX_VALUE,
                initialDelayMillis = 1_200,
                repeatDelayMillis = 1_500
            )
        } else modifier,
        color = color,
        fontSize = size,
        fontWeight = weight,
        maxLines = maxLines,
        softWrap = !(marquee && maxLines == 1),
        overflow = if (marquee && maxLines == 1) TextOverflow.Clip else TextOverflow.Ellipsis,
        textAlign = align
    )
}

internal val mint get() = com.nuvio.tv.Lagoon
internal fun tint(fraction:Float) = androidx.compose.ui.graphics.lerp(Color(0xff19191b),mint,fraction)
internal val hideListingLabel:Boolean @Composable get() = com.nuvio.tv.live.LocalLive.current.options.hideNoListings
internal val paper = Color(0xfff6faf9)
internal val slate = Color(0xffc1c1c6)
internal val glass = Color(0xff1c1c1f)
internal val ocean:Brush @Composable get() {
    val accent = if(com.nuvio.tv.live.LocalLive.current.options.profileTint) mint else Color(0xff48484c)
    return remember(accent) {
        val base=Color(0xff141416)
        Brush.linearGradient(listOf(androidx.compose.ui.graphics.lerp(base,accent,.105f),
            androidx.compose.ui.graphics.lerp(base,accent,.035f),base))
    }
}
internal fun guideSurface() = Color(0xff242427)
internal fun guideSurfaceVariant() = Color(0xff303034)

@Composable
internal fun PlayingBars() {
    Row(Modifier.width(16.dp),horizontalArrangement=Arrangement.spacedBy(2.dp),verticalAlignment=Alignment.CenterVertically) {
        for (h in listOf(7,14,10)) Box(Modifier.width(3.dp).height(h.dp).background(mint,RoundedCornerShape(2.dp)))
    }
}

@Composable
internal fun KeyHint(key:String, caption:String) {
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        LiveText(key,Modifier.border(1.dp,mint.copy(alpha=.48f),RoundedCornerShape(5.dp))
            .padding(horizontal=5.dp, vertical=1.dp),mint,12.sp,FontWeight.SemiBold)
        LiveText(caption,size=13.sp)
    }
}

/** Background / border / text colors for a focused or unfocused guide cell. */
internal data class LiveCellColors(val background: Color, val border: Color, val text: Color)

@Composable
internal fun liveCellColors(focused: Boolean, idle: Color, idleText: Color = paper): LiveCellColors {
    if (!focused) return LiveCellColors(idle, Color.Transparent, idleText)
    return if (LocalLiveSolidHighlight.current) {
        LiveCellColors(mint, Color.Transparent, NuvioTheme.colors.OnSecondary)
    } else {
        LiveCellColors(tint(.24f),mint,paper)
    }
}

/** A focusable row that highlights like TiviMate menus. Supports long press. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LiveFocusRow(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onFocused: (() -> Unit)? = null,
    content: @Composable RowScope.(focused: Boolean) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val colors = liveCellColors(focused, if (selected) guideSurfaceVariant() else Color.Transparent)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.background)
            .border(2.dp, colors.border, RoundedCornerShape(8.dp))
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused?.invoke()
            }
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        content(focused)
    }
}

@Composable
internal fun focusedTextColor(focused: Boolean): Color =
    if (focused && LocalLiveSolidHighlight.current) NuvioTheme.colors.OnSecondary else paper

@Composable
internal fun focusedSecondaryTextColor(focused: Boolean): Color =
    if (focused && LocalLiveSolidHighlight.current) NuvioTheme.colors.OnSecondary.copy(alpha = 0.8f)
    else slate

@Composable
internal fun ChannelLogo(channel:LiveChannel, size:Dp) {
    val ids=remember(channel.stationId,channel.tvgId){listOfNotNull(channel.stationId,channel.tvgId)}
    val labels=remember(channel.guideName,channel.tvgName,channel.name){
        listOfNotNull(channel.guideName,channel.tvgName,channel.name)
    }
    StationLogo(channel.logo, size, channel.name, ids, labels, channel.group, channel.logoBackups)
}

@Composable
internal fun StationLogo(url:String?,size:Dp,label:String,ids:List<String>,names:List<String>,
    group:String="",backups:List<String> = emptyList()) {
    val tv=LocalLive.current
    androidx.compose.runtime.key(tv,url,ids,names,group,backups) {
        val cacheKey=remember { listOf(ids,names,group,url,backups).toString() }
        val initial=remember {
            val links=logoVariants(listOfNotNull(url)+backups)
            (listOfNotNull(tv.workingLogos.get(cacheKey))+links).distinct()
        }
        var pending by remember { mutableStateOf(initial) }
        var expanded by remember { mutableStateOf(false) }
        if(pending.isEmpty() && !expanded) {
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(100)
                pending=tv.alternateLogos(ids,names,group).filterNot { it in initial }
                expanded=true
            }
        }
        val image=pending.firstOrNull()
        Box(Modifier.size(width=size*1.6f,height=size),contentAlignment=Alignment.Center) {
            if(image!=null) {
                AsyncImage(model=image,contentDescription=null,contentScale=ContentScale.Fit,
                    onSuccess={if(image!=url) tv.workingLogos.put(cacheKey,image)},
                    onError={
                        if(pending.firstOrNull()==image){
                            if(tv.workingLogos.get(cacheKey)==image)tv.workingLogos.remove(cacheKey)
                            pending=pending.drop(1)
                        }
                    },modifier=Modifier.fillMaxSize().padding(1.dp))
            } else if(expanded) {
                LiveText(remember(label){stationBadge(label)},color=mint,size=12.sp,weight=FontWeight.Bold)
            }
        }
    }
}

/** Centered modal panel used by the context menu, program info and text input dialogs. */
@Composable
internal fun LiveDialog(
    onDismiss: () -> Unit,
    width: Dp = 520.dp,
    content: @Composable () -> Unit
) {
    // A dialog opened by a long press appears while OK is still held. Swallow the rest of that
    // press (its repeats and its release) so it can't click the first menu item and close the menu.
    var sawKeyDown by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .onPreviewKeyEvent { e ->
                    when (e.type) {
                        KeyEventType.KeyDown -> {
                            if (!sawKeyDown && e.nativeKeyEvent.repeatCount > 0) {
                                true
                            } else {
                                sawKeyDown = true
                                false
                            }
                        }
                        KeyEventType.KeyUp -> !sawKeyDown
                        else -> false
                    }
                }
                .widthIn(min = 320.dp, max = width)
                .heightIn(max = 620.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(glass)
                .border(1.dp, Color(0xff444449), RoundedCornerShape(16.dp))
                .padding(20.dp)
        ) {
            content()
        }
    }
}

@Composable
internal fun LivePlayerSurface(
    player: Player?,
    modifier: Modifier = Modifier,
    useSurfaceView: Boolean,
    resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT
) {
    val layout = if (useSurfaceView) R.layout.live_tv_surface_player_view else R.layout.live_tv_texture_player_view
    var viewRef by remember { mutableStateOf<PlayerView?>(null) }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            (LayoutInflater.from(ctx).inflate(layout, null) as PlayerView).also { viewRef = it }
        },
        update = { view ->
            if (view.player !== player) view.player = player
            if(view.resizeMode!=resizeMode){
                view.resizeMode=resizeMode
                view.requestLayout()
            }
        }
    )
    // Scope Android's screen-on request to the actual video view. Keep the
    // in-app slideshow in sync even when the guide is hosting the player.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val idle = LocalAmbientIdleController.current
    val surface = viewRef
    if (player != null && surface != null) {
        DisposableEffect(surface, player, lifecycle, idle) {
            val token = Any()
            fun sync() {
                val active = shouldKeepLiveScreenAwake(
                    visible = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED),
                    playing = player.isPlaying,
                    buffering = player.playbackState == Player.STATE_BUFFERING,
                    wantsPlay = player.playWhenReady,
                    suppressed = player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE,
                    failed = player.playerError != null
                )
                if (surface.keepScreenOn != active) surface.keepScreenOn = active
                idle?.setLivePlayback(token, active)
            }
            val listener = object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = sync()
            }
            val observer = LifecycleEventObserver { _, _ -> sync() }
            player.addListener(listener)
            lifecycle.addObserver(observer)
            sync()
            onDispose {
                lifecycle.removeObserver(observer)
                player.removeListener(listener)
                surface.keepScreenOn = false
                idle?.setLivePlayback(token, false)
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose { viewRef?.player = null }
    }
}

/** Pauses Live TV when the app goes to the background (Home button) and resumes on return. */
@Composable
internal fun PauseLiveTvInBackground(playback: com.nuvio.tv.livetv.player.LiveTvPlaybackController) {
    val context = androidx.compose.ui.platform.LocalContext.current
    DisposableEffect(context, playback) {
        var c: android.content.Context? = context
        while (c is android.content.ContextWrapper && c !is androidx.lifecycle.LifecycleOwner) c = c.baseContext
        val lifecycle = (c as? androidx.lifecycle.LifecycleOwner)?.lifecycle
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> playback.onAppBackground()
                androidx.lifecycle.Lifecycle.Event.ON_START -> playback.onAppForeground()
                else -> Unit
            }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
}

// Guide and player formatting run on the main thread. Keep the formatters
// thread-local and invalidate them on locale or time zone changes.
private class TimeFormats(val locale:Locale,val zone:java.util.TimeZone) {
    val clock=SimpleDateFormat("h:mm a",locale)
    val military=SimpleDateFormat("HH:mm",locale)
    val day=SimpleDateFormat("yyyyMMdd",Locale.US)
    val sportsDay by lazy(LazyThreadSafetyMode.NONE) { SimpleDateFormat("EEE d MMM",locale) }
    val weekday=SimpleDateFormat("EEE ",locale)
}
private val formats=ThreadLocal<TimeFormats>()
private fun timeFormats():TimeFormats {
    val locale=Locale.getDefault()
    val zone=java.util.TimeZone.getDefault()
    return formats.get()?.takeIf{it.locale==locale && it.zone.id==zone.id}
        ?: TimeFormats(locale,zone).also { formats.set(it) }
}
internal fun formatSportsDay(ms: Long) = timeFormats().sportsDay.format(Date(ms))

internal fun formatClock(ms: Long, use24h: Boolean): String = with(timeFormats()){
    (if(use24h)military else clock).format(Date(ms))
}

internal fun formatRange(startMs: Long, stopMs: Long, use24h: Boolean): String =
    "${formatClock(startMs, use24h)} – ${formatClock(stopMs, use24h)}"

internal fun formatDayClock(ms: Long, now: Long, use24h: Boolean): String {
    val day = timeFormats().day
    val sameDay = day.format(Date(ms)) == day.format(Date(now))
    val prefix = if (sameDay) "" else timeFormats().weekday.format(Date(ms))
    return prefix + formatClock(ms, use24h)
}

internal fun minutesLeftLabel(stopMs: Long, now: Long): String {
    val min = minutesRemaining(stopMs, now)
    return if (min >= 60) "${min / 60}h ${min % 60}m left" else "${min}m left"
}
