package com.nuvio.tv.livetv.sports

import com.nuvio.tv.eclipseGlass
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.livetv.ui.*
import com.nuvio.tv.livetv.model.LiveChannel
import com.nuvio.tv.livetv.player.LiveTvPlaybackController
import com.nuvio.tv.ui.theme.NuvioTheme

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive

@Composable
internal fun EclipseMulti(session: SportsSession, initial:LiveChannel?=null, close: (LiveChannel?) -> Unit) {
    val games by session.watch.games.collectAsStateWithLifecycle()
    val busy by session.watch.busy.collectAsStateWithLifecycle()
    val settings by session.page.settings.collectAsStateWithLifecycle()
    val available by session.watch.allowedChannels.collectAsStateWithLifecycle()
    DisposableEffect(session) {
        val lease=session.watch.acquireViewing()
        session.repo.setViewScope(true)
        onDispose { lease.close() }
    }
    val follows by session.page.follows.collectAsStateWithLifecycle()
    val sorted=remember(games,follows) { games.sortedByDescending { SportsTune.favorite(it.event,follows) } }
    MultiPicker(available,initial,sorted,busy,settings.hideScores,session.watch::mayPlay,
        { id,key -> session.watch.resolve(id,key)?.channel },close)
}

@Composable
internal fun LiveMulti(vm:LiveTvViewModel,initial:LiveChannel,close:(LiveChannel?)->Unit) {
    val ui by vm.uiState.collectAsStateWithLifecycle()
    val rows=ui.allVisibleChannels.ifEmpty { ui.channels }
    MultiPicker(rows,initial,emptyList(),false,true,
        { channel -> vm.channelByKey(channel.key)?.url==channel.url },{_,_->null},close)
}

internal fun tileLimit(lowMemory:Boolean,heap:Long) =
    if(lowMemory || heap<=192L*1024*1024) 2 else 4

internal fun canAddTile(tiles:Collection<LiveChannel>, next:LiveChannel, limit:Int) =
    tiles.size < limit && tiles.none { it.key == next.key || it.url == next.url }

@Composable
private fun MultiPicker(available:List<LiveChannel>, initial:LiveChannel?, games:List<SportsWatchGame>,
    busy:Boolean, hideScores:Boolean, mayPlay:(LiveChannel)->Boolean, resolve:(String,String?)->LiveChannel?, close:(LiveChannel?)->Unit) {
    val tv=com.nuvio.tv.live.LocalLive.current
    LaunchedEffect(tv) { if(!tv.ready) tv.ensure(false) }
    val selected = remember { mutableStateListOf<String>() }
    val choices=remember { mutableStateMapOf<String,LiveChannel>() }
    val events=remember { mutableStateMapOf<String,String>() }
    var notice by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var watching by remember { mutableStateOf(false) }
    var audio by remember { mutableStateOf<String?>(null) }
    val accent = NuvioTheme.colors.Secondary
    val first = remember { FocusRequester() }
    val watchButton = remember { FocusRequester() }
    val action = remember { FocusRequester() }
    val context = LocalContext.current.applicationContext
    val maxTiles = remember { tileLimit((context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice,
        Runtime.getRuntime().maxMemory()) }
    val options = remember(games) { games.filter { it.channels.isNotEmpty() }.distinctBy { it.event.id } }
    val hasPlaylist=tv.hasChannels
    var manual by remember { mutableStateOf<Boolean?>(null) }
    val browse=options.isEmpty() || (manual ?: (options.size < 2))
    var query by remember { mutableStateOf("") }
    val channels by produceState<List<LiveChannel>>(emptyList(),available,query,browse) {
        val term=query.trim()
        value=if(!browse) emptyList() else if(term.isEmpty()) available else withContext(Dispatchers.Default) {
            available.filter { it.name.contains(term,true) || it.group.contains(term,true) || it.number.toString()==term }
        }
    }
    var seeded by remember {mutableStateOf(false)}
    fun remove(key:String) { selected.remove(key);choices.remove(key);events.remove(key) }
    fun pick(ch:LiveChannel, eventId:String?=null) {
        notice=""
        when {
            ch.key in selected -> remove(ch.key)
            !mayPlay(ch) -> notice="Channel unavailable. Refresh your playlist."
            selected.size>=maxTiles -> notice="Remove a channel to add another."
            !canAddTile(choices.values,ch,maxTiles) -> notice="That stream is already selected."
            else -> {
                choices[ch.key]=ch
                selected.add(ch.key)
                if(eventId!=null) events[ch.key]=eventId
            }
        }
    }
    fun edit() { watching=false }
    fun start() {
        if (selected.size !in 2..maxTiles || choices.values.any { !mayPlay(it) }) {
            notice="A channel changed. Choose it again."
            return
        }
        audio=audio?.takeIf { it in selected } ?: selected.first()
        watching=true
    }
    LaunchedEffect(available) {
        val stale=choices.values.filterNot(mayPlay)
        if(stale.isNotEmpty()) {
            edit()
            stale.forEach { remove(it.key) }
            notice="An unavailable channel was removed."
        }
        if(!seeded && initial!=null && available.isNotEmpty()) {
            seeded=true
            available.firstOrNull { it.key==initial.key }?.let {pick(it,SportsLaunch.pickedGame(it.key))}
        }
    }
    LaunchedEffect(watching,adding,available.isEmpty(),tv.enabled,hasPlaylist) {
        if(!adding) requestSportsFocus(if(watching || available.isNotEmpty()) first else action)
    }
    LaunchedEffect(selected.size) {
        if (selected.size==2 && !watching) requestSportsFocus(watchButton)
    }
    BackHandler(enabled=!adding) { if(watching) edit() else close(null) }
    if(adding) com.nuvio.tv.live.LiveSettings(adding={adding=false})
    Column(Modifier.fillMaxSize().nightField().padding(horizontal=32.dp,vertical=20.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            LiveText("Multiview",size=24.sp,weight=FontWeight.Black)
            val hint=when {
                watching -> "OK for audio   ·   Back to edit"
                selected.isEmpty() -> if(maxTiles==2) "Pick two channels" else "Pick 2–4 channels"
                selected.size==1 -> "Pick one more channel"
                else -> "${selected.size} selected   ·   OK on Watch to start"
            }
            LiveText(hint,Modifier.weight(1f),color=accent,size=14.sp)
            if(watching) {
                SportsAction("Full screen") {
                    val chosen=choices[audio]
                    if(chosen!=null && mayPlay(chosen)) close(chosen) else edit()
                }
                SportsAction("Edit",onClick={edit()})
            }
            else if(selected.size>=2) SportsAction("Watch (${selected.size})",Modifier.focusRequester(watchButton),onClick={start()})
            SportsAction("Close",onClick={close(null)})
        }
        Spacer(Modifier.height(12.dp))
        if(!watching) {
            if (available.isEmpty()) {
                val waiting = tv.enabled && (!tv.ready || tv.busy || busy && hasPlaylist)
                val message = when {
                    !tv.enabled -> "Turn on Live TV to choose channels from a playlist."
                    !tv.ready || tv.busy -> "Loading channels…"
                    !hasPlaylist -> "Add an M3U or Xtream playlist. A guide alone has no video."
                    waiting -> "Finding channels…"
                    else -> "No playable channels found. Check your playlist and hidden groups."
                }
                Column(Modifier.fillMaxWidth().eclipseGlass(RoundedCornerShape(16.dp)).padding(22.dp),
                    verticalArrangement=Arrangement.spacedBy(16.dp)) {
                    LiveText(message,size=17.sp,maxLines=3)
                    Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        when {
                            !tv.enabled -> SportsAction("Turn on Live TV",Modifier.focusRequester(action)){ if(!tv.enabled)tv.toggle() }
                            !tv.ready || tv.busy -> SportsAction("Back",Modifier.focusRequester(action),onClick={close(null)})
                            !hasPlaylist -> SportsAction("Add a playlist",Modifier.focusRequester(action)){adding=true}
                            else -> SportsAction("Refresh channels",Modifier.focusRequester(action)){tv.refresh()}
                        }
                        if(tv.enabled && tv.ready && !tv.busy && hasPlaylist) SportsAction("Add a playlist"){adding=true}
                    }
                    LiveText("You can watch any two channels. A live game match is optional.",color=Color.LightGray,size=13.sp)
                }
            } else {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp),verticalAlignment=Alignment.CenterVertically) {
                    SportsTab("Channels",browse,if (browse) Modifier.focusRequester(first) else Modifier) { manual=true }
                    if(options.isNotEmpty()) SportsTab("Games",!browse,if (!browse) Modifier.focusRequester(first) else Modifier) { manual=false }
                    if(selected.isNotEmpty()) SportsAction("Clear"){ selected.clear();choices.clear();events.clear();notice="" }
                    Spacer(Modifier.weight(1f))
                    LiveText("${selected.size} / $maxTiles",color=accent,size=15.sp,weight=FontWeight.Bold)
                }
                Spacer(Modifier.height(9.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    repeat(maxTiles) { i ->
                        val key = selected.getOrNull(i)
                        val name = key?.let { choices[it]?.name }
                        Row(Modifier.weight(1f).height(50.dp)
                            .sportsFrame(false, accent=accent, chosen=name!=null).padding(horizontal=12.dp),
                            verticalAlignment=Alignment.CenterVertically) {
                            LiveText((i+1).toString(),color=accent,size=17.sp,weight=FontWeight.Black)
                            Spacer(Modifier.width(10.dp))
                            LiveText(name ?: "Open slot",Modifier.weight(1f),
                                color=if(name==null) SportsLook.Dim else Color.White,size=13.sp,maxLines=2)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                LiveText(notice.ifBlank { "OK to select or remove. Each channel uses one provider connection." },
                    color=if(notice.isBlank()) Color.LightGray else accent,size=13.sp)
                Spacer(Modifier.height(10.dp))
                if(browse) LiveTextField(value=query,onValueChange={ query=it },hint="Search channels or groups")
                Spacer(Modifier.height(8.dp))
                key(browse,query) {
                    LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                        if(browse) {
                            if(channels.isEmpty()) item { LiveText("No channels found. Try another name.",size=14.sp) }
                            items(channels,key={it.key}) { channel ->
                                val active=channel.key in selected
                                SportsAction((if(active)"✓  " else "")+channel.name+"    ·    "+channel.group,
                                    Modifier.fillMaxWidth(),selected=active) { pick(channel) }
                            }
                        } else items(options,key={it.event.id}) { game ->
                            val event=game.event
                            val channel=game.channels.first().channel
                            val existing=events.entries.firstOrNull {it.value==event.id}?.key
                            val active=existing!=null
                            SportsAction((if(active)"✓  " else "")+event.title+"    ·    "+(existing?.let { choices[it]?.name } ?: channel.name),
                                Modifier.fillMaxWidth(),selected=active) {
                                if(existing!=null) remove(existing)
                                else if(selected.size>=maxTiles) notice="Remove a channel to add another."
                                else {
                                    val match=SportsTune.alternate(game.channels,choices.values,maxTiles) {
                                        key -> resolve(event.id,key)
                                    }
                                    if(match!=null) pick(match,event.id)
                                    else notice="No separate broadcast available. Try another game or choose Channels."
                                }
                            }
                        }
                    }
                }
            }
        } else {
            KeepScreenAwake(true)
            val controllers=remember { mutableMapOf<String,LiveTvPlaybackController>() }
            selected.chunked(2).forEach { row ->
                Row(Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.Center) {
                    row.forEach { id -> key(id) {
                        val channel=choices.getValue(id)
                        val ctl=remember { LiveTvPlaybackController(context).apply { tileMode=true;resolveAddon=tv::resolveAddon } }
                        val player=remember { ctl.attach().apply { volume=if(audio==id) 1f else 0f } }
                        DisposableEffect(ctl) {
                            controllers[id]=ctl
                            if(mayPlay(channel)) ctl.play(channel)
                            onDispose { controllers.remove(id); ctl.close() }
                        }
                        PauseLiveTvInBackground(ctl)
                        val status by ctl.state.collectAsStateWithLifecycle()
                        var focused by remember { mutableStateOf(false) }
                        val event=games.firstOrNull { it.event.id==events[id] }?.event
                        val sound=audio==id
                        val disk=com.nuvio.tv.LocalStyle.current.prefs
                        LaunchedEffect(status.isPlaying,sound,channel.key) {
                            if(sound && status.isPlaying && event!=null) rememberPlayedChannel(disk,channel.key)
                        }
                        SideEffect { player.volume=if(sound) 1f else 0f }
                        Box(Modifier.fillMaxHeight().fillMaxWidth(if(row.size==1) .5f else 1f)
                            .then(if(row.size==2) Modifier.weight(1f) else Modifier)
                            .padding(4.dp).background(Color.Black)
                            .border(2.dp,if(focused) accent else Color.DarkGray)
                            .then(if(id==selected.first())Modifier.focusRequester(first) else Modifier)
                            .onFocusChanged { focused=it.isFocused }.clickable {
                                if(audio!=id) {
                                    controllers.values.forEach { it.player?.volume=0f }
                                    audio=id
                                }
                                player.volume=1f
                                if(status.error!=null) ctl.retry()
                            }) {
                            LivePlayerSurface(player=player,modifier=Modifier.fillMaxSize().padding(3.dp),useSurfaceView=true)
                            if(status.isBuffering || status.error!=null) LiveText(if(status.error==null)"Connecting…" else "Stream unavailable  ·  OK to retry",
                                modifier=Modifier.align(Alignment.Center),size=14.sp)
                            val score=if(hideScores || event?.away?.score==null || event.home?.score==null) ""
                                else "    ${event.away.score} – ${event.home.score}"
                            LiveText((if(sound)"Audio   ·   " else "")+(event?.title ?: channel.name)+score,
                                Modifier.align(Alignment.BottomStart).padding(9.dp).background(Color.Black.copy(.85f),RoundedCornerShape(6.dp)).padding(8.dp),
                                color=if(sound) accent else Color.White,size=13.sp,weight=FontWeight.Bold)
                        }
                    } }
                }
            }
        }
    }
}

@Composable
internal fun BoxScope.GameDrawer(vm:SportsViewModel, game:SportsEvent,close:()->Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val known by vm.known.collectAsStateWithLifecycle()
    val ev=known.firstOrNull{it.id==game.id} ?: game
    val extras=rememberGameExtras(ev,vm)
    val panels=gameExtrasTabs(ev,extras,settings,vm,inPanel=true)
    val focus=remember { FocusRequester() }
    var active by remember(game.id) { mutableStateOf("stats") }
    val current=panels.firstOrNull { it.second.key==active } ?: panels.firstOrNull()
    val pins by SportsLive.pins.collectAsStateWithLifecycle()
    val accent=NuvioTheme.colors.Secondary
    BackHandler(onBack=close)
    LaunchedEffect(Unit){requestSportsFocus(focus)}
    Column(Modifier.align(Alignment.CenterEnd).padding(18.dp).fillMaxHeight().width(390.dp)
        .clip(RoundedCornerShape(20.dp)).nightField().padding(17.dp)
        .focusProperties { onExit = { cancelFocusChange() } }.focusGroup()) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            LiveText("Game center",Modifier.weight(1f),color=accent,size=18.sp,weight=FontWeight.Bold)
            SportsAction("Close",Modifier.focusRequester(focus),onClick=close)
        }
        Spacer(Modifier.height(12.dp))
        val sport = SportsCatalog.league(ev.leagueId)?.sport ?: Sport.OTHER
        val sides = ev.ordered(sport)
        if (sides.size == 2) FaceOff(ev,sides,sport,settings.hideScores,
            Modifier.fillMaxWidth().height(74.dp).clip(SportsLook.Shape))
        else LiveText(ev.title,size=20.sp,weight=FontWeight.Bold,maxLines=2)
        if(!settings.hideScores) {
            ev.status?.let { LiveText(it,size=14.sp,color=accent) }
            if(settings.pinnedScores) SportsAction(if(ev.id in pins)"Unpin score" else "Pin score") { SportsLive.togglePin(ev.id) }
        }
        Spacer(Modifier.height(10.dp))
        if(current==null) {
            LiveText(if(settings.hideScores)"Scores are hidden." else "Waiting for game data. Coverage varies by league.",
                color=Color.LightGray,size=14.sp,maxLines=3)
        } else {
            LazyRow(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                items(panels,key={it.second.key}) { (title,panel) ->
                    SportsAction(title,selected=panel==current.second){active=panel.key}
                }
            }
            Spacer(Modifier.height(12.dp))
            key(current.second.key) {
                val panel = current.second
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(6.dp)) {
                    panel.content()
                }
            }
        }
    }
}

// Keep only profile-local digests, never playback URLs or provider names.
internal fun rememberPlayedChannel(prefs:android.content.SharedPreferences,key:String) {
    val id=com.nuvio.tv.styleId(key)
    val old=prefs.getString("hub_recent","").orEmpty().split(',').filter { it.isNotEmpty() }
    val next=(listOf(id)+old).distinct().take(12)
    if(next!=old) prefs.edit().putString("hub_recent",next.joinToString(",")).apply()
}

@Composable
internal fun SportsQuickList(
    recent: Boolean, events: List<SportsEvent>, known: List<SportsEvent>, settings: SportsSettings,
    follows: SportsFollows, now: Long, dismiss: () -> Unit, open: (SportsEvent) -> Unit,
    tune: (LiveChannel) -> Unit
) {
    val watch=LocalWatch.current
    val allowed by watch.allowedChannels.collectAsStateWithLifecycle()
    val history=rememberSportsValue("hub_recent")
    val channels by produceState<List<LiveChannel>?>(null,allowed,history,recent) {
        value=if(!recent || history.isEmpty()) emptyList() else withContext(Dispatchers.Default) {
            val ids=history.split(',')
            val found=mutableMapOf<String,LiveChannel>()
            for(ch in allowed) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val id=com.nuvio.tv.styleId(ch.key)
                if(id in ids) found[id]=ch
                if(found.size==ids.size)break
            }
            ids.mapNotNull { found[it] }
        }
    }
    // Scan season schedules only while Live now is open, away from the TV input thread.
    val results by produceState<List<SportsEvent>?>(null, recent, events, known, settings.hiddenLeagues, follows, now) {
        if (!recent) value = withContext(Dispatchers.Default) {
            SportsEventListings.liveNow(events, known, follows, settings.hiddenLeagues, now)
        }
    }
    val live = results.orEmpty()
    SportsDialog(onDismiss=dismiss,width=590.dp) {
        val first=remember { FocusRequester() }
        val empty=if(recent) channels.isNullOrEmpty() else live.isEmpty()
        NightHeading(if(recent)"Recent channels" else "Live now",
            if (empty) null else (if (recent) channels.orEmpty().size else live.size).toString())
        if(empty) {
            LiveText(when {
                !recent && results == null -> "Finding live games…"
                !recent -> "No games are live in your visible leagues right now."
                channels==null -> "Finding channels…"
                else -> "Sports channels you watch on this profile will appear here when available."
            },maxLines=3,size=14.sp)
        } else {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max=280.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                if(recent) itemsIndexed(channels.orEmpty(),key={_,ch -> ch.key}) { i,ch ->
                    SportsAction(ch.name+"   ·   "+ch.group,if(i==0) Modifier.fillMaxWidth().focusRequester(first) else Modifier.fillMaxWidth()) {
                        if(watch.mayPlay(ch)) tune(ch) else dismiss()
                    }
                } else itemsIndexed(live,key={_,ev -> ev.id}) { i,ev ->
                    val league = SportsCatalog.league(ev.leagueId)
                    var focused by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth().height(54.dp).then(if(i==0) Modifier.focusRequester(first) else Modifier)
                        .sportsFrame(focused, accent=NuvioTheme.colors.Secondary)
                        .onFocusChanged { focused=it.isFocused }.clickable { open(ev) }.padding(horizontal=14.dp),
                        verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        EventMark(ev,league,27.dp)
                        LiveText(league?.short.orEmpty(),Modifier.width(65.dp),SportsLook.Dim,12.sp,FontWeight.Bold)
                        LiveText(ev.title,Modifier.weight(1f),size=15.sp,weight=FontWeight.Bold,marquee=focused)
                        LiveText("›", color=NuvioTheme.colors.Secondary, size=19.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        SportsAction("Close",if(empty)Modifier.focusRequester(first) else Modifier,onClick=dismiss)
        LaunchedEffect(empty) { requestSportsFocus(first) }
    }
}
