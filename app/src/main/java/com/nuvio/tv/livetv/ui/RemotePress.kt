package com.nuvio.tv.livetv.ui

import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.*
import com.nuvio.tv.live.SelectGesture
import kotlinx.coroutines.*

internal class RemotePress(private val scope:CoroutineScope) {
    private val duration=ViewConfiguration.getLongPressTimeout().toLong()
    private val gesture=SelectGesture(duration)
    private var timer:Job?=null
    fun cancel(){timer?.cancel();gesture.cancel()}
    fun accept(e:KeyEvent,hold:()->Unit,tap:()->Unit):Boolean {
        val k=e.nativeKeyEvent
        if(e.type==KeyEventType.KeyDown) {
            if(gesture.down(k.downTime,k.repeatCount!=0)) {
                timer?.cancel()
                timer=scope.launch {
                    delay(duration)
                    if(gesture.check(SystemClock.uptimeMillis())==SelectGesture.Action.HOLD)hold()
                }
            }
            if(gesture.check(k.eventTime,k.isLongPress)==SelectGesture.Action.HOLD)hold()
        } else {
            timer?.cancel()
            when(gesture.release(k.eventTime,k.isCanceled)) {
                SelectGesture.Action.HOLD->hold()
                SelectGesture.Action.TAP->tap()
                else->Unit
            }
        }
        return true
    }
}
@Composable internal fun rememberPress():RemotePress {
    val scope=rememberCoroutineScope()
    return remember(scope){RemotePress(scope)}
}
