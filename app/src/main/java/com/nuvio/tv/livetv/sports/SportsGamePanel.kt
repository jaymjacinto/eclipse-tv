// Eclipse TV Sports port, 2026-12-24. See SPORTS-HUB.md for attribution and modifications.
package com.nuvio.tv.livetv.sports

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
@Composable
internal fun EventsView(moments: List<GameMoment>, incidents: List<MatchIncident>, plays: List<ScoringPlay>, home: TeamInfo?, away: TeamInfo?, sport: Sport?) {
    if (moments.isNotEmpty()) {
        EventsHeading(stringResource(R.string.iptv_sports_newest_first))
        withExtraMoments(moments, incidents, home?.id).asReversed().forEach { m -> MomentRow(m, if (m.home == true) home else if (m.home == false) away else null) }
        return
    }
    // Hockey, basketball, baseball and the rest: what the feed reports (scores, penalties, subs…).
    if (incidents.isNotEmpty()) {
        EventsHeading(stringResource(R.string.iptv_sports_newest_first))
        incidents.asReversed().take(MAX_EVENT_ROWS).forEach { i -> IncidentRow(i, teamOf(i, home, away), sport) }
        return
    }
    // Other sports: the scoring plays (touchdowns, goals, runs…), newest first.
    EventsHeading(stringResource(R.string.iptv_sports_scoring_newest_first))
    plays.asReversed().forEach { p -> PlayRow(p, sport) }
}

/**
 * The game panel's Events tab as list rows, newest first, the same as [EventsView]. Each row is
 * keyed by its place counted from the oldest, so a refresh that adds new plays only builds those.
 */
private fun LazyListScope.eventRows(moments: List<GameMoment>, incidents: List<MatchIncident>, plays: List<ScoringPlay>, home: TeamInfo?, away: TeamInfo?, sport: Sport?) {
    if (moments.isNotEmpty()) {
        val rows = withExtraMoments(moments, incidents, home?.id)
        item(key = "ev:head") { EventsHeading(stringResource(R.string.iptv_sports_newest_first)) }
        items(rows.size, key = { "ev:m" + (rows.size - 1 - it) }) { i ->
            val m = rows[rows.size - 1 - i]
            MomentRow(m, if (m.home == true) home else if (m.home == false) away else null)
        }
        return
    }
    if (incidents.isNotEmpty()) {
        val rows = incidents.takeLast(MAX_EVENT_ROWS)
        item(key = "ev:head") { EventsHeading(stringResource(R.string.iptv_sports_newest_first)) }
        items(rows.size, key = { "ev:i" + (incidents.size - 1 - it) }) { i -> rows[rows.size - 1 - i].let { IncidentRow(it, teamOf(it, home, away), sport) } }
        return
    }
    item(key = "ev:head") { EventsHeading(stringResource(R.string.iptv_sports_scoring_newest_first)) }
    items(plays.size, key = { "ev:p" + (plays.size - 1 - it) }) { i -> PlayRow(plays[plays.size - 1 - i], sport) }
}

private fun teamOf(i: MatchIncident, home: TeamInfo?, away: TeamInfo?): TeamInfo? =
    when (i.teamId) { null -> null; home?.id -> home; away?.id -> away; else -> null }

@Composable
private fun EventsHeading(text: String) {
    LiveText(text, color = SportsLook.Dim, size = 11.sp, weight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 4.dp))
}

@Composable
private fun PlayRow(p: ScoringPlay, sport: Sport?) {
    val text = when (p.textCode) {
        "goal" -> stringResource(R.string.iptv_sports_moment_goal)
        "score" -> stringResource(R.string.iptv_sports_play_score)
        else -> p.text
    } + (p.assist?.let { " " + stringResource(R.string.iptv_sports_moment_assist, it) } ?: "") +
        (if (p.unassisted) " " + stringResource(R.string.iptv_sports_moment_unassisted) else "")
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        LiveText(p.clock, color = Color(0xFFC9CCD6), size = 11.sp, weight = FontWeight.Bold, modifier = Modifier.width(74.dp))
        LiveText(p.teamAbbr.orEmpty(), color = Color.White, size = 11.sp, weight = FontWeight.Black, modifier = Modifier.width(44.dp))
        LiveText(text, color = Color.White, size = 12.sp, maxLines = 2, modifier = Modifier.weight(1f))
        if (p.awayScore != null && p.homeScore != null) {
            Spacer(Modifier.width(6.dp))
            LiveText(sport.scoreText(p.awayScore, p.homeScore), color = Color.White, size = 12.sp, weight = FontWeight.Black)
        }
    }
}

/** A tab held back by Score Delay: its details show once they're as old as the delay. */
@Composable
private fun CatchingUp() {
    LiveText(
        stringResource(R.string.iptv_sports_catching_up_delay),
        color = SportsLook.Dim, size = 13.sp, modifier = Modifier.padding(6.dp)
    )
}

@Composable
private fun MomentRow(m: GameMoment, team: TeamInfo?) {
    if (m.kind == MomentKind.BREAK) {
        val breakText = when (m.breakCode) {
            "halftime" -> stringResource(R.string.iptv_sports_break_halftime)
            "second_half" -> stringResource(R.string.iptv_sports_break_second_half)
            "extra_time" -> stringResource(R.string.iptv_sports_break_extra_time)
            "penalties" -> stringResource(R.string.iptv_sports_break_penalties)
            "full_time" -> stringResource(R.string.iptv_sports_break_full_time)
            else -> m.title
        }
        LiveText(
            breakText.uppercase(), color = SportsLook.Dim, size = 10.sp, weight = FontWeight.Black,
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), align = TextAlign.Center
        )
        return
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(if (m.kind == MomentKind.GOAL) (if (com.nuvio.tv.livetv.ui.ModernLook.on) Color.White.copy(alpha = 0.05f) else Color(0xFF7FD99A).copy(alpha = 0.10f)) else Color.Transparent)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val modern = com.nuvio.tv.livetv.ui.ModernLook.on
        LiveText(m.clock, color = Color(0xFFC9CCD6), size = 12.sp, weight = FontWeight.Bold, modifier = Modifier.width(52.dp))
        Box(Modifier.width(46.dp), contentAlignment = Alignment.CenterStart) {
            when (m.kind) {
                MomentKind.GOAL -> if (modern) SportsBadge(stringResource(R.string.iptv_sports_badge_goal), Color(0xFFE8EEFC), Color(0xFF16243F))
                    else SportsBadge(stringResource(R.string.iptv_sports_badge_goal), Color(0xFF7FD99A), SportsLook.Ink)
                MomentKind.SUB -> SportsBadge(stringResource(R.string.iptv_sports_badge_sub), Color(0xFF2A3448), Color(0xFFC9D0DC))
                MomentKind.YELLOW -> Box(Modifier.padding(start = 12.dp).size(width = 13.dp, height = 18.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFF2C230)))
                MomentKind.RED -> Box(Modifier.padding(start = 12.dp).size(width = 13.dp, height = 18.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFE5483C)))
                MomentKind.INJURY -> SportsBadge(stringResource(R.string.iptv_sports_badge_inj), Color(0xFF4A2A2E), Color(0xFFF0B8B8))
                MomentKind.TACTIC -> SportsBadge(stringResource(R.string.iptv_sports_badge_tac), Color(0xFF2A3448), Color(0xFFC9D0DC))
                MomentKind.BREAK -> Unit
            }
        }
        if (team != null) { TeamLogo(team, 20.dp); Spacer(Modifier.width(8.dp)) }
        Column(Modifier.weight(1f)) {
            val title = when (m.titleCode) {
                "goal" -> stringResource(R.string.iptv_sports_moment_goal)
                "substitution" -> stringResource(R.string.iptv_sports_moment_substitution)
                else -> m.title
            }
            LiveText(title, color = Color.White, size = 13.sp, weight = if (m.kind == MomentKind.GOAL) FontWeight.ExtraBold else FontWeight.SemiBold)
            val detail = listOfNotNull(
                if (m.ownGoal) stringResource(R.string.iptv_sports_moment_own_goal) else null,
                m.assist?.let { stringResource(R.string.iptv_sports_moment_assist, it) },
                m.offPlayer?.let { stringResource(R.string.iptv_sports_moment_off, it) },
                m.detail
            ).joinToString(" · ").ifBlank { null }
            detail?.let { LiveText(it, color = SportsLook.Dim, size = 11.sp) }
        }
    }
}

/**
 * Football and rugby: ESPN's key events, plus the injuries and tactical changes only the wider
 * match feed reports, each put in at its minute.
 */
internal fun withExtraMoments(moments: List<GameMoment>, incidents: List<MatchIncident>, homeId: String?): List<GameMoment> {
    val extra = incidents.mapNotNull { i ->
        val kind = when (i.kind) {
            MatchIncidentKind.INJURY -> MomentKind.INJURY
            MatchIncidentKind.TACTICAL_CHANGE -> MomentKind.TACTIC
            else -> return@mapNotNull null
        }
        GameMoment(i.clock, kind, i.teamId?.let { it == homeId }, i.text)
    }
    if (extra.isEmpty()) return moments
    val out = moments.toMutableList()
    for (m in extra) {
        val at = minuteOf(m.clock)
        if (at == null) { out += m; continue }
        val index = out.indexOfFirst { o -> (minuteOf(o.clock) ?: return@indexOfFirst false) > at }
        if (index < 0) out += m else out.add(index, m)
    }
    return out
}

/** "67'" → 67.0, "45'+2'" → 45.02; null when there's no minute (breaks). */
private val MINUTE = Regex("""(\d{1,3})\s*['’]?\s*(?:\+\s*(\d{1,2}))?""")

private fun minuteOf(clock: String): Double? {
    val m = MINUTE.find(clock) ?: return null
    return m.groupValues[1].toDouble() + (m.groupValues[2].toIntOrNull() ?: 0) / 100.0
}

@Composable
private fun IncidentRow(i: MatchIncident, team: TeamInfo?, sport: Sport?) {
    val scored = i.kind == MatchIncidentKind.SCORE
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(if (scored) Color(0xFF7FD99A).copy(alpha = 0.10f) else Color.Transparent)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LiveText(i.clock, color = Color(0xFFC9CCD6), size = 11.sp, weight = FontWeight.Bold, maxLines = 1, modifier = Modifier.width(64.dp))
        Box(Modifier.width(46.dp), contentAlignment = Alignment.CenterStart) {
            when (i.kind) {
                MatchIncidentKind.SCORE -> SportsBadge(stringResource(R.string.iptv_sports_badge_score), Color(0xFF7FD99A), SportsLook.Ink)
                MatchIncidentKind.SUBSTITUTION -> SportsBadge(stringResource(R.string.iptv_sports_badge_sub), Color(0xFF2A3448), Color(0xFFC9D0DC))
                MatchIncidentKind.INJURY -> SportsBadge(stringResource(R.string.iptv_sports_badge_inj), Color(0xFF4A2A2E), Color(0xFFF0B8B8))
                MatchIncidentKind.TACTICAL_CHANGE -> SportsBadge(stringResource(R.string.iptv_sports_badge_tac), Color(0xFF2A3448), Color(0xFFC9D0DC))
                MatchIncidentKind.YELLOW_CARD -> Box(Modifier.padding(start = 12.dp).size(width = 13.dp, height = 18.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFF2C230)))
                MatchIncidentKind.RED_CARD -> Box(Modifier.padding(start = 12.dp).size(width = 13.dp, height = 18.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFE5483C)))
                MatchIncidentKind.CARD -> Box(Modifier.padding(start = 12.dp).size(width = 13.dp, height = 18.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF9AA3B2)))
            }
        }
        if (team != null) { TeamLogo(team, 20.dp); Spacer(Modifier.width(8.dp)) }
        else if (i.teamAbbr != null) LiveText(i.teamAbbr, color = Color.White, size = 11.sp, weight = FontWeight.Black, modifier = Modifier.width(44.dp))
        LiveText(i.text, color = Color.White, size = 12.sp, weight = if (scored) FontWeight.ExtraBold else FontWeight.SemiBold, maxLines = 2, modifier = Modifier.weight(1f))
        if (i.awayScore != null && i.homeScore != null) {
            Spacer(Modifier.width(6.dp))
            LiveText(sport.scoreText(i.awayScore, i.homeScore), color = Color.White, size = 12.sp, weight = FontWeight.Black)
        }
    }
}

// Basketball feeds list every basket; the panel shows the latest ones.
private const val MAX_EVENT_ROWS = 60
