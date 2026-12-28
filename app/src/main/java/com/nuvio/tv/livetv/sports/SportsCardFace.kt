package com.nuvio.tv.livetv.sports

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.livetv.ui.LiveText
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/*
 * A game card used to be about forty small layout pieces, with nine separate texts. A row of new
 * cards arriving during a scroll cost many frames' worth of work at once. The face below is one
 * piece: it works out the same positions, then paints the texts, badges and colours itself. Only
 * the logos stay separate (they load), and a long name while it scrolls sideways.
 *
 * FaceOff, FollowingCardBody and FixtureBody remain the reference, and still draw the rare cards
 * this does not cover (see [plainFace]). SportsCardFaceTest compares the two pixel by pixel.
 */

/** Text shared by every card on a page, so a name, a league or "VS" is laid out once. */
@Stable
internal class CardText(val measurer: TextMeasurer, private val base: TextStyle) {
    private val styles = HashMap<Any, TextStyle>()

    /** The style LiveText would use. */
    fun style(color: Color, size: TextUnit, weight: FontWeight, align: TextAlign = TextAlign.Unspecified): TextStyle =
        styles.getOrPut(listOf(color, size, weight, align)) {
            base.merge(color = color, fontSize = size, fontWeight = weight, textAlign = align)
        }

    fun score(size: TextUnit): TextStyle =
        styles.getOrPut(size) { SportsLook.ScoreStyle.merge(color = Color.White, fontSize = size) }
}

internal val LocalCardText = staticCompositionLocalOf<CardText?> { null }

@Composable
internal fun rememberCardText(): CardText {
    val measurer = rememberTextMeasurer(cacheSize = 384)
    val base = LocalTextStyle.current
    return remember(measurer, base) { CardText(measurer, base) }
}

/** Two teams, left to right, nothing that needs its own animation or symbol. */
internal fun plainFace(ev: SportsEvent, sides: List<Side>, playing: Boolean, hideScores: Boolean, rtl: Boolean): Boolean =
    !rtl && !playing && sides.size == 2 &&
        (hideScores || ev.state != GameState.LIVE || sides.none { it.onOffense })

internal enum class FaceBadge { LIVE, TODAY, TOMORROW }

/** Everything a face shows. Equal content means the card is left alone. */
internal data class FaceContent(
    /** The Schedule's wider card, or the one in Following's rows. */
    val wide: Boolean,
    val title: String,
    val time: String,
    val note: String?,
    val channel: String?,
    val badge: FaceBadge?,
    val badgeText: String,
    val reminder: Boolean,
    val leftName: String,
    val rightName: String,
    val leftColor: Color,
    val rightColor: Color,
    val leftScore: String?,
    val rightScore: String?,
    val accent: Color
)

internal fun faceContent(
    ev: SportsEvent, sides: List<Side>, follows: SportsFollows, hideScores: Boolean, wide: Boolean, title: String,
    time: String, note: String?, channel: String?, badge: FaceBadge?, badgeText: String, reminder: Boolean, accent: Color
): FaceContent {
    val scores = ev.hasScore && !hideScores
    fun name(side: Side) = (if (follows.followsTeam(ev.leagueId, side.team.id)) "★ " else "") + side.rankedName()
    return FaceContent(
        wide, title, time, note, channel, badge, badgeText, reminder,
        leftName = name(sides[0]), rightName = name(sides[1]),
        leftColor = teamColor(sides[0].team), rightColor = teamColor(sides[1].team),
        leftScore = if (scores) sides[0].score.orEmpty() else null,
        rightScore = if (scores) sides[1].score.orEmpty() else null, accent = accent
    )
}

private class PlacedText(val text: TextLayoutResult, val x: Int, val y: Int)
private class Pill(val x: Int, val y: Int, val w: Int, val h: Int, val fill: Color, val line: Color? = null, val lineWidth: Dp = 1.dp, val corner: Dp = 5.dp)

/** Where everything went at the last measure. Written while measuring, read while drawing. */
private class FaceLayout {
    val texts = ArrayList<PlacedText>(10)
    val pills = ArrayList<Pill>(4)
    var dot: Offset? = null
    var bandTop = 0
    var bandHeight = 0
    /** A name or the channel was cut short, so it scrolls once the highlight rests. */
    var cut by mutableStateOf(false)
    fun clear() { texts.clear(); pills.clear(); dot = null }
}

private const val MARK = 0
private const val LEFT_LOGO = 1
private const val RIGHT_LOGO = 2
private const val LEFT_NAME = 3
private const val RIGHT_NAME = 4
private const val CHANNEL = 5

private fun center(space: Int, size: Int): Int = ((space - size) / 2f).roundToInt()

@Composable
internal fun SportsCardFace(
    content: FaceContent, ev: SportsEvent, league: League?, left: TeamInfo, right: TeamInfo,
    /** The highlight has rested here: names too long for the card scroll sideways. */
    settled: Boolean, modifier: Modifier = Modifier
) {
    val type = LocalCardText.current ?: rememberCardText()
    val placed = remember { FaceLayout() }
    // A score that has just changed is lit for a moment, exactly as in ScoreLabel.
    var lastLeft by remember(ev.id, left.id) { mutableStateOf(content.leftScore) }
    var lastRight by remember(ev.id, right.id) { mutableStateOf(content.rightScore) }
    val flashLeft = content.leftScore != null && lastLeft != null && lastLeft != content.leftScore
    val flashRight = content.rightScore != null && lastRight != null && lastRight != content.rightScore
    if (flashLeft || lastLeft == null && content.leftScore != null) LaunchedEffect(content.leftScore) {
        if (lastLeft != null) delay(2_500)
        lastLeft = content.leftScore
    }
    if (flashRight || lastRight == null && content.rightScore != null) LaunchedEffect(content.rightScore) {
        if (lastRight != null) delay(2_500)
        lastRight = content.rightScore
    }
    // Most names fit. Only a card with one cut short needs scrolling copies of its texts.
    val moving = settled && placed.cut
    val band = remember(content.leftColor, content.rightColor) {
        Brush.horizontalGradient(listOf(content.leftColor.copy(.17f), Color.Transparent, content.rightColor.copy(.17f)))
    }
    Layout(
        content = {
            Box(Modifier.layoutId(MARK)) { EventMark(ev, league, if (content.wide) 16.dp else 14.dp) }
            Box(Modifier.layoutId(LEFT_LOGO)) { TeamLogo(left, 28.dp) }
            Box(Modifier.layoutId(RIGHT_LOGO)) { TeamLogo(right, 28.dp) }
            if (moving) {
                Box(Modifier.layoutId(LEFT_NAME)) { MovingName(content.leftName) }
                Box(Modifier.layoutId(RIGHT_NAME)) { MovingName(content.rightName) }
                if (content.wide) Box(Modifier.layoutId(CHANNEL)) {
                    LiveText(content.channel.orEmpty(), color = SportsLook.Dim, size = 11.sp, marquee = true)
                }
            }
        },
        modifier = modifier
            .semantics {
                text = AnnotatedString(listOfNotNull(content.title, content.badgeText.takeIf { content.badge != null },
                    content.leftName, content.leftScore, content.rightName, content.rightScore,
                    content.time, content.note, content.channel).joinToString(", "))
            }
            .drawBehind { paint(placed, band) }
    ) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        placed.clear()
        var cut = false
        val loose = Constraints(maxWidth = w, maxHeight = h)
        var mark: androidx.compose.ui.layout.Placeable? = null
        var logoL: androidx.compose.ui.layout.Placeable? = null
        var logoR: androidx.compose.ui.layout.Placeable? = null
        for (m in measurables) when (m.layoutId) {
            MARK -> mark = m.measure(loose)
            LEFT_LOGO -> logoL = m.measure(loose)
            RIGHT_LOGO -> logoR = m.measure(loose)
        }
        val markW = mark!!.width
        fun write(value: String, style: TextStyle, maxW: Int, maxH: Int, clip: Boolean = false): TextLayoutResult =
            type.measurer.measure(value, style, if (clip) TextOverflow.Clip else TextOverflow.Ellipsis, true, 1,
                constraints = Constraints(maxWidth = maxW.coerceAtLeast(0), maxHeight = maxH.coerceAtLeast(0)))
        fun put(t: TextLayoutResult, x: Int, y: Int) { placed.texts += PlacedText(t, x, y) }

        val headH = (if (content.wide) 25.dp else 21.dp).roundToPx()
        val markX: Int
        var channelX = 0
        var channelW = 0
        if (content.wide) {
            val pad = 12.dp.roundToPx(); val gap = 6.dp.roundToPx()
            markX = pad
            var x = pad + markW + gap
            val end = w - pad
            val title = write(content.title, type.style(SportsLook.Dim, 11.sp, FontWeight.Bold), end - x, headH)
            put(title, x, center(headH, title.size.height))
            x += title.size.width + gap
            if (content.reminder) {
                val bell = write("🔔", type.style(PAPER, 11.sp, FontWeight.Normal), end - x, headH)
                put(bell, x, center(headH, bell.size.height))
                x += bell.size.width + gap
            }
            // As in a Row: the fixed pieces take their room first, the channel gets the rest.
            var room = end - x
            var pill: TextLayoutResult? = null
            var pillW = 0
            val pillPadX = 6.dp.roundToPx(); val pillPadY = 2.dp.roundToPx(); val dot = 5.dp.roundToPx(); val dotGap = 4.dp.roundToPx()
            if (content.badge == FaceBadge.LIVE) {
                pill = write(content.badgeText, type.style(Color.White, 10.sp, FontWeight.Black),
                    room - 2 * pillPadX - dot - dotGap, headH - 2 * pillPadY)
                pillW = pill.size.width + 2 * pillPadX + dot + dotGap
                room -= pillW + gap
            }
            val time = write(content.time, type.style(content.accent, 12.sp, FontWeight.Bold), min(room, 134.dp.roundToPx()), headH)
            val timeX = end - time.size.width
            put(time, timeX, center(headH, time.size.height))
            var right = timeX - gap
            if (pill != null) {
                val px = right - pillW
                val ph = maxOf(pill.size.height, dot) + 2 * pillPadY
                val py = center(headH, ph)
                placed.pills += Pill(px, py, pillW, ph, SportsLook.Live.copy(.15f))
                placed.dot = Offset((px + pillPadX).toFloat(), (py + pillPadY + center(ph - 2 * pillPadY, dot)).toFloat())
                put(pill, px + pillPadX + dot + dotGap, py + pillPadY + center(ph - 2 * pillPadY, pill.size.height))
                right = px - gap
            }
            channelX = x
            channelW = (right - x).coerceAtLeast(0)
            if (!moving) content.channel?.takeIf { it.isNotEmpty() }?.let {
                val c = write(it, type.style(SportsLook.Dim, 11.sp, FontWeight.Normal), channelW, headH)
                if (c.hasVisualOverflow) cut = true
                put(c, x, center(headH, c.size.height))
            }
        } else {
            markX = 8.dp.roundToPx()
            val end = w - 7.dp.roundToPx()
            val x = markX + markW + 6.dp.roundToPx()
            var room = end - x
            if (content.badge != null) {
                val live = content.badge == FaceBadge.LIVE
                val padX = (if (live) 6.dp else 5.dp).roundToPx(); val padY = (if (live) 1.5.dp else 1.dp).roundToPx()
                val b = write(content.badgeText, type.style(Color.White, if (live) 9.sp else 8.sp, FontWeight.Black), room - 2 * padX, headH - 2 * padY)
                val bw = b.size.width + 2 * padX; val bh = b.size.height + 2 * padY
                val bx = end - bw; val by = center(headH, bh)
                placed.pills += if (live) Pill(bx, by, bw, bh, SportsLook.Live)
                    else Pill(bx, by, bw, bh, content.accent.copy(alpha = 0.16f), content.accent.copy(alpha = 0.6f))
                put(b, bx + padX, by + padY)
                room -= bw
            }
            val title = write(content.title, type.style(TITLE, 9.sp, FontWeight.SemiBold), room, headH)
            put(title, x, center(headH, title.size.height))

            // When and where, then the channel.
            val footTop = headH + 52.dp.roundToPx()
            val footH = h - footTop
            val foot = 8.dp.roundToPx(); val footEnd = w - 6.dp.roundToPx()
            val time = write(content.time, type.style(Color.White, 9.sp, FontWeight.Black), footEnd - foot, footH)
            put(time, foot, footTop + center(footH, time.size.height))
            var left2 = footEnd - foot - time.size.width
            content.channel?.let {
                val padX = 5.dp.roundToPx(); val padY = 1.dp.roundToPx()
                val c = write(it, type.style(Color.White, 8.sp, FontWeight.Black), min(left2, 72.dp.roundToPx()) - 2 * padX, footH - 2 * padY)
                val cw = c.size.width + 2 * padX; val ch = c.size.height + 2 * padY
                val cx = footEnd - cw; val cy = footTop + center(footH, ch)
                placed.pills += Pill(cx, cy, cw, ch, Color.White.copy(alpha = 0.1f))
                put(c, cx + padX, cy + padY)
                left2 -= cw
            }
            content.note?.let {
                val n = write(" · $it", type.style(SportsLook.Dim, 9.sp, FontWeight.Normal), left2, footH)
                put(n, foot + time.size.width, footTop + center(footH, n.size.height))
            }
        }

        // ---- the two teams
        val faceH = if (content.wide) h - headH else 52.dp.roundToPx()
        placed.bandTop = headH
        placed.bandHeight = faceH
        val centerW: Int
        val a = content.leftScore; val b = content.rightScore
        val middle: (Int) -> Unit
        if (a != null && b != null) {
            val digits = if (maxOf(a.length, b.length).let { it > 4 }) 14.sp else if (maxOf(a.length, b.length) > 2) 18.sp else 22.sp
            val most = min(w, 108.dp.roundToPx()); val pad = 5.dp.roundToPx()
            val one = write(a, type.score(digits), most - 2 * pad, faceH, clip = true)
            val oneW = one.size.width + 2 * pad
            val dash = write("–", type.style(SportsLook.Dim, digits, FontWeight.Normal), most - oneW, faceH)
            val two = write(b, type.score(digits), most - oneW - dash.size.width - 2 * pad, faceH, clip = true)
            val twoW = two.size.width + 2 * pad
            centerW = min(most, oneW + dash.size.width + twoW)
            middle = { x ->
                val innerH = maxOf(one.size.height, dash.size.height, two.size.height)
                val top = headH + center(faceH, innerH)
                fun lit(px: Int, t: TextLayoutResult, width: Int) {
                    placed.pills += Pill(px, top + center(innerH, t.size.height), width, t.size.height,
                        SportsLook.Flash.copy(alpha = 0.18f), SportsLook.Flash, 1.5.dp, 6.dp)
                }
                if (flashLeft) lit(x, one, oneW)
                if (flashRight) lit(x + oneW + dash.size.width, two, twoW)
                put(one, x + pad, top + center(innerH, one.size.height))
                put(dash, x + oneW, top + center(innerH, dash.size.height))
                put(two, x + oneW + dash.size.width + pad, top + center(innerH, two.size.height))
            }
        } else {
            val pad = 9.dp.roundToPx()
            val vs = write("VS", type.style(content.accent, 13.sp, FontWeight.Black), min(w, 108.dp.roundToPx()) - 2 * pad, faceH)
            centerW = vs.size.width + 2 * pad
            middle = { x -> put(vs, x + pad, headH + center(faceH, vs.size.height)) }
        }
        // A Row shares the leftover pixel out from the start.
        val free = w - centerW
        val half = (free / 2f).roundToInt()
        val spare = free - 2 * half
        val leftW = half + Integer.signum(spare)
        val rightW = free - leftW
        middle(leftW)
        val inset = 4.dp.roundToPx()
        val logoH = logoL!!.height
        val style = type.style(Color.White, 14.sp, FontWeight.ExtraBold, TextAlign.Center)
        val nameY = IntArray(2); val nameX = IntArray(2); val logoX = IntArray(2); val logoY = IntArray(2)
        val columns = intArrayOf(leftW, rightW)
        val origins = intArrayOf(0, leftW + centerW)
        val names = arrayOfNulls<androidx.compose.ui.layout.Placeable>(2)
        for (i in 0..1) {
            val inner = columns[i] - 2 * inset
            val logo = if (i == 0) logoL else logoR!!
            val textW: Int; val textH: Int
            if (moving) {
                val p = measurables.first { it.layoutId == (if (i == 0) LEFT_NAME else RIGHT_NAME) }
                    .measure(Constraints(maxWidth = inner.coerceAtLeast(0), maxHeight = (faceH - logoH).coerceAtLeast(0)))
                names[i] = p; textW = p.width; textH = p.height
            } else {
                val t = write(if (i == 0) content.leftName else content.rightName, style, inner, faceH - logoH)
                if (t.didOverflowWidth || t.isLineEllipsized(0)) cut = true
                textW = t.size.width; textH = t.size.height
                val top = (faceH - logoH - textH) / 2f
                put(t, origins[i] + inset + center(inner, textW), headH + (top + logoH).roundToInt())
            }
            val top = (faceH - logoH - textH) / 2f
            logoX[i] = origins[i] + inset + center(inner, logo.width)
            logoY[i] = headH + top.roundToInt()
            nameX[i] = origins[i] + inset + center(inner, textW)
            nameY[i] = headH + (top + logoH).roundToInt()
        }
        if (!moving) placed.cut = cut
        val channel = if (moving && content.wide) measurables.first { it.layoutId == CHANNEL }
            .measure(Constraints(minWidth = channelW, maxWidth = channelW, maxHeight = headH)) else null
        layout(w, h) {
            mark.place(markX, center(headH, mark.height))
            logoL.place(logoX[0], logoY[0])
            logoR!!.place(logoX[1], logoY[1])
            for (i in 0..1) names[i]?.place(nameX[i], nameY[i])
            channel?.place(channelX, center(headH, channel.height))
        }
    }
}

@Composable
private fun MovingName(name: String) = LiveText(name, color = Color.White, size = 14.sp,
    weight = FontWeight.ExtraBold, align = TextAlign.Center, marquee = true)

private val TITLE = Color(0xFFB4B9C6)
private val PAPER = Color(0xfff6faf9)

private fun DrawScope.paint(at: FaceLayout, band: Brush) {
    drawRect(band, Offset(0f, at.bandTop.toFloat()), Size(size.width, at.bandHeight.toFloat()))
    for (p in at.pills) {
        val corner = p.corner.toPx()
        drawRoundRect(p.fill, Offset(p.x.toFloat(), p.y.toFloat()), Size(p.w.toFloat(), p.h.toFloat()), CornerRadius(corner))
        if (p.line != null) {
            // Modifier.border's own sum: whole pixels, drawn inside the edge.
            val stroke = min(ceil(p.lineWidth.toPx()), ceil(min(p.w, p.h) / 2f))
            drawRoundRect(p.line, Offset(p.x + stroke / 2, p.y + stroke / 2), Size(p.w - stroke, p.h - stroke),
                CornerRadius((corner - stroke / 2).coerceAtLeast(0f)), Stroke(stroke))
        }
    }
    at.dot?.let { val r = 5.dp.roundToPx() / 2f; drawCircle(SportsLook.Live, r, it + Offset(r, r)) }
    for (t in at.texts) drawText(t.text, topLeft = Offset(t.x.toFloat(), t.y.toFloat()))
}
