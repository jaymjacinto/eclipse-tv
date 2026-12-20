package com.nuvio.tv.ui

import androidx.compose.runtime.*
import kotlinx.coroutines.delay

// Only retry while this card is composed. A new selection gets its own state.
@Composable
internal fun rememberArtworkAttempt(options: List<String>, identity: String?): MutableIntState {
    val attempt = remember(options, identity) { mutableIntStateOf(0) }
    var retried by remember(attempt) { mutableStateOf(false) }
    if (options.isNotEmpty() && attempt.intValue >= options.size && !retried) {
        LaunchedEffect(attempt) {
            delay(1800)
            retried = true
            attempt.intValue = 0
        }
    }
    return attempt
}

