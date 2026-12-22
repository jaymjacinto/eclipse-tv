package com.nuvio.tv.live

import androidx.compose.foundation.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.nuvio.tv.*
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.server.DeviceIpAddress
import kotlinx.coroutines.*

internal val night = Color(0xFF07111D)
internal val dim = Color(0xFFB5C4D5)
internal val tile = Color(0xFF19293D)

@Composable
internal fun Line(label: String, value: String = "›", modifier: Modifier = Modifier, action: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().height(42.dp).onFocusChanged { focused = it.isFocused }
        .background(if (focused) ice else tile.copy(.92f),RoundedCornerShape(9.dp))
        .clickable(onClick = action).padding(horizontal=15.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label,color=if (focused) night else Color.White,fontWeight=FontWeight.SemiBold,fontSize=15.sp,
            modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
        Text(value,color=if (focused) night else ice,fontSize=14.sp,maxLines=1,modifier=Modifier.widthIn(max=200.dp))
    }
}

@Composable
internal fun Panel(title: String, close: () -> Unit, initial: FocusRequester? = null, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        val first = remember { FocusRequester() }
        val opened=remember{android.os.SystemClock.uptimeMillis()}
        Box(Modifier.fillMaxWidth().padding(horizontal=22.dp),contentAlignment=if(initial==null)Alignment.CenterEnd else Alignment.Center){
        Column(Modifier.width(if(initial==null)368.dp else 488.dp).heightIn(max=480.dp)
            .onPreviewKeyEvent{it.nativeKeyEvent.downTime<opened && it.key in listOf(Key.DirectionCenter,Key.Enter,Key.ButtonA,Key.NumPadEnter)}
            .background(night,RoundedCornerShape(20.dp)).border(1.dp,tile,RoundedCornerShape(20.dp))
            .padding(20.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(title,fontSize=23.sp,fontWeight=FontWeight.Bold,color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis)
            key(title) {
                Column(Modifier.weight(1f,false).verticalScroll(rememberScrollState()).focusRequester(first).focusGroup(),
                    verticalArrangement=Arrangement.spacedBy(7.dp),content=content)
                LaunchedEffect(initial) {
                    repeat(4) {
                        withFrameNanos { }
                        if(runCatching { (initial ?: first).requestFocus() }.getOrDefault(false))return@LaunchedEffect
                    }
                }
            }
        }}
    }
}

@Composable
internal fun Field(label: String, value: String, secret: Boolean = false, update: (String) -> Unit) {
    var active by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(42.dp).background(tile,RoundedCornerShape(8.dp))
        .border(1.dp,if(active) ice else Color.Transparent,RoundedCornerShape(8.dp))
        .padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(label,color=if (active) ice else dim,modifier=Modifier.width(132.dp),fontSize=13.sp)
        BasicTextField(value,{ if(it.length <= 4096) update(it) },Modifier.weight(1f).onFocusChanged { active = it.isFocused },
            textStyle=TextStyle(color=Color.White,fontSize=14.sp),singleLine=true,cursorBrush=SolidColor(ice),
            visualTransformation=if (secret) PasswordVisualTransformation() else VisualTransformation.None)
    }
}

@Composable
private fun Editor(original: Source, close: () -> Unit, save: (Source) -> Unit) {
    var src by remember(original) { mutableStateOf(original) }
    var error by remember { mutableStateOf(false) }
    val saveFocus=remember { FocusRequester() }
    val xtream = original.xtream
    Panel(if (xtream) "Xtream Codes" else if (src.onlyGuide) "XMLTV guide" else "M3U playlist",close,saveFocus.takeIf { original.address.isNotBlank() }) {
        Field("Name · optional",src.label) { src = src.copy(label=it.take(48)) }
        Field(if (xtream) "Server URL" else "URL",src.address,original.address.isNotBlank()) { src = src.copy(address=it.trim()) }
        if (xtream) {
            Field("Username",src.user.trim()) { src = src.copy(user=it) }
            Field("Password",src.password,true) { src = src.copy(password=it) }
        }
        Field("User agent",src.agent) { src=src.copy(agent=it.take(256)) }
        if (!src.onlyGuide) Field("XMLTV · optional",src.epg,original.epg.isNotBlank()) { src = src.copy(epg=it.trim()) }
        Text(if (error) "Check the address, sign-in fields and user agent." else
            "Use a full URL including https:// or http://. Choose HTTPS when available.",fontSize=13.sp,color=if(error) ice else dim)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            EclipseChoice("Save",Modifier.weight(1f).focusRequester(saveFocus),true) {
                val clean = src.cleaned()
                if (clean.valid() && (!xtream || clean.user.isNotEmpty())) save(clean) else error=true
            }
            EclipseChoice("Cancel",Modifier.weight(1f),action=close)
        }
    }
}

@Composable
private fun Pair(close: () -> Unit, proposed: (Source) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var message by remember { mutableStateOf("Preparing connection…") }
    LaunchedEffect(Unit) {
        var server: Pairing? = null
        try {
            bitmap = withContext(Dispatchers.IO) {
                val ip = checkNotNull(DeviceIpAddress.get(context))
                require(java.net.InetAddress.getByName(ip).isSiteLocalAddress)
                val host = Pairing(ip,android.os.Build.MODEL) { scope.launch { proposed(it) } }
                server = host
                host.start(8000,false)
                QrCodeGenerator.generate(host.url).asImageBitmap()
            }
            message = "Scan on the same trusted Wi-Fi. This local HTTP form is unencrypted. Confirm the source here on the TV."
            delay(300000)
            bitmap = null
            message = "Expired. Reopen to generate a new code."
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { message = "Couldn’t start phone setup. Use the remote or check Wi-Fi." }
        finally { withContext(NonCancellable+Dispatchers.IO) { server?.stop() } }
    }
    Panel("Connect by phone",close) {
        bitmap?.let { Image(it,"Scan to add a source",Modifier.size(215.dp).align(Alignment.CenterHorizontally)) }
        Text(message,color=dim,fontSize=14.sp)
        Line("Close","",action=close)
    }
}

@Composable
private fun Heading(name: String) {
    Text(name.uppercase(),color=ice,fontWeight=FontWeight.SemiBold,fontSize=12.sp,letterSpacing=1.3.sp,
        modifier=Modifier.padding(top=8.dp))
}
@Composable
private fun LiveSwitch(title:String, checked:Boolean, change:(Boolean)->Unit) {
    var focused by remember { mutableStateOf(false) }
    val fg=if(focused)night else Color.White
    val accent=if(focused)night else ice
    Row(Modifier.fillMaxWidth().height(40.dp).onFocusChanged{focused=it.isFocused}
        .background(if(focused)ice else tile,RoundedCornerShape(9.dp))
        .toggleable(value=checked,role=Role.Switch,onValueChange=change)
        .padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(title,Modifier.weight(1f),color=fg,fontSize=15.sp,fontWeight=FontWeight.SemiBold,
            maxLines=1,overflow=TextOverflow.Ellipsis)
        Text(if(checked)"On" else "Off",color=if(checked)accent else fg.copy(.75f),fontSize=13.sp)
        Spacer(Modifier.width(7.dp))
        Box(Modifier.width(33.dp).height(19.dp)
            .background(if(checked)accent else fg.copy(.28f),RoundedCornerShape(50)).padding(3.dp),
            contentAlignment=if(checked)Alignment.CenterEnd else Alignment.CenterStart){
            Box(Modifier.size(13.dp).background(if(checked && !focused)night else Color.White,RoundedCornerShape(50)))
        }
    }
}

@Composable
private fun ChoiceLine(title:String,values:List<String>,selected:Int,help:String="",onChoice:(Int)->Unit) {
    var open by remember { mutableStateOf(false) }
    Line(title,values[selected]+"  ›"){open=true}
    if(open) {
        val selectedFocus=remember { FocusRequester() }
        Panel(title,{open=false},selectedFocus) {
            if(help.isNotBlank())Text(help,color=dim,fontSize=14.sp)
            values.forEachIndexed { i,value ->
                Line(value,if(i==selected)"✓" else "",if(i==selected) Modifier.focusRequester(selectedFocus) else Modifier){
                    if(i!=selected)onChoice(i)
                    open=false
                }
            }
        }
    }
}

@Composable
private fun DensityPanel(opt:Choices, save:(Int)->Unit, close:()->Unit){
    val selectedFocus=remember { FocusRequester() }
    var preview by remember { mutableIntStateOf(opt.density) }
    Panel("Row density",close,selectedFocus){
        Text("Move to preview. Press OK to apply.",color=dim,fontSize=14.sp)
        listOf("Compact","Standard","Comfortable").forEachIndexed { i,name ->
            val focus=if(i==opt.density)Modifier.focusRequester(selectedFocus) else Modifier
            Line(name,(if(i==opt.density)"✓   " else "")+"About "+guideSlots(i)+" rows",
                focus.onFocusChanged { if(it.isFocused)preview=i }){
                save(i)
                close()
            }
        }
        Heading("Guide preview")
        for(i in 0..1) {
            Row(Modifier.fillMaxWidth().height(listOf(38,48,61)[preview].dp)
                .background(tile,RoundedCornerShape(7.dp)),verticalAlignment=Alignment.CenterVertically) {
                if(opt.numbers)Text((12+i).toString(),Modifier.padding(start=8.dp),color=dim,fontSize=13.sp)
                if(opt.logos)Text("◉",Modifier.padding(start=6.dp),color=ice,fontSize=(14+opt.logoSize*3).sp)
                Text(if(i==0)"Discovery" else "Travel",Modifier.weight(.42f).padding(horizontal=6.dp),
                    maxLines=1,color=Color.White,fontSize=(14+opt.textSize).sp)
                Box(Modifier.weight(.58f).fillMaxHeight().background(if(i==0)ice else tile.copy(alpha=.9f),RoundedCornerShape(6.dp))
                    .padding(horizontal=8.dp),contentAlignment=Alignment.CenterStart) {
                    Text(if(i==0)"Northern Lights" else "Island Hopping",color=if(i==0)night else Color.White,
                        maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=(14+opt.textSize).sp)
                }
            }
        }
    }
}

@Composable
internal fun LiveSettings() {
    val tv = LocalLive.current
    val opt = tv.options
    val style = LocalStyle.current
    val cloud = LocalEclipseCloud.current
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf("") }
    var item by remember { mutableIntStateOf(-1) }
    var draft by remember { mutableStateOf(Source("","")) }
    var note by remember { mutableStateOf("") }
    var syncing by remember { mutableStateOf(false) }
    LaunchedEffect(tv) { tv.ensure(false) }
    fun dismiss() { dialog="" }
    fun edit(src: Source) { draft=src; dialog="edit" }
    var page by remember(tv){mutableIntStateOf(0)}
    val sections=listOf("Sources","Guide & display","Channels & groups","Playback","Updates","Eclipse Sync")
    val tabs=remember { List(sections.size) { FocusRequester() } }
    val details=remember { FocusRequester() }
    fun enterDetails() { runCatching { details.requestFocus() } }
    Column(Modifier.fillMaxSize().background(night,RoundedCornerShape(14.dp)).padding(14.dp)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("Live TV",fontWeight=FontWeight.Bold,color=Color.White,fontSize=24.sp)
            Spacer(Modifier.width(16.dp))
            Text(if (!tv.enabled) "Hidden for this profile. Your playlists are saved."
                else tv.status.ifBlank { "Add a playlist to start watching." },color=dim,fontSize=13.sp,
                maxLines=2,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(14.dp)){
            Column(Modifier.width(194.dp).fillMaxHeight().focusGroup()){
                LiveSwitch("Show Live TV",tv.enabled){tv.toggle()}
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(dim.copy(.22f)))
                Spacer(Modifier.height(7.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.spacedBy(4.dp)){
                    sections.forEachIndexed { i,title ->
                        val active=page==i
                        var focused by remember { mutableStateOf(false) }
                        Row(Modifier.fillMaxWidth().height(39.dp)
                            .focusRequester(tabs[i]).onFocusChanged {
                                focused=it.isFocused
                                if(it.isFocused)page=i
                            }.onPreviewKeyEvent {
                                if(it.key==Key.DirectionRight && it.type==KeyEventType.KeyDown){
                                    enterDetails()
                                    true
                                } else false
                            }.background(when { focused -> ice; active -> ice.copy(.17f); else -> Color.Transparent },RoundedCornerShape(9.dp))
                            .clickable { page=i;enterDetails() }.padding(horizontal=10.dp),
                            verticalAlignment=Alignment.CenterVertically){
                            val fg=when {focused -> night;active -> ice;else -> dim}
                            Text(title,color=fg,fontSize=15.sp,fontWeight=FontWeight.SemiBold,
                                maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
                            if(active)Text("›",color=fg,fontWeight=FontWeight.Bold,fontSize=19.sp)
                        }
                    }
                }
            }
            key(page){
                Column(Modifier.weight(1f).fillMaxHeight().focusRequester(details)
                    .onPreviewKeyEvent {
                        if(it.key==Key.DirectionLeft && it.type==KeyEventType.KeyDown){
                            runCatching {tabs[page].requestFocus()}
                            true
                        } else false
                    }.focusGroup().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(5.dp)){
                    when(page){
                    0->{
                        Heading("Playlists & guides")
                        if(tv.sources.isNotEmpty())Line("Guide artwork coverage","View  ›"){dialog="coverage"}
                        Line("Add a source",if(tv.ready && !tv.busy)"＋" else "Loading…"){
                            if(tv.ready && !tv.busy){item=-1;dialog="add"}
                        }
                        tv.sources.forEachIndexed { i,source ->
                            Line(source.label,when { source.onlyGuide -> "XMLTV  ›"; source.xtream -> "Xtream  ›"; else -> "M3U  ›" }) {
                                if (!tv.busy) { item=i; dialog="source" }
                            }
                        }
                        if (tv.enabled && tv.sources.isNotEmpty()) Line("Refresh channels & guide",if(tv.busy) "Updating…" else "Refresh") { tv.refresh() }
                        Text("Add an M3U playlist, Xtream Codes account or XMLTV guide. Select a source to edit it.",color=dim,fontSize=13.sp)
                    }
                    1->{
                        Heading("Guide & display")
                        Line("Program artwork",opt.artwork.summary + "  ›"){dialog="posters"}
                        Line("Row density",listOf("Compact","Standard","Comfortable")[opt.density]+"  ›"){ dialog="density" }
                        ChoiceLine("Text size",listOf("Small","Medium","Large"),opt.textSize){tv.change(opt.copy(textSize=it))}
                        ChoiceLine("Background",listOf("Profile accent","Charcoal"),if(opt.profileTint)0 else 1){tv.change(opt.copy(profileTint=it==0))}
                        LiveSwitch("Hide unlisted channels",opt.hideNoListings){tv.change(opt.copy(hideNoListings=it))}
                        LiveSwitch("Program information",opt.details){tv.change(opt.copy(details=it))}
                        Heading("Channel list")
                        ChoiceLine("Channel logos",listOf("Off","Small","Medium","Large"),if(opt.logos)opt.logoSize+1 else 0){
                            tv.change(opt.copy(logos=it!=0,logoSize=(it-1).coerceAtLeast(0)))
                        }
                        LiveSwitch("Channel numbers",opt.numbers){tv.change(opt.copy(numbers=it))}
                        LiveSwitch("Pin category sidebar",opt.pinned){tv.change(opt.copy(pinned=it))}
                    }
                    2->{
                        Heading("Organize channels")
                        Line("Manage provider groups","Edit  ›"){tv.ensure(true);dialog="groups"}
                        val channelSort=listOf("Playlist","Name","Number")
                        val groupSort=listOf("Playlist","Name","Channel count")
                        val custom=opt.order.isNotEmpty()
                        val customGroups=opt.categoryOrder.isNotEmpty()
                        ChoiceLine("Channel order",if(custom)channelSort+"Custom" else channelSort,if(custom)3 else opt.sort,
                            if(custom)"Choosing another order replaces your custom order." else ""){
                            if(it<3)tv.change(opt.copy(sort=it,order=emptyList()))
                        }
                        ChoiceLine("Group order",if(customGroups)groupSort+"Custom" else groupSort,if(customGroups)3 else opt.groupSort,
                            if(customGroups)"Choosing another order replaces your custom order." else ""){
                            if(it<3)tv.change(opt.copy(groupSort=it,categoryOrder=emptyList()))
                        }
                        LiveSwitch("Remember last group",opt.rememberGroup){tv.change(opt.copy(rememberGroup=it))}
                        LiveSwitch("Merge duplicate channels",opt.merge){tv.change(opt.copy(merge=it))}
                        if(opt.hiddenGroups.isNotEmpty() || opt.hidden.isNotEmpty())Heading("Restore hidden items")
                        if(opt.hiddenGroups.isNotEmpty())Line("Show all hidden groups",opt.hiddenGroups.size.toString()){tv.change(opt.copy(hiddenGroups=emptySet()))}
                        if(opt.hidden.isNotEmpty())Line("Show all hidden channels",opt.hidden.size.toString()){tv.change(opt.copy(hidden=emptySet()))}
                    }
                    3->PlaybackLines(tv)
                    4->{
                        Heading("Guide updates")
                        LiveSwitch("Automatic updates",opt.auto){tv.change(opt.copy(auto=it))}
                        if(opt.auto)ChoiceLine("Refresh guide",listOf("Hourly","Every 4 hours","Every 12 hours"),opt.refresh){
                            tv.change(opt.copy(refresh=it))
                        }
                        if(tv.enabled){
                            Line("Refresh guide now",if(tv.guideBusy)"Updating…" else "Refresh"){if(!tv.guideBusy)tv.refreshGuide()}
                            Line("Refresh channels & guide",if(tv.busy)"Updating…" else "Refresh"){if(!tv.busy)tv.refresh()}
                        } else Text("Turn on Show Live TV to refresh your guide.",color=dim,fontSize=13.sp)
                    }
                    else->{
                        Heading("Eclipse Sync")
                        Text(note.ifEmpty { if(style.account==null) "Sign in under Accounts to back up Live TV settings." else
                            "Sync favorites, groups, guide and playback settings for this profile. Add playlists separately on each TV." },color=dim,fontSize=14.sp)
                        if (style.account!=null) {
                            Line("Back up to cloud",if(syncing)"Working…" else "›") { if (!syncing && !tv.busy) dialog="Upload Live TV preferences" }
                            Line("Restore from cloud",if(syncing)"Working…" else "›") { if (!syncing && !tv.busy) dialog="Restore Live TV preferences" }
                        }
                    }
                    }
                }
            }
        }
    }
    when (dialog) {
        "" -> Unit
        "groups" -> ProviderManager(tv, null, ::dismiss)
        "density" -> DensityPanel(opt,{tv.change(opt.copy(density=it))},::dismiss)
        "coverage" -> Panel("Guide artwork coverage",::dismiss) {
            val reports by produceState<List<LiveStore.SourceArt>?>(null,tv,tv.guideRevision,tv.guideBusy) {
                value=tv.artworkReport()
            }
            Text("Direct picture links in each guide. Reused and external posters are excluded.",color=dim,fontSize=13.sp)
            if(tv.enabled)Line("Refresh guide now",if(tv.guideBusy)"Updating…" else "Refresh") {
                if(!tv.guideBusy)tv.refreshGuide()
            }
            val rows=reports
            if(rows==null || rows.isEmpty())Text(if(rows==null)"Checking guides…" else "No XMLTV source found.",color=dim,fontSize=14.sp)
            rows?.forEach { source->
                var focus by remember { mutableStateOf(false) }
                Column(Modifier.fillMaxWidth().onFocusChanged{focus=it.isFocused}
                    .background(if(focus) ice else tile.copy(.92f),RoundedCornerShape(9.dp))
                    .focusable().padding(horizontal=13.dp,vertical=9.dp)) {
                    val color=if(focus)night else Color.White
                    Text(source.label,color=color,fontWeight=FontWeight.Bold,fontSize=15.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    val c=source.counts
                    if(source.failed)Text(if(c==null)"Refresh failed" else "Refresh failed · saved listings",color=color,fontSize=13.sp)
                    if(c==null && !source.failed)Text("Waiting for guide data",color=color,fontSize=13.sp)
                    if(c!=null) {
                        val percent=if(c.current==0)"" else "  ("+(c.currentArt*100/c.current)+"%)"
                        Text("On now   "+c.currentArt+" / "+c.current+percent,color=color,fontSize=14.sp)
                        Text("Saved listings   "+c.withArt+" / "+c.listings,color=color,fontSize=13.sp)
                    }
                }
            }
            EclipseChoice("Done",Modifier.fillMaxWidth(),action=::dismiss)
        }
        "posters" -> Panel("Program artwork",::dismiss) {
            var status by remember {mutableStateOf("Clear")}
            Text("Guide images come first. External lookups share titles or IDs, including nearby shows if preloading is on. TMDB uses your configured connection.",
                color=dim,fontSize=13.sp)
            LiveSwitch("Use EPG artwork",opt.guideArt){tv.change(opt.copy(guideArt=it))}
            LiveSwitch("Cinemeta fallback",opt.cinemetaArt){tv.change(opt.copy(cinemetaArt=it))}
            LiveSwitch("TVmaze fallback",opt.mazeArt){tv.change(opt.copy(mazeArt=it))}
            LiveSwitch("TMDB fallback",opt.tmdbArt){tv.change(opt.copy(tmdbArt=it))}
            LiveSwitch("Preload nearby posters",opt.preloadArt){tv.change(opt.copy(preloadArt=it))}
            LiveSwitch("Cache downloaded posters",opt.cacheArt){tv.change(opt.copy(cacheArt=it))}
            Line("Guide artwork coverage","View  ›"){dialog="coverage"}
            Line("Clear saved posters",status) {
                if(status!="Clearing…"){
                    status="Clearing…"
                    scope.launch {
                        tv.posterHealth.clear()
                        status=if(runCatching { tv.posters.clear() }.getOrDefault(false))"Cleared ✓" else "Retry"
                    }
                }
            }
            val uri=androidx.compose.ui.platform.LocalUriHandler.current
            Line("TVmaze • CC BY-SA","tvmaze.com") {
                runCatching { uri.openUri("https://www.tvmaze.com/api") }
            }
        }
        "add" -> Panel("Add a source",::dismiss) {
            Line("Scan QR code","Use phone") { dialog="pair" }
            Line("M3U playlist") { edit(Source("","")) }
            Line("Xtream Codes") { edit(Source("",""," ")) }
            Line("XMLTV guide only") { edit(Source("","",onlyGuide=true)) }
        }
        "pair" -> Pair(::dismiss,::edit)
        "edit" -> Editor(draft,::dismiss) { source ->
            tv.replace(if (item<0) tv.sources+source else tv.sources.toMutableList().apply { set(item,source) })
            dismiss()
        }
        "source" -> Panel(tv.sources[item].label,::dismiss) {
            Line("Edit source") { edit(tv.sources[item]) }
            Line("Remove from this TV") { dialog="remove" }
        }
        "remove" -> Panel("Remove ${tv.sources[item].label}?",::dismiss) {
            Line("Keep source","",action=::dismiss)
            Line("Remove","") { tv.replace(tv.sources.filterIndexed { i,_ -> i!=item }); dismiss() }
        }
        else -> {
            val upload = dialog.startsWith("Upload")
            Panel(dialog,::dismiss) {
                Text(if(upload) "Replace the cloud copy for this profile?" else "Replace this profile’s Live TV choices on this TV?",
                    fontSize=15.sp,color=dim)
                Line("Cancel","",action=::dismiss)
                Line("Confirm","") {
                    dismiss()
                    scope.launch {
                        syncing=true
                        note="Checking cloud copy…"
                        try {
                            val result=cloud.livePreferences(style,opt.takeIf { upload })
                            if (!upload) { check(tv.options==opt); tv.change(result) }
                            note=if (upload) "Cloud copy verified." else "Preferences restored."
                        } catch (e: CancellationException) { throw e }
                        catch (_: NoSuchElementException) { note="No Live TV backup yet." }
                        catch (_: Exception) { note="Couldn’t verify sync. Check your account and try again." }
                        finally { syncing=false }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaybackLines(tv:LiveStore){
    val opt=tv.options
    Heading("When Live TV opens")
    ChoiceLine("Start on",listOf("Last selection","Play last channel","First channel"),opt.startup){
        tv.change(opt.copy(startup=it))
    }
    LiveSwitch("Live video preview",opt.preview){tv.change(opt.copy(preview=it))}
    Heading("Player")
    ChoiceLine("Hide controls after",listOf("3 seconds","4 seconds","8 seconds"),opt.duration){tv.change(opt.copy(duration=it))}
    LiveSwitch("Reconnect & try backups",opt.retry){tv.change(opt.copy(retry=it))}
    ChoiceLine("Xtream format",listOf("Auto","MPEG-TS","HLS"),opt.format,
        "Auto works for most providers. Changing formats refreshes your playlist."){
        if(!tv.busy)tv.change(opt.copy(format=it))
    }
}
