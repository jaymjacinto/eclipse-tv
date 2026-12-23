package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import com.nuvio.tv.Lagoon
import androidx.compose.foundation.Image
import com.nuvio.tv.R
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.brandWordmarkResource

@Composable
fun BrandWordmark(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = 1f,
    drawableOverride: Int? = null
) {
    val base = drawableOverride ?: NuvioTheme.currentTheme.brandWordmarkResource
    Image(
        painter = if (base == R.drawable.eclipse_wordmark) totalityPainter(true) else painterResource(base),
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        alpha = alpha
    )
}

@Composable
private fun totalityPainter(wordmark: Boolean): Painter {
    val glow = painterResource(R.drawable.totality_light)
    val highlight = painterResource(R.drawable.totality_flare)
    val letters = if (wordmark) painterResource(R.drawable.totality_letters) else null
    val accent = Lagoon
    return remember(glow, highlight, letters, accent) {
        TotalityPainter(glow, highlight, letters, accent)
    }
}

// The alpha masks share a square centered on the disc. Keep the flare and type white.
private class TotalityPainter(
    private val glow: Painter,
    private val highlight: Painter,
    private val letters: Painter?,
    accent: Color
) : Painter() {
    private val tint = ColorFilter.tint(accent)
    override val intrinsicSize = if (letters == null) Size(256f, 256f) else Size(704f, 200f)

    override fun DrawScope.onDraw() {
        val bounds = size
        val sx = bounds.width / intrinsicSize.width
        val sy = bounds.height / intrinsicSize.height
        val cx = (if (letters == null) 128f else 103f) * sx
        val cy = (if (letters == null) 128f else 100f) * sy
        val side = Size(256f * sx, 256f * sy)
        drawOval(Color(0xFF0A0B0E), Offset(cx - 92 * sx, cy - 94 * sy), Size(184 * sx, 188 * sy))
        translate(cx - side.width / 2, cy - side.height / 2) {
            with(glow) { draw(size = side, colorFilter = tint) }
            with(highlight) { draw(size = side) }
        }
        letters?.let { with(it) { draw(size = bounds) } }
    }
}

@Composable
internal fun TotalityBackdrop() {
    val accent = Lagoon
    // Original Totality paths, drawn directly into the window's render target.
    // Cache geometry across focus changes and rebuild the lighting only for size or accent.
    val rim = remember { PathParser().parsePathString(
        "M44 236 C46 187 88 141 141 141 C195 141 228 181 228 231 C228 275 203 308 162 323 C196 309 218 277 218 238 C218 191 180 154 133 154 C87 154 48 189 44 236 Z"
    ).toPath() }
    val star = remember { PathParser().parsePathString(
        "M190 161 Q197 167 212 144 Q202 162 206 165 Q211 168 235 169 Q209 169 206 173 Q203 178 209 194 Q201 177 197 175 Q192 172 177 188 Q189 173 188 170 Q183 167 164 166 Q186 166 190 161 Z"
    ).toPath() }
    val background = remember(accent, rim, star) {
        Modifier.fillMaxSize().drawWithCache {
            val unit = size.height.coerceAtLeast(1f) * 1.34f / 256f
            val origin = Offset(size.width * .455f, size.height * .60f)
            val atmosphere = Brush.radialGradient(
                listOf(accent.copy(alpha = .32f), accent.copy(alpha = .10f), accent.copy(alpha = 0f)),
                center = origin, radius = unit * 166f
            )
            val flare = Offset(198f, 168f)
            val corona = Brush.radialGradient(
                0f to accent.copy(alpha = 0f),
                .60f to accent.copy(alpha = .05f),
                .69f to accent.copy(alpha = .46f),
                .75f to accent.copy(alpha = .18f),
                1f to accent.copy(alpha = 0f),
                center = Offset(136f, 235f), radius = 136f
            )
            val light = Brush.radialGradient(
                listOf(Color.White, accent.copy(alpha = .48f), accent.copy(alpha = 0f)),
                center = flare, radius = 33f
            )
            val edge = lerp(accent, Color.White, .32f)
            onDrawBehind {
                drawRect(Color(0xFF121215))
                drawRect(atmosphere)
                translate(origin.x - 136f * unit, origin.y - 235f * unit) {
                    scale(unit, unit, pivot = Offset.Zero) {
                        drawCircle(corona, 136f, Offset(136f, 235f))
                        drawOval(Color(0xFF0A0B0E), Offset(44f, 141f), Size(184f, 188f))
                        drawPath(rim, edge)
                        drawCircle(light, 33f, flare)
                        drawPath(star, Color.White)
                        drawCircle(Color.White, 7f, flare)
                    }
                }
            }
        }
    }
    Spacer(background)
}
