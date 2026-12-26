// Eclipse TV Sports port, 2026-12-24. See SPORTS-HUB.md for attribution and modifications.
package com.nuvio.tv.livetv.sports

import androidx.compose.runtime.staticCompositionLocalOf
import com.nuvio.tv.livetv.sports.probe.*
import com.nuvio.tv.livetv.player.LiveTvPlaybackController
import com.nuvio.tv.livetv.model.LiveChannel
import kotlinx.coroutines.*

internal val LocalWatch = staticCompositionLocalOf<SportsWatchViewModel>{error("No active sports session")}
internal fun androidx.compose.ui.focus.FocusRequester.tryRequestFocus() = runCatching{requestFocus()}.getOrDefault(false)

// Eclipse's existing track check reads metadata, so never claim it verified playback.
class SportsProbeHost(private val watch:SportsWatchViewModel,private val playback:LiveTvPlaybackController,
        private val history:SportsProbeHistory) {
    private lateinit var queue:SportsProbeQueue
    private var game:String?=null
    private val check=SportsChannelProbe { channel ->
        val label=withContext(Dispatchers.Main.immediate) {
            val actual=if(channel.url.startsWith(com.nuvio.tv.live.ADDON_REF)) {
                try { withTimeoutOrNull(2500L) { playback.resolveAddon?.invoke(channel) } }
                catch(e:CancellationException){throw e}
                catch(_:Exception){null}
            } else channel
            if(actual==null || !watch.mayPlay(channel)) "Check failed"
            else playback.checkFeed(actual.url,actual.headers,channel.url.startsWith(com.nuvio.tv.live.ADDON_REF))
        }
        val height=Regex("(2160|1080|720|480)").find(label)?.value?.toIntOrNull()?:0
        val status=if(label in setOf("Check failed","Timed out","No tracks"))SportsProbeStatus.UNVERIFIED else SportsProbeStatus.WORKING
        SportsProbeResult(status,height=height,checkedAtMs=System.currentTimeMillis(),detail=label)
    }
    internal fun bind(scope:CoroutineScope):SportsProbeHost {
        queue=SportsProbeQueue(scope,check,{watch.mayPlay(it)},{playback.state.value.channelKey!=null},
            playingChannelKey={playback.state.value.channelKey},cache=history.cache,profileId=watch.currentProfile.value)
        return this
    }
    val results get()=queue.results
    val blockedByPlayback get()=queue.blockedByPlayback
    val rechecking get()=queue.rechecking
    fun open(id:String,channels:List<LiveChannel>,automatic:Boolean){game=id;queue.open(id,channels,automatic)}
    fun close(id:String){if(game==id)game=null;queue.close(id)}
    fun stop()=queue.stop()
    suspend fun stopAndJoin()=queue.stopAndJoin()
    fun recheck(id:String)=queue.recheck(id)
    fun prioritize(keys:List<String>)=queue.prioritize(keys)
    fun previewCheckResumption():()->Unit { val id=game;return {if(id!=null&&id==game)queue.resume(id)} }
    suspend fun checkForAutoplay(id:String,candidates:List<LiveChannel>):Map<String,SportsProbeResult>{
        queue.stopAndJoin()
        val checks=mutableMapOf<String,SportsProbeResult>()
        withTimeoutOrNull(6500){for(ch in candidates) if(watch.mayPlay(ch) && playback.state.value.channelKey==null) {
            val r=check.check(ch);checks[ch.key]=r
            if(r.status==SportsProbeStatus.WORKING)break
        }}
        return checks
    }
    internal fun currentPlayable(ch:LiveChannel)=watch.currentPlayable(ch)
    fun playbackGuard(ch:LiveChannel,replay:Boolean=false,replayGameId:String?=null):()->Boolean {
        val profile=watch.currentProfile.value
        return { watch.currentProfile.value==profile && (watch.mayPlay(ch) || replay && replayGameId!=null && (ch.sourceId==SportsVideos.SOURCE_ID || ch.sourceId==SportsAddonSource.SOURCE_ID) && watch.settings.value.showInSidebar) }
    }
}
