// Nuvio + IPTV by homelessbrian and contributors, GPL-3.0. Eclipse integration 2026-12-21. See LIVE-TV-PORT.md.
package com.nuvio.tv.livetv.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLivePlaybackSpeedControl
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.cancel
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.nuvio.tv.livetv.model.LiveChannel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class LivePlaybackState(
    val channelKey: String? = null,
    val isBuffering: Boolean = false,
    val isPlaying: Boolean = false,
    val error: String? = null,
    val reconnectAttempt: Int = 0,
    val pixelRatio:Float=1f,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    /** Non-null while an archive (catch-up) program is playing instead of the live stream. */
    val catchupTitle: String? = null
)

data class LiveTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val selected: Boolean
)

/**
 * One ExoPlayer shared by the guide preview window and the full-screen player, so going
 * full screen (and back) never re-buffers the stream — just like TiviMate.
 */
@OptIn(UnstableApi::class)
@Singleton
class LiveTvPlaybackController @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var _player by mutableStateOf<ExoPlayer?>(null)
    val player: ExoPlayer? get() = _player

    private val _state = MutableStateFlow(LivePlaybackState())
    val state: StateFlow<LivePlaybackState> = _state.asStateFlow()

    private var currentChannel: LiveChannel? = null
    val tuned:LiveChannel? get()=currentChannel
    private var currentUrl: String? = null
    private var attachCount = 0
    private var releaseJob: Job? = null
    private var reconnectJob: Job? = null
    private var stallJob:Job?=null
    private val recovery=LiveRecovery()
    private var steadyJob:Job?=null
    private var played=false
    private var activeUrl:String?=null
    private var background=false
    var autoReconnect: Boolean = true
    // Reuse HLS segment connections. No guide downloads or poster requests share this pool.
    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(8,TimeUnit.SECONDS).readTimeout(14,TimeUnit.SECONDS)
            .followSslRedirects(false).retryOnConnectionFailure(true).build()
    }

    // A guide without a tuned channel needs no decoder or player thread.
    fun retainGuide() {
        releaseJob?.cancel()
        attachCount++
    }

    fun attach(): ExoPlayer {
        releaseJob?.cancel()
        attachCount++
        return _player ?: buildPlayer().also { _player = it }
    }

    /** Releases the player shortly after the last screen detaches (lets route changes hand it over). */
    fun detach() {
        attachCount = (attachCount - 1).coerceAtLeast(0)
        if (attachCount == 0) {
            releaseJob?.cancel()
            releaseJob = scope.launch {
                delay(600)
                if (attachCount == 0) release()
            }
        }
    }

    fun play(channel: LiveChannel, overrideUrl: String? = null, catchupTitle: String? = null) {
        val url = overrideUrl ?: channel.url
        val p = _player ?: attach().also { attachCount-- }
        if (currentChannel?.key == channel.key && currentUrl == url && _state.value.error == null &&
            p.playbackState != Player.STATE_IDLE
        ) {
            if (!p.isPlaying) p.play()
            return
        }
        stallJob?.cancel()
        reconnectJob?.cancel()
        steadyJob?.cancel()
        recovery.reset()
        played=false
        activeUrl=url
        currentChannel = channel
        currentUrl = url
        _state.value = LivePlaybackState(channelKey = channel.key, isBuffering = true, catchupTitle = catchupTitle)
        p.setMediaSource(buildMediaSource(url, channel.headers, isLive = catchupTitle == null))
        p.prepare()
        p.playWhenReady = !background
    }

    fun stop() {
        steadyJob?.cancel()
        stallJob?.cancel()
        pausedForBackground=false
        activeUrl=null
        reconnectJob?.cancel()
        _player?.stop()
        _player?.clearMediaItems()
        currentChannel = null
        currentUrl = null
        _state.value = LivePlaybackState()
    }

    fun retry() {
        val ch = currentChannel ?: return
        val url = currentUrl
        currentUrl = null
        play(ch, url, _state.value.catchupTitle)
    }

    private var pausedForBackground = false

    /** The app left the screen (Home button, another app): stop the sound. */
    fun onAppBackground() {
        background=true
        stallJob?.cancel()
        reconnectJob?.cancel()
        val p = _player ?: return
        if (p.playWhenReady) {
            pausedForBackground = true
            p.pause()
        }
    }

    /** Back in the app: carry on, jumping to the live edge for live channels. */
    fun onAppForeground() {
        background=false
        if (!pausedForBackground) return
        pausedForBackground = false
        val p = _player ?: return
        if (_state.value.error!=null && _state.value.reconnectAttempt<=MAX_RECONNECTS) {
            if(autoReconnect)retry()
            return
        }
        if(p.playbackState==Player.STATE_BUFFERING)armTimeout()
        if (_state.value.catchupTitle == null && p.isCurrentMediaItemLive) p.seekToDefaultPosition()
        p.play()
    }

    fun togglePause() {
        val p = _player ?: return
        if (p.playWhenReady) p.pause() else { p.play(); if(p.playbackState==Player.STATE_BUFFERING)armTimeout() }
    }

    fun seekBy(ms: Long) {
        val p = _player ?: return
        p.seekTo((p.currentPosition + ms).coerceAtLeast(0))
    }

    fun audioTracks(): List<LiveTrackOption> = tracksOf(C.TRACK_TYPE_AUDIO)
    fun subtitleTracks(): List<LiveTrackOption> = tracksOf(C.TRACK_TYPE_TEXT)

    fun selectTrack(type: Int, option: LiveTrackOption?) {
        val p = _player ?: return
        val builder = p.trackSelectionParameters.buildUpon()
        if (option == null) {
            builder.setTrackTypeDisabled(type, true)
        } else {
            val group = p.currentTracks.groups.getOrNull(option.groupIndex) ?: return
            builder.setTrackTypeDisabled(type, false)
            builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
        }
        p.trackSelectionParameters = builder.build()
    }

    private fun tracksOf(type: Int): List<LiveTrackOption> {
        val p = _player ?: return emptyList()
        val out = mutableListOf<LiveTrackOption>()
        p.currentTracks.groups.forEachIndexed { gi, group: Tracks.Group ->
            if (group.type != type) return@forEachIndexed
            for (ti in 0 until group.length) {
                if (!group.isTrackSupported(ti)) continue
                val f = group.getTrackFormat(ti)
                val parts = listOfNotNull(
                    f.label,
                    f.language?.let { java.util.Locale.forLanguageTag(it).displayLanguage.ifBlank { it } },
                    f.sampleMimeType?.substringAfter('/')?.uppercase(),
                    if (f.channelCount > 0) "${f.channelCount}ch" else null
                )
                out += LiveTrackOption(gi, ti, parts.distinct().joinToString(" · ").ifBlank { "Track ${out.size + 1}" }, group.isTrackSelected(ti))
            }
        }
        return out
    }

    private fun buildPlayer(): ExoPlayer {
        val renderers = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(25_000, 48_000, 1_250, 4_500)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        return ExoPlayer.Builder(context, renderers)
            .setLoadControl(loadControl)
            .setLivePlaybackSpeedControl(DefaultLivePlaybackSpeedControl.Builder()
                .setTargetLiveOffsetIncrementOnRebufferMs(2000)
                .setFallbackMaxPlaybackSpeed(1.015f).build())
            .build()
            .apply {
                playWhenReady = true
                addListener(listener)
            }
    }

    private fun armTimeout(){
        stallJob?.cancel()
        if(background)return
        val url=activeUrl
        stallJob=scope.launch {
            val switchFeed=played && autoReconnect && _state.value.catchupTitle==null &&
                currentChannel?.alternates?.isNotEmpty()==true &&
                recovery.stalled(android.os.SystemClock.elapsedRealtime())
            delay(if(switchFeed)3500L else 20_000L)
            val player=_player ?: return@launch
            if(!background && activeUrl==url && player.playbackState==Player.STATE_BUFFERING && player.playWhenReady){
                player.stop()
                scheduleReconnect("Stream stalled")
            }
        }
    }
    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            _state.value = _state.value.copy(
                isBuffering = playbackState == Player.STATE_BUFFERING,
                error = if (playbackState == Player.STATE_READY) null else _state.value.error,
                reconnectAttempt = if (playbackState == Player.STATE_READY) 0 else _state.value.reconnectAttempt
            )
            stallJob?.cancel()
            if(playbackState==Player.STATE_BUFFERING) armTimeout()
            if (playbackState == Player.STATE_ENDED && _state.value.catchupTitle == null) {
                // A live stream should never end; treat it as a dropped connection.
                scheduleReconnect("Stream ended")
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.value = _state.value.copy(isPlaying = isPlaying)
            steadyJob?.cancel()
            if(isPlaying){
                played=true
                steadyJob=scope.launch { delay(45_000); recovery.reset() }
            }
        }

        override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
            _state.value = _state.value.copy(pixelRatio=videoSize.pixelWidthHeightRatio,videoWidth = videoSize.width, videoHeight = videoSize.height)
        }

        override fun onPlayerError(error: PlaybackException) {
            val p = _player
            if (autoReconnect && !background && recovery.attempts==0 && error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && p != null) {
                _state.value=_state.value.copy(reconnectAttempt=recovery.next())
                p.seekToDefaultPosition()
                p.prepare()
                return
            }
            scheduleReconnect(error.errorCodeName.removePrefix("ERROR_CODE_").replace('_', ' ').lowercase()
                .replaceFirstChar { it.uppercase() })
        }
    }

    private fun scheduleReconnect(reason: String) {
        if(currentChannel==null)return
        stallJob?.cancel()
        reconnectJob?.cancel()
        steadyJob?.cancel()
        val attempt = recovery.next()
        _state.value = _state.value.copy(error = reason, isBuffering = false, reconnectAttempt = attempt)
        if(!autoReconnect || attempt>MAX_RECONNECTS){
            _state.value=_state.value.copy(reconnectAttempt=MAX_RECONNECTS+1)
            return
        }
        if(background)return
        reconnectJob = scope.launch {
            delay(recovery.delayMs(attempt))
            if(background || !autoReconnect)return@launch
            val ch = currentChannel ?: return@launch
            val url = currentUrl ?: return@launch
            val p = _player ?: return@launch
            val alt=if(_state.value.catchupTitle==null) ch.alternates.getOrNull(attempt-1) else null
            val destination=alt?.first ?: url
            activeUrl=destination
            played=false
            p.setMediaSource(buildMediaSource(destination,alt?.second ?: ch.headers,isLive=_state.value.catchupTitle==null))
            p.prepare()
            p.playWhenReady = true
        }
    }

    private fun buildMediaSource(url:String,headers:Map<String,String>,isLive:Boolean) =
        sourceFactory(headers).createMediaSource(buildMediaItem(url,isLive))

    private fun sourceFactory(headers:Map<String,String>) =
        DefaultMediaSourceFactory(
            OkHttpDataSource.Factory(http)
                .setUserAgent(headers["User-Agent"] ?: "Eclipse TV")
                .setDefaultRequestProperties(headers.filterKeys { it != "User-Agent" })

        )

    // Metadata only. A single short-lived request at a time, never a second decoder.
    private val checked = android.util.LruCache<String,Pair<Long,String>>(96)
    suspend fun checkFeed(url:String,headers:Map<String,String>):String {
        if(url==activeUrl && _state.value.isPlaying){
            val f=player?.videoFormat
            return if(f==null)"Playing" else quality(f)
        }
        val now=android.os.SystemClock.elapsedRealtime()
        checked.get(url)?.let { if(now-it.first in 0L..120_000L)return it.second }
        val label=try {
            kotlinx.coroutines.withTimeoutOrNull(4500) {
                androidx.media3.exoplayer.MetadataRetriever.Builder(context,buildMediaItem(url,true))
                    .setMediaSourceFactory(sourceFactory(headers)).build().use { retriever ->
                        val future=retriever.retrieveTrackGroups()
                        try {
                            while(!future.isDone)delay(100)
                            val tracks=future.get()
                            val best=(0 until tracks.length).asSequence().map {tracks[it]}
                                .flatMap { group -> (0 until group.length).asSequence().map { group.getFormat(it) } }
                                .filter { it.height>0 }.maxByOrNull { it.height }
                            if(best!=null)quality(best) else if(tracks.length>0)"Available" else "No tracks"
                        } finally { future.cancel(true) }
                    }
            } ?: "Timed out"
        } catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){ "Check failed" }
        checked.put(url,now to label)
        return label
    }
    private fun quality(f:androidx.media3.common.Format):String =
        (if(f.height>0)"${f.height}p" else "Available")+
            (if(f.frameRate>0)" · ${kotlin.math.round(f.frameRate).toInt()} fps" else "")

    private fun buildMediaItem(url: String, isLive: Boolean): MediaItem {
        val builder = MediaItem.Builder().setUri(Uri.parse(url))
        val lower = url.lowercase().substringBefore('?')
        when {
            lower.endsWith(".m3u8") || lower.contains("/hls/") || lower.contains("m3u8") -> builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            lower.endsWith(".mpd") -> builder.setMimeType(MimeTypes.APPLICATION_MPD)
            lower.endsWith(".ts") -> builder.setMimeType(MimeTypes.VIDEO_MP2T)
        }
        if (isLive) {
            builder.setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder().setTargetOffsetMs(14_000).build()
            )
        }
        return builder.build()
    }

    fun close() { scope.cancel(); release() }

    private fun release() {
        steadyJob?.cancel()
        stallJob?.cancel()
        reconnectJob?.cancel()
        _player?.removeListener(listener)
        _player?.release()
        _player = null
        currentChannel = null
        currentUrl = null
        _state.value = LivePlaybackState()
    }

    companion object {
        private const val MAX_RECONNECTS = 3
    }
}
