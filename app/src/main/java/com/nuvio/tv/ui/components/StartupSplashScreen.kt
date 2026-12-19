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
    modifier: Modifier = Modifier
) {
    val preferences = LocalContext.current.getSharedPreferences("eclipse_rows",0)
    val animate = remember { preferences.getBoolean("introMotion", true) && preferences.getInt("view_speed", 2) != 0 }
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
    val accent = com.nuvio.tv.Lagoon
    val avatarColor = remember(profileColorHex, accent) {
        profileColorHex?.let {
            runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull()
        } ?: accent
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        if (!profileBackgroundUrl.isNullOrBlank()) {
            val imageData: Any? = if (profileBackgroundUrl.startsWith("file:")) {
                runCatching { java.io.File(java.net.URI(profileBackgroundUrl)) }.getOrNull()
            } else {
                profileBackgroundUrl
            }
            val request = ImageRequest.Builder(LocalContext.current)
                .data(imageData)
                .crossfade(false)
            if (backgroundCacheKey != null) {
                request.memoryCacheKey(backgroundCacheKey)
                    .diskCacheKey(backgroundCacheKey)
                    .placeholderMemoryCacheKey(backgroundCacheKey)
            }
            AsyncImage(
                model = request.build(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else if (!skipGradient) {
            val baseBg = Color(0xFF000000)
            val baseBgElevated = NuvioPrimitives.neutral875
            val gradientTop = lerp(baseBgElevated, avatarColor, 0.10f)
            val gradientMid = lerp(baseBg, avatarColor, 0.04f)
            val halfFadeStrong = avatarColor.copy(alpha = 0.26f)
            val halfFadeSoft = avatarColor.copy(alpha = 0.08f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to gradientTop,
                                0.42f to gradientMid,
                                1f to baseBg
                            )
                        )
                    )
                    .background(
                        brush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0f to halfFadeStrong,
                                0.45f to halfFadeSoft,
                                0.72f to Color.Transparent,
                                1f to Color.Transparent
                            )
                        )
                    )
            )
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            BrandWordmark(
                modifier = Modifier.height(86.dp).graphicsLayer {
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
