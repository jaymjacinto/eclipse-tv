package com.nuvio.tv.live

import com.nuvio.tv.eclipseGlass
import androidx.compose.foundation.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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

internal val night = Color(0xFF17171A)
internal val dim = Color(0xFFC5C5CB)
internal val tile = Color(0xFF26262A)
private fun Modifier.liveSetting(focus:Boolean,active:Boolean=false):Modifier {
    val shape=RoundedCornerShape(9.dp)
    return eclipseGlass(shape, ice, focus, active, opacity=.68f)
}

@Composable
internal fun Line(label: String, value: String = "›", modifier: Modifier = Modifier, action: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().height(42.dp).onFocusChanged { focused = it.isFocused }
        .liveSetting(focused)
        .clickable(onClick = action).padding(horizontal=15.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label,color=Color.White,fontWeight=FontWeight.SemiBold,fontSize=15.sp,
            modifier=Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
        Text(value,color=if(focused) Color.White else ice,fontSize=14.sp,maxLines=1,modifier=Modifier.widthIn(max=200.dp))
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
            .eclipseGlass(RoundedCornerShape(20.dp),opacity=.97f)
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
private fun Editor(original: Source, close: () -> Unit, remove: (() -> Unit)? = null, save: (Source) -> Unit) {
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
            if (remove != null) EclipseChoice("Remove",Modifier.weight(1f),action=remove)
            EclipseChoice("Cancel",Modifier.weight(1f),action=close)
        }
    }
}

@Composable
private fun Pair(tv: LiveStore, close: () -> Unit) {
    val batch = remember(tv) { PhoneBatch(tv.sources) }
    val pending by batch.pending.collectAsState()
    var editing by remember(batch) { mutableStateOf<Source?>(null) }
    var saving by remember(batch) { mutableStateOf(false) }
    var discard by remember(batch) { mutableStateOf(false) }
    var error by remember(batch) { mutableStateOf("") }
    DisposableEffect(batch) { onDispose { batch.stopReceiving() } }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var message by remember { mutableStateOf("Preparing connection…") }
    LaunchedEffect(batch) {
        var server: Pairing? = null
        try {
            bitmap = withContext(Dispatchers.IO) {
                val ip = checkNotNull(DeviceIpAddress.get(context))
                require(java.net.InetAddress.getByName(ip).isSiteLocalAddress)
                val host = Pairing(ip,android.os.Build.MODEL,batch)
                server = host
                host.start(8000,false)
                QrCodeGenerator.generate(host.url).asImageBitmap()
            }
            message = "Scan once on trusted Wi-Fi. Send multiple sources within five minutes. Local HTTP is unencrypted."
            delay(300000)
            batch.stopReceiving()
            bitmap = null
            message = "Session expired. Save pending sources or reopen for a new code."
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { message = "Couldn’t start phone setup. Use the remote or check Wi-Fi." }
        finally { withContext(NonCancellable+Dispatchers.IO) { server?.stop() } }
    }
    val draft = editing
    val reviewed = pending
    fun leave() {
        if (saving) return
        if (batch.pending.value.isEmpty()) close() else discard = true
    }
    if (discard) {
        Panel("Discard pending sources?", { discard = false }) {
            Line("Keep reviewing", "") { discard = false }
            Line("Discard and close", "", action = close)
        }
    } else if (draft != null) {
        Editor(draft, { editing = null }, remove = {
            batch.revise(draft, null)
            editing = null
        }) { changed ->
            error = if (batch.revise(draft, changed)) "" else "Duplicate source. The previous details were kept."
            editing = null
        }
    } else if (reviewed.isEmpty()) {
        Panel("Connect by phone",::leave) {
            bitmap?.let { Image(it,"Scan to add sources",Modifier.size(215.dp).align(Alignment.CenterHorizontally)) }
            Text(message,color=dim,fontSize=14.sp)
            Line("Close","",action=::leave)
        }
    } else {
        Panel("Review sources",::leave) {
            Text(if (bitmap == null) message else "Keep sending from your phone. Select a source to edit or remove it before saving.",
                color=dim,fontSize=14.sp)
            if (error.isNotEmpty()) Text(error,color=ice,fontSize=14.sp)
            reviewed.forEach { source ->
                key(source) {
                    Line(source.label, if (source.onlyGuide) "EPG" else if (source.xtream) "Xtream" else "M3U") {
                        if (!saving) editing = source
                    }
                }
            }
            Line(if(saving) "Saving…" else "Save all (${reviewed.size})","✓") {
                if (!saving) {
                    if (!batch.beginSave(reviewed)) error = "The list changed. Review it before saving."
                    else {
                        saving = true
                        val next = tv.sources + reviewed
                        val job = tv.replace(next)
                        scope.launch {
                            job?.join()
                            if (job != null && tv.sources == next) {
                                batch.stopReceiving()
                                close()
                            } else {
                                batch.retry()
                                saving = false
                                error = if (tv.busy) "TV is busy. Try Save all again." else "Unable to save. Review your sources and retry."
                            }
                        }
                    }
                }
            }
            Line("Cancel","",action=::leave)
        }
    }
}

@Composable
internal fun Heading(name: String) {
    Text(name.uppercase(),color=ice,fontWeight=FontWeight.SemiBold,fontSize=12.sp,letterSpacing=1.3.sp,
        modifier=Modifier.padding(top=8.dp))
}
@Composable
internal fun LiveSwitch(title:String, checked:Boolean, change:(Boolean)->Unit) {
    var focused by remember { mutableStateOf(false) }
    val fg=Color.White
    val accent=ice
    Row(Modifier.fillMaxWidth().height(40.dp).onFocusChanged{focused=it.isFocused}
        .liveSetting(focused)
        .toggleable(value=checked,role=Role.Switch,onValueChange=change)
        .padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
        Text(title,Modifier.weight(1f),color=fg,fontSize=15.sp,fontWeight=FontWeight.SemiBold,
            maxLines=1,overflow=TextOverflow.Ellipsis)
        Text(if(checked)"On" else "Off",color=if(checked)accent else fg.copy(.75f),fontSize=13.sp)
        Spacer(Modifier.width(7.dp))
        Box(Modifier.width(33.dp).height(19.dp)
            .background(if(checked)accent else fg.copy(.28f),RoundedCornerShape(50)).padding(3.dp),
            contentAlignment=if(checked)Alignment.CenterEnd else Alignment.CenterStart){
            Box(Modifier.size(13.dp).background(if(checked)night else Color.White,RoundedCornerShape(50)))
        }
    }
}

@Composable
internal fun ChoiceLine(title:String,values:List<String>,selected:Int,help:String="",onChoice:(Int)->Unit) {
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
internal fun LiveSettings(adding: (() -> Unit)? = null) {
    val scope = rememberCoroutineScope()
    val tv = LocalLive.current
    val opt = tv.options
    val style = LocalStyle.current
    var dialog by remember { mutableStateOf(if (adding == null) "" else "add") }
    var item by remember { mutableIntStateOf(-1) }
    var draft by remember { mutableStateOf(Source("","")) }
    LaunchedEffect(tv) { tv.ensure(false) }
    DisposableEffect(dialog,tv) {
        tv.editingSource=dialog in setOf("source","edit","remove","pair")
        onDispose { tv.editingSource=false }
    }
    fun dismiss() { dialog=""; adding?.invoke() }
    fun edit(src: Source) { draft=src; dialog="edit" }
    var page by remember(tv){mutableIntStateOf(0)}
    val sections=listOf("Sources","Guide & display","Sports","Channels","Groups","Playback","Updates","Eclipse Sync")
    var expanded by rememberSaveable(tv) { mutableStateOf(false) }
    val tabs=remember { List(sections.size) { FocusRequester() } }
    val details=remember { FocusRequester() }
    fun enterDetails() { runCatching { details.requestFocus() } }
    if (adding == null) Column(Modifier.fillMaxSize().eclipseGlass(RoundedCornerShape(18.dp),opacity=.62f).padding(14.dp)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("Live TV",fontWeight=FontWeight.Bold,color=Color.White,fontSize=24.sp)
            Spacer(Modifier.width(16.dp))
            Text(if (!tv.enabled) "Hidden for this profile. Your playlists are saved."
                else tv.status.ifBlank { if(tv.hasChannels)"Channel sources connected" else "Add a playlist or a TV add-on." },color=dim,fontSize=13.sp,
                maxLines=2,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(14.dp)){
            Column(Modifier.width(194.dp).fillMaxHeight().focusGroup(),verticalArrangement=Arrangement.spacedBy(4.dp)){
                LiveSwitch("Show Live TV",tv.enabled){tv.toggle()}
                LiveSwitch("Show Sports",tv.sportsVisible,tv::showSports)
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(dim.copy(.22f)))
                Spacer(Modifier.height(7.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.spacedBy(4.dp)){
                    sections.forEachIndexed { i,title ->
                        val active=page==i
                        var focused by remember { mutableStateOf(false) }
                        Row(Modifier.fillMaxWidth().height(36.dp)
                            .focusRequester(tabs[i]).onFocusChanged {
                                focused=it.isFocused
                                if(it.isFocused)page=i
                            }.onPreviewKeyEvent {
                                if(it.key==Key.DirectionRight && it.type==KeyEventType.KeyDown){
                                    enterDetails()
                                    true
                                } else false
                            }.liveSetting(focused,active)
                            .clickable { page=i;enterDetails() }.padding(horizontal=10.dp),
                            verticalAlignment=Alignment.CenterVertically){
                            val fg=when {focused -> Color.White;active -> ice;else -> dim}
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
                        val guides=tv.sources.count { it.onlyGuide }
                        val failures=tv.sources.count { it.onlyGuide && tv.guideInfo(it)?.issue!=null }
                        Heading("Playlists")
                        @Composable fun sourceRow(i:Int,source:Source) {
                            SourceSummary(source,tv.guideInfo(source)){
                                if(!tv.busy){item=i;dialog="source"}
                            }
                        }
                        tv.sources.forEachIndexed { i,source -> if(!source.onlyGuide) key(i){ sourceRow(i,source) } }
                        Line("Add a source",if(tv.ready && !tv.busy)"＋" else "Loading…"){
                            if(tv.ready && !tv.busy){item=-1;dialog="add"}
                        }
                        Heading("Live TV add-ons")
                        LiveSwitch("Use installed TV add-ons",opt.addonChannels) { tv.change(opt.copy(addonChannels=it)) }
                        if(opt.addonChannels) {
                            Text(when {
                                !tv.enabled -> "Turn on Live TV to load channels."
                                tv.addonLoading -> "Loading TV catalogs…"
                                else -> tv.addonSummary.ifBlank { "Checking installed add-ons…" }
                            },color=dim,fontSize=13.sp,maxLines=3)
                            if(tv.enabled && tv.nativeCoverage.isNotEmpty()) {
                                Text(tv.nativeCoverage,color=dim,fontSize=13.sp,maxLines=2)
                                if(tv.nativeCheck.isNotEmpty()) Text(tv.nativeCheck,color=dim,fontSize=13.sp,maxLines=3)
                            }
                            if(tv.enabled && tv.addonCount>0 && tv.addonGuideCoverage.isNotEmpty())
                                Text("All guides · "+tv.addonGuideCoverage+if(tv.addonGuideLoading)" · Updating…" else "",
                                    color=dim,fontSize=13.sp,maxLines=4)
                            if(tv.enabled && tv.addonGuideSummary.isNotEmpty())
                                Text(tv.addonGuideSummary,color=dim,fontSize=13.sp,maxLines=2)
                            ChoiceLine("Public guide",publicModes,tv.publicGuideMode,
                                "EPGShare01 fills gaps in add-on listings. Automatic uses up to two regions based on channel labels and your TV region. Choose one region or turn downloads off on this TV.") {
                                tv.choosePublicGuide(it)
                            }
                            if(tv.enabled && tv.publicGuideMode!=publicModes.lastIndex && tv.addonCount>0)
                                Text("EPGShare01 · "+tv.publicGuideCount+" extra channels on now"+
                                    tv.publicGuideStatus.takeIf { it.isNotBlank() }?.let { "\n"+it }.orEmpty(),
                                    color=dim,fontSize=13.sp,maxLines=4)
                            if(tv.enabled) Line("Refresh add-ons",if(tv.addonLoading)"Loading…" else "›") {
                                if(!tv.addonLoading)tv.addonRefresh++
                            }
                        }
                        Heading("Program guide")
                        val badge=when {
                            failures>0 -> "$guides  ·  $failures failed"
                            tv.guideBusy -> "$guides  ·  Updating"
                            else -> guides.toString()
                        }
                        Line("XMLTV guides",if(guides==0)"Add  ＋" else badge+if(expanded)"   ▴" else "   ▾") {
                            if(guides>0)expanded=!expanded
                            else if(tv.ready && !tv.busy){item=-1;edit(Source("","",onlyGuide=true))}
                        }
                        if(expanded && guides>0){
                            tv.sources.forEachIndexed { i,source -> if(source.onlyGuide)key(i){sourceRow(i,source)} }
                            Line("Add XMLTV guide","＋"){
                                if(tv.ready && !tv.busy){item=-1;edit(Source("","",onlyGuide=true))}
                            }
                        }
                        if(tv.enabled && tv.sources.isNotEmpty()){
                            Line("Refresh channels & guide",if(tv.busy || tv.guideBusy)"Updating…" else "Refresh"){
                                if(!tv.busy && !tv.guideBusy)tv.refresh()
                            }
                            Line("Guide artwork coverage","View  ›"){dialog="coverage"}
                        }
                    }
                    1->{
                        Heading("Guide & display")
                        Line("Program artwork",opt.artwork.summary + "  ›"){dialog="posters"}
                        Line("Row density",listOf("Compact","Standard","Comfortable")[opt.density]+"  ›"){ dialog="density" }
                        ChoiceLine("Text size",listOf("Small","Medium","Large"),opt.textSize){tv.change(opt.copy(textSize=it))}
                        ChoiceLine("Background",listOf("Charcoal","Match accent"),if(opt.profileTint)1 else 0){tv.change(opt.copy(profileTint=it==1))}
                        LiveSwitch("Hide unlisted channels",opt.hideNoListings){tv.change(opt.copy(hideNoListings=it))}
                        LiveSwitch("Program information",opt.details){tv.change(opt.copy(details=it))}
                        Heading("Channel list")
                        ChoiceLine("Channel logos",listOf("Off","Small","Medium","Large"),if(opt.logos)opt.logoSize+1 else 0){
                            tv.change(opt.copy(logos=it!=0,logoSize=(it-1).coerceAtLeast(0)))
                        }
                        LiveSwitch("Channel numbers",opt.numbers){tv.change(opt.copy(numbers=it))}
                        LiveSwitch("Pin category sidebar",opt.pinned){tv.change(opt.copy(pinned=it))}
                    }
                    2->com.nuvio.tv.livetv.sports.EclipseSportsOptions()
                    3->ChannelSettings(tv)
                    4->GroupSettings(tv){tv.ensure(true);dialog="groups"}
                    5->PlaybackLines(tv)
                    6->{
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
                        Line("Open Eclipse Sync","›"){dialog="sync"}
                        Text(if(style.account==null)"Sign in to sync your sources." else
                            tv.sourceMessage.ifBlank { "Checking sources…" },color=ice,fontSize=15.sp)
                        Text("Manage playlists, guide settings, Sports and appearance in one place.",color=dim,fontSize=14.sp)
                    }
                    }
                }
            }
        }
    }
    if(dialog in setOf("source","remove") && item !in tv.sources.indices) {
        LaunchedEffect(item) { dismiss() }
        return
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
        "pair" -> key(tv) { Pair(tv, ::dismiss) }
        "edit" -> Editor(draft,::dismiss) { source ->
            tv.replace(if (item<0) tv.sources+source else tv.sources.toMutableList().apply { set(item,source) })
            dismiss()
        }
        "source" -> Panel(tv.sources[item].label,::dismiss) {
            val source=tv.sources[item]
            val info=tv.guideInfo(source)
            if(info!=null){
                Text(guideDetails(info),color=dim,fontSize=14.sp)
                if(tv.enabled) Line("Refresh this guide",if(tv.guideBusy)"Updating…" else "Refresh"){
                    if(!tv.guideBusy && !tv.busy){tv.refreshGuide(source);dismiss()}
                }
            }
            Line("Edit source") { edit(tv.sources[item]) }
            Line(if(style.account==null)"Remove from this TV" else "Remove for all profiles") { dialog="remove" }
        }
        "remove" -> Panel("Remove ${tv.sources[item].label}?",::dismiss) {
            if(style.account!=null) Text("This removes the source for all profiles on this account and any linked TVs.",color=dim,fontSize=14.sp)
            Line("Keep source","",action=::dismiss)
            Line("Remove","") { tv.replace(tv.sources.filterIndexed { i,_ -> i!=item }); dismiss() }
        }
        "sync" -> EclipseSyncDialog { dialog="" }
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
