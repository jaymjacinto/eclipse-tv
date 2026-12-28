package com.nuvio.tv.ui.components

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.nuvio.tv.R
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A spark draws the ring in one lap, flares into the star, then crosses the screen and writes the name. In silver. */
@Composable
internal fun FirstLightOpening(
    opening: StartupOpening,
    description: String,
    modifier: Modifier = Modifier
) {
    val resources = LocalContext.current.resources
    var scene by remember { mutableStateOf<FirstLightScene?>(null) }
    LaunchedEffect(opening) {
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) opening.skip()
        val loaded = try {
            withContext(Dispatchers.Default) { FirstLightScene(resources) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("FirstLightOpening", "Opening skipped", e)
            opening.skip()
            return@LaunchedEffect
        }
        scene = loaded
        var last = 0L
        while (opening.running) {
            withFrameNanos { now ->
                // A slow frame while the app loads delays the light. It never makes it jump ahead.
                if (last != 0L) opening.advance(((now - last) / 1e9f).coerceIn(0f, .05f))
                last = now
            }
        }
    }
    Box(
        modifier.fillMaxSize()
            .background(androidx.compose.ui.graphics.Color(FirstLightScene.SPLASH))
            .semantics { contentDescription = description }
            .drawBehind {
                val current = scene ?: return@drawBehind
                val time = opening.time
                drawIntoCanvas { current.draw(it.nativeCanvas, size.width, size.height, time) }
            }
    )
}

/** Everything is allocated up front, so a frame only does sums and draws. Laid out on 1920 x 1080. */
internal class FirstLightScene(resources: Resources) {
    private val corona = bitmap(resources, R.drawable.opening_corona)
    private val glow = bitmap(resources, R.drawable.opening_glow)
    private val crescent = bitmap(resources, R.drawable.opening_crescent)
    private val word = PathParser().parsePathString(WORD).toPath().asAndroidPath()
    private val star = PathParser().parsePathString(STAR).toPath().asAndroidPath()
        .apply { addCircle(198f, 168f, 7f, Path.Direction.CW) }
    private val spike = Path().apply {
        moveTo(-1f, 0f); lineTo(0f, -.0046f); lineTo(1f, 0f); lineTo(0f, .0046f); close()
    }
    private val trailColor = IntArray(TRAIL) { mix(SILVER, Color.WHITE, .7f * it / TRAIL) }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sprite = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val light = Paint(sprite).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
    private val trail = Paint(light).apply { style = Paint.Style.STROKE }
    private val spikeLight = Paint(light).apply {
        shader = LinearGradient(-1f, 0f, 1f, 0f, intArrayOf(SILVER and 0xFFFFFF, Color.WHITE, SILVER and 0xFFFFFF), null, Shader.TileMode.CLAMP)
    }
    private val field = Paint(Paint.DITHER_FLAG).apply {
        shader = RadialGradient(960f, 540f, 1100f, FIELD, EDGE, Shader.TileMode.CLAMP)
    }
    private val ink = LinearGradient(-170f, 0f, 0f, 0f, SILVER and 0xFFFFFF, SILVER, Shader.TileMode.CLAMP)
    private val inkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = ink }
    private val inkAt = Matrix()
    private val box = RectF()

    fun draw(canvas: Canvas, width: Float, height: Float, t: Float) {
        val save = canvas.save()
        val scale = minOf(width / 1920f, height / 1080f)
        canvas.drawColor(mix(SPLASH, NIGHT, out(t, 0f, .3f)))
        canvas.translate(width / 2f, height / 2f)
        canvas.scale(scale, scale)
        canvas.translate(-CENTER_X, -CENTER_Y)
        field.alpha = ((.4f * out(t, 0f, .3f) + .6f * ease(t, .8f, 1.6f)) * 255).toInt()
        canvas.drawRect(CENTER_X - width / scale, CENTER_Y - height / scale, CENTER_X + width / scale, CENTER_Y + height / scale, field)

        val settle = ease(t, 1.02f, 1.5f)
        val radius = mix(230f, 93f * LOGO, settle)
        val x = mix(CENTER_X, CENTER_X + (136f - LOGO_X) * LOGO, settle)
        val y = CENTER_Y

        // One and a quarter laps, ending where the star sits.
        val lap = ease(t, 0f, .95f)
        val head = STAR_ANGLE + TAU * (lap - 1f) * 1.25f
        val left = 1f - ease(t, .95f, 1.3f)
        if (left > 0f) {
            val length = minOf(lap * TAU * 1.25f, TAU * .98f)
            for (i in 0 until TRAIL) {
                val near = i / TRAIL.toFloat()
                val from = head - length * (1f - near)
                val to = from + length / TRAIL + .004f
                trail.color = trailColor[i]
                trail.alpha = (left * (.1f + .9f * near * near) * 255).toInt()
                trail.strokeWidth = 2f + 7f * near * (radius / 230f)
                canvas.drawLine(x + cos(from) * radius, y + sin(from) * radius, x + cos(to) * radius, y + sin(to) * radius, trail)
            }
        }
        if (t < .97f) flare(canvas, x + cos(head) * radius, y + sin(head) * radius, 150f * out(t, 0f, .2f), .95f)
        square(canvas, corona, x, y, radius * 2.95f * 1.05f, .55f * bump(t, .86f, 1.05f, 1.7f), t * 5.7f)

        val lit = ease(t, .85f, 1.1f)
        square(canvas, glow, x + radius * .3f, y - radius * .3f, radius * 2.5f, lit * .3f)
        val dark = ease(t, .6f, 1f)
        if (dark > 0f) {
            fill.color = NIGHT
            fill.alpha = (dark * 255).toInt()
            box.set(x - radius * .99f, y - radius * 1.01f, x + radius * .99f, y + radius * 1.01f)
            canvas.drawOval(box, fill)
        }
        if (lit > 0f) {
            val half = radius * 130f / 93f
            sprite.alpha = (lit * 255).toInt()
            box.set(x - half, y - half, x + half, y + half)
            canvas.drawBitmap(crescent, null, box, sprite)
        }
        val sparkle = out(t, .92f, 1.3f)
        if (sparkle > 0f) {
            val inner = canvas.save()
            canvas.translate(x, y)
            canvas.scale(radius / 93f, radius / 93f)
            canvas.translate(62f, -67f)
            val size = sparkle * (1f + .35f * bump(t, .92f, 1.05f, 1.4f))
            canvas.scale(size, size)
            canvas.rotate((1f - sparkle) * 69f)
            canvas.translate(-198f, -168f)
            fill.color = Color.WHITE
            canvas.drawPath(star, fill)
            canvas.restoreToCount(inner)
        }
        flare(canvas, x + radius * .666f, y - radius * .72f, mix(300f, 110f, settle), bump(t, .9f, 1f, 1.45f))
        write(canvas, t)
        canvas.restoreToCount(save)
    }

    /** The light leaves the star and writes the name behind it. */
    private fun write(canvas: Canvas, t: Float) {
        val going = ease(t, 1.3f, 1.95f)
        if (going <= 0f) return
        val pen = mix(198f, 760f, going)
        val save = canvas.save()
        canvas.translate(CENTER_X, CENTER_Y)
        canvas.scale(LOGO, LOGO)
        canvas.translate(-LOGO_X, -LOGO_Y)
        if (pen > 240f) {
            canvas.clipRect(240f, 170f, pen, 300f)
            fill.color = NAME
            canvas.drawPath(word, fill)
            val wet = 1f - ease(t, 1.9f, 2.1f)
            if (wet > 0f) {
                inkAt.setTranslate(pen, 0f)
                ink.setLocalMatrix(inkAt)
                inkPaint.alpha = (wet * 255).toInt()
                canvas.drawPath(word, inkPaint)
            }
        }
        canvas.restoreToCount(save)
        val drop = mix(168f, 227.5f, out((going * 3f).coerceAtMost(1f)))
        flare(canvas, CENTER_X + (pen - LOGO_X) * LOGO, CENTER_Y + (drop - LOGO_Y) * LOGO, 135f, bump(t, 1.3f, 1.42f, 2.1f))
    }

    private fun square(canvas: Canvas, image: Bitmap, x: Float, y: Float, half: Float, alpha: Float, degrees: Float = 0f) {
        if (alpha <= 0f) return
        light.alpha = (alpha.coerceAtMost(1f) * 255).toInt()
        val save = canvas.save()
        canvas.rotate(degrees, x, y)
        box.set(x - half, y - half, x + half, y + half)
        canvas.drawBitmap(image, null, box, light)
        canvas.restoreToCount(save)
    }

    private fun flare(canvas: Canvas, x: Float, y: Float, size: Float, alpha: Float) {
        if (alpha <= 0f) return
        square(canvas, glow, x, y, size, alpha)
        spikeLight.alpha = (alpha * 255).toInt()
        val save = canvas.save()
        canvas.translate(x, y)
        canvas.save()
        canvas.scale(size * 2.3f, size * 2.3f)
        canvas.drawPath(spike, spikeLight)
        canvas.restore()
        canvas.rotate(90f)
        canvas.scale(size * .9f, size * 1.97f)
        canvas.drawPath(spike, spikeLight)
        canvas.restoreToCount(save)
    }

    companion object {
        const val SPLASH = 0xFF141416.toInt() // The same as the system splash, so nothing blinks.
        private const val NIGHT = 0xFF0A0B0E.toInt()
        private const val SILVER = 0xFFC8CBCE.toInt()
        private const val NAME = 0xFFFCFCFC.toInt()
        private const val FIELD = 0xFF313133.toInt()
        private const val EDGE = 0xFF0F1012.toInt()
        private const val TAU = 6.2831855f
        private const val TRAIL = 72
        private const val STAR_ANGLE = -.8240f // From the ring centre to the star
        private const val CENTER_X = 960f
        private const val CENTER_Y = 540f
        private const val LOGO = 1.35f // eclipse_wordmark.xml, centred on LOGO_X, LOGO_Y
        private const val LOGO_X = 388f
        private const val LOGO_Y = 235f

        private fun bitmap(resources: Resources, id: Int) =
            checkNotNull(BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false }))

        private fun span(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
        private fun out(k: Float) = (1f - k).let { 1f - it * it * it }
        private fun out(t: Float, from: Float, to: Float) = out(span(t, from, to))
        private fun ease(k: Float) = if (k < .5f) 4f * k * k * k else (2f - 2f * k).let { 1f - it * it * it / 2f }
        private fun ease(t: Float, from: Float, to: Float) = ease(span(t, from, to))
        private fun bump(t: Float, from: Float, peak: Float, to: Float) = if (t < peak) out(t, from, peak) else 1f - ease(t, peak, to)
        private fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
        private fun mix(a: Int, b: Int, k: Float) = Color.rgb(
            mix(Color.red(a).toFloat(), Color.red(b).toFloat(), k).toInt(),
            mix(Color.green(a).toFloat(), Color.green(b).toFloat(), k).toInt(),
            mix(Color.blue(a).toFloat(), Color.blue(b).toFloat(), k).toInt()
        )

        private const val STAR = "M190 161 Q197 167 212 144 Q202 162 206 165 Q211 168 235 169 Q209 169 206 173 Q203 178 209 194 Q201 177 197 175 Q192 172 177 188 Q189 173 188 170 Q183 167 164 166 Q186 166 190 161 Z"
        private const val WORD = "M254 204 q0 -11 9 -11 h57 q2 0 2 2 v3 q0 8 -8 8 h-60 Z M254 232 q0 -11 9 -11 h57 q2 0 2 2 v3 q0 8 -8 8 h-60 Z M254 260 q0 -11 9 -11 h57 q2 0 2 2 v3 q0 8 -8 8 h-60 Z M397 193 V202 Q397 206 393 206 H355 Q348 206 348 214 V241 Q348 249 355 249 H394 Q397 249 397 252 V259 Q397 262 394 262 H355 Q334 262 334 242 V213 Q334 193 355 193Z M410 196 Q410 193 413 193 H421 Q424 193 424 196 V241 Q424 249 432 249 H466 Q469 249 469 252 V259 Q469 262 466 262 H431 Q410 262 410 242Z M480 196 Q480 193 483 193 H491 Q494 193 494 196 V259 Q494 262 491 262 H483 Q480 262 480 259Z M508 196 Q508 193 511 193 H555 Q574 193 574 212 V220 Q574 239 555 239 H522 V259 Q522 262 519 262 H511 Q508 262 508 259Z M522 206 V226 H553 Q560 226 560 219 V213 Q560 206 553 206Z M654 193 V198 Q654 206 646 206 H604 Q597 206 597 213 Q597 221 604 221 H636 Q655 221 655 241 Q655 262 635 262 H585 V257 Q585 249 593 249 H634 Q642 249 642 241 Q642 234 634 234 H603 Q584 234 584 214 Q584 193 604 193Z M666 204 q0 -11 9 -11 h55 q2 0 2 2 v3 q0 8 -8 8 h-58 Z M666 232 q0 -11 9 -11 h55 q2 0 2 2 v3 q0 8 -8 8 h-58 Z M666 260 q0 -11 9 -11 h55 q2 0 2 2 v3 q0 8 -8 8 h-58 Z"
    }
}
