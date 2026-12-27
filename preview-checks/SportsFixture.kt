package com.nuvio.tv
import androidx.compose.runtime.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.graphics.*
import com.nuvio.tv.livetv.sports.*
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.ui.theme.NuvioTheme

internal class RemoteFixture {
    val visits = mutableListOf<String>()
    val gamesOpened = mutableListOf<String>()
    val entry = FocusRequester()
    var following by mutableStateOf(false)
    var focused: String? = null
    val focusedGames = mutableListOf<String>()
    lateinit var schedule: LazyListState
    lateinit var followingColumn: LazyListState
    val followingRows = mutableMapOf<String, LazyListState>()
    var columns by mutableIntStateOf(2)
    var target by mutableStateOf<String?>("football/nfl:SEA")
}

@Composable internal fun ArenaDemo(remote: RemoteFixture){
 val titles=linkedMapOf("all" to "Schedule","mine" to "Following","tables" to "Standings","networks" to "Networks")
 val now=remember {System.currentTimeMillis()}
 val games=remember {
 fun game(l:String,a:String,b:String,x:String,y:String,u:String,v:String,t:String,p:Float,c:Long,d:Long):SportsEvent{
 fun team(n:String,z:String,h:Boolean,color:Long)=Side(TeamInfo(l,z,n,n,z,null,color,null,null),if(h)v else u,null,false,h)
 return SportsEvent("$l:$x",l,now-3800000,true,GameState.LIVE,"$a at $b",null,t,team(a,x,false,c),team(b,y,true,d),progress=p, broadcasts=listOf("Local TV"))
 }
 listOf(game("football/nfl","Seahawks","Rams","SEA","LAR","24","17","4th · 8:29",.86f,0xff254971,0xff2363d5),
 game("basketball/nba","Spurs","Knicks","SAS","NYK","70","63","3rd · 4:12",.65f,0xff323941,0xffda6a26),
 game("hockey/nhl","Kraken","Canucks","SEA","VAN","2","1","2nd · 9:43",.5f,0xff137280,0xff094c92),
 game("football/nfl","Ravens","Bengals","BAL","CIN","7","14","2nd · 3:00",.45f,0xff613daf,0xffdf4c19),
 game("basketball/nba","Celtics","Bulls","BOS","CHI","38","31","2nd · 8:41",.33f,0xff0d8147,0xffbd2449),
 game("hockey/nhl","Kings","Sharks","LA","SJS","1","0","1st · 6:08",.23f,0xff34383e,0xff00888a))
 }
 if (remote.following) {
     FollowingDemo(remote, games, now, titles)
     return
 }
 val sections = remember {
     DaySections(emptyList(), games + List(18) { i -> games[i % games.size].copy(id = "extra-$i") },
         emptyList(), emptyList(), games.size + 18)
 }
 val visits = remote.visits
 val entry = remote.entry
 val accent=NuvioTheme.colors.Secondary
 Column(Modifier.fillMaxSize().nightField().padding(top=55.dp).padding(start=38.dp,end=38.dp,top=10.dp)){
 ArenaBar(Modifier.fillMaxWidth(),titles.keys.toList(),titles,"all",rememberLazyListState(),entry,remember{FocusRequester()},{visits.add(it)},{visits.add("live")},{visits.add("multi")},{visits.add("follow")},{visits.add("more")},false)
 Spacer(Modifier.height(SportsSpace.RowGap))
 Row(Modifier.fillMaxWidth().clip(SportsLook.Shape).background(SportsLook.Card),
     verticalAlignment=Alignment.CenterVertically) {
 LiveText("DEC",Modifier.padding(horizontal=14.dp),accent,13.sp,FontWeight.Black)
 Box(Modifier.width(1.dp).height(20.dp).background(SportsLook.Border))
 LazyRow(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(4.dp),contentPadding=PaddingValues(vertical=2.dp)){
 items(listOf("Yesterday","Today","Tomorrow","Mon 28","Tue 29","Wed 30","Thu 31","Fri 1","Sat 2")){DayTab(it,it=="Today"){}}
 }
 }
 Spacer(Modifier.height(SportsSpace.RowGap))
 Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
 LazyRow(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(7.dp),contentPadding=PaddingValues(horizontal=4.dp,vertical=2.dp)){
 items(listOf("All sports","American Football","Basketball","Hockey","Soccer","Tennis")){SportsTab(it,it=="All sports"){}}
 }
 LeaguesBar("Showing 12 leagues  ·  34 hidden"){}
 }
 GameList(
     modifier = Modifier.weight(1f), sections = sections, columns = remote.columns, day = 0,
     matches = emptyMap(), follows = SportsFollows(), settings = SportsSettings(),
     now = now, use24h = false, loading = false, hasChannels = true, playingKey = null,
     listState = rememberScheduleState().also { remote.schedule = it }, focusGame = remote.target != null, returnTo = remote.target,
     fallback = entry, onFocused = { remote.target = null }, emptyChip = CHIP_ALL,
     byDate = false, anyToday = true, onShowAll = {}, onPick = {},
     onOpen = { remote.gamesOpened.add(it.id) }, onQuickWatch = {}
 )
 LiveText("OK to choose a channel",Modifier.height(25.dp).padding(start=22.dp),color=NuvioTheme.colors.TextTertiary,size=10.sp)
 }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FollowingDemo(remote: RemoteFixture, games: List<SportsEvent>, now: Long, titles: Map<String,String>) {
    val page = remember {
        val rows = List(14) { r ->
            SportsRow("row$r", if (r == 0) "Live & Upcoming" else "Following · $r", SportsRow.Kind.WORD, events = List(14) { i ->
                games[i % games.size].copy(id = "game$r-$i")
            })
        }
        MyTeamsPage(games, rows)
    }
    val states = remote.followingRows
    val focus = remember { mutableMapOf<String, FocusRequester>() }
    val window = remember { androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow(.40f, .40f) }
    val vertical = remember { androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow(.55f, .55f) }
    Box(Modifier.fillMaxSize().nightField().padding(top=55.dp)) {
        MyTeamsRows(page = page, sport = null, follows = SportsFollows(), settings = SportsSettings(),
            matches = emptyMap(), now = now, use24h = false, playingKey = null,
            videoOn = false, videoSlot = {}, header = {
                ArenaBar(Modifier.fillMaxWidth(),titles.keys.toList(),titles,"mine",rememberLazyListState(),
                    remote.entry,remember{FocusRequester()},{},{},{},{},{},false)
                Row(Modifier.fillMaxWidth().padding(vertical=3.dp), horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    listOf("All following","American Football","Basketball","Hockey").forEachIndexed { i, title ->
                        SportsTab(title, i==0) {}
                    }
                }
            },
            columnState = rememberLazyListState(cacheWindow = vertical).also { remote.followingColumn = it },
            rowState = { key, index -> states.getOrPut(key) { LazyListState(window, index) } },
            requesterFor = { key -> focus.getOrPut(key) { FocusRequester() } },
            lastFocus = null, onFocusKey = {
                remote.focused = it
                if (it != "hero") remote.focusedGames.add(it)
            }, autoFocus = true,
            returning = false, onReturned = {}, onOpen = { remote.gamesOpened.add(it.id) },
            onQuickWatch = {}, onPick = {})
    }
}
