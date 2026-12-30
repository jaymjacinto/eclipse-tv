package com.nuvio.tv.live

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.livetv.ui.*
import kotlinx.coroutines.launch

@Composable
internal fun ProviderManager(tv:LiveStore, start:String?, close:()->Unit) {
    var original by remember { mutableStateOf<List<String>?>(null) }
    val ready=tv.opening==null && tv.lineup.isNotEmpty()
    LaunchedEffect(tv.directory,ready) {
        if(ready && original==null) {
            val opt=tv.options
            val all=tv.directory.map { it.key }.filter { it.startsWith("list:") } + opt.hiddenGroups.filterNot(::hiddenShortcut)
            val ranks=opt.categoryOrder.withIndex().associate { it.value to it.index }
            original=all.distinct().sortedBy { ranks[it] ?: Int.MAX_VALUE }
        }
    }
    LiveDialog(close,width=756.dp) {
        LiveText("Arrange groups",size=22.sp,weight=FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        val initial=original
        if(initial.isNullOrEmpty()){
            LiveText(if(tv.busy || !tv.ready) "Loading groups…" else "No provider groups available.",color=slate)
            MenuItem("Close",onClick=close)
            return@LiveDialog
        }
        var order by remember { mutableStateOf(initial) }
        var chosen by remember { mutableStateOf(emptySet<String>()) }
        var hidden by remember { mutableStateOf(tv.options.hiddenGroups) }
        var warning by remember { mutableStateOf("") }
        val first=remember { FocusRequester() }
        val position=initial.indexOf(start).coerceAtLeast(0)
        val list=rememberLazyListState(position)
        val scope=rememberCoroutineScope()
        fun move(destination:Int){
            if(chosen.isEmpty()) {warning="Select groups with OK first";return}
            order=moveProviders(order,chosen,destination)
            val index=order.indexOfFirst { it in chosen }
            if(index>=0) scope.launch { list.scrollToItem((index-1).coerceAtLeast(0)) }
        }
        LiveText(warning.ifBlank { "${chosen.size} selected   ·   OK to select   ·   Right for actions   ·   Back to cancel" },color=slate,size=14.sp)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().heightIn(max=374.dp),horizontalArrangement=Arrangement.spacedBy(18.dp)){
            LazyColumn(Modifier.weight(1f).focusGroup(),state=list,verticalArrangement=Arrangement.spacedBy(4.dp)){
                itemsIndexed(order,key={_,id->id}){i,id->
                    val name=playlistPart(id).let { if(it.isEmpty()) "" else "$it · " }+tv.options.groupLabel(id)
                    LiveFocusRow(modifier=Modifier.fillMaxWidth().then(if(i==position)Modifier.focusRequester(first) else Modifier),
                        selected=id in chosen,onClick={chosen=if(id in chosen) chosen-id else chosen+id;warning=""}){f->
                        Row(Modifier.fillMaxWidth()){
                            LiveText(if(id in chosen)"✓" else "○",Modifier.width(26.dp),mint)
                            LiveText(name,Modifier.weight(1f),size=15.sp,marquee=f)
                            if(id in hidden) LiveText("Hidden",Modifier.padding(start=6.dp),slate,13.sp)
                        }
                    }
                }
            }
            Column(Modifier.width(218.dp).verticalScroll(rememberScrollState()).focusGroup(),verticalArrangement=Arrangement.spacedBy(3.dp)){
                MenuItem("Save changes") {
                    val opt=tv.options
                    val next=opt.copy(hiddenGroups=hidden,categoryOrder=if(order==initial)opt.categoryOrder else
                        (opt.categoryOrder.filter { it.startsWith("custom:") } + order))
                    if(next.valid()){
                        if(tv.lastGroup in hidden) tv.lastGroup="all"
                        tv.change(next); close()
                    }else warning="Too many groups to save. Reduce the selection."
                }
                MenuItem("Hide selected"){ hidden=hidden+chosen;chosen=emptySet() }
                MenuItem("Show selected"){ hidden=hidden-chosen;chosen=emptySet() }
                MenuItem("Move to top"){move(0)}
                MenuItem("Move up"){move(order.indexOfFirst { it in chosen }-1)}
                MenuItem("Move down"){move(order.indexOfLast { it in chosen }-chosen.size+2)}
                MenuItem("Move to bottom"){move(order.size)}
                MenuItem(if(chosen.isEmpty())"Select all" else "Clear selection"){chosen=if(chosen.isEmpty()) order.toSet() else emptySet()}
                MenuItem("Cancel",onClick=close)
            }
        }
        LaunchedEffect(Unit){ withFrameNanos{};runCatching { first.requestFocus() } }
    }
}
