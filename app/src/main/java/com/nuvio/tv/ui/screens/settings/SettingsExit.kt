package com.nuvio.tv.ui.screens.settings

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.BuildConfig
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val FILE="eclipse_settings_diagnostic"

// Guard the scope of the listener. Preserve the platform's normal crash path.
// One private local record only, without exception messages, URLs or user input.
@Composable
internal fun RecordSettingsFailure() {
    val app=LocalContext.current.applicationContext
    DisposableEffect(app) {
        val ui=Thread.currentThread()
        val previous=ui.uncaughtExceptionHandler
        val handler=Thread.UncaughtExceptionHandler { thread,error ->
            try {
                val root=generateSequence(error){ it.cause }.take(6).last()
                val frame=root.stackTrace.firstOrNull { it.className.startsWith("com.nuvio.tv.") }
                val where=frame?.let { " · ${it.fileName}:${it.lineNumber}" }.orEmpty()
                app.getSharedPreferences(FILE,0).edit()
                    .putString("type","Build ${BuildConfig.VERSION_CODE} · ${root.javaClass.simpleName}$where")
                    .putLong("time",System.currentTimeMillis()).commit()
            } catch(_:Throwable) {
                // The original failure must always be delegated.
            } finally { previous?.uncaughtException(thread,error) }
        }
        if(previous!=null)ui.uncaughtExceptionHandler=handler
        onDispose {
            if(ui.uncaughtExceptionHandler===handler) ui.uncaughtExceptionHandler=previous
        }
    }
}

internal suspend fun lastSettingsIssue(app:Context):String = withContext(Dispatchers.IO) {
    val format=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT)
    val prefs=app.getSharedPreferences(FILE,0)
    val messages=mutableListOf<String>()
    val recorded=prefs.getLong("time",0)
    prefs.getString("type",null)?.let {
        messages.add("Last Settings error · ${format.format(Date(recorded))} · $it")
    }
    if(Build.VERSION.SDK_INT>=30) {
        runCatching {
            val am=app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val previous=am.getHistoricalProcessExitReasons(app.packageName,0,10)
                .firstOrNull { it.processName==app.packageName }
            if(previous!=null){
                val cause=when(previous.reason){
                    ApplicationExitInfo.REASON_LOW_MEMORY -> "Low memory"
                    ApplicationExitInfo.REASON_CRASH -> "App crash"
                    ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash"
                    ApplicationExitInfo.REASON_ANR -> "App stopped responding"
                    ApplicationExitInfo.REASON_SIGNALED -> "System signal ${previous.status}"
                    ApplicationExitInfo.REASON_USER_REQUESTED -> "User or system stop"
                    else -> "Android code ${previous.reason}"
                }
                messages.add("Last app exit · ${format.format(Date(previous.timestamp))} · $cause")
            }
        }
    }
    messages.joinToString("\n")
}
