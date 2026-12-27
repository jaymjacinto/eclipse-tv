package com.nuvio.tv.live

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.tv.material3.Text
import com.nuvio.tv.livetv.model.ChannelNameEditor
import com.nuvio.tv.livetv.ui.LiveDialog
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import kotlinx.coroutines.*

internal fun guideDetails(info:LiveStore.GuideInfo):String {
    val count=info.count?.let { NumberFormat.getIntegerInstance().format(it)+" programs matched" }
    val time=info.stamp?.let { DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(it)) }
    return listOfNotNull(if(info.updating)"Updating…" else info.issue,count,
        time?.let { "Updated $it" }).joinToString("  ·  ").ifEmpty { "Waiting for listings" }
}

@Composable internal fun SourceSummary(src:Source,info:LiveStore.GuideInfo?,open:()->Unit) {
    var focused by remember { mutableStateOf(false) }
    val fg=if(focused)night else Color.White
    Row(Modifier.fillMaxWidth().heightIn(min=51.dp).onFocusChanged { focused=it.isFocused }
        .background(if(focused)ice else tile,RoundedCornerShape(9.dp)).clickable(onClick=open)
        .padding(horizontal=14.dp,vertical=7.dp),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)) {
            Text(src.label,color=fg,fontWeight=FontWeight.SemiBold,fontSize=16.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
            val details=remember(info){info?.let(::guideDetails)}
            if(details!=null)Text(details,color=when{
                focused -> night
                info?.issue!=null -> Color(0xffffba94)
                else -> dim
            },fontSize=12.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
        }
        Text(when {src.onlyGuide -> "›";src.xtream -> "Xtream  ›";else -> "M3U  ›"},color=if(focused)night else ice,fontSize=14.sp)
    }
}

@Composable internal fun ChannelSettings(tv:LiveStore) {
    val opt=tv.options
    val dir=opt.directory
    var sheet by remember { mutableStateOf("") }
    fun save(next:DirectoryOptions)=tv.change(opt.copy(directory=next))
    Heading("Channel names")
    LiveSwitch("Auto-clean channel names",dir.cleanChannels){save(dir.copy(cleanChannels=it))}
    Line("Extra cleanup words",if(dir.terms.isEmpty())"Set words  ›" else "${dir.terms.size} words  ›"){sheet="Words"}
    LiveSwitch("Also clean group names",dir.cleanGroups){save(dir.copy(cleanGroups=it))}
    LiveSwitch("Clean On Demand group names",dir.cleanVod){save(dir.copy(cleanVod=it))}
    Heading("Visibility")
    LiveSwitch("Hide stray episodes",dir.hideStrays){save(dir.copy(hideStrays=it))}
    Line("Hidden channels","${opt.hidden.size}  ›"){sheet="Hidden channels"}
    Line("Hidden groups","${opt.hiddenGroups.size}  ›"){sheet="Hidden groups"}
    Line("My groups","${opt.custom.size}  ›"){sheet="My groups"}
    Heading("Manage changes")
    Line("Clear or reset…"){sheet="Manage changes"}
    Text("Hold OK on a guide row to rename, renumber, copy or move a channel.",color=dim,fontSize=13.sp)
    fun close(){sheet=""}
    when(sheet){
        "" -> Unit
        "Words" -> Panel("Name cleanup",::close){
            var words by remember { mutableStateOf(dir.words) }
            val valid=remember(words){words.length<=512 && words.count { it==',' }<48}
            Text("Auto-clean removes region tags, quality and frame rates. Add extra words separated by commas. Custom names stay as entered.",fontSize=14.sp,color=dim)
            Field("Words",words){words=it}
            Line("Add common words","＋"){words=ChannelNameEditor.terms(words+","+ChannelNameEditor.COMMON).joinToString(", ")}
            Line("Clear words",""){words=""}
            if(valid){
                Text("US: ESPN HD   →   "+dir.copy(words=words).channel("US: ESPN HD"),color=dim,fontSize=14.sp)
                Line("Save","✓"){save(dir.copy(words=words));close()}
            }else Text("Use up to 48 terms and 512 characters.",color=ice,fontSize=14.sp)
            Line("Cancel","",action=::close)
        }
        "Hidden channels","Hidden groups","My groups" -> ManageList(tv,sheet,::close)
        else -> ResetChanges(tv,::close)
    }
}

@Composable private fun ManageList(tv:LiveStore,title:String,close:()->Unit){
    val opt=tv.options
    val custom=title=="My groups"
    val groups=title=="Hidden groups"
    val rows=tv.lineup
    val entries by produceState<List<Pair<String,String>>?>(null,title,opt,rows){
        value=withContext(Dispatchers.Default){
            when {
                custom -> opt.custom.map { (name,keys) -> name to ((opt.groupNames["custom:"+name] ?: name)+"  ·  "+keys.size) }
                groups -> opt.hiddenGroups.map { it to (playlistPart(it).let { n->if(n.isEmpty())"" else "$n · " }+opt.groupLabel(it)) }
                else -> {
                    val names=rows.filter { it.key in opt.hidden }.associate { it.key to (opt.channelNames[it.key] ?: opt.directory.channel(it.main.name)) }
                    opt.hidden.map { it to (names[it] ?: "Unavailable channel · "+it.take(6)) }
                }
            }
        }
    }
    var remove by remember { mutableStateOf<String?>(null) }
    val first=remember { FocusRequester() }
    LiveDialog(close,width=490.dp){
        Text(title,color=Color.White,fontWeight=FontWeight.Bold,fontSize=21.sp)
        Spacer(Modifier.height(10.dp))
        Line("Done","",Modifier.focusRequester(first),close)
        LaunchedEffect(Unit){withFrameNanos{};runCatching{first.requestFocus()}}
        val list=entries
        if(list.isNullOrEmpty())Text(if(list==null)"Checking…" else "No items here.",color=dim,fontSize=14.sp)
        else LazyColumn(Modifier.heightIn(max=305.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            if(!custom)item{Line("Show all",list.size.toString()){
                tv.change(if(groups)opt.copy(hiddenGroups=emptySet()) else opt.copy(hidden=emptySet()));close()
            }}
            items(list,key={it.first}){(id,label)->
                Line(label,if(custom)"Delete…" else "Show"){
                    when {
                        custom->remove=id
                        groups->tv.change(opt.copy(hiddenGroups=opt.hiddenGroups-id))
                        else->tv.change(opt.copy(hidden=opt.hidden-id))
                    }
                }
            }
        }
    }
    remove?.let { id ->
        Panel("Delete group?",{remove=null}){
            Text(opt.groupNames["custom:"+id] ?: id,color=dim,fontSize=15.sp)
            Line("Cancel",""){remove=null}
            Line("Delete group",""){
                val key="custom:"+id
                tv.change(opt.copy(custom=opt.custom-id,groupNames=opt.groupNames-key,categoryOrder=opt.categoryOrder-key))
                remove=null
            }
        }
    }
}

@Composable private fun ResetChanges(tv:LiveStore,close:()->Unit){
    val opt=tv.options
    val dir=opt.directory
    var chosen by remember { mutableStateOf("") }
    val actions=linkedMapOf<String,()->Unit>(
        "Clear favorites" to {tv.change(opt.copy(favorites=emptyList()))},
        "Clear Most Watched" to {tv.clearMostWatched()},
        "Clear recently watched" to {tv.clearRecent()},
        "Reset channel names & numbers" to {tv.change(opt.copy(channelNames=emptyMap(),channelNumbers=emptyMap()))},
        "Reset group names & order" to {tv.change(opt.copy(groupNames=emptyMap(),categoryOrder=emptyList(),groupSort=0))},
        "Reset channel order" to {tv.change(opt.copy(order=emptyList(),sort=0,directory=dir.copy(order=emptyMap(),watchOrder=false,watchFavorites=false)))},
        "Remove copied channels" to {tv.change(opt.copy(directory=dir.copy(copies=emptyMap())))},
        "Reset EPG assignments" to {tv.change(opt.copy(matches=emptyMap()))}
    )
    Panel(if(chosen.isEmpty())"Manage changes" else "Confirm change",close){
        if(chosen.isEmpty())actions.keys.forEach { name -> Line(name,"›"){chosen=name} }
        else {
            Text("$chosen for this profile? This cannot be undone.",color=Color.White,fontSize=15.sp)
            Line("Cancel",""){chosen=""}
            Line("Confirm",""){actions.getValue(chosen)();close()}
        }
    }
}

@Composable internal fun GroupSettings(tv:LiveStore,manage:()->Unit){
    val opt=tv.options
    val dir=opt.directory
    fun save(next:DirectoryOptions)=tv.change(opt.copy(directory=next))
    Heading("Sidebar")
    Line("Manage provider groups","Edit  ›", action=manage)
    LiveSwitch("Show Favorites",dir.favorites){save(dir.copy(favorites=it))}
    LiveSwitch("Show Recently watched",dir.recent){save(dir.copy(recent=it))}
    LiveSwitch("Show Most Watched",dir.mostWatched){save(dir.copy(mostWatched=it))}
    LiveSwitch("Show All channels",dir.all){save(dir.copy(all=it))}
    LiveSwitch("Group by playlist",dir.byPlaylist){save(dir.copy(byPlaylist=it))}
    LiveSwitch("Show channel counts",dir.counts){save(dir.copy(counts=it))}
    LiveSwitch("Show group icons",dir.icons){save(dir.copy(icons=it))}
    LiveSwitch("Remember last group",opt.rememberGroup){tv.change(opt.copy(rememberGroup=it))}
    val custom=opt.categoryOrder.isNotEmpty()
    ChoiceLine("Group order",listOf("Playlist","Name","Channel count","Custom"),if(custom)3 else opt.groupSort,
        "Custom opens the group editor. Saved moves take priority in custom order."){
        if(it==3)manage() else tv.change(opt.copy(groupSort=it,categoryOrder=emptyList()))
    }
    Heading("Channels in a group")
    LiveSwitch("Group duplicate channels",opt.merge){tv.change(opt.copy(merge=it))}
    if(opt.merge)ChoiceLine("Channel checks",listOf("Off","Only when idle","While watching"),dir.checks,
        "Check alternate streams for the highlighted station. While watching can use a second provider connection. Use Off for single-stream plans."){save(dir.copy(checks=it))}
    val moved=opt.order.isNotEmpty() || dir.order.isNotEmpty()
    val orders = listOf("Playlist","Name","Number","Most Watched")
    ChoiceLine("Channel order", if (moved) orders + "Custom" else orders,
        if (dir.watchOrder) 3 else if (moved) 4 else opt.sort,
        "Most Watched ranks channels by visits, including Favorites. " +
            if (moved) "Custom restores your moves. Playlist, Name and Number clear them." else "Unwatched channels stay at the end.") {
        when (it) {
            3 -> save(dir.copy(watchOrder=true))
            4 -> save(dir.copy(watchOrder=false))
            else -> tv.change(opt.copy(sort=it, order=emptyList(), directory=dir.copy(order=emptyMap(), watchOrder=false)))
        }
    }
    if (!dir.watchOrder) LiveSwitch("Favorites by Most Watched",dir.watchFavorites){save(dir.copy(watchFavorites=it))}
    LiveSwitch("Number from 1 in each group",dir.sequential){save(dir.copy(sequential=it))}
}
