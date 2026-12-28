package com.nuvio.tv.livetv.sports

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.nuvio.tv.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.ui.theme.NuvioTheme

// Blend every stop so the profile accent is visible even below the header glow.
internal fun sportsCharcoal(accent: Color) = listOf(
    accent.copy(alpha = .075f).compositeOver(Color(0xff232325)),
    accent.copy(alpha = .05f).compositeOver(Color(0xff19191b)),
    accent.copy(alpha = .035f).compositeOver(Color(0xff121214))
)

/** Eclipse sports background. Cache the brushes and keep the light outside the reading area. */
@Composable
internal fun Modifier.nightField(): Modifier {
    val accent = NuvioTheme.colors.Secondary
    return clipToBounds().drawWithCache {
        val center = Offset(size.width * .87f, -size.height * .47f)
        val r = size.minDimension * .93f
        val sky = Brush.verticalGradient(sportsCharcoal(accent))
        val glow = Brush.radialGradient(listOf(accent.copy(.09f), accent.copy(0f)), center, r * 1.52f)
        onDrawBehind {
            drawRect(sky)
            drawRect(glow)
            drawCircle(accent.copy(.085f), r, center, style = Stroke(1.dp.toPx()))
            drawCircle(accent.copy(.04f), r + 8.dp.toPx(), center, style = Stroke(3.dp.toPx()))
        }
    }
}

@Composable
internal fun NightHeading(title: String, detail: String? = null) {
    val tint = NuvioTheme.colors.Secondary
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(23.dp)) {
            drawArc(tint, 45f, 270f, false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            drawCircle(Color.White, 2.dp.toPx(), Offset(size.width * .91f, size.height * .46f))
        }
        Spacer(Modifier.width(11.dp))
        LiveText(title, Modifier.weight(1f), Color.White, 21.sp, FontWeight.ExtraBold)
        if (detail != null) LiveText(detail, color = tint, size = 13.sp, weight = FontWeight.Bold)
    }
}

/** A mirrored matchup reads in the same order on Schedule, Following and the game page. */
@Composable
internal fun FaceOff(
    ev: SportsEvent, sides: List<Side>, sport: Sport, hide: Boolean, modifier: Modifier,
    follows: SportsFollows? = null, large: Boolean = false, onTeam: ((Side) -> Unit)? = null,
    preGame: Map<String, PreGameTeam>? = null, focused: Boolean = false
) {
    val tint = NuvioTheme.colors.Secondary
    val scores = ev.hasScore && !hide
    val longest = if (scores) sides.maxOf { it.score.orEmpty().length } else 0
    val digits = when {
        longest > 4 -> if (large) 18.sp else 14.sp
        large -> if (longest > 2) 27.sp else 34.sp
        else -> if (longest > 2) 18.sp else 22.sp
    }
    val left = teamColor(sides.first().team)
    val right = teamColor(sides.last().team)
    val backdrop = remember(left, right, large) {
        val alpha = if (large) .29f else .17f
        Brush.horizontalGradient(listOf(left.copy(alpha), Color.Transparent, right.copy(alpha)))
    }
    Row(modifier.background(backdrop), verticalAlignment = Alignment.CenterVertically) {
        sides.forEachIndexed { i, side ->
            if (i == 1) {
                Row(Modifier.widthIn(max = if (large) 150.dp else 108.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    if (scores) {
                        ScoreLabel(ev.id, sides[0].score.orEmpty(), false, digits, sides[0].team.id)
                        LiveText("–", color = SportsLook.Dim, size = digits)
                        ScoreLabel(ev.id, side.score.orEmpty(), false, digits, side.team.id)
                    } else LiveText("VS", Modifier.padding(horizontal = 9.dp), tint, if (large) 19.sp else 13.sp, FontWeight.Black)
                }
            }
            val team = side.team
            val mine = follows?.followsTeam(ev.leagueId, team.id) == true
            val pick = if (onTeam != null) Modifier.teamSelectable { onTeam(side) } else Modifier
            Column(Modifier.weight(1f).fillMaxHeight().then(pick).padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TeamLogo(team, if (large) 42.dp else 28.dp)
                    if (side.onOffense && ev.state == GameState.LIVE && !hide) OffensiveMarker(sport, side, 13.sp)
                }
                LiveText((if (mine) "★ " else "") + side.rankedName(), color = Color.White,
                    size = if (large) 17.sp else 14.sp, weight = FontWeight.ExtraBold,
                    align = TextAlign.Center, marquee = focused)
                if (large && !hide) {
                    val stats = preGame?.get(team.id)
                    if (stats != null) PreGameTeamStats(stats, false)
                    else side.record?.let { LiveText(it, color = SportsLook.Dim, size = 11.sp) }
                }
            }
        }
    }
}

@Composable
internal fun FixtureBody(ev: SportsEvent, follows: SportsFollows, now: Long, use24h: Boolean,
                         hide: Boolean, playing: Boolean, channel: String?, focused: Boolean) {
    val league = SportsCatalog.league(ev.leagueId)
    val sides = remember(ev, league) { ev.ordered(league?.sport ?: Sport.OTHER) }
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    if (!plainFace(ev, sides, playing, hide, rtl)) {
        FixturePieces(ev, follows, now, use24h, hide, playing, channel, focused)
        return
    }
    val accent = NuvioTheme.colors.Secondary
    val live = stringResource(R.string.home_hero_live)
    val time = cardTime(ev, now, use24h, hide)
    val content = remember(ev, league, sides, follows, time, hide, channel, accent, live,
        teamColor(sides[0].team), teamColor(sides[1].team)) {
        faceContent(ev, sides, follows, hide, wide = true, title = league?.short.orEmpty(), time = time, note = null,
            channel = channel, badge = if (ev.state == GameState.LIVE) FaceBadge.LIVE else null, badgeText = live,
            reminder = follows.reminders.any { it.eventId == ev.id }, accent = accent)
    }
    SportsCardFace(content, ev, league, sides[0].team, sides[1].team, focused, Modifier.fillMaxSize())
}

/** The Schedule card from separate pieces. See [FollowingCardPieces]. */
@Composable
internal fun FixturePieces(ev: SportsEvent, follows: SportsFollows, now: Long, use24h: Boolean,
                         hide: Boolean, playing: Boolean, channel: String?, focused: Boolean) {
    val league = SportsCatalog.league(ev.leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val sides = remember(ev, sport) { ev.ordered(sport) }
    val accent = NuvioTheme.colors.Secondary
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(25.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EventMark(ev, league, 16.dp)
            LiveText(league?.short.orEmpty(), color = SportsLook.Dim, size = 11.sp, weight = FontWeight.Bold)
            if (playing) PlayingBadge()
            if (follows.reminders.any { it.eventId == ev.id }) LiveText("🔔", size = 11.sp)
            LiveText(channel.orEmpty(), Modifier.weight(1f), SportsLook.Dim, 11.sp, marquee = focused)
            if (ev.state == GameState.LIVE) {
                Row(Modifier.background(SportsLook.Live.copy(.15f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(5.dp).background(SportsLook.Live, androidx.compose.foundation.shape.CircleShape))
                    LiveText(stringResource(R.string.home_hero_live), color = Color.White,
                        size = 10.sp, weight = FontWeight.Black)
                }
            }
            LiveText(cardTime(ev, now, use24h, hide), color = accent,
                size = 12.sp, weight = FontWeight.Bold, modifier = Modifier.widthIn(max = 134.dp))
        }
        if (sides.size == 2) FaceOff(ev, sides, sport, hide, Modifier.fillMaxWidth().weight(1f), follows, focused = focused)
        else EventBand(ev, league, sport, Modifier.fillMaxSize(), scroll = focused)
    }
}
