// Eclipse TV Sports port, 2026-12-24. See SPORTS-HUB.md for attribution and modifications.
package com.nuvio.tv.livetv.sports

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.*
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nuvio.tv.*
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.trailer.InAppYouTubeExtractor
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.live.*
import com.nuvio.tv.livetv.data.*
import com.nuvio.tv.livetv.sports.probe.SportsProbeHistory
import com.nuvio.tv.livetv.ui.*
import com.nuvio.tv.livetv.record.LiveTvNotice
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.*

@EntryPoint
@InstallIn(SingletonComponent::class)
interface EclipseSportsDependencies {
    fun profiles(): ProfileManager
    fun liveApi():com.nuvio.tv.data.remote.api.AddonApi
    fun addons(): AddonRepository
    fun streams(): SportsAddonSource
    fun video(): InAppYouTubeExtractor
}

// Both screens own references to the SAME player. A single session is scoped to the profile
// and this visit to Sports, including fullscreen. Do not run a second guide refresh service.
internal class SportsSession(context:Context,store:LiveStore,style:EclipseStyle) {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val views=ViewModelStore()
    private val deps=EntryPointAccessors.fromApplication(context,EclipseSportsDependencies::class.java)
    val guide=LiveTvViewModel(context,store,scope)
    private val prefs=LiveTvPreferences(store,style,guide,scope)
    private val db=EpgDatabase()
    private val channels=LiveTvChannelStore()
    private val live=LiveTvRepository(store,channels,db,scope)
    private val history=SportsProbeHistory()
    private val selection=SportsWatchSelection(deps.profiles())
    val repo=SportsRepository(context,prefs,live,channels,db,guide.playback,deps.streams(),deps.video(),history)
    private val factory=viewModelFactory {
        initializer { SportsWatchViewModel(context,repo,channels,prefs,deps.addons(),deps.profiles(),selection) }
        initializer { SportsViewModel(context,repo,guide.playback,prefs,live,selection,deps.profiles(),SportsProbeHost(watch,guide.playback,history)) }
    }
    private val provider=ViewModelProvider.create(views,factory)
    val watch:SportsWatchViewModel get()=provider[SportsWatchViewModel::class]
    val page:SportsViewModel get()=provider[SportsViewModel::class]
    init {
        guide.playback.gameBackup = { ch, attempted ->
            val game = SportsLaunch.pickedGame(ch.key) ?: SportsLive.byChannel.value[ch.key]?.id
            game?.let { id ->
                repo.nextChannelForGame(id,ch.key) { it.url !in attempted && watch.mayPlay(it) }
                    ?.also { SportsLaunch.pickGame(id,it.key) }
            }
        }
    }
    fun close() {
        views.clear()
        repo.dispose()
        scope.cancel()
        guide.playback.close()
        SportsLaunch.clearReturn()
        SportsLaunch.pickGame(null,null)
        SportsLive.resetSession()
        LiveTvFullscreen.active.value=false
    }
}

@Composable
internal fun EclipseSports() {
    val tv=LocalLive.current
    if(!tv.sportsVisible)return
    val style=LocalStyle.current
    val context=LocalContext.current.applicationContext
    key(tv,style) {
        val session=remember { SportsSession(context,tv,style) }
        val holder=rememberSaveableStateHolder()
        var multi by remember { mutableStateOf(false) }
        var original by remember { mutableStateOf<com.nuvio.tv.livetv.model.LiveChannel?>(null) }
        var stats by remember { mutableStateOf(false) }
        var entry by remember { mutableIntStateOf(0) }
        DisposableEffect(session){
            LiveTvNotice.context=context
            onDispose { tv.fullscreen=false;session.close() }
        }
        val fullscreen=tv.fullscreen
        SideEffect { LiveTvFullscreen.active.value=fullscreen }
        val enter:()->Unit = {
            val replay=SportsLaunch.takeCatchup()
            if(replay==null || session.watch.allowedChannels.value.firstOrNull { it.key==replay.channelKey && session.watch.mayPlay(it) }
                ?.let{session.guide.playCatchup(it,replay.program)}==true)tv.fullscreen=true
            else LiveTvNotice.show("Replay unavailable")
        }
        CompositionLocalProvider(LocalWatch provides session.watch) {
            Box(Modifier.fillMaxSize()) {
                if(multi) {
                    EclipseMulti(session,original) { chosen ->
                        val resume=(chosen ?: original)?.takeIf(session.watch::mayPlay)
                        original=null
                        multi=false
                        tv.fullscreen=resume!=null
                        if(resume!=null) session.guide.playback.play(resume)
                    }
                } else if(fullscreen){
                    val back:()->Unit={ tv.fullscreen=false;SportsLaunch.takeReturnToSports() }
                    BackHandler { back() }
                    val playback by session.guide.playback.state.collectAsState()
                    LaunchedEffect(playback.channelKey,playback.isPlaying,playback.catchupTitle) {
                        if(playback.isPlaying && playback.catchupTitle==null)
                            playback.channelKey?.let { rememberPlayedChannel(style.prefs,it) }
                    }
                    val selected by SportsLive.picked.collectAsState()
                    val channels by SportsLive.cardByChannel.collectAsState()
                    val gameId=selected?.takeIf { it.first==playback.channelKey }?.second
                        ?: SportsLaunch.pickedGame(playback.channelKey) ?: channels[playback.channelKey]?.id
                    val game=gameId?.let { session.repo.eventById(it) }
                    LiveTvPlayerScreen(onBack=back,viewModel=session.guide,
                        onMulti={ channel ->
                            original=channel
                            session.guide.playback.stop()
                            stats=false
                            multi=true
                        },
                        onGame=if(game!=null && playback.catchupTitle==null) ({ stats=true }) else null)
                    if(stats && game!=null) GameDrawer(session.page,game) { stats=false }
                    LaunchedEffect(playback.channelKey){ stats=false }
                } else {
                    PauseLiveTvInBackground(session.guide.playback)
                    Box(Modifier.fillMaxSize().nightField().padding(top=SPORTS_BAR_ROOM).focusRequester(LocalContentFocusRequester.current).focusGroup()) {
                        holder.SaveableStateProvider("hub") {
                            key(entry){SportsScreen(onOpenLive=enter,viewModel=session.page,onOpenMultiview={
                                session.page.stopWindow()
                                multi=true
                                tv.fullscreen=true
                            })}
                        }
                    }
                }
                if(!multi) SportsHost(session.repo,session.page,enter){id->
                    SportsLaunch.openEvent(id);tv.fullscreen=false;entry++
                }
                SportsPinsHost(session.repo,fullscreen && !multi && !stats)
            }
        }
    }
}
