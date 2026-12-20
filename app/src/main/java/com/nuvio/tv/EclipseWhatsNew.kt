package com.nuvio.tv

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

@Composable
internal fun EclipseWhatsNew() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("eclipse_release",0) }
    val code = BuildConfig.VERSION_CODE
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(code) {
        val seen = prefs.getInt("seen",0)
        if (seen >= code) return@LaunchedEffect
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageInfo(context.packageName,0)
        if (shouldShowRelease(info.firstInstallTime,info.lastUpdateTime,seen,code)) {
            delay(650)
            visible = true
        } else prefs.edit().putInt("seen",code).apply()
    }
    if (!visible) return
    fun dismiss() {
        prefs.edit().putInt("seen",code).apply()
        visible = false
    }
    val start = remember { FocusRequester() }
    Dialog(::dismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        val corners = RoundedCornerShape(22.dp)
        Column(Modifier.width(590.dp)
            .background(Brush.linearGradient(listOf(lerp(Color(0xff071018),Lagoon,.1f),Color(0xff060b10))),corners)
            .border(1.dp,Lagoon.copy(alpha=.32f),corners)
            .verticalScroll(rememberScrollState()).padding(28.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("E C L I P S E    /    1.2.1",color=Lagoon,fontSize=13.sp,fontWeight=FontWeight.Bold)
            Text("What’s new",color=Color.White,fontSize=29.sp,fontWeight=FontWeight.Bold)
            Text("Eclipse Sync for every profile",color=Lagoon,fontWeight=FontWeight.SemiBold,fontSize=18.sp)
            Text("Open Settings → Appearance → Eclipse Sync. Choose Sync now on the first TV, then Restore on another TV using the same Nuvio profile.",
                color=Color.White,fontSize=15.sp)
            Text("Home and Collections",color=Lagoon,fontWeight=FontWeight.SemiBold,fontSize=18.sp)
            Text("Home uses the selected title’s original backdrop. Posters and episode thumbnails stay on their cards.",
                color=Color.White,fontSize=15.sp)
            EclipseChoice("Got it",Modifier.fillMaxWidth().focusRequester(start),action=::dismiss)
        }
        LaunchedEffect(Unit) { withFrameNanos { }; start.requestFocus() }
    }
}
