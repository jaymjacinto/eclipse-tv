package com.nuvio.tv.updater.ui

import android.content.Context
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.profileinstaller.ProfileVerifier
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.updater.ApkInstaller
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

internal enum class SpeedState { CHECKING, NEEDED, DONE }

internal fun speedSubtitle(state: SpeedState, starting: Boolean): String = when {
    starting -> "Preparing. Choose Update when Android asks. Eclipse closes, then open it again."
    state == SpeedState.DONE -> "Done. Android has already compiled Eclipse on this device."
    state == SpeedState.CHECKING -> "Checking this device…"
    else -> "Compile Eclipse now for smoother scrolling. Your settings stay as they are."
}

/** Android 9 added installs that carry a profile. An app split into parts cannot reinstall itself from one file. */
internal fun canCompileNow(sdk: Int, splits: Int): Boolean = sdk >= Build.VERSION_CODES.P && splits == 0

// Android compiles a sideloaded app when the device is next idle, which can be a day away.
// Reinstalling the same APK with its profile makes Android do it during the install.
@Composable
internal fun SpeedSetupRow() {
    val context = LocalContext.current
    if (!canCompileNow(Build.VERSION.SDK_INT, context.applicationInfo.splitSourceDirs?.size ?: 0)) return
    val scope = rememberCoroutineScope()
    var starting by remember { mutableStateOf(false) }
    val state by produceState(SpeedState.CHECKING) { value = speedState() }
    SettingsActionRow(
        title = "Finish speed setup",
        subtitle = speedSubtitle(state, starting),
        trailingIcon = Icons.Default.Speed,
        onClick = {
            if (state == SpeedState.DONE || starting) return@SettingsActionRow
            if (!ApkInstaller.canRequestPackageInstalls(context)) {
                Toast.makeText(context, "Allow Eclipse to install apps, then press Back and try again.", Toast.LENGTH_LONG).show()
                runCatching { context.startActivity(ApkInstaller.buildUnknownSourcesSettingsIntent(context)) }
                return@SettingsActionRow
            }
            starting = true
            scope.launch {
                if (!compileNow(context.applicationContext)) {
                    Toast.makeText(context, "Android could not start the speed setup.", Toast.LENGTH_LONG).show()
                }
                starting = false
            }
        }
    )
}

private suspend fun speedState(): SpeedState = runInterruptible(Dispatchers.IO) {
    // The answer arrives a few seconds after launch.
    val status = runCatching { ProfileVerifier.getCompilationStatusAsync().get(20, TimeUnit.SECONDS) }.getOrNull()
    if (status?.isCompiledWithProfile == true) SpeedState.DONE else SpeedState.NEEDED
}

private suspend fun compileNow(context: Context): Boolean = withContext(Dispatchers.IO) {
    runCatching { ApkInstaller.reinstallCompiled(context) }
        .onFailure { Log.w("SpeedSetup", "Could not reinstall with the profile", it) }
        .getOrDefault(false)
}
