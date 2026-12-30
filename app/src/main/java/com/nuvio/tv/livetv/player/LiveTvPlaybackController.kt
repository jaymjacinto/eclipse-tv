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
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLivePlaybackSpeedControl
import okhttp3.OkHttpClient
import com.nuvio.tv.core.network.IPv4FirstDns
import com.nuvio.tv.core.network.PlaybackSocketFactory
import com.nuvio.tv.ui.screens.player.PlayerMediaSourceFactory
import java.util.concurrent.TimeUnit
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.nuvio.tv.ui.screens.player.PlayerLoadErrorHandlingPolicy
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import kotlinx.coroutines.cancel
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.data.CatchupUrlBuilder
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
import kotlinx.coroutines.withContext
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

    internal var gameBackup: ((LiveChannel, Set<String>) -> LiveChannel?)? = null
    private val tried = linkedSetOf<String>()
    internal var tileMode = false
    internal var resolveAddon:(suspend (LiveChannel)->LiveChannel?)?=null
    private var resolving:Job?=null
    private val switchedFormat = mutableSetOf<String>()
    private var refreshedAddon = false
    private var activeHeaders = emptyMap<String,String>()
    private var addonRequest:LiveChannel?=null
    private var currentChannel: LiveChannel? = null
    val tuned:LiveChannel? get()=currentChannel
    private var currentUrl: String? = null
    private var localReplay: LocalReplay? = null
    private var replayStartMs: Long? = null
    internal val rewoundFromLive get() = replayStartMs != null
    private var attachCount = 0
    private var releaseJob: Job? = null
    private var reconnectJob: Job? = null
    private var stallJob:Job?=null
    private val recovery=LiveRecovery()
    private var steadyJob:Job?=null
    private var played=false
    private var addonActive=false
    @Volatile private var segmentedAddon=false
    // Direct channels only. HLS pieces already arrive ahead of time.
    @Volatile private var startUs=0L
    @Volatile private var refillUs=0L
    private val dryAt=ArrayDeque<Long>()
    private var cushionHost:String?=null
    private var previousBitrateLimit:Int?=null
    private var suppressStepDownUntil=0L
    private var activeUrl:String?=null
    private var background=false
    var autoReconnect: Boolean = true
    // Reuse HLS segment connections. No guide downloads or poster requests share this pool.
    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(8,TimeUnit.SECONDS).readTimeout(14,TimeUnit.SECONDS)
            .followSslRedirects(true).retryOnConnectionFailure(true)
            .addInterceptor(com.nuvio.tv.live.AgentFallback)
            // The same connection settings as movies: a working IPv4 route first, and room for fast bursts.
            .dns(IPv4FirstDns()).socketFactory(PlaybackSocketFactory).build()
    }

    /** Lets another thread end this channel's connection without waiting for a timeout. */
    private class Line(private val client: okhttp3.Call.Factory) : okhttp3.Call.Factory {
        @Volatile private var call: okhttp3.Call? = null
        override fun newCall(request: okhttp3.Request) = client.newCall(request).also { call = it }
        fun hangUp() { call?.cancel() }
    }

    /** A feed that couldn't be brought back needs a new source. Trying the old one again only shows a spinner. */
    private class FeedPolicy(private val other: LoadErrorHandlingPolicy) : LoadErrorHandlingPolicy by other {
        override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo) =
            if (info.exception is FeedLost) C.TIME_UNSET else other.getRetryDelayMsFor(info)
    }

    /** Asking a full provider again right away only keeps it busy. The slower reconnect takes over. */
    private class LimitPolicy : DefaultLoadErrorHandlingPolicy() {
        override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val refusal = info.exception as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
            return if (refusal?.responseCode in connectionLimitCodes) C.TIME_UNSET else super.getRetryDelayMsFor(info)
        }
    }

    private val addonHttp by lazy { addonTransport(http) }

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
        tune(channel, overrideUrl, catchupTitle, null)
    }

    private fun tune(channel: LiveChannel, overrideUrl: String?, catchupTitle: String?, startMs: Long?) {
        if(overrideUrl==null && channel.url.startsWith(com.nuvio.tv.live.ADDON_REF)) {
            // The second OK opens full screen. Preserve a partially loaded source
            // (including an active backup) instead of stopping and resolving again.
            val state = _state.value
            val player = _player
            if (AddonPlaybackPolicy.keepTune(
                    addonRequest?.key == channel.key && addonRequest?.url == channel.url,
                    state.error != null, resolving?.isActive == true,
                    state.isBuffering || player?.playbackState == Player.STATE_BUFFERING,
                    state.isPlaying, player?.playbackState == Player.STATE_READY)) {
                if (!background && player != null && !player.playWhenReady && activeUrl != null) player.play()
                return
            }
            stop()
            addonRequest=channel
            currentChannel=channel
            _state.value=LivePlaybackState(channelKey=channel.key,isBuffering=true)
            resolving=scope.launch {
                val found=try { kotlinx.coroutines.withTimeoutOrNull(12_000L) { resolveAddon?.invoke(channel) } }
                    catch(e:kotlinx.coroutines.CancellationException){throw e}
                    catch(_:Exception){null}
                if(addonRequest!==channel)return@launch
                resolving=null
                if(found==null) {
                    _state.value=LivePlaybackState(channelKey=channel.key,error="No playable link from add-on",reconnectAttempt=MAX_RECONNECTS+1)
                } else {
                    play(found)
                    tried.add(channel.url)
                    addonRequest=channel
                }
            }
            return
        }
        val url = overrideUrl ?: channel.url
        val p = _player ?: attach().also { attachCount-- }
        if (currentChannel?.key == channel.key && currentUrl == url && replayStartMs == startMs && _state.value.error == null &&
            p.playbackState != Player.STATE_IDLE
        ) {
            if (!p.isPlaying) p.play()
            return
        }
        clearAddon()
        stallJob?.cancel()
        reconnectJob?.cancel()
        steadyJob?.cancel()
        recovery.reset()
        played=false
        tried.clear()
        tried.add(url)
        activeUrl=url
        currentChannel = channel
        currentUrl = url
        replayStartMs = startMs
        _state.value = LivePlaybackState(channelKey = channel.key, isBuffering = true, catchupTitle = catchupTitle)
        p.setMediaSource(buildMediaSource(url, channel.headers, isLive = catchupTitle == null))
        p.prepare()
        p.playWhenReady = !background
    }

    private fun restoreBitrate() {
        val original = previousBitrateLimit ?: return
        previousBitrateLimit = null
        val player = _player ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setMaxVideoBitrate(original).build()
    }

    private fun reduceBitrate(player: ExoPlayer) {
        if (!segmentedAddon || tileMode) return
        val params = player.trackSelectionParameters
        if (params.forceHighestSupportedBitrate || params.forceLowestBitrate) return
        val group = player.currentTracks.groups.firstOrNull {
            it.type == C.TRACK_TYPE_VIDEO && it.isSelected && it.isAdaptiveSupported
        } ?: return
        val current = player.videoFormat?.bitrate ?: return
        val rates = (0 until group.length).filter { group.isTrackSupported(it) }
            .map { group.getTrackFormat(it).bitrate }
        val lower = AddonPlaybackPolicy.lowerRate(current, params.maxVideoBitrate,
            params.minVideoBitrate, rates) ?: return
        if (previousBitrateLimit == null) previousBitrateLimit = params.maxVideoBitrate
        player.trackSelectionParameters = params.buildUpon().setMaxVideoBitrate(lower).build()
    }

    private fun clearAddon() {
        addonActive=false
        segmentedAddon=false
        suppressStepDownUntil=0L
        restoreBitrate()
        resolving?.cancel()
        resolving=null
        addonRequest=null
        refreshedAddon=false
        switchedFormat.clear()
        activeHeaders=emptyMap()
    }

    fun stop() {
        clearAddon()
        steadyJob?.cancel()
        stallJob?.cancel()
        pausedForBackground=false
        activeUrl=null
        reconnectJob?.cancel()
        _player?.stop()
        _player?.clearMediaItems()
        if(!tileMode) { LivePriority.needed=false; LivePriority.playing=false }
        localReplay = null
        currentChannel = null
        replayStartMs = null
        currentUrl = null
        _state.value = LivePlaybackState()
    }

    fun retry() {
        addonRequest?.let { stop();play(it);return }
        val ch = currentChannel ?: return
        val url = currentUrl
        currentUrl = null
        tune(ch, url, _state.value.catchupTitle, replayStartMs)
    }

    private var pausedForBackground = false
    private var letGoJob: Job? = null
    private var letGo = false

    /** The app left the screen (Home button, another app): stop the sound. */
    fun onAppBackground() {
        background=true
        localReplay?.background(true)
        stallJob?.cancel()
        reconnectJob?.cancel()
        letGoJob?.cancel()
        letGoJob = scope.launch {
            delay(HIDDEN_MS)
            giveBackConnection()
        }
        val p = _player ?: return
        if (p.playWhenReady) {
            pausedForBackground = true
            p.pause()
        }
    }

    /**
     * Left with the Home button, or the TV is off. Android keeps the app and its connection for hours, and
     * the provider counts it as someone watching.
     */
    private suspend fun giveBackConnection() {
        val p = _player ?: return
        val replay = localReplay
        if (replay?.selfHealing == true) return withContext(Dispatchers.IO) { replay.letGo() }
        // A recording that can't seek would start over.
        if (_state.value.catchupTitle != null && !p.isCurrentMediaItemSeekable) return
        if (!background || p.playbackState == Player.STATE_IDLE) return
        letGo = true
        p.stop()
    }

    /** Back in the app: carry on, jumping to the live edge for live channels. */
    fun onAppForeground() {
        background=false
        localReplay?.background(false)
        letGoJob?.cancel()
        if (letGo) {
            letGo = false
            _player?.let { if (it.playbackState == Player.STATE_IDLE && it.mediaItemCount > 0) it.prepare() }
        }
        if (!pausedForBackground) return
        pausedForBackground = false
        val p = _player ?: return
        if (_state.value.error!=null && _state.value.reconnectAttempt<=MAX_RECONNECTS) {
            if(autoReconnect)retry()
            return
        }
        if(p.playbackState==Player.STATE_BUFFERING)armTimeout()
        if (_state.value.catchupTitle == null && p.isCurrentMediaItemLive) return goLive()
        p.play()
    }

    fun togglePause() {
        val p = _player ?: return
        if (p.playWhenReady) p.pause() else { p.play(); if(p.playbackState==Player.STATE_BUFFERING)armTimeout() }
    }

    private fun Player.hasSeekWindow() = isCurrentMediaItemSeekable &&
        isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)

    private fun Player.liveEdgeMs(): Long? {
        if (!isCurrentMediaItemLive || _state.value.catchupTitle != null) return null
        val timeline = currentTimeline
        val index = currentMediaItemIndex
        if (index !in 0 until timeline.windowCount) return null
        return timeline.getWindow(index, Timeline.Window()).defaultPositionMs.takeIf { it > 0 }
    }

    internal fun goLive() {
        val p = _player ?: return
        val replay = localReplay
        if (replay?.stale == true || replay?.oneWay == true) return retry()
        if (replay?.active == true) {
            val edge = replay.windowMs()?.last ?: return p.play()
            if (edge > p.currentPosition) {
                suppressStepDownUntil = android.os.SystemClock.elapsedRealtime() + 5_000L
                p.seekTo(edge)
            }
        } else p.seekToDefaultPosition()
        p.play()
    }

    internal fun canReturnLive(): Boolean {
        if (_state.value.catchupTitle != null) return true
        val p = _player ?: return false
        localReplay?.takeIf { it.active }?.let {
            if (it.stale) return true
            return !p.playWhenReady || (it.windowMs()?.last ?: 0) > p.currentPosition + 1_000
        }
        return p.isCurrentMediaItemLive && (!p.playWhenReady || p.currentLiveOffset > 15_000 ||
            (p.liveEdgeMs() ?: 0) > p.currentPosition + 1_000)
    }

    internal fun replayRange(): ReplayRange? {
        val p = _player ?: return null
        val pos = p.currentPosition.coerceAtLeast(0L)
        val buffered = localReplay
        if (buffered?.active == true) {
            val window = buffered.windowMs() ?: return null
            return ReplayRange(window.first, pos, maxOf(window.last, pos, window.first),
                session = window.first == 0L && buffered.hasSessionHistory)
        }
        val archive = _state.value.catchupTitle != null
        if (p.hasSeekWindow() && !rewoundFromLive) {
            val end = p.liveEdgeMs() ?: p.duration.takeIf { it > 0 } ?: return null
            return ReplayRange(0, pos, maxOf(pos, end), archive = archive)
        }
        val provider = currentChannel?.catchup ?: return null
        if (archive && !rewoundFromLive) return null
        val now = System.currentTimeMillis()
        val limit = now - provider.days.coerceAtLeast(1) * 86_400_000L
        return ReplayRange(limit, replayStartMs?.let { it + pos } ?: now, now)
    }

    internal fun skipStepMs(): Long {
        if (_player?.hasSeekWindow() == true || (_state.value.catchupTitle != null && !rewoundFromLive)) return SKIP_MS
        return currentChannel?.catchup.replayStepMs()
    }

    internal fun seekBy(ms: Long): LiveSeek {
        val p = _player ?: return LiveSeek.Unavailable
        val ch = currentChannel ?: return LiveSeek.Unavailable
        val now = System.currentTimeMillis()
        val buffered = localReplay
        val decision = if (buffered?.active == true && p.hasSeekWindow()) {
            localSeek(p.currentPosition, ms, buffered.windowMs())
        } else liveSeek(p.currentPosition, ms, p.duration, p.liveEdgeMs(), p.hasSeekWindow(),
            _state.value.catchupTitle != null, replayStartMs, ch.catchup, now)
        when (decision) {
            is LiveSeek.Position -> {
                suppressStepDownUntil = android.os.SystemClock.elapsedRealtime() + 5_000L
                p.seekTo(decision.ms)
            }
            is LiveSeek.Replay -> {
                // Let the first manifest load before deciding that a feed needs catch-up.
                if (!played && p.playbackState != Player.STATE_READY) return LiveSeek.Unavailable
                val archive = ch.catchup ?: return LiveSeek.Unavailable
                val url = CatchupUrlBuilder.build(ch.url, archive, decision.startUtcMs, now, now)
                    ?.takeIf { it != ch.url && it != currentUrl } ?: return LiveSeek.Unavailable
                val paused = !p.playWhenReady
                tune(ch, url, "Channel replay", decision.startUtcMs)
                if (paused) p.pause()
            }
            LiveSeek.GoLive -> play(ch)
            else -> Unit
        }
        return decision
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
        val loadControl = if (tileMode) DefaultLoadControl.Builder()
            .setBufferDurationsMs(8000, 16000, 1000, 2500)
            .setTargetBufferBytes(12 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false).build()
        else object : DefaultLoadControl(
            DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE),
            25_000, 48_000, 1_250, 4_500, C.LENGTH_UNSET, false, 0, false
        ) {
            override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean =
                AddonPlaybackPolicy.fastStart(segmentedAddon, parameters.rebuffering,
                    parameters.bufferedDurationUs) || super.shouldStartPlayback(parameters) &&
                    parameters.bufferedDurationUs >= (if (parameters.rebuffering) refillUs else startUs)
        }
        return ExoPlayer.Builder(context, renderers)
            .setLoadControl(loadControl)
            .setLivePlaybackSpeedControl(DefaultLivePlaybackSpeedControl.Builder()
                .setTargetLiveOffsetIncrementOnRebufferMs(2000)
                .setFallbackMaxPlaybackSpeed(1.015f).build())
            // Keep Wi-Fi from dozing between bursts, and only while something plays.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply {
                if(tileMode) {
                    volume=0f
                    trackSelectionParameters=trackSelectionParameters.buildUpon()
                        .setMaxVideoSize(1280,720).setMaxVideoBitrate(3500000).build()
                }
                playWhenReady = true
                addListener(listener)
            }
    }

    private fun armTimeout(){
        stallJob?.cancel()
        if(background)return
        val url=activeUrl
        stallJob=scope.launch {
            val player=_player ?: return@launch
            val start=android.os.SystemClock.elapsedRealtime()
            val live=_state.value.catchupTitle==null
            val backup=live && autoReconnect && currentChannel?.alternates?.any { it.first !in tried }==true
            val interrupted=played && live && start >= suppressStepDownUntil
            val repeated=interrupted && (addonActive || backup) && recovery.stalled(start)
            fun stillWaiting() = !background && _player===player && activeUrl==url &&
                player.playbackState==Player.STATE_BUFFERING && player.playWhenReady
            if (addonActive) {
                val watch = AddonBufferWatch(start, player.totalBufferedDuration, backup, repeated)
                var adjusted = false
                while (true) {
                    delay(500L)
                    if (!stillWaiting()) return@launch
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (watch.stalled(now, player.totalBufferedDuration)) break
                    if (interrupted && !adjusted && now-start >= (if(repeated) 1000L else 2000L)) {
                        adjusted = true
                        reduceBitrate(player)
                    }
                }
            } else delay(if(backup && repeated)3500L else 20_000L)
            if (stillWaiting()) {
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
            if(!tileMode)LivePriority.needed=playbackState==Player.STATE_BUFFERING && _player?.playWhenReady==true
            if(playbackState==Player.STATE_BUFFERING) {
                if(played && !background && _player?.playWhenReady==true &&
                    android.os.SystemClock.elapsedRealtime()>=suppressStepDownUntil) {
                    LiveCushion.ranDry(cushionHost)
                    val now=android.os.SystemClock.elapsedRealtime()
                    dryAt.addLast(now)
                    while(now-dryAt.first()>STALL_WINDOW_MS)dryAt.removeFirst()
                    // With an untried backup, moving on beats waiting longer.
                    refillUs=if(cushionHost==null || currentChannel?.alternates?.any { it.first !in tried }==true) 0L
                        else LiveCushion.refillMs(dryAt.size)*1_000
                }
                armTimeout()
            }
            if (playbackState == Player.STATE_ENDED && _state.value.catchupTitle == null) {
                // A live stream should never end; treat it as a dropped connection.
                scheduleReconnect("Stream ended")
            } else if (playbackState == Player.STATE_ENDED && rewoundFromLive && !background) {
                currentChannel?.let { play(it) }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.value = _state.value.copy(isPlaying = isPlaying)
            if(!tileMode)LivePriority.playing=isPlaying
            steadyJob?.cancel()
            if(isPlaying){
                played=true
                steadyJob=scope.launch {
                    delay(45_000)
                    recovery.reset()
                    refreshedAddon=false
                    tried.clear()
                    activeUrl?.let { tried.add(it) }
                    addonRequest?.let { tried.add(it.url) }
                    restoreBitrate()
                    delay(255_000)
                    LiveCushion.steady(cushionHost)
                }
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
            val url=activeUrl
            val formatError=error.errorCode in setOf(
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED)
            if(formatError && addonRequest!=null && url!=null && !played && !background &&
                !url.substringBefore('?').endsWith(".mpd",true) && p!=null && switchedFormat.add(url)) {
                _state.value=_state.value.copy(isBuffering=true,error=null)
                p.setMediaSource(buildMediaSource(url,activeHeaders,true))
                p.prepare()
                p.playWhenReady=true
                return
            }
            val httpError=generateSequence<Throwable>(error) { it.cause }.take(8)
                .filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>().firstOrNull()
            val reason=when {
                httpError!=null && httpError.responseCode in listOf(301,302,303,307,308) ->
                    if (httpError.headerFields.keys.none { it.equals("Location",true) })
                        "Redirect HTTP ${httpError.responseCode} missing destination"
                    else "Unable to follow redirect HTTP ${httpError.responseCode}"
                generateSequence<Throwable>(error){it.cause}.take(8).any {
                    it is java.net.ProtocolException && it.message.orEmpty().contains("Too many follow-up",true)
                } -> "Too many stream redirects"
                httpError!=null && httpError.responseCode in connectionLimitCodes ->
                    "Provider's connection limit reached (HTTP ${httpError.responseCode})"
                httpError!=null && httpError.responseCode in listOf(401,403) -> "Provider refused this stream (HTTP ${httpError.responseCode})"
                httpError!=null -> "Stream HTTP ${httpError.responseCode}"
                formatError -> "Unsupported stream format"
                else -> error.errorCodeName.removePrefix("ERROR_CODE_").replace('_', ' ').lowercase()
                    .replaceFirstChar { it.uppercase() }
            }
            scheduleReconnect(reason, busy = httpError?.responseCode in connectionLimitCodes)
        }
    }

    private fun scheduleReconnect(reason: String, busy: Boolean = false) {
        if(currentChannel==null)return
        // Some providers advertise replay but haven't archived this minute yet.
        // Keep the live channel usable instead of retrying a missing clip.
        if (rewoundFromLive && !background) {
            currentChannel?.let { play(it) }
            android.widget.Toast.makeText(context, "Replay unavailable · Back to live", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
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
            val backup = addonActive && currentChannel?.alternates?.any { it.first !in tried } == true
            delay(AddonPlaybackPolicy.retryWait(attempt,backup,recovery.delayMs(attempt,busy)))
            if(background || !autoReconnect)return@launch
            val ch = currentChannel ?: return@launch
            val url = currentUrl ?: return@launch
            val p = _player ?: return@launch
            val live=_state.value.catchupTitle==null
            val request=addonRequest
            restoreBitrate()
            if (live && request!=null && !refreshedAddon && ch.alternates.none { it.first !in tried }) {
                refreshedAddon=true
                val fresh=try {
                    kotlinx.coroutines.withTimeoutOrNull(12_000L) { resolveAddon?.invoke(request) }
                } catch(e:kotlinx.coroutines.CancellationException){ throw e }
                  catch(_:Exception){ null }
                if(background || !autoReconnect || currentChannel!==ch || _player!==p)return@launch
                if(fresh!=null && (fresh.url !in tried || (fresh.url==url && fresh.headers!=activeHeaders))) {
                    currentChannel=fresh
                    currentUrl=fresh.url
                    activeUrl=fresh.url
                    tried.add(fresh.url)
                    played=false
                    _state.value=LivePlaybackState(channelKey=fresh.key,isBuffering=true,reconnectAttempt=attempt)
                    p.setMediaSource(buildMediaSource(fresh.url,fresh.headers,true))
                    p.prepare()
                    p.playWhenReady=true
                    return@launch
                }
            }
            val alt=if(live) ch.alternates.firstOrNull { it.first !in tried } else null
            // Keep one bounded retry budget across all broadcasters. Never change a replay.
            val candidate=if(live && alt==null) gameBackup?.invoke(ch,tried) else null
            // Resolve an add-on backup inside this same retry job. Starting a
            // fresh play() here would clear the attempt limit and visited URLs.
            val other=if(candidate!=null && candidate.url.startsWith(com.nuvio.tv.live.ADDON_REF)) {
                tried.add(candidate.url)
                val resolved=try {
                    kotlinx.coroutines.withTimeoutOrNull(12_000L) { resolveAddon?.invoke(candidate) }
                } catch(e:kotlinx.coroutines.CancellationException){ throw e }
                  catch(_:Exception){ null }
                if(background || !autoReconnect || currentChannel!==ch || _player!==p)return@launch
                resolved?.takeIf { it.url !in tried }
            } else candidate
            if(other!=null) {
                clearAddon()
                if(candidate!==other)addonRequest=candidate
                currentChannel=other
                currentUrl=other.url
                activeUrl=other.url
                tried.add(other.url)
                played=false
                _state.value=LivePlaybackState(channelKey=other.key,isBuffering=true,reconnectAttempt=attempt)
                p.setMediaSource(buildMediaSource(other.url,other.headers,isLive=true))
                p.prepare()
                p.playWhenReady=true
                return@launch
            }
            val destination=alt?.first ?: activeUrl ?: url
            tried.add(destination)
            activeUrl=destination
            played=false
            p.setMediaSource(buildMediaSource(destination,alt?.second ?: activeHeaders,isLive=_state.value.catchupTitle==null))
            p.prepare()
            p.playWhenReady = true
        }
    }

    private fun buildMediaSource(url:String,headers:Map<String,String>,isLive:Boolean):MediaSource {
        activeHeaders=headers
        val channel=currentChannel
        val addon=isLive && (addonRequest!=null || channel?.tvgId?.startsWith("addon-")==true)
        val forceHls=if(addon && !url.substringBefore('?').endsWith(".mpd",true))
            com.nuvio.tv.live.addonHls(url,url in channel?.addonHlsUrls.orEmpty()) xor (url in switchedFormat)
            else null
        addonActive = addon
        segmentedAddon = addon && (forceHls == true || url.substringBefore('?').endsWith(".mpd",true))
        val item = buildMediaItem(url,isLive,forceHls,segmentedAddon)
        val config = checkNotNull(item.localConfiguration)
        val type = androidx.media3.common.util.Util.inferContentTypeForUriAndMimeType(config.uri, config.mimeType)
        val replay = if (isLive && type == C.CONTENT_TYPE_OTHER)
            LocalReplay(rewinds = !tileMode && channel?.catchup == null, small = tileMode) else null
        cushionHost = if (replay != null && !tileMode) config.uri.host else null
        startUs = if (cushionHost != null) LiveCushion.startMs(cushionHost) * 1_000 else 0L
        replay?.headroomMs = startUs / 1_000 + 500
        refillUs = 0L
        dryAt.clear()
        localReplay = replay
        val source = sourceFactory(headers, if(addon) url else null, replay, isLive && !tileMode && type == C.CONTENT_TYPE_HLS)
            .createMediaSource(item)
        return replay?.wrap(source) ?: source
    }

    private fun sourceFactory(headers:Map<String,String>, addonUrl:String?=null, replay:LocalReplay?=null,
        hls:Boolean=false):MediaSource.Factory {
        val addon = addonUrl != null
        val transport = when {
            !addon -> http
            headers.keys.all { it.equals("User-Agent",true) } -> addonHttp
            else -> addonTransport(http,addonUrl)
        }
        val agent=headers.entries.firstOrNull { it.key.equals("User-Agent",true) }?.value
            ?: if (addon) PlayerMediaSourceFactory.DEFAULT_USER_AGENT else com.nuvio.tv.live.DEFAULT_AGENT
        val line = Line(transport)
        val dataSource = OkHttpDataSource.Factory(line)
                .setUserAgent(agent)
                .setDefaultRequestProperties(headers.filterKeys { !it.equals("User-Agent",true) })
        // Match catalog playback for add-ons: exclude a broken rendition when possible
        // and return expired link errors to the add-on resolver promptly.
        val policy = if (addon) PlayerLoadErrorHandlingPolicy() else LimitPolicy()
        return when {
            hls -> liveHls(dataSource, if (addon) 16.0 else 14.0)
            replay == null -> DefaultMediaSourceFactory(dataSource)
            else -> DefaultMediaSourceFactory(replay.dataSource(dataSource, line::hangUp) { context.cacheDir }, replay)
        }.setLoadErrorHandlingPolicy(if (replay == null) policy else FeedPolicy(policy))
    }

    // Metadata only. A single short-lived request at a time, never a second decoder.
    private val checked = android.util.LruCache<String,Pair<Long,String>>(96)
    suspend fun checkFeed(url:String,headers:Map<String,String>,addon:Boolean=false):String {
        if(url==activeUrl && _state.value.isPlaying){
            val f=player?.videoFormat
            return if(f==null)"Playing" else quality(f)
        }
        val now=android.os.SystemClock.elapsedRealtime()
        checked.get(url)?.let { if(now-it.first in 0L..120_000L)return it.second }
        val label=try {
            kotlinx.coroutines.withTimeoutOrNull(4500) {
                androidx.media3.exoplayer.MetadataRetriever.Builder(context,buildMediaItem(url,true))
                    .setMediaSourceFactory(sourceFactory(headers,if(addon) url else null)).build().use { retriever ->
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

    private fun buildMediaItem(url: String, isLive: Boolean, forceHls:Boolean?=null,
                               segmented:Boolean=false): MediaItem {
        val builder = MediaItem.Builder().setUri(Uri.parse(url))
        val lower = url.lowercase().substringBefore('?')
        when {
            forceHls==true -> builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            forceHls==false -> builder.setMimeType(MimeTypes.VIDEO_MP2T)
            lower.endsWith(".m3u8") || lower.contains("/hls/") || lower.contains("m3u8") -> builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            lower.endsWith(".mpd") -> builder.setMimeType(MimeTypes.APPLICATION_MPD)
            lower.endsWith(".ts") -> builder.setMimeType(MimeTypes.VIDEO_MP2T)
        }
        if (isLive) {
            builder.setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder().apply {
                    // Leave more headroom for delayed segments without waiting for
                    // that much buffered video before the first frame. An HLS playlist
                    // says how long its segments are, so liveHls decides the distance there.
                    val hls = !tileMode && (forceHls == true || androidx.media3.common.util.Util.inferContentTypeForUriAndMimeType(
                        Uri.parse(url), builder.build().localConfiguration?.mimeType) == C.CONTENT_TYPE_HLS)
                    if (!hls) setTargetOffsetMs(if (segmented && !tileMode) 16_000 else 14_000)
                    if (segmented && !tileMode) setMinPlaybackSpeed(0.98f).setMaxPlaybackSpeed(1.0f)
                    // Never speed up to get closer to live. That spends what covers the next late segment.
                    else if (hls) setMinPlaybackSpeed(1f).setMaxPlaybackSpeed(1f)
                }.build()
            )
        }
        return builder.build()
    }

    fun close() { scope.cancel(); release() }

    private fun release() {
        previousBitrateLimit=null
        clearAddon()
        steadyJob?.cancel()
        stallJob?.cancel()
        reconnectJob?.cancel()
        _player?.removeListener(listener)
        _player?.release()
        if(!tileMode) { LivePriority.needed=false; LivePriority.playing=false }
        _player = null
        localReplay = null
        currentChannel = null
        replayStartMs = null
        currentUrl = null
        _state.value = LivePlaybackState()
    }

    companion object {
        private const val MAX_RECONNECTS = 3
        // Short enough to finish before Android freezes a hidden app.
        private const val HIDDEN_MS = 3_000L
        private const val STALL_WINDOW_MS = 3 * 60_000L
    }
}
