package com.nuvio.tv.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nuvio.tv.livetv.ui.*
import kotlinx.coroutines.*

internal val ice get() = com.nuvio.tv.Lagoon
internal val ink = Color(0xff151518)

@Composable
internal fun LiveScreen(settings: () -> Unit) {
    val tv = LocalLive.current
    if (!tv.enabled) return
    key(tv) {
        val context = LocalContext.current.applicationContext
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val scope = rememberCoroutineScope()
        val vm = remember { LiveTvViewModel(context,tv,scope) }
        LaunchedEffect(lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while(isActive) {
                    tv.ensure(true)
                    delay(MINUTE)
                }
            }
        }
        DisposableEffect(vm) {
            onDispose { tv.fullscreen=false; vm.playback.close() }
        }
        var multi by remember { mutableStateOf<com.nuvio.tv.livetv.model.LiveChannel?>(null) }
        val original=multi
        if (tv.fullscreen && original!=null) {
            com.nuvio.tv.livetv.sports.LiveMulti(vm,original) { chosen ->
                multi=null
                val resumed=vm.channelByKey(chosen?.key ?: original.key)
                if(resumed!=null) vm.preview(resumed) else tv.fullscreen=false
            }
        } else if (tv.fullscreen) {
            BackHandler { tv.fullscreen=false }
            LiveTvPlayerScreen(onBack={ tv.fullscreen=false },viewModel=vm,
                onMulti={ channel -> multi=channel;vm.playback.stop() })
        } else {
            Box(Modifier.fillMaxSize().background(ocean).padding(top=55.dp)) {
                LiveTvGuideScreen(onOpenFullscreen={tv.fullscreen=true},
                    onOpenSettings={tv.openSetup=true;settings()},viewModel=vm)
            }
        }
    }
}
