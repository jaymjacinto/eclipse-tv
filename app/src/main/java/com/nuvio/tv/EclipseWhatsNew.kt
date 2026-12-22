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
import androidx.compose.ui.input.key.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun EclipseWhatsNew() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("eclipse_release",0) }
    val code = BuildConfig.VERSION_CODE
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(code) {
        visible = withContext(Dispatchers.IO) {
            val seen = prefs.getInt("seen",0)
            if (seen >= code) return@withContext false
            @Suppress("DEPRECATION")
            val info = try { context.packageManager.getPackageInfo(context.packageName,0) }
                catch (_: android.content.pm.PackageManager.NameNotFoundException) { return@withContext false }
            val show = shouldShowRelease(info.firstInstallTime,info.lastUpdateTime,seen,code)
            if (!show) prefs.edit().putInt("seen",code).apply()
            show
        }
    }
    if (visible) EclipseReleaseDialog {
        prefs.edit().putInt("seen",code).apply()
        visible = false
    }
}

@Composable
internal fun EclipseReleaseDialog(dismiss:()->Unit) {
    var index by remember { mutableIntStateOf(0) }
    val start = remember { FocusRequester() }
    val page = releasePages[index]
    val last = releasePages.lastIndex
    Dialog(dismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        val corners = RoundedCornerShape(22.dp)
        Column(Modifier.width(590.dp)
            .background(Brush.linearGradient(listOf(lerp(Color(0xff071018),Lagoon,.1f),Color(0xff060b10))),corners)
            .border(1.dp,Lagoon.copy(alpha=.32f),corners)
            .onPreviewKeyEvent { event ->
                val step = when(event.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> return@onPreviewKeyEvent false
                }
                if(event.type==KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount==0)
                    index=(index+step).coerceIn(0,last)
                true
            }.padding(28.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) {
                Text("E C L I P S E    /    ${BuildConfig.VERSION_NAME}",color=Lagoon,fontSize=13.sp,fontWeight=FontWeight.Bold)
                Text("${index+1}   /   ${releasePages.size}",color=Lagoon,fontSize=13.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                releasePages.indices.forEach {
                    Box(Modifier.weight(1f).height(3.dp).background(if(it<=index) Lagoon else Color.White.copy(.18f),corners))
                }
            }
            Text(page.title,color=Color.White,fontSize=25.sp,fontWeight=FontWeight.Bold)
            key(index) {
                Column(Modifier.weight(1f,fill=false).heightIn(min=158.dp).verticalScroll(rememberScrollState())) {
                    Text(page.body,color=Color(0xffe1eaf3),fontSize=16.sp,lineHeight=22.sp)
                }
            }
            Text("←  →   Change page       Back   Close",color=Color(0xffbfcede),fontSize=13.sp)
            EclipseChoice(if(index==last) "Done" else "Next",Modifier.fillMaxWidth().focusRequester(start)) {
                if(index==last) dismiss() else index++
            }
        }
        LaunchedEffect(Unit) { withFrameNanos { }; start.requestFocus() }
    }
}
