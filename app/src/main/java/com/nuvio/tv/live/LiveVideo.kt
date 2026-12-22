package com.nuvio.tv.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.*
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Text
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

/** Keep one rendering surface between preview and full screen, even with the mini-guide up. */
@Composable
internal fun LiveVideo(request: Channel?, full: Boolean, backup: Int, retry: Boolean, modifier: Modifier, retrySignal:Int=0) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val player = remember(context) { ExoPlayer.Builder(context).build().apply {
        setAudioAttributes(AudioAttributes.DEFAULT,true)
        setHandleAudioBecomingNoisy(true)
    } }
    var message by remember { mutableStateOf("") }
    var playing by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    val expanded by rememberUpdatedState(full)
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    LaunchedEffect(player,full) { player.volume = if (full) 1f else 0f }
    var restart by remember { mutableIntStateOf(0) }
    LaunchedEffect(retrySignal){ if(failed) restart++ }
    LaunchedEffect(player,lifecycle,request?.sources,backup,retry,restart) {
        if (request == null || request.sources.isEmpty()) {
            player.stop()
            player.clearMediaItems()
            playing = null
            return@LaunchedEffect
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val feeds = request.sources
            var attempt = 0
            val start = backup.mod(feeds.size)
            try {
                if (!expanded) withTimeoutOrNull(175L){snapshotFlow { expanded }.first { it }}
                while (isActive) {
                    val stream = feeds[(start+attempt) % feeds.size]
                    val failure = CompletableDeferred<Unit>()
                    val listener = object : Player.Listener {
                        override fun onPlaybackStateChanged(state: Int) {
                            if (state == Player.STATE_READY) {
                                message = ""
                                playing = request.key
                            }
                            if (state == Player.STATE_ENDED) failure.complete(Unit)
                        }
                        override fun onPlayerError(error: PlaybackException) { failure.complete(Unit) }
                    }
                    player.addListener(listener)
                    try {
                        failed = false
                        message = if (attempt==0) "Tuning…" else if (feeds.size>1) "Trying backup…" else "Reconnecting…"
                        val http = DefaultHttpDataSource.Factory().setConnectTimeoutMs(9000).setReadTimeoutMs(12000)
                            .setDefaultRequestProperties(stream.headers).setUserAgent(stream.headers["User-Agent"] ?: "Eclipse TV")
                        val factory = DefaultMediaSourceFactory(http)
                        player.setMediaSource(factory.createMediaSource(MediaItem.fromUri(stream.url)))
                        player.prepare()
                        player.play()
                        failure.await()
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { /* A provider can return an unusable stream. */ }
                    finally { player.removeListener(listener) }
                    attempt++
                    if (!retry || attempt >= feeds.size.coerceIn(2,6)+1) {
                        message = "Channel unavailable"
                        failed = true
                        awaitCancellation()
                    }
                    delay(700L * attempt)
                }
            } finally {
                player.stop()
                player.clearMediaItems()
                playing = null
            }
        }
    }
    Box(modifier.background(Color.Black),contentAlignment=Alignment.Center) {
        AndroidView(factory = { ctx -> PlayerView(ctx).apply {
            useController=false
            isFocusable=false
            descendantFocusability=android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
            resizeMode=AspectRatioFrameLayout.RESIZE_MODE_FIT
            this.player=player
        } }, modifier=Modifier.fillMaxSize(),onRelease={ it.player=null },update={ it.keepScreenOn=full })
        if (request==null || playing!=request.key || message.isNotBlank()) {
            Box(Modifier.fillMaxSize().background(night),contentAlignment=Alignment.Center) {
                Text(when {
                    request==null -> "Preview off"
                    failed && full -> "Channel unavailable  ·  OK to retry  ·  Left for guide"
                    message.isEmpty() -> "Tuning…"
                    else -> message
                },color=dim,fontSize=if (full) 18.sp else 13.sp)
            }
        }
    }
}
