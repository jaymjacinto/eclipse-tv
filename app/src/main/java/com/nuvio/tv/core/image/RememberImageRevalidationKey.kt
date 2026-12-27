package com.nuvio.tv.core.image

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember

@Composable
fun rememberImageRevalidationKey(imageUrl: String?): Int {
    if (imageUrl.isNullOrBlank()) return 0
    val version = remember(imageUrl) { mutableIntStateOf(0) }
    DisposableEffect(imageUrl) {
        ImageInvalidationBus.subscribe(imageUrl, version)
        onDispose { ImageInvalidationBus.unsubscribe(imageUrl, version) }
    }
    return version.intValue
}
