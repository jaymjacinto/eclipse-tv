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
    if (releaseHighlight(code) == null) return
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
    val start=remember { FocusRequester() }
    Dialog(dismiss,DialogProperties(usePlatformDefaultWidth=false)) {
        val shape=RoundedCornerShape(18.dp)
        Column(Modifier.width(460.dp).background(Color(0xFF202023),shape)
            .border(1.dp,Color.White.copy(.12f),shape).padding(24.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Eclipse ${BuildConfig.VERSION_NAME}",color=Color.White,fontSize=24.sp,fontWeight=FontWeight.Bold)
            Text(releaseHighlight(BuildConfig.VERSION_CODE) ?: releasePages.first().body,
                color=Color(0xFFE5E5E9),fontSize=16.sp,lineHeight=21.sp)
            EclipseChoice("Got it",Modifier.fillMaxWidth().focusRequester(start)) { dismiss() }
        }
        LaunchedEffect(Unit) { withFrameNanos { }; start.requestFocus() }
    }
}
