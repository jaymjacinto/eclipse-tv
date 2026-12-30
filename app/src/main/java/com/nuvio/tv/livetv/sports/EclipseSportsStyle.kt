package com.nuvio.tv.livetv.sports

import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.LocalStyle
import com.nuvio.tv.live.*
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.ui.theme.NuvioTheme

@Composable
internal fun Modifier.sportsPulse(focused:Boolean):Modifier {
    val amount=androidx.compose.animation.core.animateFloatAsState(
        if(focused)1f else 0f, androidx.compose.animation.core.tween(com.nuvio.tv.ui.screens.home.Look.duration(110)),label="Sports focus")
    return graphicsLayer {
        scaleX=1f+.012f*amount.value
        scaleY=scaleX
    }
}

@Composable
internal fun SportsTab(title:String, active:Boolean=false, modifier:Modifier=Modifier, action:()->Unit) {
    var focus by remember { mutableStateOf(false) }
    val tint=NuvioTheme.colors.Secondary
    val shape=RoundedCornerShape(8.dp)
    val dark=if(tint.luminance()>.35f) Color(0xff101015) else Color.White
    Row(modifier.sportsPulse(focus).height(32.dp)
        .background(when { focus -> tint; active -> tint.copy(.16f); else -> Color.Transparent },shape)
        .border(1.dp, if(active) tint.copy(.6f) else Color.Transparent,shape).clip(shape)
        .onFocusChanged {focus=it.isFocused}.clickable(onClick=action).padding(horizontal=11.dp),
        verticalAlignment=Alignment.CenterVertically) {
        LiveText(title,color=if(focus) dark else if(active)tint else Color(0xffededf2),
            weight=if(focus||active)FontWeight.Bold else FontWeight.Medium,size=14.sp)
    }
}

@Composable
internal fun rememberSportsValue(key:String, default:String=""):String {
    val disk=LocalStyle.current.prefs
    var value by remember(disk,key) { mutableStateOf(disk.getString(key,default) ?: default) }
    DisposableEffect(disk,key) {
        val observer=SharedPreferences.OnSharedPreferenceChangeListener { p,k ->
            if(k==key)value=p.getString(key,default) ?: default
        }
        disk.registerOnSharedPreferenceChangeListener(observer)
        onDispose { disk.unregisterOnSharedPreferenceChangeListener(observer) }
    }
    return value
}

@Composable
internal fun EclipseSportsOptions() {
    val style=LocalStyle.current
    val disk=style.prefs
    val tv=LocalLive.current
    val raw=rememberSportsValue("hub_config")
    val settings=remember(raw){ SportsSettings.fromJson(raw) }
    fun save(change:(SportsSettings)->SportsSettings) {
        synchronized(disk) {
            val updated=change(SportsSettings.fromJson(disk.getString("hub_config",null)))
            disk.edit().putString("hub_config",updated.toJson()).apply()
        }
    }
    var section by remember {mutableIntStateOf(0)}
    val groups=listOf("Layout","Channels","Playback","Scores & alerts")
    val tabs=remember { groups.map { FocusRequester() } }
    // Moving along the row opens each page. Coming from another row returns to the open page's tab.
    Row(Modifier.fillMaxWidth().background(SportsLook.Card, SportsLook.Shape).padding(8.dp)
        .focusProperties { onEnter={ tabs[section].requestFocus() } }.focusGroup(),
        horizontalArrangement=Arrangement.spacedBy(3.dp)) {
        groups.forEachIndexed { page,label ->
            SportsTab(label,section==page,Modifier.focusRequester(tabs[page])
                .onFocusChanged { if(it.isFocused) section=page }
                .onPreviewKeyEvent { e ->
                    val next=page+when(e.key) { Key.DirectionLeft -> -1;Key.DirectionRight -> 1;else -> 0 }
                    when {
                        next==page || next<0 -> false
                        else -> { if(e.type==KeyEventType.KeyDown) tabs.getOrNull(next)?.requestFocus();true }
                    }
                }) { section=page }
        }
    }
    fun updateLocal(key:String,value:String) { disk.edit().putString(key,value).apply() }
    when(section) {
        0 -> {
            val home=rememberSportsValue("hub_start","auto")
            val choices=listOf("auto","all","mine")
            ChoiceLine("Open Sports on",listOf("Automatic","Schedule","Following"),choices.indexOf(home).coerceAtLeast(0),
                "Automatic opens Following when you have favorites and Schedule otherwise.") {updateLocal("hub_start",choices[it])}
            val regions=listOf("" to "Use TV region")+SportsCatalog.regions
            ChoiceLine("Featured leagues",regions.map{it.second},regions.indexOfFirst{it.first==settings.region}.coerceAtLeast(0)) { n->save{it.copy(region=regions[n].first)} }
            val order=rememberSportsValue("hub_order","all,mine,tables,networks")
            val keys=listOf("all","mine","tables","networks")
            val names=listOf("Schedule","Following","Standings","Networks")
            Heading("Move a tab to the front")
            order.split(',').filter{it in keys}.forEach { tab ->
                key(tab) {
                    Line(names[keys.indexOf(tab)],if(order.startsWith(tab))"First" else "Move first") {
                        updateLocal("hub_order",(listOf(tab)+(order.split(',')-tab)).joinToString(","))
                    }
                }
            }
            LiveSwitch("Sport shortcuts in Following",rememberSportsValue("hub_shortcuts","on")=="on"){updateLocal("hub_shortcuts",if(it)"on" else "off")}
        }
        1 -> {
            val choices=ChannelRegions.all
            ChoiceLine("Prefer channels from",choices.map {it.second},choices.indexOfFirst{it.first==settings.channelRegion}.coerceAtLeast(0)){ n->save{it.copy(channelRegion=choices[n].first)} }
            LiveSwitch("Only games on my channels",settings.onlyOnMyChannels){b->save{it.copy(onlyOnMyChannels=b)}}
            LiveSwitch("Best channel first",settings.bestChannelFirst){b->save{it.copy(bestChannelFirst=b)}}
            LiveSwitch("Check channels automatically",settings.autoCheckChannels){b->save{it.copy(autoCheckChannels=b)}}
            Heading("Sports-only playlists")
            LiveText("Turn on to remove a playlist from the guide and keep it in Sports.",color=Color.LightGray,size=13.sp,maxLines=2)
            val sources=tv.sources.filterNot{it.onlyGuide}
            if(sources.isEmpty())LiveText("Add a playlist in Live TV settings.",size=14.sp)
            sources.forEach { source -> LiveSwitch(source.label,tv.isSportsOnly(source)){tv.setSportsOnly(source,it)} }
        }
        2 -> {
            LiveSwitch("Auto select source",settings.autoSelectSource) { enabled ->
                save { it.copy(gameAutoplayChoice=if(enabled) SportsAutoplayMode.IMMEDIATE else SportsAutoplayMode.OFF) }
            }
            LiveText(if(settings.autoSelectSource) "Press OK to watch. Hold OK to choose a channel."
                else "Press OK on a game to choose your channel.",color=Color.LightGray,size=13.sp,maxLines=2)
            LiveSwitch("Video window",settings.videoWindow){b->save{it.copy(videoWindow=b)}}
            if(settings.autoSelectSource) LiveSwitch("Check streams before playing",settings.gameAutoplay==SportsAutoplayMode.CHECK) { check ->
                save { it.copy(gameAutoplayChoice=if(check) SportsAutoplayMode.CHECK else SportsAutoplayMode.IMMEDIATE) }
            }
            if(settings.gameAutoplay==SportsAutoplayMode.CHECK)
                ChoiceLine("Channels to check",(1..5).map{it.toString()},(settings.gameAutoplayChecks-1).coerceIn(0,4)){n->save{it.copy(gameAutoplayChecks=n+1)}}
            LiveSwitch("Show highlights",settings.showHighlights){b->save{it.copy(showHighlights=b)}}
            LiveSwitch("Show condensed games",settings.showCondensed){b->save{it.copy(showCondensed=b)}}
        }
        else -> {
            LiveSwitch("Show scores",!settings.hideScores){b->save{it.copy(hideScores=!b)}}
            val delays=listOf(0,10,15,30,45,60,90,120)
            ChoiceLine("Score delay",delays.map{if(it==0)"Off" else "$it seconds"},delays.indexOf(settings.scoreDelaySeconds).coerceAtLeast(0)){n->save{it.copy(scoreDelaySeconds=delays[n])}}
            LiveSwitch("Pinned scores",settings.pinnedScores){b->save{it.copy(pinnedScores=b)}}
            LiveSwitch("Scoring alerts",settings.scoringAlerts){b->save{it.copy(scoringAlerts=b)}}
            LiveSwitch("Alerts during games",settings.goalPopups){b->save{it.copy(goalPopups=b)}}
            LiveSwitch("Remind me about my teams",settings.remindMyTeams){b->save{it.copy(remindMyTeams=b)}}
            val times=listOf(0,5,10,15,30,60)
            ChoiceLine("Remind me",times.map{if(it==0)"At kickoff" else "$it min before"},times.indexOf(settings.remindMinutes).coerceAtLeast(0)){n->save{it.copy(remindMinutes=times[n])}}
            LiveSwitch("Switch to a game when it starts",settings.autoSwitch){b->save{it.copy(autoSwitch=b)}}
        }
    }
}
