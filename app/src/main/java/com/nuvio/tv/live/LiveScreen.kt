package com.nuvio.tv.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.*
import com.nuvio.tv.R
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import java.text.SimpleDateFormat
import java.util.*

import kotlinx.coroutines.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
private enum class Pane { GRID, GROUPS, PLAYING, CHANNELS, PLAY_GROUPS, SCHEDULE, TOOLS }
private val clock = SimpleDateFormat("h:mm a",Locale.US)
private fun time(ms: Long) = clock.format(Date(ms))
private fun origin(index: Int, total: Int, count: Int) = (index-count/2).coerceIn(0,(total-count).coerceAtLeast(0))
internal val ice=Color(0xff84d3ff)
internal val ink=Color(0xff041224)
private val card=Color(0xff101c2b)
private val sky=Color(0xff060c15)
private val tools=listOf("Categories","Search","Jump to time","Today")

@Composable
internal fun LiveScreen(settings: () -> Unit) {
    val tv=LocalLive.current
    if(tv.enabled)key(tv){GuideScreen(tv,settings)}
}

@Composable
private fun GuideScreen(tv: LiveStore, settings: () -> Unit) {
    val menu = LocalEclipseMenu.current
    val sidebar = LocalSidebarExpanded.current
    val external = LocalContentFocusRequester.current
    val focus = remember { FocusRequester() }
    val config = tv.options
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val life=LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(tv,life) {
        life.repeatOnLifecycle(Lifecycle.State.STARTED){while (isActive) {
            now=System.currentTimeMillis()
            tv.ensure(true)
            delay(MINUTE-now%MINUTE)
        }}
    }
    val groups=tv.directory
    if(groups.isEmpty()){
        LaunchedEffect(sidebar){if(!sidebar){withFrameNanos{};focus.requestFocus()}}
        Box(Modifier.fillMaxSize().background(sky)){
            Wallpaper(R.drawable.b3_corona,filter=rememberSceneFilter(ice))
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(sky,sky.copy(.86f),sky.copy(.15f)))))
            Column(Modifier.align(Alignment.CenterStart).padding(start=42.dp).width(555.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Icon(Icons.Outlined.LiveTv,null,Modifier.size(42.dp),tint=ice)
                Label(if(tv.busy)"Loading channels…" else "Set up Live TV",32,bold=true)
                Text(tv.status.ifBlank{"Add a playlist or sign in with Xtream Codes to start watching."},color=dim,fontSize=17.sp)
                EclipseChoice("Open Settings",Modifier.focusRequester(focus)
                    .then(if(external!=FocusRequester.Default) Modifier.focusRequester(external) else Modifier)
                    .onPreviewKeyEvent{e->if(e.key==Key.DirectionUp && !sidebar){
                        if(e.type==KeyEventType.KeyDown)menu?.invoke()
                        true
                    }else false},selected=true){tv.openSetup=true;settings()}
            }
        }
        return
    }
    var groupKey by remember {mutableStateOf(if(config.rememberGroup)tv.lastGroup else "all")}
    val activeGroup=remember(groups,groupKey){groups.indexOfFirst { it.key==groupKey }.takeIf{it>=0} ?: groups.indexOfFirst { it.key=="all" }.coerceAtLeast(0)}
    val group=groups[activeGroup]
    val rows=group.rows
    var selected by remember { mutableStateOf(if(config.startup==2)null else tv.recent.firstOrNull()) }
    val index=group.index(selected).coerceAtLeast(0)
    val row=rows.getOrNull(index)
    var pane by remember { mutableStateOf(Pane.GRID) }
    var tool by remember { mutableIntStateOf(0) }
    var cursor by remember { mutableIntStateOf(0) }
    var scheduleIndex by remember { mutableIntStateOf(0) }
    var shift by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf<Channel?>(null) }
    var backup by remember { mutableIntStateOf(0) }
    var panel by remember {mutableStateOf("")}
    var target by remember {mutableStateOf<Channel?>(null)}
    var program by remember {mutableStateOf<Show?>(null)}
    var category by remember {mutableStateOf<Group?>(null)}
    var osd by remember {mutableIntStateOf(0)}
    var visible by remember {mutableStateOf(false)}
    val full=playing!=null
    val drawer=pane==Pane.GROUPS||pane==Pane.PLAY_GROUPS
    val stamp=if(shift==0) now else windowStart(now)+shift*HALF
    val list=remember(row?.key,row?.station,now,pane){if(pane==Pane.CHANNELS || pane==Pane.SCHEDULE)row?.shows.orEmpty().filter{it.end>now} else emptyList()}
    val active=playing?.let { p -> groups.firstOrNull{it.key=="all"}?.let {it.rows.getOrNull(it.index(p.key))} ?: p }
    val video=active ?: row.takeIf{config.preview && !sidebar && !drawer}
    fun tune(c:Channel,feed:Int=0) {
        playing=c;backup=feed;pane=Pane.PLAYING
        tv.fullscreen=true;tv.tune(c);selected=c.key;shift=0;osd++;visible=true
    }
    fun choose(g:Group){
        groupKey=g.key;tv.lastGroup=g.key
        selected=g.rows.getOrNull(g.index(playing?.key))?.key ?: g.rows.firstOrNull()?.key
        shift=0;pane=if(full)Pane.CHANNELS else Pane.GRID
    }
    fun openGroups(){cursor=activeGroup;pane=if(full)Pane.PLAY_GROUPS else Pane.GROUPS}
    fun options(c:Channel?){
        if(pane==Pane.TOOLS)return
        if(drawer){category=groups.getOrNull(cursor)?:group;panel="category";return}
        target=c ?: return openGroups()
        program=if(pane==Pane.SCHEDULE)list.getOrNull(scheduleIndex) else c.at(stamp)
        panel=if(pane==Pane.SCHEDULE || shift!=0)"program" else "channel"
    }
    fun back(){
        when(pane){
            Pane.GRID->if(shift!=0)shift=0 else menu?.invoke()
            Pane.PLAYING->{playing=null;tv.fullscreen=false;pane=Pane.GRID;backup=0;visible=false}
            Pane.PLAY_GROUPS,Pane.SCHEDULE->pane=Pane.CHANNELS
            Pane.CHANNELS->pane=Pane.PLAYING
            else->pane=Pane.GRID
        }
    }
    var didStart by remember(tv){mutableStateOf(false)}
    LaunchedEffect(group,sidebar){
        if(!didStart && !sidebar){
            didStart=true
            if(config.startup==1) groups.firstOrNull{it.key=="all"}?.let {g->
                g.rows.getOrNull(g.index(tv.recent.firstOrNull()))?.let { if(group.index(it.key)<0)choose(g);tune(it) }
            }
        }
    }
    LaunchedEffect(osd,config.duration){delay(listOf(2500L,4500L,7500L)[config.duration]);visible=false}
    BackHandler(!sidebar && panel.isEmpty() && (pane!=Pane.GRID || shift!=0)){back()}
    DisposableEffect(tv){onDispose{tv.fullscreen=false}}
    val gesture=remember { SelectGesture(android.view.ViewConfiguration.getLongPressTimeout().toLong()) }
    val scope=rememberCoroutineScope()
    var timer by remember {mutableStateOf<Job?>(null)}
    val heldAction by rememberUpdatedState { options(if(pane==Pane.PLAYING)active else row) }
    fun cancel(){timer?.cancel();gesture.cancel()}
    LaunchedEffect(sidebar,panel){
        cancel()
        if(!sidebar && panel.isEmpty()){withFrameNanos{};focus.requestFocus()}
    }
    fun tap(){
        when {
            pane==Pane.TOOLS -> when(tool){0->openGroups();1->panel="search";else->panel="time"}
            drawer -> groups.getOrNull(cursor)?.let(::choose)
            pane==Pane.PLAYING -> { visible=true;osd++;tv.retrySignal++ }
            pane==Pane.SCHEDULE || shift!=0 -> options(row)
            row!=null -> tune(row)
            else->openGroups()
        }
    }
    fun select(e:androidx.compose.ui.input.key.KeyEvent) {
        val native=e.nativeKeyEvent
        if(e.type==KeyEventType.KeyDown){
            if(gesture.down(native.downTime,native.repeatCount!=0)){
                timer?.cancel()
                timer=scope.launch{
                    delay(android.view.ViewConfiguration.getLongPressTimeout().toLong())
                    if(gesture.check(android.os.SystemClock.uptimeMillis())==SelectGesture.Action.HOLD) heldAction()
                }
            }
            if(gesture.check(native.eventTime,native.isLongPress)==SelectGesture.Action.HOLD)heldAction()
        } else {
            timer?.cancel()
            when(gesture.release(native.eventTime,native.isCanceled)){
                SelectGesture.Action.HOLD -> heldAction()
                SelectGesture.Action.TAP -> tap()
                else -> Unit
            }
        }
    }
    val root=Modifier.fillMaxSize().background(sky).focusRequester(focus)
        .then(if(external!=FocusRequester.Default)Modifier.focusRequester(external)else Modifier)
        .onFocusChanged{if(!it.hasFocus)cancel()}
        .onPreviewKeyEvent{e->
            if(sidebar || panel.isNotEmpty())return@onPreviewKeyEvent false
            val k=e.key
            if(k==Key.DirectionCenter || k==Key.Enter || k==Key.NumPadEnter || k==Key.ButtonA){
                select(e);return@onPreviewKeyEvent true
            }
            val dx=if(k==Key.DirectionRight)1 else if(k==Key.DirectionLeft)-1 else 0
            val dy=if(k==Key.DirectionDown || k==Key.ChannelDown)1 else if(k==Key.DirectionUp || k==Key.ChannelUp)-1 else 0
            if(dx==0 && dy==0 && k!=Key.Menu)return@onPreviewKeyEvent false
            if(e.type!=KeyEventType.KeyDown)return@onPreviewKeyEvent true
            cancel()
            when {
                k==Key.Menu -> if(e.nativeKeyEvent.repeatCount==0)heldAction()
                pane==Pane.TOOLS -> when {dy<0->menu?.invoke();dy>0->pane=Pane.GRID;else->tool=(tool+dx).coerceIn(0,3)}
                drawer -> when { dx>0 -> groups.getOrNull(cursor)?.let(::choose);dx<0->back()
                    cursor==0 && dy<0 && !full->menu?.invoke()
                    else->cursor=(cursor+dy).coerceIn(groups.indices) }
                dx<0 -> when(pane){Pane.CHANNELS->openGroups();Pane.GRID->if(shift>0)shift-- else openGroups();else->pane=Pane.CHANNELS}
                dx>0 -> if(full){pane=Pane.SCHEDULE;scheduleIndex=0}else if(shift<92)shift++
                pane==Pane.SCHEDULE->scheduleIndex=(scheduleIndex+dy).coerceIn(0,list.lastIndex.coerceAtLeast(0))
                pane==Pane.PLAYING && rows.isNotEmpty()->tune(rows[(index+dy).mod(rows.size)])
                index==0 && dy<0 && !full->pane=Pane.TOOLS
                rows.isNotEmpty()->selected=rows[(index+dy).coerceIn(rows.indices)].key
            }
            true
        }.focusable()
    Box(root){
        if(video!=null)LiveVideo(video,full,backup,config.retry,if(full)Modifier.fillMaxSize() else
            Modifier.align(Alignment.TopEnd).width(460.dp).height(210.dp),tv.retrySignal)
        if(!full){
            Column(Modifier.fillMaxSize().padding(top=56.dp)){
                if(config.details || config.preview)Header(row,stamp,now,config)
                Row(Modifier.fillMaxWidth().background(sky).padding(horizontal=30.dp).height(42.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
                    tools.forEachIndexed { i,name->
                        if(i==2)Spacer(Modifier.weight(1f))
                        val lit=pane==Pane.TOOLS && i==tool && !sidebar
                        val title=when(i){0->"☰   "+group.title;3->SimpleDateFormat("EEE d MMM",Locale.US).format(Date(stamp))+"   ›";else->name}
                        Label(title,13,if(lit)ink else if(i==0)ice else Color.White,
                            Modifier.widthIn(max=225.dp).background(if(lit)ice else card,RoundedCornerShape(7.dp))
                                .clickable{tool=i;pane=Pane.TOOLS;tap()}.padding(horizontal=12.dp,vertical=6.dp),true)
                    }
                }
                Row(Modifier.weight(1f).fillMaxWidth().background(sky).padding(horizontal=28.dp)){
                    if(config.pinned)Groups(groups,if(drawer)cursor.coerceIn(groups.indices) else activeGroup,drawer,7,Modifier.width(164.dp).fillMaxHeight(),::choose)
                    Grid(rows,index,tv,now,stamp,pane==Pane.GRID && !sidebar,Modifier.weight(1f),{ tune(it) },{options(it)})
                }
                Row(Modifier.fillMaxWidth().background(sky).height(31.dp).padding(horizontal=32.dp),verticalAlignment=Alignment.CenterVertically){
                    Label("OK   Watch        Hold OK   Options        ←   Categories        →   Schedule        Back   Now",12,dim,Modifier.weight(1f))
                    Label(if(rows.isEmpty())"No channels" else "${index+1} / ${rows.size}",12,dim)
                }
            }
            if(drawer && !config.pinned)CategoryPanel(groups,cursor.coerceIn(groups.indices),::choose)
        }else if(active!=null){
            if(pane!=Pane.PLAYING)Overlay(groups,cursor.coerceIn(groups.indices),pane,rows,index,active,list,scheduleIndex,config,now,::choose,{tune(it)})
            else if(visible)NowPlaying(active,now,config)
        }
    }
    fun dismiss(){panel=""}
    val channel=target
    when(panel){
        "category"->category?.let {CategoryActions(tv,it,groups,::dismiss){pos->cursor=pos}}
        "channel"->channel?.let{Actions(tv,it,group,::dismiss,{panel="program"},{panel="player"}){feed->dismiss();tune(it,feed)}}
        "player"->Panel("Playback",::dismiss){PlaybackLines(tv)}
        "program"->channel?.let{ProgramInfo(it,program,::dismiss,{panel="channel"}){dismiss();tune(it)}}
        "search"->FindChannel(groups.first{it.key=="all"},::dismiss){g,c->choose(g);selected=c.key;dismiss()}
        "time"->Panel("Jump to time",::dismiss){
            Line("Now",""){shift=0;dismiss();pane=Pane.GRID}
            for(h in listOf(1,2,4,6,12,24,36))Line("In $h hours",time(now+h*2*HALF)){shift=h*2;dismiss();pane=Pane.GRID}
        }
    }
}
@Composable
private fun Label(str:String,size:Int,color:Color=Color.White,modifier:Modifier=Modifier,bold:Boolean=false) {
    Text(str,fontSize=size.sp,color=color,modifier=modifier,maxLines=1,overflow=TextOverflow.Ellipsis,
        fontWeight=if(bold) FontWeight.Bold else FontWeight.Medium)
}
@Composable
private fun Groups(groups: List<Group>, active:Int, focused:Boolean, count:Int, modifier:Modifier, select:(Group)->Unit) {
    val first = origin(active,groups.size,count)
    Column(modifier.background(Color(0xB0040E1B)).padding(horizontal=9.dp)) {
        Label("Categories",18,modifier=Modifier.padding(start=8.dp).height(32.dp).wrapContentHeight(),bold=true)
        for (i in first until minOf(first+count,groups.size)) {
            val group=groups[i]
            val on = i==active
            val color=if (on && focused) night else if(on) ice else Color.White
            Row(Modifier.fillMaxWidth().weight(1f).heightIn(max=42.dp).padding(vertical=2.dp)
                .background(if(on && focused) ice else if(on) tile else Color.Transparent,RoundedCornerShape(7.dp))
                .clickable { select(group) }.padding(horizontal=9.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                val icon=when(group.key) {
                    "all" -> Icons.Outlined.LiveTv
                    "favorites" -> Icons.Outlined.StarOutline
                    "recent" -> Icons.Outlined.History
                    "sports" -> Icons.Outlined.SportsFootball
                    else -> when {
                        group.title.contains("local",true) -> Icons.Outlined.Place
                        group.title.contains("sport",true) -> Icons.Outlined.SportsSoccer
                        group.title.contains("news",true) -> Icons.Outlined.Newspaper
                        group.title.contains("movie",true) -> Icons.Outlined.Movie
                        group.title.contains("kid",true) -> Icons.Outlined.ChildCare
                        else -> Icons.Outlined.FolderOpen
                    }
                }
                Icon(icon,null,Modifier.size(18.dp),tint=color)
                Label(group.title,14,if(on && focused) night else Color.White,Modifier.weight(1f),on)
                Label(group.rows.size.toString(),11,if(on && focused) ink else dim)
            }
        }
        if(groups.size<count) Spacer(Modifier.weight((count-groups.size).toFloat()))
    }
}

// Read a small sample once on delivery. Ignore the transparent margin around a wordmark.
private fun darkLogo(image: coil3.Image): Boolean {
    val b = (image as? coil3.BitmapImage)?.bitmap ?: return false
    if (b.isRecycled || !b.hasAlpha() || b.config?.name == "HARDWARE") return false
    var count = 0
    var light = 0
    for (y in 0 until b.height step (b.height / 10).coerceAtLeast(1)) {
        for (x in 0 until b.width step (b.width / 20).coerceAtLeast(1)) {
            val p = b.getPixel(x,y)
            if ((p ushr 24) < 96) continue
            light += ((p ushr 16) and 255)*3 + ((p ushr 8) and 255)*6 + (p and 255)
            count++
        }
    }
    return count > 0 && light < count * 1320
}

@Composable
private fun Logo(row: Channel, modifier: Modifier) {
    var icon by remember(row.logo,row.main.logo) { mutableStateOf(row.logo ?: row.main.logo) }
    val url = icon
    val shape = RoundedCornerShape(4.dp)
    if (url != null) key(url) {
        var dark by remember { mutableStateOf(false) }
        AsyncImage(url,null,modifier.background(if (dark) Color(0xFFD7E2EF) else tile,shape).padding(2.dp),
            contentScale=ContentScale.Fit,
            onSuccess={ dark = darkLogo(it.result.image) },
            onError={ icon = row.main.logo?.takeUnless { it == url } })
    } else Box(modifier.background(tile,shape),contentAlignment=Alignment.Center) {
        Label(row.main.name.take(2).uppercase(),10,dim,bold=true)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Grid(rows:List<Channel>,index:Int,tv:LiveStore,now:Long,at:Long,focused:Boolean,
                 modifier:Modifier,watch:(Channel)->Unit,options:(Channel)->Unit) {
    val cfg = tv.options
    val total = listOf(8,6,5)[cfg.density]+if(!cfg.details && !cfg.preview)3 else 0
    val font = listOf(13,14,16)[cfg.density]+(cfg.textSize-1)
    val start = origin(index,rows.size,total)
    val from=windowStart(maxOf(now,at-2*HALF))
    val day=remember(from) { SimpleDateFormat("EEE d",Locale.US).format(Date(from)) }
    val width = (if (cfg.logos) 192 else 151).dp
    val accent=ice
    Row(modifier.fillMaxHeight()) {
        Column(Modifier.width(width)) {
            Label(if (at==now) "Today" else day,14,dim,Modifier.height(32.dp).wrapContentHeight().padding(start=10.dp),true)
            for (i in start until minOf(start+total,rows.size)) {
                val row=rows[i]
                Row(Modifier.weight(1f).fillMaxWidth().background(if(i==index) tile.copy(.58f) else Color.Transparent)
                    .combinedClickable(onClick={watch(row)},onLongClick={options(row)}).padding(horizontal=6.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                    if (cfg.numbers) Label(row.main.number.ifBlank { "${i+1}" },font-3,dim,Modifier.width(27.dp))
                    if (cfg.logos) Logo(row,Modifier.size((29+cfg.logoSize*9).dp,(18+cfg.logoSize*5).dp))
                    Label(row.main.name,font-1,if(i==index) accent else Color.White,Modifier.weight(1f),true)
                    if (row.key in cfg.favorites) Icon(Icons.Outlined.Star,null,Modifier.size(12.dp),tint=accent)
                }
            }
            if (rows.size<total) Spacer(Modifier.weight((total-rows.size).toFloat()))
        }
        Column(Modifier.weight(1f).fillMaxHeight().padding(end=9.dp).drawWithContent {
            drawContent()
            if(now>=from && now<from+4*HALF) {
                val x=size.width*(now-from).toFloat()/(4*HALF)
                val y=30.dp.toPx()
                drawLine(accent.copy(.65f),androidx.compose.ui.geometry.Offset(x,y),androidx.compose.ui.geometry.Offset(x,size.height),1.dp.toPx())
                drawCircle(accent,3.dp.toPx(),androidx.compose.ui.geometry.Offset(x,y))
            }
        }) {
            Row(Modifier.height(32.dp),verticalAlignment=Alignment.CenterVertically) {
                repeat(4) { Label(time(from+it*HALF),14,dim,Modifier.weight(1f).padding(start=7.dp),true) }
            }
            for (i in start until minOf(start+total,rows.size)) {
                val row=rows[i]
                Row(Modifier.weight(1f).fillMaxWidth().combinedClickable(onClick={watch(row)},onLongClick={options(row)})) {
                    val cells=remember(row,from) { gridShows(row.shows,from,from+4*HALF) }
                    for (cell in cells) {
                        val on = i==index && focused && cell.contains(at)
                        Box(Modifier.weight((cell.end-cell.start).toFloat()).fillMaxHeight().padding(1.4.dp)
                            .background(if (on) accent else if(cell.end<=now)sky else if(cell.contains(now))tile else card,RoundedCornerShape(5.dp)).padding(horizontal=8.dp),
                            contentAlignment=Alignment.CenterStart) {
                            if(cell.contains(now) && cell.title!="No listings"){
                                val ratio=(now-cell.start).toFloat()/(cell.end-cell.start)
                                Box(Modifier.align(Alignment.BottomStart).height(2.dp).fillMaxWidth(ratio).background(if(on)ink else ice))
                            }
                            Label(cell.title,font,if(on) night else if(cell.end<=now || cell.title=="No listings") dim else Color.White,bold=on)
                        }
                    }
                }
            }
            if(rows.size<total) Spacer(Modifier.weight((total-rows.size).toFloat()))
        }
    }
}

@Composable
private fun Overlay(groups:List<Group>,cursor:Int,pane:Pane,rows:List<Channel>,index:Int,playing:Channel,
                    list:List<Show>,scheduleIndex:Int,config:Choices,now:Long,choose:(Group)->Unit,watch:(Channel)->Unit) {
    val row=rows.getOrNull(index)
    val count=listOf(9,7,6)[config.density]
    val first=origin(index,rows.size,count)
    val wash = night.copy(.88f)
    Box(Modifier.fillMaxSize()) {
        if (pane==Pane.PLAY_GROUPS) {
            Groups(groups,cursor,true,count+2,Modifier.width(245.dp).fillMaxHeight().background(wash).padding(14.dp),choose)
        } else {
            Column(Modifier.width(293.dp).fillMaxHeight().background(wash).padding(horizontal=14.dp,vertical=12.dp)) {
                Label("‹  "+groups.firstOrNull { it.rows===rows }?.title.orEmpty(),21,modifier=Modifier.height(40.dp),bold=true)
                for (i in first until minOf(first+count,rows.size)) {
                    val c=rows[i]
                    val active=i==index
                    Row(Modifier.weight(1f).fillMaxWidth().padding(vertical=2.dp)
                        .background(if(active) ice.copy(.17f) else Color.Transparent,RoundedCornerShape(9.dp))
                        .border(1.dp,if(active) ice else Color.Transparent,RoundedCornerShape(9.dp))
                        .clickable { watch(c) }.padding(horizontal=9.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                        if(config.numbers) Label(c.main.number.ifBlank { "${i+1}" },15,dim,Modifier.width(31.dp))
                        if(config.logos) Logo(c,Modifier.size(43.dp,26.dp))
                        Column(Modifier.weight(1f)) {
                            Label(c.main.name,16,bold=true)
                            Label(c.at(now)?.title ?: "No listings",13,dim)
                        }
                        if(c.key==playing.key) Box(Modifier.size(9.dp).background(Color.Red,RoundedCornerShape(50)))
                    }
                }
                if (rows.size<count) Spacer(Modifier.weight((count-rows.size).toFloat()))
                Label("‹  Groups                         Schedule  ›",14,dim,Modifier.padding(vertical=8.dp))
            }
            if (row!=null) {
                val expanded=pane==Pane.SCHEDULE
                val n=if(expanded) 8 else 3
                val offset=if(expanded) origin(scheduleIndex,list.size,n) else 0
                Column(Modifier.align(Alignment.CenterStart).padding(start=302.dp).width(if(expanded) 355.dp else 257.dp)
                    .background(wash,RoundedCornerShape(13.dp)).padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Label(row.main.name,19,ice,bold=true)
                    if(list.isEmpty()) Label("No listings",14,dim)
                    list.subList(offset,minOf(offset+n,list.size)).forEachIndexed { j,show ->
                        val lit=if(expanded) offset+j==scheduleIndex else show.contains(now)
                        val color=if(lit) ice else Color.White
                        Row(Modifier.fillMaxWidth()) {
                            Label(if(expanded) SimpleDateFormat("EEE h:mm a",Locale.US).format(Date(show.start)) else time(show.start),
                                13,color,Modifier.width(if(expanded) 106.dp else 76.dp))
                            Column {
                                Label(show.title,14,color,bold=true)
                                if(lit && show.episode.isNotBlank()) Label(show.episode,12,dim)
                            }
                        }
                    }
                }
            }
        }
        Label(playing.main.name,19,modifier=Modifier.align(Alignment.TopEnd).padding(20.dp)
            .background(night.copy(.54f),RoundedCornerShape(8.dp)).padding(8.dp),bold=true)
        Label(time(now),17,modifier=Modifier.align(Alignment.BottomEnd).padding(20.dp),bold=true)
    }
}

@Composable
private fun Actions(tv:LiveStore,c:Channel,group:Group,close:()->Unit,info:()->Unit,playback:()->Unit,tune:(Int)->Unit) {
    val opt=tv.options
    var page by remember { mutableStateOf(c.main.name) }
    var query by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    val key=c.key
    val custom=group.key.startsWith("custom:")
    fun update(value:Choices) { tv.change(value); close() }
    fun saveGroup(name:String,members:List<String>) {
        val next=if(members.isEmpty()) opt.custom-name else opt.custom+(name to members)
        update(opt.copy(custom=next))
    }
    Panel(page,close) {
        when(page) {
            "Channel details"->{
                Logo(c,Modifier.size(90.dp,48.dp))
                Label(c.main.name,18,bold=true)
                Text(c.groups.joinToString(" · "),fontSize=14.sp,color=dim)
                Label("Guide   "+(c.station?.name?:"Unassigned"),14)
                Label("Streams   "+c.sources.size,14)
                Line("Back"){close()}
            }
            "Assign guide" -> {
                Field("Search XMLTV",search) { search=it }
                Line("Automatic",c.station?.name.orEmpty()) { update(opt.copy(matches=opt.matches-key)) }
                val matches=remember(tv.stations,search) { tv.stations.asSequence().filter {
                    it.name.contains(search,true) || it.id.contains(search,true)
                }.take(35).toList() }
                if(matches.isEmpty()) Label("No matches. Check your XMLTV source.",14,dim)
                matches.forEach { s -> Line(s.name,s.id) { update(opt.copy(matches=opt.matches+(key to s.id))) } }
            }
            "My groups" -> {
                Field("New group",query) { query=it.take(32) }
                Line("Create & add","＋") {
                    val name=query.trim()
                    if(name.isNotEmpty()) saveGroup(name,(opt.custom[name].orEmpty()+key).distinct())
                }
                opt.custom.forEach { (name,keys) ->
                    Line(name,if(key in keys) "Remove" else "Add") { saveGroup(name,keys.flip(key)) }
                }
            }
            "Streams" -> c.sources.forEachIndexed { i,s -> Line(s.name,if(i==0) "Primary" else "Backup $i") { tune(i) } }
            else -> {
                Line(if(key in opt.favorites) "Remove from Favorites" else "Add to Favorites","★") {
                    update(opt.copy(favorites=opt.favorites.flip(key)))
                }
                Line("Program information",action=info)
                Line("Channel information"){page="Channel details"}
                if(!custom && group.key!="favorites") {
                    val allGroup=tv.directory.first { it.key=="all" }
                    val all=allGroup.rows
                    val pos=allGroup.index(key)
                    for(delta in listOf(-1,1)) if(pos>=0 && pos+delta in all.indices && maxOf(pos,pos+delta)<1500) {
                        Line(if(delta<0)"Move up in All channels" else "Move down in All channels",""){
                            update(opt.copy(order=all.take(maxOf(pos+delta+1,pos+1,opt.order.size)).map{it.key}.move(key,delta)))
                        }
                    }
                    Line("Move to top of All channels",""){update(opt.copy(order=(listOf(key)+(opt.order-key)).take(1500)))}
                }
                if(custom || group.key=="favorites") {
                    for ((name,delta) in listOf("Move up" to -1,"Move down" to 1)) {
                        Line(name,"") {
                            if(custom) saveGroup(group.title,opt.custom[group.title].orEmpty().move(key,delta))
                            else update(opt.copy(favorites=opt.favorites.move(key,delta)))
                        }
                    }
                }
                Line("My groups") { page="My groups" }
                Line("Assign guide",c.station?.name ?: "Automatic") { page="Assign guide" }
                if(c.sources.size>1) Line("Choose stream","${c.sources.size} options") { page="Streams" }
                Line("Hide channel","") { update(opt.copy(hidden=opt.hidden+key)) }
                Line("Refresh guide"){tv.refreshGuide();close()}
                Line("Playback settings",action=playback)
                Line("Cancel","",action=close)
            }
        }
    }
}

@Composable
private fun Progress(show:Show?,now:Long,modifier:Modifier){
    val ratio=if(show==null)0f else ((now-show.start).toFloat()/(show.end-show.start).coerceAtLeast(1)).coerceIn(0f,1f)
    Box(modifier.height(3.dp).background(Color.White.copy(.22f))){
        Box(Modifier.fillMaxWidth(ratio).fillMaxHeight().background(ice))
    }
}
@Composable
private fun Header(row:Channel?,at:Long,now:Long,config:Choices){
    val s=row?.at(at)
    Box(Modifier.fillMaxWidth().height(136.dp).background(Brush.horizontalGradient(0f to sky,.45f to sky,1f to Color.Transparent))
        .background(Brush.verticalGradient(.5f to Color.Transparent,1f to sky))){
        if(config.details)Column(Modifier.padding(start=33.dp,top=5.dp).fillMaxWidth(.58f),verticalArrangement=Arrangement.spacedBy(5.dp)){
            Label((if(at==now)"●  LIVE" else time(at))+"     |     "+row?.main?.number.orEmpty()+"   "+row?.main?.name.orEmpty(),14,ice,bold=true)
            Label(s?.title ?: row?.main?.name ?: "No channels",29,bold=true)
            Label(s?.episode?.ifBlank { s.category }?.ifBlank { row.main.group } ?: "Guide information unavailable",14,dim)
            if(s!=null)Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Label(time(s.start)+" – "+time(s.end),13,dim)
                if(s.contains(now)){
                    Progress(s,now,Modifier.width(112.dp))
                    Label("${(s.end-now+MINUTE-1)/MINUTE} min left",13,dim)
                }
            }
        }
    }
}

@Composable
private fun NowPlaying(c:Channel,now:Long,config:Choices){
    val s=c.at(now)
    val next=c.shows.firstOrNull{it.start>now}
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.45f to Color.Transparent,1f to sky))){
        Label(time(now),16,modifier=Modifier.align(Alignment.TopEnd).padding(28.dp),bold=true)
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(34.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                if(config.logos)Logo(c,Modifier.size(49.dp,27.dp))
                Label("●  LIVE    |    "+c.main.number+"   "+c.main.name,16,ice,bold=true)
            }
            Label(s?.title ?: c.main.name,28,bold=true)
            if(s!=null)Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Label(time(s.start),13);Progress(s,now,Modifier.weight(1f));Label(time(s.end),13)
            }
            next?.let{Label("Next    "+time(it.start)+"   "+it.title,15)}
            Label("←  Channels       →  Schedule       ↑ ↓  Switch channel       Hold OK   Options",14,dim)
        }
    }
}
@Composable
private fun CategoryPanel(groups:List<Group>,cursor:Int,choose:(Group)->Unit){
    Box(Modifier.fillMaxSize().background(Color.Black.copy(.55f)).padding(start=20.dp,top=62.dp,bottom=18.dp)){
        Column(Modifier.width(256.dp).fillMaxHeight().background(night,RoundedCornerShape(14.dp)).padding(14.dp)){
            Groups(groups,cursor,true,9,Modifier.fillMaxWidth().weight(1f),choose)
            Label("Hold OK to manage categories",13,dim)
        }
    }
}
@Composable
private fun CategoryActions(tv:LiveStore,g:Group,groups:List<Group>,close:()->Unit,move:(Int)->Unit){
    val opt=tv.options
    val pos=groups.indexOfFirst{it.key==g.key}
    Panel(g.title,close){
        for(delta in listOf(-1,1))if(pos>=0 && pos+delta in groups.indices && maxOf(pos,pos+delta)<1500)
            Line(if(delta<0)"Move category up" else "Move category down",""){
                tv.change(opt.copy(categoryOrder=groups.take(maxOf(pos+1,pos+delta+1,opt.categoryOrder.size)).map{it.key}.move(g.key,delta)))
                move(pos+delta);close()
            }
        Line("Category order",listOf("Playlist","Name","Channel count")[opt.groupSort]){
            tv.change(opt.copy(groupSort=(opt.groupSort+1)%3,categoryOrder=emptyList()))
        }
        Line("Keep sidebar open",if(opt.pinned)"On" else "Off"){tv.change(opt.copy(pinned=!opt.pinned))}
        Line("Refresh guide"){tv.refreshGuide();close()}
        Line("Close","",action=close)
    }
}
@Composable
private fun ProgramInfo(c:Channel,s:Show?,close:()->Unit,options:()->Unit,watch:()->Unit){
    Panel(s?.title ?: c.main.name,close){
        Logo(c,Modifier.size(88.dp,50.dp))
        Label(c.main.name+"    "+s?.category.orEmpty(),14,ice)
        if(s!=null){
            Label(SimpleDateFormat("EEE d MMM",Locale.US).format(Date(s.start))+"   "+time(s.start)+" – "+time(s.end),14,dim)
            if(s.episode.isNotBlank())Text(s.episode,color=Color.White,fontSize=15.sp)
        }else Label("No listings",14,dim)
        Line("Watch live","▶",action=watch)
        Line("Channel options",action=options)
        c.shows.firstOrNull{it.start>=(s?.end?:System.currentTimeMillis())}?.let{Label("Next   "+time(it.start)+"   "+it.title,14,dim)}
    }
}
@Composable
private fun FindChannel(all:Group,close:()->Unit,choose:(Group,Channel)->Unit){
    var search by remember{mutableStateOf("")}
    val result by produceState(emptyList<Channel>(),all,search){
        val q=search.trim()
        value=withContext(Dispatchers.Default){all.rows.asSequence().filter{it.main.name.contains(q,true)||it.main.number.startsWith(q)}.take(30).toList()}
    }
    Panel("Find a channel",close){
        Field("Name or number",search){search=it.take(80)}
        result.forEach{c->Line(c.main.name,c.main.number){choose(all,c)}}
        Line("Close","",action=close)
    }
}
