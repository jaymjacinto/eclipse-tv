package com.nuvio.tv.ui.screens.player

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade

@Composable
internal fun PlaybackArtwork(source: String?) {
    val url = playbackPosterUrl(source) ?: return
    var failed by remember(url) { mutableStateOf(false) }
    if (failed) return
    val context = LocalContext.current
    val density = LocalDensity.current
    val request = remember(url, context, density) {
        with(density) {
            ImageRequest.Builder(context).data(url)
                .size(56.dp.roundToPx(), 84.dp.roundToPx()).crossfade(false).build()
        }
    }
    AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop,
        modifier = Modifier.size(56.dp, 84.dp).clip(RoundedCornerShape(6.dp)),
        onError = { failed = true })
}
