// Nuvio + IPTV by homelessbrian and contributors, GPL-3.0. Eclipse integration 2026-12-21. See LIVE-TV-PORT.md.
package com.nuvio.tv.livetv.ui

import com.nuvio.tv.ui.util.dpadHoldScroll
import com.nuvio.tv.eclipseGlass
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.animation.core.tween
import androidx.compose.runtime.withFrameNanos
import com.nuvio.tv.livetv.model.EpgProgram
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.ui.AspectRatioFrameLayout
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.player.LiveTrackOption
import com.nuvio.tv.livetv.player.LiveSeek
import com.nuvio.tv.livetv.player.MINUTE_MS
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val resizeModes = listOf("Fit","Zoom","Stretch")
private data class Transport(val key:String,val label:String,val image:ImageVector?=null,
    val action:()->Unit)
private enum class PlayerDialog { NONE, OPTIONS, AUDIO, SUBTITLES, PICTURE, RECENT }

@Composable
internal fun LiveTvPlayerScreen(
    onBack: () -> Unit,
    viewModel: LiveTvViewModel,
    onMulti: ((LiveChannel) -> Unit)? = null,
    onGame: (() -> Unit)? = null
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val playback by viewModel.playbackState.collectAsStateWithLifecycle()
    val user by viewModel.userState.collectAsStateWithLifecycle()
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val programs by viewModel.programs.collectAsStateWithLifecycle()
    val now by viewModel.now.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    PauseLiveTvInBackground(viewModel.playback)

    DisposableEffect(Unit) {
        viewModel.playback.attach()
        onDispose {
            viewModel.playback.detach()
        }
    }

    val rootFocus = remember { FocusRequester() }
    val listFocus = remember { FocusRequester() }
    var bannerVisible by remember { mutableStateOf(true) }
    var bannerToken by remember { mutableIntStateOf(0) }
    var listVisible by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf(PlayerDialog.NONE) }
    val resizeIndex=viewModel.pictureMode
    var numberBuffer by remember { mutableStateOf("") }
    val press=rememberPress()
    val controls = viewModel.playback
    val seek = remember(controls, playback.channelKey, playback.catchupTitle) { SeekGesture(scope) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(seek, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) { seek.cancel(); press.cancel() }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); seek.cancel(); press.cancel() }
    }
    var toast by remember { mutableStateOf<String?>(null) }

    val current: LiveChannel? = viewModel.channelByKey(playback.channelKey) ?: viewModel.playback.tuned

    var controlKey by remember {mutableStateOf<String?>(null)}
    fun showBanner() { bannerVisible = true; bannerToken++ }
    fun dismiss() { bannerVisible=false;controlKey=null }
    fun openGuide() { dismiss();listVisible=true }
    fun openDialog(value:PlayerDialog) {dismiss();dialog=value}

    LaunchedEffect(bannerToken, settings.infoBannerSeconds, seek.active) {
        if (!bannerVisible || seek.active) return@LaunchedEffect
        delay(settings.infoBannerSeconds.coerceAtLeast(2) * 1000L)
        dismiss()
    }
    LaunchedEffect(playback.channelKey) { controlKey=null; if(!listVisible)showBanner() }
    LaunchedEffect(toast) { if (toast != null) { delay(2_000); toast = null } }

    LaunchedEffect(numberBuffer) {
        if (numberBuffer.isEmpty()) return@LaunchedEffect
        delay(1_300)
        val n = numberBuffer.toIntOrNull()
        numberBuffer = ""
        n?.let { viewModel.channelByNumber(it) }?.let { viewModel.preview(it) } ?: run { if (n != null) toast = "No channel $n" }
    }
    LaunchedEffect(listVisible,dialog) {
        if(dialog!=PlayerDialog.NONE)return@LaunchedEffect
        withFrameNanos { }
        if(listVisible) {
            if(!runCatching{listFocus.requestFocus()}.getOrDefault(false)) {
                withFrameNanos { }
                if(!runCatching{listFocus.requestFocus()}.getOrDefault(false))listVisible=false
            }
        } else runCatching { rootFocus.requestFocus() }
    }

    fun zap(direction: Int) {
        viewModel.zap(playback.channelKey, direction)?.let { viewModel.preview(it) }
    }

    val nowProgram=remember(programs,current?.key,now) {
        current?.let { ch -> programs[ch.key]?.atTime(now) }
    }
    val watchingTitle=playback.catchupTitle ?: nowProgram?.title
    val archive=playback.catchupTitle!=null
    val player=controls.player
    val step = controls.skipStepMs()
    val unit = if (step == MINUTE_MS) "1m" else "10s"
    fun skip(delta: Long) {
        showBanner()
        toast = when (controls.seekBy(delta)) {
            LiveSeek.AtLive -> "Already live"
            LiveSeek.AtStart -> "Start of available replay"
            LiveSeek.Unavailable -> when {
                playback.isBuffering -> "Wait for playback to start"
                archive -> "Seeking unavailable for this replay"
                else -> "This channel has no replay window"
            }
            LiveSeek.GoLive -> "Back to live"
            is LiveSeek.Replay -> "Channel replay"
            is LiveSeek.Position -> null
        }
    }
    val hasRecent = bannerVisible && current != null && remember(viewModel, ui, user.recent, current.key) {
        user.recent.any { it != current.key && viewModel.channelByKey(it) != null }
    }
    val actions=buildList<Transport> {
        if(current!=null && bannerVisible) {
            if(onGame!=null) add(Transport("game","Game",Icons.Rounded.Sensors){ dismiss();onGame() })
            if(player!=null && player.isCommandAvailable(androidx.media3.common.Player.COMMAND_PLAY_PAUSE)){
                val pause=player.playWhenReady
                add(Transport("toggle",if(pause)"Pause" else "Play",if(pause)Icons.Rounded.Pause else Icons.Rounded.PlayArrow){
                    controls.togglePause()
                })
            }
            add(Transport("rewind","−$unit",if(step==MINUTE_MS) Icons.Rounded.FastRewind else Icons.Rounded.Replay10){skip(-step)})
            add(Transport("forward","+$unit",if(step==MINUTE_MS) Icons.Rounded.FastForward else Icons.Rounded.Forward10){skip(step)})
            if(controls.canReturnLive()) {
                add(Transport("live","Go live",Icons.Rounded.Sensors) {
                    if(archive) controls.play(current) else controls.goLive()
                    dismiss()
                })
            }
            if((!archive || controls.rewoundFromLive) && onMulti!=null) add(Transport("multiview","Multiview",Icons.Rounded.GridView) {
                dismiss()
                onMulti(current)
            })
            val favorite=current.key in user.favorites
            add(Transport("favorite",if(favorite)"Saved" else "Favorite",
                if(favorite)Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder){viewModel.toggleFavorite(current)})
            add(Transport("aspect","Picture",Icons.Rounded.AspectRatio){openDialog(PlayerDialog.PICTURE)})
            if(hasRecent)
                add(Transport("recent","Recent",Icons.Rounded.History){openDialog(PlayerDialog.RECENT)})
            add(Transport("options","Options",Icons.Rounded.Settings){openDialog(PlayerDialog.OPTIONS)})
        }
    }
    val cursor=if(controlKey==null) -1 else actions.indexOfFirst{it.key==controlKey}.coerceAtLeast(0)
    fun stepControl(delta:Int) {
        if(actions.isEmpty())return
        val target=(cursor+delta).coerceIn(actions.indices)
        controlKey=actions[target].key
        showBanner()
    }
    BackHandler(enabled = dialog==PlayerDialog.NONE && !listVisible) {
        if (seek.active) seek.cancel() else if (bannerVisible) dismiss() else onBack()
    }
    BackHandler(enabled = listVisible) { listVisible = false }

    CompositionLocalProvider(LocalLiveSolidHighlight provides settings.solidHighlight) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .onPreviewKeyEvent { e ->
                if (listVisible || dialog != PlayerDialog.NONE) return@onPreviewKeyEvent false
                val isOk = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter || e.key == Key.ButtonA
                val native = e.nativeKeyEvent
                val code = native.keyCode
                if (seek.owns(code)) {
                    if (e.type == KeyEventType.KeyUp) {
                        val jump = seek.release(native.isCanceled || playback.error != null, controls.replayRange())
                        if (jump != null && jump != 0L) skip(jump)
                    }
                    return@onPreviewKeyEvent true
                }
                if (e.type == KeyEventType.KeyDown && seek.active) {
                    seek.cancel()
                    if (e.key == Key.Back) return@onPreviewKeyEvent true
                }
                val signedStep = when {
                    e.key == Key.MediaRewind -> -step
                    e.key == Key.MediaFastForward -> step
                    isOk && cursor >= 0 && playback.error == null && controlKey == "rewind" -> -step
                    isOk && cursor >= 0 && playback.error == null && controlKey == "forward" -> step
                    else -> 0L
                }
                if (signedStep != 0L) {
                    if (e.type == KeyEventType.KeyDown && native.repeatCount == 0) {
                        press.cancel()
                        toast = null
                        showBanner()
                        seek.start(code, signedStep, controls.replayRange())
                    }
                    return@onPreviewKeyEvent true
                }

                if(isOk) return@onPreviewKeyEvent press.accept(e,
                    { openDialog(PlayerDialog.OPTIONS) },
                    { when {
                        playback.error!=null -> viewModel.playback.retry()
                        cursor>=0 -> { showBanner();actions.getOrNull(cursor)?.action?.invoke() }
                        else -> {showBanner();controlKey=actions.firstOrNull()?.key ?: "toggle"}
                    } })
                press.cancel()
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    cursor>=0 && e.key==Key.DirectionLeft -> {stepControl(-1);true}
                    cursor>=0 && e.key==Key.DirectionRight -> {stepControl(1);true}
                    cursor>=0 && e.key==Key.DirectionUp -> {openGuide();true}
                    cursor>=0 && e.key==Key.DirectionDown -> {dismiss();true}
                    e.key == Key.DirectionUp || e.key == Key.ChannelUp -> { zap(1); true }
                    e.key == Key.DirectionDown || e.key == Key.ChannelDown -> { zap(-1); true }
                    e.key == Key.DirectionLeft -> {
                        if (archive) skip(-maxOf(30_000L,step)) else openGuide()
                        true
                    }
                    e.key == Key.DirectionRight -> {
                        if (archive) skip(maxOf(30_000L,step)) else {
                            if(e.nativeKeyEvent.repeatCount==0) viewModel.previousChannel()?.let { viewModel.preview(it) }
                            showBanner()
                        }
                        true
                    }
                    e.key == Key.Info -> { showBanner(); true }
                    e.key == Key.Menu -> { openDialog(PlayerDialog.OPTIONS); true }
                    e.key == Key.MediaPlayPause || e.key == Key.MediaPlay || e.key == Key.MediaPause -> {
                        when(e.key) {
                            Key.MediaPlay -> viewModel.playback.player?.play()
                            Key.MediaPause -> viewModel.playback.player?.pause()
                            else -> viewModel.playback.togglePause()
                        }
                        true
                    }
                    code == AndroidKeyEvent.KEYCODE_LAST_CHANNEL -> {
                        viewModel.previousChannel()?.let { viewModel.preview(it) }
                        true
                    }
                    code in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 -> {
                        if (numberBuffer.length < 5) numberBuffer += (code - AndroidKeyEvent.KEYCODE_0).toString()
                        true
                    }
                    e.key == Key.Back -> false
                    else -> false
                }
            }
            .focusable()
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(),contentAlignment=Alignment.Center) {
            val ratio=if(playback.videoHeight>0) playback.videoWidth*playback.pixelRatio/playback.videoHeight else 0f
            val frame=pictureFrame(maxWidth.value,maxHeight.value,ratio,resizeIndex)
            LivePlayerSurface(player=player,modifier=Modifier.requiredSize(frame.first.dp,frame.second.dp),
                useSurfaceView=true,resizeMode=AspectRatioFrameLayout.RESIZE_MODE_FILL)
        }
        if(playback.error!=null) Box(Modifier.fillMaxSize().background(Color.Black))

        // Status in the middle of the screen
        val centerMessage = when {
            current == null -> "Nothing playing"
            playback.error != null && playback.reconnectAttempt > 3 -> "${playback.error} · press OK to retry"
            playback.error != null -> "Reconnecting… (${playback.reconnectAttempt})"
            playback.isBuffering -> "Buffering…"
            else -> null
        }
        centerMessage?.let {
            LiveText(
                it,
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                size = 18.sp
            )
        }

        // A passive tune banner keeps channel-up/down available. OK activates the controls.
        if(bannerVisible && current != null && !listVisible && dialog==PlayerDialog.NONE) {
            val next=programs[current.key]?.let { it.getOrNull(it.firstAfter(nowProgram?.stopMs ?: now)) }
            val time24=settings.use24HourClock
            InfoBanner(
                modifier=Modifier.align(Alignment.BottomCenter),
                channel=current,
                showNumber=settings.showChannelNumbers,
                title=watchingTitle ?: if(hideListingLabel) current.name else "No listings available",
                program=nowProgram?.takeUnless{archive},
                nextLine=next?.takeUnless{archive}?.let{"Up next   "+formatClock(it.startMs,time24)+"   "+it.title},
                archive=archive,
                clock=formatClock(now,time24),
                now=now, time24=time24,
                resolution=playback.videoHeight.takeIf{it>0}?.let{height->
                    "${height}p"+(player?.videoFormat?.frameRate?.takeIf{it>0}?.let{"   ${Math.round(it)} fps"} ?: "")
                },
                actions=actions,cursor=cursor,controls=controls,seek=seek,refresh=bannerToken
            )
        }

        if(listVisible) {
            val zapList = viewModel.zapList()
            val startIdx = zapList.position(playback.channelKey).coerceAtLeast(0)
            val state = rememberLazyListState(initialFirstVisibleItemIndex = (startIdx - 2).coerceAtLeast(0))
            Column(Modifier.fillMaxHeight().fillMaxWidth(.355f)
                .background(Brush.horizontalGradient(listOf(tint(.09f),tint(.035f).copy(alpha=.96f))))
                .padding(horizontal=14.dp, vertical=14.dp).onPreviewKeyEvent { e ->
                    if (e.type==KeyEventType.KeyDown && (e.key==Key.DirectionRight || e.key==Key.DirectionLeft)){listVisible=false;true} else false
                }) {
                Row(Modifier.fillMaxWidth().padding(horizontal=9.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LiveTv,null,tint=mint,modifier=Modifier.size(20.dp))
                    Spacer(Modifier.width(9.dp))
                    LiveText(ui.groups.firstOrNull{it.id==ui.selectedGroupId}?.title ?: "Channels",Modifier.weight(1f),size=18.sp,weight=FontWeight.SemiBold)
                    LiveText(formatClock(now,settings.use24HourClock),size=13.sp,color=slate)
                }
                Spacer(Modifier.height(9.dp))
                LazyColumn(Modifier.dpadHoldScroll(state).weight(1f),state=state,verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    items(zapList,key={it.key}){ch->
                        val events=programs[ch.key].orEmpty()
                        val event=events.atTime(now)
                        val live=ch.key==playback.channelKey
                        LiveFocusRow(
                            modifier=Modifier.fillMaxWidth().then(if (ch.key==zapList.getOrNull(startIdx)?.key) Modifier.focusRequester(listFocus) else Modifier),
                            selected=live,
                            onClick={viewModel.preview(ch);listVisible=false},
                            onLongClick={
                                toast=if(ch.key in user.favorites)"Removed from favorites" else "Added to favorites"
                                viewModel.toggleFavorite(ch)
                            }
                        ) { f ->
                            if(settings.showChannelLogos) ChannelLogo(ch,32.dp)
                            Column(Modifier.weight(1f)) {
                                LiveText((if(settings.showChannelNumbers)"${ch.number}   " else "")+ch.name,
                                    color=if(live)mint else slate,size=13.sp,weight=FontWeight.Medium,marquee=f)
                                LiveText(event?.title ?: if(hideListingLabel) "" else "No listings",size=15.sp,weight=FontWeight.SemiBold,marquee=f)
                                if(f) events.firstOrNull{it.startMs>now}?.let {
                                    LiveText("Next   "+formatClock(it.startMs,settings.use24HourClock)+"   "+it.title,size=12.sp,color=slate)
                                }
                            }
                            if(live) PlayingBars()
                            else if(ch.key in user.favorites) Icon(Icons.Rounded.Favorite,null,tint=mint,modifier=Modifier.size(15.dp))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top=10.dp),horizontalArrangement=Arrangement.SpaceEvenly) {
                    KeyHint("OK","Watch")
                    KeyHint("Hold OK","Favorite")
                    KeyHint("Back","Close")
                }
            }
        }

        if (numberBuffer.isNotEmpty()) {
            LiveText(
                numberBuffer,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(28.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.7f))
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                size = 40.sp,
                weight = FontWeight.Bold
            )
        }
        toast?.let {
            LiveText(
                it,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 28.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.7f))
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            )
        }
    }

    when (dialog) {
        PlayerDialog.OPTIONS -> current?.let { ch ->
            PlayerOptionsDialog(
                channel = ch,
                isFavorite = ch.key in user.favorites,
                aspectLabel = resizeModes[resizeIndex],
                archive = playback.catchupTitle != null,
                onDismiss = { dialog = PlayerDialog.NONE; scope.launch { delay(60); runCatching { rootFocus.requestFocus() } } },
                onAudio = { dialog = PlayerDialog.AUDIO },
                onSubtitles = { dialog = PlayerDialog.SUBTITLES },
                onAspect = { dialog=PlayerDialog.PICTURE },
                onFavorite = { viewModel.toggleFavorite(ch); dialog = PlayerDialog.NONE },
                onHide = {
                    viewModel.hideChannel(ch)
                    dialog = PlayerDialog.NONE
                    zap(1)
                },
                onPrevious = {
                    dialog = PlayerDialog.NONE
                    viewModel.previousChannel()?.let { viewModel.preview(it) }
                },
                onBackToLive = { dialog = PlayerDialog.NONE; viewModel.playback.play(ch) },
                onRetry = { dialog = PlayerDialog.NONE; viewModel.playback.retry() },
                controls=viewModel.playback,
                step=step, onSkip=::skip,
                recent=user.recent.take(5).mapNotNull {viewModel.channelByKey(it)},
                tune={viewModel.preview(it);dialog=PlayerDialog.NONE}
            )
        } ?: run { dialog = PlayerDialog.NONE }
        PlayerDialog.PICTURE -> {
            val entry=remember { FocusRequester() }
            val details=listOf("Original shape, no cropping","Enlarge and crop the edges","Fill screen, change shape if needed")
            LiveDialog({dialog=PlayerDialog.NONE},width=490.dp) {
                LiveText("Picture size",size=21.sp,weight=FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                resizeModes.forEachIndexed { i,label ->
                    MenuItem((if(i==resizeIndex)"✓  " else "")+label+"    ·    "+details[i],
                        if(i==resizeIndex) Modifier.focusRequester(entry) else Modifier) {
                        viewModel.setPictureMode(i)
                        dialog=PlayerDialog.NONE
                        toast=label+"   ·   "+details[i]
                    }
                }
                LiveText("Fit and Stretch look alike when the picture already fills the screen.",size=13.sp,color=slate,maxLines=2)
            }
            LaunchedEffect(Unit){withFrameNanos{};runCatching { entry.requestFocus() }}
        }
        PlayerDialog.RECENT -> {
            val entry=remember { FocusRequester() }
            val recent=user.recent.filter{ it!=current?.key }.mapNotNull{ viewModel.channelByKey(it) }.take(12)
            LiveDialog({dialog=PlayerDialog.NONE},width=460.dp){
                LiveText("Recent channels",size=21.sp,weight=FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    recent.forEachIndexed { i,ch ->
                        MenuItem("${ch.number}    ${ch.name}",if(i==0)Modifier.focusRequester(entry) else Modifier) {
                            dialog=PlayerDialog.NONE
                            viewModel.preview(ch)
                        }
                    }
                }
            }
            LaunchedEffect(Unit){withFrameNanos{};runCatching { entry.requestFocus() }}
        }
        PlayerDialog.AUDIO -> TrackDialog(
            title = "Audio",
            options = viewModel.playback.audioTracks(),
            allowOff = false,
            onPick = { viewModel.playback.selectTrack(C.TRACK_TYPE_AUDIO, it); dialog = PlayerDialog.NONE },
            onDismiss = { dialog = PlayerDialog.NONE }
        )
        PlayerDialog.SUBTITLES -> TrackDialog(
            title = "Subtitles",
            options = viewModel.playback.subtitleTracks(),
            allowOff = true,
            onPick = { viewModel.playback.selectTrack(C.TRACK_TYPE_TEXT, it); dialog = PlayerDialog.NONE },
            onDismiss = { dialog = PlayerDialog.NONE }
        )
        PlayerDialog.NONE -> Unit
    }
    }
}

@Composable
private fun InfoBanner(
    modifier:Modifier,channel:LiveChannel,showNumber:Boolean,title:String,
    program:EpgProgram?,nextLine:String?,archive:Boolean,clock:String,now:Long,time24:Boolean,
    resolution:String?,actions:List<Transport>,cursor:Int,
    controls:com.nuvio.tv.livetv.player.LiveTvPlaybackController, seek:SeekGesture, refresh:Int
) {
    val seeking = seek.active || actions.getOrNull(cursor)?.let { it.key=="rewind" || it.key=="forward" } == true
    Column(modifier.fillMaxWidth().background(Brush.verticalGradient(
        0f to Color.Transparent,.35f to Color(0xb00C0C0F),1f to Color(0xfa0C0C0F)))
        .padding(start=36.dp,end=36.dp,top=54.dp,bottom=22.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(18.dp)){
          Column(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            if(showNumber)LiveText(channel.number.toString(),size=15.sp,weight=FontWeight.Medium)
            LiveText(channel.name,Modifier.widthIn(max=300.dp),size=16.sp,weight=FontWeight.Bold)
            Box(Modifier.size(7.dp).background(if(archive)mint else Color(0xffff5258),RoundedCornerShape(50)))
            LiveText(if(archive)"REPLAY" else "LIVE",size=13.sp,weight=FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            resolution?.let { LiveText(it,size=14.sp,color=slate) }
            LiveText(clock,size=16.sp,weight=FontWeight.SemiBold)
        }
        LiveText(title,Modifier.fillMaxWidth(),size=30.sp,weight=FontWeight.Bold,marquee=true)
        Row(Modifier.fillMaxWidth().padding(top=3.dp),verticalAlignment=Alignment.CenterVertically) {
            program?.let {
                LiveText(formatRange(it.startMs,it.stopMs,time24)+"   •   "+minutesLeftLabel(it.stopMs,now),size=15.sp)
            }
            if(nextLine!=null)LiveText(nextLine,Modifier.weight(1f).padding(start=18.dp),color=paper,size=14.sp,
                align=androidx.compose.ui.text.style.TextAlign.End)
        }
          }
          if(program!=null) ProgramCover(program,channel,compact=true)
        }
        Spacer(Modifier.height(12.dp))
        if (seeking) ReplayTimeline(controls,seek,refresh)
        else if(program!=null)ProgressBar(program.progress(now),Modifier.fillMaxWidth())
        else Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha=.25f)))
        Spacer(Modifier.height(12.dp))
        if(cursor<0) {
            if (seeking) KeyHint("Release","Jump to position") else KeyHint("OK","Show controls")
        } else {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(7.dp)){
                actions.forEachIndexed { index,item ->
                    val active=index==cursor
                    val color=if(active)Color(0xff101013) else paper
                    Row(Modifier.weight(if (item.key=="multiview") 1.44f else 1f).height(42.dp)
                        .eclipseGlass(RoundedCornerShape(14.dp),mint,active,solidFocus=true),
                        verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterHorizontally)) {
                        if(actions.size <= 7 || item.key=="multiview" || item.key=="rewind" || item.key=="forward")
                            item.image?.let { Icon(it,null,tint=color,modifier=Modifier.size(18.dp)) }
                        LiveText(item.label,size=14.sp,color=color,weight=FontWeight.SemiBold)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top=10.dp),horizontalArrangement=Arrangement.spacedBy(21.dp)){
                KeyHint("← →","Move")
                KeyHint("OK",if (seeking) "Skip" else "Select")
                if (seeking) KeyHint("Hold OK","Scan") else KeyHint("↑","Channels")
                KeyHint("Back", if (seek.active) "Cancel" else "Close")
                Spacer(Modifier.weight(1f))
                LiveText(if (seeking) "Release to jump" else "Audio & subtitles in Options",color=slate,size=13.sp)
            }
        }
    }
}

@Composable
private fun PlayerOptionsDialog(
    channel: LiveChannel,
    isFavorite: Boolean,
    aspectLabel: String,
    archive: Boolean,
    onDismiss: () -> Unit,
    onAudio: () -> Unit,
    onSubtitles: () -> Unit,
    onAspect: () -> Unit,
    onFavorite: () -> Unit,
    onHide: () -> Unit,
    onPrevious: () -> Unit,
    onBackToLive: () -> Unit,
    onRetry: () -> Unit,
    controls:com.nuvio.tv.livetv.player.LiveTvPlaybackController,
    step:Long,
    onSkip:(Long)->Unit,
    recent:List<LiveChannel>,
    tune:(LiveChannel)->Unit
) {
    val first = remember { FocusRequester() }
    LiveDialog(onDismiss = onDismiss, width = 440.dp) {
        LiveText("${channel.number}  ${channel.name}", size = 20.sp, weight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (archive) MenuItem("Back to live", Modifier.focusRequester(first), onBackToLive)
            MenuItem("Audio track", if (archive) Modifier else Modifier.focusRequester(first), onAudio)
            MenuItem("Subtitles", onClick = onSubtitles)
            controls.player?.let { p ->
                if(p.isCommandAvailable(androidx.media3.common.Player.COMMAND_PLAY_PAUSE))
                    MenuItem(if(p.playWhenReady)"Pause" else "Resume",onClick={controls.togglePause();onDismiss()})
                val jump=if(step==MINUTE_MS)"1 minute" else "10 seconds"
                MenuItem("Rewind $jump",onClick={onDismiss();onSkip(-step)})
                MenuItem("Fast-forward $jump",onClick={onDismiss();onSkip(step)})
                val range = controls.replayRange()
                if (range != null && range.position > range.start && p.isCurrentMediaItemSeekable && !controls.rewoundFromLive)
                    MenuItem(if (range.session) "Jump to session start" else "Jump to start of replay", onClick = {
                        onDismiss()
                        controls.replayRange()?.let { onSkip(it.start - it.position) }
                    })
                if(!archive && controls.canReturnLive())
                    MenuItem("Return to live",onClick={controls.goLive();onDismiss()})
            }
    
            MenuItem("Aspect ratio: $aspectLabel", onClick = onAspect)
            MenuItem(if (isFavorite) "Remove from favorites" else "Add to favorites", onClick = onFavorite)
            MenuItem("Previous channel", onClick = onPrevious)
            MenuItem("Reload stream", onClick = onRetry)
            MenuItem("Hide channel", onClick = onHide)
            recent.filter{it.key!=channel.key}.forEach { c -> MenuItem("Recent · "+c.name,onClick={tune(c)}) }
        }
    }
    LaunchedEffect(Unit) { delay(60); runCatching { first.requestFocus() } }
}

@Composable
private fun TrackDialog(
    title: String,
    options: List<LiveTrackOption>,
    allowOff: Boolean,
    onPick: (LiveTrackOption?) -> Unit,
    onDismiss: () -> Unit
) {
    val first = remember { FocusRequester() }
    LiveDialog(onDismiss = onDismiss, width = 480.dp) {
        LiveText(title, size = 20.sp, weight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        if (options.isEmpty() && !allowOff) {
            LiveText("No tracks available", color = slate)
        }
        val holdState = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyColumn(state = holdState, modifier = Modifier.dpadHoldScroll(holdState), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (allowOff) {
                item {
                    LiveFocusRow(modifier = Modifier.fillMaxWidth().focusRequester(first), onClick = { onPick(null) }) { f ->
                        LiveText("Off", color = focusedTextColor(f))
                    }
                }
            }
            items(options) { o ->
                val isFirst = !allowOff && o == options.first()
                LiveFocusRow(
                    modifier = Modifier.fillMaxWidth().then(if (isFirst) Modifier.focusRequester(first) else Modifier),
                    selected = o.selected,
                    onClick = { onPick(o) }
                ) { f ->
                    LiveText((if (o.selected) "✓  " else "") + o.label, color = focusedTextColor(f))
                }
            }
        }
    }
    LaunchedEffect(Unit) { delay(60); runCatching { first.requestFocus() } }
}
