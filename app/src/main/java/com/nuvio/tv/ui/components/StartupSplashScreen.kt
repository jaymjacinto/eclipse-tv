package com.nuvio.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioPrimitives
import com.nuvio.tv.ui.theme.NuvioTheme

@Composable
fun StartupSplashScreen(
    profileColorHex: String?,
    profileBackgroundUrl: String?,
    backgroundCacheKey: String? = null,
    skipGradient: Boolean = false,
    brandWordmarkRes: Int? = null,
    modifier: Modifier = Modifier,
    opening: StartupOpening? = null
) {
    val preferences = com.nuvio.tv.LocalStyle.current.prefs
    val animate = remember { preferences.getBoolean("introMotion", true) && preferences.getInt("view_speed", 2) != 0 }
    val firstLight = remember { opening?.takeIf { it.running && animate } }
    // Later in the same launch, or with the animation turned off, the simpler splash stands in.
    if (firstLight == null) androidx.compose.runtime.LaunchedEffect(opening) { opening?.skip() }
    val orbit = remember { androidx.compose.animation.core.Animatable(if (animate) 0f else 1f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (animate) orbit.animateTo(1f,androidx.compose.animation.core.tween(if (preferences.getInt("view_speed", 2) == 1) 310 else 620))
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (preferences.getBoolean("introChime",false) && !EclipseIntro.played) {
            EclipseIntro.played = true
            val tone = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC,22) }.getOrNull()
            }
            try {
                tone?.startTone(android.media.ToneGenerator.TONE_PROP_ACK,180)
                kotlinx.coroutines.delay(240)
            } finally { tone?.release() }
        }
    }
    if (firstLight != null) {
        FirstLightOpening(
            opening = firstLight,
            description = stringResource(R.string.eclipse_launcher_title),
            modifier = modifier
        )
        return
    }
    val accent = com.nuvio.tv.Lagoon
    Box(modifier = modifier.fillMaxSize().background(Brush.radialGradient(
        listOf(lerp(NuvioPrimitives.neutral900,accent,.18f),NuvioPrimitives.neutral950)
    ))) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            BrandWordmark(
                modifier = Modifier.height(86.dp).graphicsLayer {
                    // Fading in a buffer of its own would cut the glow off at the logo's edges.
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                    val progress = orbit.value
                    alpha = .48f + .52f * progress
                    translationY = 9.dp.toPx() * (1f - progress)
                    scaleX = .95f + .05f * progress
                    scaleY = scaleX
                },
                contentDescription = stringResource(R.string.eclipse_launcher_title),
                drawableOverride = brandWordmarkRes
            )
            Spacer(modifier = Modifier.height(NuvioTheme.spacing.xxl))
            androidx.compose.foundation.Canvas(Modifier.size(230.dp, 12.dp)) {
                val p = orbit.value
                val radius = size.width * (.09f + .41f * p)
                val start = center.copy(x = center.x - radius)
                val end = center.copy(x = center.x + radius)
                drawLine(Brush.horizontalGradient(listOf(Color.Transparent, accent, Color.Transparent),
                    start.x, end.x), start, end, 1.25.dp.toPx(), alpha = .9f - .48f * p)
                if (p < 1f) drawCircle(accent, 2.dp.toPx() * (1f - p), end)
            }
        }
    }
}

private object EclipseIntro { var played = false }
