package com.nuvio.tv.ui.components

import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import com.nuvio.tv.Lagoon
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import com.nuvio.tv.R
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.paint
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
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
    if (base == R.drawable.eclipse_wordmark) {
        // Image clips to its bounds, which cut the glow off in a straight line above the ring.
        Box(
            modifier.semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                    role = Role.Image
                }
            }.paint(totalityPainter(true), contentScale = contentScale, alpha = alpha)
        )
        return
    }
    Image(
        painter = painterResource(base),
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        alpha = alpha
    )
}

/** The eclipse from the wordmark on its own, for places without room for the lettering. */
@Composable
internal fun BrandDisc(modifier: Modifier = Modifier) =
    Box(modifier.paint(totalityPainter(false), contentScale = ContentScale.Fit))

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
