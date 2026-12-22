package com.nuvio.tv.live

import androidx.compose.foundation.*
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
                LaunchedEffect(Unit) { withFrameNanos { }; (initial ?: first).requestFocus() }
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
private fun Boolean.label() = if (this) "On" else "Off"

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
    fun next(i: Int) = (i+1)%3
    var page by remember(tv){mutableIntStateOf(0)}
    val sections=listOf("Sources","Guide & display","Channels & groups","Playback","Updates","Eclipse Sync")
    Column(Modifier.fillMaxSize().background(night,RoundedCornerShape(12.dp)).padding(14.dp)){
        Text("Live TV",fontWeight=FontWeight.Bold,color=Color.White,fontSize=26.sp)
        Text(if (!tv.enabled) "Hidden for this profile. Your playlists and favorites are kept."
            else tv.status.ifBlank { "Add your provider’s playlist. No channels are included." },color=dim,fontSize=13.sp,maxLines=2)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement=Arrangement.spacedBy(15.dp)){
            Column(Modifier.width(193.dp).verticalScroll(rememberScrollState()).focusGroup(),verticalArrangement=Arrangement.spacedBy(5.dp)){
                sections.forEachIndexed{i,title->Line(title,if(i==page)"●" else ""){page=i}}
                Line("Show Live TV",tv.enabled.label()){tv.toggle()}
            }
            key(page){
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).focusGroup(),verticalArrangement=Arrangement.spacedBy(5.dp)){
                    Heading(sections[page])
                    when(page){
                    0->{
        if (tv.ready && !tv.busy) {
            Line("Add a source","＋") { item=-1; dialog="add" }
        }
        tv.sources.forEachIndexed { i,source ->
            Line(source.label,when { source.onlyGuide -> "XMLTV  ›"; source.xtream -> "Xtream  ›"; else -> "M3U  ›" }) {
                if (!tv.busy) { item=i; dialog="source" }
            }
        }
        if (tv.enabled && tv.sources.isNotEmpty()) Line("Refresh channels & guide",if(tv.busy) "Updating…" else "Refresh") { tv.refresh() }
                    }
                    1->{
                        Line("Row density",listOf("Compact","Standard","Comfortable")[opt.density]){tv.change(opt.copy(density=next(opt.density)))}
                        Line("Guide text",listOf("Small","Medium","Large")[opt.textSize]){tv.change(opt.copy(textSize=next(opt.textSize)))}
                        Line("Channel logos",if(opt.logos)listOf("Small","Medium","Large")[opt.logoSize] else "Off"){
                            tv.change(if(!opt.logos)opt.copy(logos=true,logoSize=0)else if(opt.logoSize==2)opt.copy(logos=false)else opt.copy(logoSize=opt.logoSize+1))
                        }
                        Line("Channel numbers",opt.numbers.label()){tv.change(opt.copy(numbers=!opt.numbers))}
                        Line("Category sidebar",if(opt.pinned)"Pinned" else "Auto"){tv.change(opt.copy(pinned=!opt.pinned))}
                        Line("Program information",opt.details.label()){tv.change(opt.copy(details=!opt.details))}
                        Heading("Preview")
                        Row(Modifier.fillMaxWidth().height(listOf(33,42,52)[opt.density].dp),verticalAlignment=Alignment.CenterVertically){
                            if(opt.numbers)Text("12   ",color=dim,fontSize=13.sp)
                            if(opt.logos)Text("◉   ",color=ice,fontSize=(14+opt.logoSize*3).sp)
                            Text("Discovery   ",color=Color.White,fontSize=(13+opt.textSize).sp)
                            Text("Northern Lights",modifier=Modifier.weight(1f).background(ice,RoundedCornerShape(5.dp)).padding(6.dp),color=ink,fontSize=(13+opt.textSize).sp)
                        }
                    }
                    2->{
                        Line("Channel order",if(opt.order.isNotEmpty())"Custom" else listOf("Playlist","Name","Number")[opt.sort]){
                            tv.change(opt.copy(sort=if(opt.order.isEmpty())next(opt.sort) else 0,order=emptyList()))
                        }
                        Line("Category order",if(opt.categoryOrder.isNotEmpty())"Custom" else listOf("Playlist","Name","Channel count")[opt.groupSort]){
                            tv.change(opt.copy(groupSort=if(opt.categoryOrder.isEmpty())next(opt.groupSort) else 0,categoryOrder=emptyList()))
                        }
                        Line("Open last group",opt.rememberGroup.label()){tv.change(opt.copy(rememberGroup=!opt.rememberGroup))}
                        Line("Group duplicate streams",opt.merge.label()){tv.change(opt.copy(merge=!opt.merge))}
                        if(opt.hidden.isNotEmpty())Line("Show hidden channels",opt.hidden.size.toString()){tv.change(opt.copy(hidden=emptySet()))}
                    }
                    3->PlaybackLines(tv)
                    4->{
                        Line("Automatic updates",opt.auto.label()){tv.change(opt.copy(auto=!opt.auto))}
                        Line("Guide refresh",listOf("Hourly","Every 4 hours","Every 12 hours")[opt.refresh]){tv.change(opt.copy(refresh=next(opt.refresh)))}
                        if(tv.enabled)Line("Refresh guide",if(tv.guideBusy)"Updating…" else "Now"){tv.refreshGuide()}
                    }
                    else->{
        Text(note.ifEmpty { if(style.account==null) "Sign in to sync Live TV preferences." else
            "Sync favorites, groups, guide and playback choices. Set up sources separately on each TV." },color=dim,fontSize=13.sp)
        if (style.account!=null) {
            for (name in listOf("Upload Live TV preferences","Restore Live TV preferences")) {
                Line(name) { if (!syncing && !tv.busy) dialog=name }
            }
        }
    
                    }
                    }
                }
            }
        }
    }
    when (dialog) {
        "" -> Unit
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
internal fun PlaybackLines(tv:LiveStore){
    val opt=tv.options
    Line("Live preview",opt.preview.label()){tv.change(opt.copy(preview=!opt.preview))}
    Line("Overlay duration",listOf("2.5 seconds","4.5 seconds","7.5 seconds")[opt.duration]){tv.change(opt.copy(duration=(opt.duration+1)%3))}
    Line("On opening Live TV",listOf("Last selection","Play last channel","First channel")[opt.startup]){tv.change(opt.copy(startup=(opt.startup+1)%3))}
    Line("Xtream stream format",listOf("Auto","MPEG-TS","HLS")[opt.format]){if(!tv.busy)tv.change(opt.copy(format=(opt.format+1)%3))}
    Line("Reconnect & try backups",opt.retry.label()){tv.change(opt.copy(retry=!opt.retry))}
}
