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
    Heading("Order")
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
    Heading("Names")
    LiveSwitch("Clean channel names",dir.cleanChannels){save(dir.copy(cleanChannels=it))}
    LiveSwitch("Clean group names",dir.cleanGroups){save(dir.copy(cleanGroups=it))}
    LiveSwitch("Clean On Demand group names",dir.cleanVod){save(dir.copy(cleanVod=it))}
    Line("Extra cleanup words",if(dir.terms.isEmpty())"Set words  ›" else "${dir.terms.size} words  ›"){sheet="Words"}
    Heading("Duplicates & visibility")
    LiveSwitch("Group duplicate channels",opt.merge){tv.change(opt.copy(merge=it))}
    if(opt.merge)ChoiceLine("Check backup streams",listOf("Off","Only when idle","While watching"),dir.checks,
        "Check alternate streams for the highlighted station. While watching can use a second provider connection. Use Off for single-stream plans."){save(dir.copy(checks=it))}
    LiveSwitch("Hide stray episodes",dir.hideStrays){save(dir.copy(hideStrays=it))}
    Line("Hidden channels","${opt.hidden.size}  ›"){sheet="Hidden channels"}
    Heading("Start over")
    Line("Clear or reset…"){sheet="Manage changes"}
    Text("Hold OK on a channel in the guide to rename, renumber, move or hide it.",color=dim,fontSize=13.sp)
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
        "Hidden channels" -> ManageList(tv,sheet,::close)
        else -> ResetChanges(tv,::close)
    }
}

@Composable private fun ManageList(tv:LiveStore,title:String,close:()->Unit){
    val opt=tv.options
    val custom=title=="My groups"
    val rows=tv.lineup
    val entries by produceState<List<Pair<String,String>>?>(null,title,opt,rows){
        value=withContext(Dispatchers.Default){
            when {
                custom -> opt.custom.map { (name,keys) -> name to ((opt.groupNames["custom:"+name] ?: name)+"  ·  "+keys.size) }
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
                tv.change(opt.copy(hidden=emptySet()));close()
            }}
            items(list,key={it.first}){(id,label)->
                Line(label,if(custom)"Delete…" else "Show"){
                    when {
                        custom->remove=id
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
                tv.change(opt.copy(custom=opt.custom-id,groupNames=opt.groupNames-key,categoryOrder=opt.categoryOrder-key,hiddenGroups=opt.hiddenGroups-hiddenKey(key)))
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

/** Every category with a switch. The same choices as Manage visibility in the guide, saved on close. */
@Composable private fun CategoryPanel(tv:LiveStore,close:()->Unit){
    var rows by remember { mutableStateOf<List<CategoryRow>?>(null) }
    var checked by remember { mutableStateOf(false) }
    var hidden by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(tv) {
        val list=if(tv.enabled) tv.categoryRows() else null
        hidden=list.orEmpty().filterNot { it.shown }.mapTo(hashSetOf()) { it.id }
        rows=list
        checked=true
    }
    fun done() {
        rows?.let { tv.change(tv.options.withCategories(it,hidden)) }
        close()
    }
    val first=remember { FocusRequester() }
    LiveDialog(::done,width=490.dp){
        Text("Show or hide groups",color=Color.White,fontWeight=FontWeight.Bold,fontSize=21.sp)
        Spacer(Modifier.height(10.dp))
        Line("Done","✓",Modifier.focusRequester(first),::done)
        LaunchedEffect(Unit){withFrameNanos{};runCatching{first.requestFocus()}}
        Spacer(Modifier.height(4.dp))
        val list=rows
        if(list==null) Text(when {
            !tv.enabled -> "Turn on Live TV to load your groups."
            checked -> "Your channels are still loading. Try again in a moment."
            else -> "Loading groups…"
        },color=dim,fontSize=14.sp)
        else LazyColumn(Modifier.heightIn(max=305.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            item{
                val any=hidden.isNotEmpty()
                Line(if(any)"Show all" else "Hide all",""){hidden=if(any)emptySet() else list.mapTo(hashSetOf()){it.id}}
            }
            items(list,key={it.id}){row->
                val label=playlistPart(row.id).let { if(it.isEmpty())"" else "$it · " }+row.group.title
                LiveSwitch(label,row.id !in hidden){hidden=if(it)hidden-row.id else hidden+row.id}
            }
        }
    }
}

@Composable internal fun GroupSettings(tv:LiveStore,manage:()->Unit){
    val opt=tv.options
    val dir=opt.directory
    var sheet by remember { mutableStateOf("") }
    fun save(next:DirectoryOptions)=tv.change(opt.copy(directory=next))
    val off=shortcutNames.count { opt.groupHidden(it.first) }+opt.hiddenGroups.count { it!=hiddenKey("sports") }
    Heading("Groups")
    Line("Show or hide groups",if(off==0)"All shown  ›" else "$off hidden  ›"){sheet="Show"}
    Line("Arrange groups",action=manage)
    val custom=opt.categoryOrder.isNotEmpty()
    val orders=listOf("Playlist","Name","Channel count")
    ChoiceLine("Group order",if(custom)orders+"Custom" else orders,if(custom)3 else opt.groupSort,
        if(custom)"Custom is the order you arranged. Choosing another order clears it." else "Use Arrange groups to set your own order."){
        if(it<3)tv.change(opt.copy(groupSort=it,categoryOrder=emptyList()))
    }
    LiveSwitch("Group by playlist",dir.byPlaylist){save(dir.copy(byPlaylist=it))}
    Line("My groups","${opt.custom.size}  ›"){sheet="My groups"}
    Heading("Sidebar")
    LiveSwitch("Keep sidebar open",opt.pinned){tv.change(opt.copy(pinned=it))}
    LiveSwitch("Channel counts",dir.counts){save(dir.copy(counts=it))}
    LiveSwitch("Group icons",dir.icons){save(dir.copy(icons=it))}
    when(sheet){
        "Show" -> CategoryPanel(tv){sheet=""}
        "My groups" -> ManageList(tv,sheet){sheet=""}
    }
}
