package com.nuvio.tv

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

/** TV focus highlights a field. A complete press on this field starts a software input session. */
@Stable
internal class OkSearch {
    var editing by mutableStateOf(false)
        private set
    private var pressed = false

    fun finish() { pressed=false; editing=false }

    val keys = Modifier.onFocusChanged { if (!it.isFocused) finish() }
        .onPreviewKeyEvent { event ->
            when (event.key) {
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.ButtonA -> {
                    if (editing) false
                    else {
                        if (event.type==KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount==0) pressed=true
                        if (event.type==KeyEventType.KeyUp && pressed) {
                            pressed=false
                            editing=true
                        }
                        true
                    }
                }
                Key.Back -> if (editing) {
                    if (event.type==KeyEventType.KeyUp) finish()
                    true
                } else false
                else -> false
            }
        }
}

@Composable
internal fun rememberOkSearch(): OkSearch {
    val field=remember { OkSearch() }
    val keyboard=LocalSoftwareKeyboardController.current
    LaunchedEffect(field.editing) {
        if (field.editing) {
            withFrameNanos { }
            if(field.editing) keyboard?.show()
        }
    }
    return field
}
