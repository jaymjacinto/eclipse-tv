package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.nuvio.tv.Lagoon
import com.nuvio.tv.LocalViewerId

private enum class PanelPage { QUICK, SIZES, CUSTOMIZE }

@Composable
internal fun QuickPanel(close: () -> Unit) {
    var page by remember(LocalViewerId.current) { mutableStateOf(PanelPage.QUICK) }
    var target by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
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
            val requesters = remember { List(7) { FocusRequester() } }
            val options = remember { listOf(
                Triple("idle","Cinema Mode",listOf("Off","10 sec","20 sec","30 sec")),
                Triple("quality","Artwork",listOf("Auto","Performance","Balanced","Cinematic","OLED")),
                Triple("speed","Motion",listOf("Off","Fast","Normal")),
                Triple("shade","Backdrop",listOf("Light","Standard","Dark","Darker"))
            ) }
            Row(Modifier.fillMaxSize()) {
                Spacer(Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.width(346.dp).fillMaxHeight().background(Color(0xFC091016))
                    .verticalScroll(rememberScrollState()).padding(horizontal = 19.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("Quick settings", fontSize = 23.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text("Use ← → to adjust   ·   Back to close", color = Color(0xFFB2C3C1), fontSize = 13.sp)
                    Spacer(Modifier.height(5.dp))
                    options.forEachIndexed { i, (name,label,values) ->
                        val index = (if (name == "quality") EclipsePreferences.mode(context)
                            else Look.read(name)).coerceIn(values.indices)
                        fun adjust(step: Int) {
                            val next = quickStep(index,step,values.size)
                            if (name == "quality") EclipsePreferences.select(context,next)
                            else Look.select(eclipseStyle.prefs,name,next)
                        }
                        QuickLine(requesters[i],label,values[index],{ adjust(it) }) { adjust(1) }
                    }
                    Spacer(Modifier.height(3.dp))
                    QuickLine(requesters[4],"Home card sizes","›") { target = 4; page = PanelPage.SIZES }
                    QuickLine(requesters[5],"Customize Eclipse","›") { target = 5; page = PanelPage.CUSTOMIZE }
                    QuickLine(requesters[6],"Close","",action = close)
                }
            }
            LaunchedEffect(Unit) { withFrameNanos { }; requesters[target].requestFocus() }
        }
    }
}

@Composable
private fun QuickLine(requester: FocusRequester, label: String, value: String,
                      adjust: ((Int) -> Unit)? = null, action: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused) Color(0xFF051416) else Color.White
    Row(Modifier.fillMaxWidth().height(45.dp).focusRequester(requester)
        .onFocusChanged { focused = it.isFocused }
        .onPreviewKeyEvent { e ->
            val step = when (e.key) {
                Key.DirectionLeft -> -1
                Key.DirectionRight -> 1
                else -> 0
            }
            if (step != 0 && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0)
                adjust?.invoke(step)
            step != 0
        }.background(if (focused) Lagoon else Color(0xFF101B24),RoundedCornerShape(10.dp))
        .clickable(onClick = action).padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text(if (adjust != null && focused) "‹  $value  ›" else value,
            color = if (focused) ink else Lagoon, fontSize = 14.sp)
    }
}
