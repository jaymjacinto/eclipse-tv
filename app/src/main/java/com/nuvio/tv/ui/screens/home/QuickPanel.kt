package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.Icon
import com.nuvio.tv.ui.screens.settings.PlaybackSettingsViewModel
import com.nuvio.tv.data.local.PlayerSettings
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.nuvio.tv.Lagoon
import com.nuvio.tv.LocalViewerId

private enum class PanelPage { QUICK, SIZES, CUSTOMIZE }

@Composable
internal fun QuickPanel(allSettings: () -> Unit, close: () -> Unit) {
    var page by remember(LocalViewerId.current) { mutableStateOf(PanelPage.QUICK) }
    var target by remember { mutableIntStateOf(4) }
    val eclipseStyle = com.nuvio.tv.LocalStyle.current
    DisposableEffect(Unit) {
        EclipseBrowse.quick = true
        onDispose {
            EclipseBrowse.lastInput = android.os.SystemClock.elapsedRealtime()
            EclipseBrowse.quick = false
        }
    }
    when (page) {
        PanelPage.SIZES -> CinemaSettings { page = PanelPage.QUICK }
        PanelPage.CUSTOMIZE -> EclipseCustomize { page = PanelPage.QUICK }
        PanelPage.QUICK -> Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
            val requesters = remember { List(6) { FocusRequester() } }
            val model:PlaybackSettingsViewModel = hiltViewModel()
            val player by model.playerSettings.collectAsState(initial = PlayerSettings())
            val scope = rememberCoroutineScope()
            val code=player.subtitleStyle.preferredLanguage
            val lang=java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.getDefault()).ifBlank {code}
            val prefs=eclipseStyle.prefs
            val plan = rememberHomeSizes()
            val size = remember(prefs, plan) { plan.common(CinemaHome.choices(prefs, plan.art)) }
            fun accent(step:Int) {
                val choices=com.nuvio.tv.accents
                prefs.edit().putInt("accent",quickStep(choices.indexOf(Lagoon),step,choices.size)).apply()
            }
            fun resize(step:Int) {
                // Read the latest values even if two D-pad events arrive within one frame.
                val current = CinemaHome.load(prefs)
                val base = current.rows.sizeFor(RESUME, RESUME)
                val next = CinemaSize.entries[quickStep(base.ordinal, step, CinemaSize.entries.size)]
                CinemaHome.save(prefs, current.all(next))
            }
            var languages by remember { mutableStateOf(false) }
            val shape = RoundedCornerShape(topStart=25.dp, bottomStart=25.dp)
            Box(Modifier.fillMaxSize(),contentAlignment=Alignment.CenterEnd) {
                Column(Modifier.fillMaxHeight().fillMaxWidth(.38f)
                    .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(androidx.compose.ui.graphics.lerp(Color(0xFF202023), Lagoon, .075f), Color(0xFF18181B))),shape)
                    .border(1.dp, Color.White.copy(.18f),shape)
                    .padding(horizontal = 23.dp, vertical = 18.dp)) {
                    Text("Quick settings", fontSize = 32.sp, color = Color.White, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(14.dp))
                    QuickHeading("Display")
                    QuickLine(requesters[0],"Accent color","",0,::accent){accent(1)}
                    QuickLine(requesters[1],"Card size", size?.label ?: "Custom",1,::resize){
                        target=1;page=PanelPage.SIZES
                    }
                    QuickLine(requesters[5], if (com.nuvio.tv.FrameCheck.active) "Stop frame check" else "Frame check",
                        if (com.nuvio.tv.FrameCheck.active) "" else "30 sec", 5) {
                        com.nuvio.tv.FrameCheck.active = !com.nuvio.tv.FrameCheck.active
                        close()
                    }
                    Spacer(Modifier.height(12.dp))
                    QuickHeading("Playback")
                    QuickLine(requesters[2],"Subtitles",lang,2){languages=true}
                    QuickLine(requesters[3],"Autoplay",if(player.streamAutoPlayNextEpisodeEnabled)"On" else "Off",3){
                        scope.launch { model.setStreamAutoPlayNextEpisodeEnabled(!player.streamAutoPlayNextEpisodeEnabled) }
                    }
                    Spacer(Modifier.weight(1f))
                    QuickLine(requesters[4],"All settings","",4,action=allSettings)
                }
            }
            if(languages) Dialog({languages=false}) {
                val initial=remember {FocusRequester()}
                val codes=remember { (listOf(code,"en","es","fr","de","it","pt","ja","ko","zh","tl","hi","ar")+
                    java.util.Locale.getISOLanguages().toList()).distinct() }
                val list=androidx.compose.foundation.lazy.rememberLazyListState()
                androidx.compose.foundation.lazy.LazyColumn(Modifier.width(320.dp).heightIn(max=395.dp)
                    .background(Color(0xFF202023), RoundedCornerShape(18.dp)).padding(16.dp),state=list,
                    verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    items(codes.size){ idx ->
                        val item=codes[idx]
                        com.nuvio.tv.EclipseChoice(java.util.Locale.forLanguageTag(item).displayLanguage.ifBlank{item},
                            Modifier.fillMaxWidth().then(if(idx==0) Modifier.focusRequester(initial) else Modifier),item==code) {
                            scope.launch {model.setSubtitlePreferredLanguage(item);languages=false}
                        }
                    }
                }
                LaunchedEffect(Unit){withFrameNanos{};initial.requestFocus()}
            }
            LaunchedEffect(Unit) { withFrameNanos { }; requesters[target].requestFocus() }
        }
    }
}

@Composable
private fun QuickLine(requester: FocusRequester, label: String, value: String, index:Int,
                      adjust: ((Int) -> Unit)? = null, action: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val ink = Color.White
    val shape = RoundedCornerShape(10.dp)
    val card = Color(0xFF26262A)
    Row(Modifier.fillMaxWidth().height(if(index==4)60.dp else 55.dp).focusRequester(requester)
        .onFocusChanged { focused = it.isFocused }
        .onPreviewKeyEvent { e ->
            val step = when(e.key){Key.DirectionLeft -> -1; Key.DirectionRight -> 1;else -> 0}
            if(step!=0 && e.type==KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount==0) adjust?.invoke(step)
            step!=0
        }.padding(vertical=2.dp)
        .background(if(focused) androidx.compose.ui.graphics.lerp(card,Lagoon,.28f) else card,shape)
        .border(1.5.dp,if(focused) Lagoon else Color.Transparent,shape)
        .clickable(onClick=action).padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
        if(index==0) Box(Modifier.size(23.dp).background(Lagoon,androidx.compose.foundation.shape.CircleShape)
            .border(1.dp,ink,androidx.compose.foundation.shape.CircleShape))
        if(index in 1..3 || index==5) Icon(when(index){5->Icons.Outlined.Speed;1->Icons.Outlined.PhotoSizeSelectLarge;2->Icons.Outlined.Subtitles;else->Icons.Outlined.SmartDisplay},
            null,Modifier.size(24.dp),tint=ink)
        if(index!=4) Spacer(Modifier.width(13.dp))
        Text(label,color=ink,fontWeight=FontWeight.SemiBold,fontSize=if(index==4)22.sp else 17.sp,modifier=Modifier.weight(1f),maxLines=1)
        if(index==3) {
            val on=value=="On"
            Box(Modifier.size(42.dp,24.dp).background(if(on)Lagoon else ink.copy(.36f),RoundedCornerShape(50)).padding(3.dp)){
                Box(Modifier.align(if(on)Alignment.CenterEnd else Alignment.CenterStart).size(18.dp)
                    .background(if(on)Color(0xFF18181B) else Color.White,androidx.compose.foundation.shape.CircleShape))
            }
        } else {
            Text(value,Modifier.widthIn(max=106.dp),fontSize=15.sp,color=ink,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Icon(if(index==4)Icons.Outlined.ArrowForward else Icons.Outlined.ChevronRight,null,tint=ink,modifier=Modifier.size(23.dp))
        }
    }
}

@Composable
private fun QuickHeading(label:String) {
    Text(label.uppercase(),color=Color.White,fontWeight=FontWeight.SemiBold,fontSize=14.sp,letterSpacing=1.5.sp)
    Spacer(Modifier.height(10.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(.31f)))
}
