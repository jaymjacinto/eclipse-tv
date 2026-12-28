// Eclipse TV Sports port, 2026-12-24. See SPORTS-HUB.md for attribution and modifications.
package com.nuvio.tv.livetv.sports

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.formatClock
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.util.TimeZone

/*
 * My Teams as rows, like a TV app's home: the next big game (with the video window beside it),
 * then "Live & Upcoming", a row per team or country you follow, a row per league on your top bar,
 * and a row per whole league or sport you follow. Up and down between rows, left and right
 * through a row's games. The hub routes OK and hold according to Game Autoplay.
 */

/** Days from today to [ms]: 0 today, 1 tomorrow, -1 yesterday. CornerBadge compares this, never the translated word. */
internal fun dayDiff(ms: Long, now: Long): Int {
    val zone = TimeZone.getDefault()
    return localDayDiff(ms, now, zone)
}

internal fun localDayDiff(ms: Long, now: Long, zone: TimeZone): Int {
    // Apply each instant’s own UTC offset before flooring, even on 23/25-hour days.
    fun day(t: Long) = Math.floorDiv(t + zone.getOffset(t), 86_400_000L)
    return (day(ms) - day(now)).toInt()
}

/** "Today", "Tomorrow", "Yesterday", or "Sat 24 Oct". */
internal fun dayWord(context: Context, ms: Long, now: Long): String {
    return when (dayDiff(ms, now)) {
        0 -> context.getString(R.string.calendar_today)
        1 -> context.getString(R.string.calendar_tomorrow)
        -1 -> context.getString(R.string.calendar_yesterday)
        else -> com.nuvio.tv.livetv.ui.formatSportsDay(ms)
    }
}

/** When a game is, for a card's footer: the clock when it's on, "Today 8:00 PM", "FT · Sat 17 Oct". */
internal fun whenLabel(context: Context, ev: SportsEvent, now: Long, use24h: Boolean, hideScores: Boolean): String = when (ev.state) {
    GameState.LIVE -> cornerStatus(context, ev, use24h, hideScores)
    GameState.POST -> (displayStatus(context, ev, hideScores)?.takeIf { it.length <= 6 } ?: context.getString(R.string.iptv_sports_status_final)) + " · " + dayWord(context, ev.startMs, now)
    GameState.OFF -> (displayStatus(context, ev) ?: context.getString(R.string.iptv_sports_postponed)) + " · " + dayWord(context, ev.startMs, now)
    GameState.PRE -> dayWord(context, ev.startMs, now) + if (ev.hasTime) " " + formatClock(ev.startMs, use24h) else ""
}

@Composable
internal fun cardTime(ev: SportsEvent, now: Long, use24h: Boolean, hideScores: Boolean): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    return remember(context, locale, ev, now, use24h, hideScores) {
        whenLabel(context, ev, now, use24h, hideScores)
    }
}

/** The round or week from a game's subtitle ("Round 12", "Week 8"), and the rest (the ground). */
private fun splitSubtitle(ev: SportsEvent): Pair<String?, String?> {
    val parts = ev.subtitle?.split(" · ").orEmpty()
    val round = parts.firstOrNull { it.startsWith("Round ") || it.startsWith("Week ") || it.startsWith("Matchday ") }
    val rest = parts.filter { it != round }.lastOrNull()
    return round to rest
}

// ------------------------------------------------------------------ the page

/** Include the heading when bringing a clipped row back into view. */
private val ROW_TOP_INSET = 33.dp

/** The top half of My Sports: the big card (or the video window) and the table beside it. */
private val TOP_HEIGHT = 172.dp
internal const val ROW_PREVIEW_DELAY_MS = 160L
internal const val GLIDE_TAIL_MS = 300L

@OptIn(ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun MyTeamsRows(
    page: MyTeamsPage,
    loading: Boolean = false,
    /** Team key -> where it stands ("2nd in Premier League"), shown by its row's name. */
    places: Map<String, String> = emptyMap(),
    /** The sport picked on the top bar (null: everything you follow). */
    sport: Sport?,
    follows: SportsFollows,
    settings: SportsSettings,
    matches: Map<String, List<ChannelMatch>>,
    now: Long,
    use24h: Boolean,
    playingKey: String?,
    videoOn: Boolean,
    videoSlot: @Composable (Modifier) -> Unit,
    /** Something is playing in the video window: it takes the top left, the table stays beside it. */
    windowInUse: Boolean = false,
    /** For the table beside the big card (the highlighted game's league). */
    viewModel: SportsViewModel? = null,
    header: @Composable () -> Unit,
    columnState: LazyListState,
    rowState: (String, Int) -> LazyListState,
    requesterFor: (String) -> FocusRequester,
    lastFocus: String?,
    onFocusKey: (String) -> Unit,
    /** Put the highlight on the page (first visit, or back from a game); not when switching filters. */
    autoFocus: Boolean,
    returning: Boolean,
    onReturned: () -> Unit,
    /** Goes up each time My Sports (or a sport) is picked on the top bar: the highlight goes to the big card. */
    jumpToHero: Int = 0,
    onOpen: (SportsEvent) -> Unit,
    onQuickWatch: (SportsEvent) -> Unit,
    onPick: () -> Unit
) {
    val playingId = playingKey?.let { key ->
        val games = remember(page) { page.heroes + page.rows.flatMap { it.events } }
        val picked = SportsLaunch.pickedGame(key)
        remember(key, games, matches, now, picked) { playingEventId(key, games, matches, now, picked) }
    }
    fun playing(ev: SportsEvent) = ev.id == playingId
    fun channelOf(ev: SportsEvent) = matches[ev.id]?.firstOrNull()?.channel?.name ?: ev.broadcasts.firstOrNull()
    val heroes = page.heroes
    val context = androidx.compose.ui.platform.LocalContext.current
    var heroIndex by remember { mutableStateOf(0) }
    val heroAt = heroIndex.coerceIn(0, (heroes.size - 1).coerceAtLeast(0))
    val hero = heroes.getOrNull(heroAt)
    val heroReq = requesterFor("hero")
    // The top half follows the card you're on: the big card shows the highlighted row game (the
    // next big game again when the highlight goes back up to it), the table beside it its league.
    // A lazy row can be disposed while a vertical move is still animating.
    // Keep the last game ID for each row on the page, outside the recycled content.
    val lastOnRow = remember { HashMap<String, String>() }
    val navigation = rememberSportsNavigation(columnState, pinned = true)
    var previewId by remember { mutableStateOf<String?>(null) }
    val showVideo = videoOn && windowInUse
    // No big card while the window is in use: the highlight starts on the first row instead.
    val firstRowReq: () -> FocusRequester? = {
        page.rows.firstOrNull { it.events.isNotEmpty() }?.let { r ->
            requesterFor("${r.key}|${r.events[r.startAt(now)].id}")
        }
    }
    suspend fun focusTop(back: FocusRequester?): Boolean {
        val first = if (showVideo) firstRowReq() else heroReq
        return requestSportsFocus(back, first) || requestSportsFocus(heroReq, firstRowReq())
    }
    // A video can replace the focused hero. Move down when the first row attaches.
    var heroFocused by remember { mutableStateOf(false) }
    LaunchedEffect(showVideo) {
        if (!showVideo || !heroFocused) return@LaunchedEffect
        heroFocused = false
        requestSportsFocus(firstRowReq())
    }
    var focusedOnce by remember { mutableStateOf(false) }
    var handledJump by remember { mutableIntStateOf(0) }
    LaunchedEffect(loading, hero != null, page.rows.isNotEmpty(), jumpToHero) {
        if (loading) return@LaunchedEffect
        val jump = jumpToHero != handledJump
        if (!jump && (focusedOnce || !autoFocus)) return@LaunchedEffect
        if (!jump && hero == null && page.rows.isEmpty() && !follows.isEmpty) return@LaunchedEffect
        val back = if (!jump && returning) lastFocus?.let { requesterFor(it) } else null
        if (focusTop(back)) {
            handledJump = jumpToHero
            focusedOnce = true
            if (!jump) onReturned()
        }
    }

    // Stops above the hint line at the bottom, so it never sits over a row.
    Column(Modifier.fillMaxSize().padding(start = 38.dp, end = 38.dp, top = 10.dp, bottom = SportsSpace.Bottom)) {
        header()
        // 12dp under the top bar, the same as every Sports page (the bar keeps 2dp of its own).
        Spacer(Modifier.height(SportsSpace.RowGap + SportsSpace.RowPad))
        FollowingPanel {
            val preview = previewId?.let { page.byId[it] }
            val shownEv = preview ?: hero
            // The big card changes first and the table right behind it, so one frame never builds both.
            val tableEv = shownEv?.let { oneFrameLater(it) }
            if (loading) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    com.nuvio.tv.livetv.ui.LoadingSpinner()
                }
            } else if (showVideo) {
                // Something playing: the window on the left, the highlighted game's table beside it.
                videoSlot(Modifier.fillMaxHeight().aspectRatio(16f / 9f))
                shownEv?.let { ev ->
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        OneLine(
                            listOfNotNull(gameName(ev), whenLabel(context, ev, now, use24h, settings.hideScores)).joinToString("  ·  "),
                            Color.White, 13.sp, FontWeight.Black, Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 4.dp)
                        )
                        viewModel?.let { vm ->
                            GameTablePanel(
                                ev, matches[ev.id].orEmpty(), settings, vm, Modifier.fillMaxWidth().weight(1f),
                                rowH = 20.dp, channelsWhenHidden = true, now = now, use24h = use24h
                            )
                        }
                    }
                }
            } else if (hero != null && shownEv != null) {
                val previewing = preview != null
                HeroCard(
                    ev = shownEv,
                    index = if (previewing) 0 else heroAt,
                    count = if (previewing) 1 else heroes.size,
                    follows = follows,
                    now = now,
                    use24h = use24h,
                    hideScores = settings.hideScores,
                    channel = channelOf(shownEv),
                    playing = playing(shownEv),
                    reminded = follows.reminders.any { it.eventId == shownEv.id },
                    modifier = Modifier.weight(1.42f).fillMaxHeight().focusRequester(heroReq)
                        .onFocusChanged { heroFocused = it.isFocused; if (it.isFocused) { previewId = null; onFocusKey("hero") } },
                    // Round and round: past the last game back to the first (and left from the first to the last).
                    onStep = { d -> heroIndex = Math.floorMod(heroAt + d, heroes.size) },
                    onClick = { onOpen(hero) },
                    onLongClick = { onQuickWatch(hero) }
                )
                viewModel?.let { vm ->
                    Spacer(Modifier.width(16.dp))
                    GameTablePanel(
                        tableEv ?: shownEv, matches[(tableEv ?: shownEv).id].orEmpty(), settings, vm, Modifier.weight(1f).fillMaxHeight(),
                        rowH = 20.dp, channelsWhenHidden = true, now = now, use24h = use24h
                    )
                }
            } else {
                Column(
                    Modifier.weight(1f).fillMaxHeight().sportsFrame(false, accent = NuvioTheme.colors.Secondary).padding(18.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    LiveText(
                        when {
                            follows.isEmpty -> stringResource(R.string.iptv_sports_follow_empty)
                            sport != null -> stringResource(R.string.iptv_sports_nothing_in_sport_yet, stringResource(sport.labelRes))
                            else -> stringResource(R.string.iptv_sports_nothing_coming_yet)
                        },
                        size = 18.sp, weight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(10.dp))
                    SportsAction(stringResource(R.string.iptv_sports_follow_teams_leagues_action), modifier = Modifier.focusRequester(heroReq), onClick = onPick)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        SportsPinnedScrolling(leading = ROW_TOP_INSET) {
            LazyColumn(
                state = columnState,
                modifier = Modifier.weight(1f).sportsNavigation(navigation, 133.dp) { sign ->
                    // Several followed teams may have no games. Skip their empty headings on release.
                    val current = columnState.firstVisibleItemIndex
                    val rows = page.rows
                    val indices = if (sign > 0) rows.indices else rows.indices.reversed()
                    val next = indices.firstOrNull { (it - current) * sign >= 0 && rows[it].events.isNotEmpty() }
                        ?: indices.lastOrNull { rows[it].events.isNotEmpty() }
                    if (next != null) columnState.scrollToItem(next)
                }.keepFocusWhileHeld(horizontal = false),
                contentPadding = PaddingValues(bottom = 6.dp)
            ) {
                items(page.rows, key = { it.key }) { row ->
                    Column {
                        RowHeader(row, follows, row.team?.let { places[it.key] })
                        if (row.events.isEmpty()) {
                            LiveText(
                                stringResource(R.string.iptv_sports_no_games_for_yet, row.title),
                                color = SportsLook.Dim, size = 12.sp, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                            )
                        } else {
                            val start = remember(row, now) { row.startAt(now) }
                            val state = rowState(row.key, start)
                            val keyAt: (Int) -> String = { i -> "${row.key}|${row.events[i].id}" }
                            fun landing(): FocusRequester? {
                                val info = state.layoutInfo
                                val visible = info.visibleItemsInfo
                                val back = lastOnRow[row.key]?.let { id -> visible.firstOrNull { it.key == id } }
                                val card = back ?: visible.firstOrNull { it.index == start }
                                    ?: visible.firstOrNull { it.offset >= 0 && it.offset + it.size <= info.viewportEndOffset }
                                    ?: visible.firstOrNull()
                                return card?.index?.takeIf { it in row.events.indices }?.let { requesterFor(keyAt(it)) }
                            }
                            navigation.Register(row.key) { landing()?.tryRequestFocus() == true }
                            SportsPinnedScrolling {
                                LazyRow(
                                    state = state,
                                    // Coming back to a row: the exact game you left it on; the first
                                    // time: the game on now or next (not whichever is under the row above).
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRestorer { landing() ?: FocusRequester.Default }
                                        .focusGroup(),
                                    horizontalArrangement = Arrangement.spacedBy(SportsSpace.Card),
                                    contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 3.dp, bottom = 6.dp)
                                ) {
                                    itemsIndexed(row.events, key = { _, ev -> ev.id }) { i, ev ->
                                        val key = keyAt(i)
                                        val focusOwner = remember(ev.id) { Any() }
                                        androidx.compose.runtime.DisposableEffect(focusOwner) {
                                            onDispose { GameFocus.changed(focusOwner, ev, false) }
                                        }
                                        RowCard(
                                            navigation = navigation,
                                            ev = ev,
                                            follows = follows,
                                            now = now,
                                            use24h = use24h,
                                            hideScores = settings.hideScores,
                                            channel = channelOf(ev),
                                            playing = playing(ev),
                                            columnState = columnState,
                                            rowState = state,
                                            onPreview = { previewId = ev.id },
                                            modifier = Modifier
                                                .focusRequester(requesterFor(key))
                                                .onFocusChanged {
                                                    if (it.isFocused) { lastOnRow[row.key] = ev.id; onFocusKey(key) }
                                                    GameFocus.changed(focusOwner, ev, it.isFocused)
                                                }
                                                .steadyRowKeys(state, i, row.events.size) { j -> requesterFor(keyAt(j)) },
                                            onClick = { onOpen(ev) },
                                            onLongClick = { onQuickWatch(ev) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A row's heading: the team's badge (or the league's mark), its name, and how many games. */
@Composable
private fun RowHeader(row: SportsRow, follows: SportsFollows, place: String? = null) {
    Row(Modifier.fillMaxWidth().height(30.dp).padding(top = 6.dp, bottom = 2.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        when (row.kind) {
            SportsRow.Kind.UPCOMING -> Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(SportsLook.Live))
            SportsRow.Kind.TEAM -> row.team?.let { t ->
                TeamLogo(TeamInfo(t.leagueId, t.teamId, t.name, t.name, t.abbr, null, t.color, null, t.logo), 22.dp)
            }
            SportsRow.Kind.LEAGUE -> LeagueMark(row.league, 20.dp)
            SportsRow.Kind.WORD -> LiveText("★", color = Color(0xFFF5C400), size = 14.sp)
        }
        Spacer(Modifier.width(9.dp))
        LiveText(row.title, size = 15.sp, weight = FontWeight.Black)
        // Just to read (not a stop): where the team stands, from its league's table.
        place?.let { LiveText("  ·  $it", color = SportsLook.Dim, size = 12.sp, weight = FontWeight.Bold) }
        Spacer(Modifier.weight(1f))
        val ahead = if (row.kind == SportsRow.Kind.UPCOMING) 0 else remember(row.events) {
            row.events.count { it.state != GameState.POST }
        }
        LiveText(
            when (row.kind) {
                SportsRow.Kind.UPCOMING -> stringResource(R.string.iptv_sports_everything_followed)
                else -> if (ahead == 1) stringResource(R.string.iptv_sports_one_game_ahead) else stringResource(R.string.iptv_sports_games_ahead, ahead)
            },
            color = SportsLook.Dim, size = 11.sp, weight = FontWeight.Bold
        )
    }
}

// A settled highlight changes the panel. Keep that state read in its own composition
// scope so the vertical list and the other horizontal rows can stay as they are.
@Composable
private fun FollowingPanel(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().height(TOP_HEIGHT).background(SportsLook.Card.copy(.64f), SportsLook.Shape),
        content = content)
}

/** [value], one frame after it changes: heavy neighbours then never rebuild in the same frame. */
@Composable
private fun <T> oneFrameLater(value: T): T {
    var shown by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (shown != value) {
            androidx.compose.runtime.withFrameNanos { }
            shown = value
        }
    }
    return shown
}

// ------------------------------------------------------------------ cards

/**
 * A game in a row: the competition (and round) on top, the two teams on their colour bands with
 * the score, then when and where, and the channel. TODAY / TOMORROW / LIVE in the corner.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RowCard(
    navigation: SportsNavigation,
    ev: SportsEvent,
    follows: SportsFollows,
    now: Long,
    use24h: Boolean,
    hideScores: Boolean,
    channel: String?,
    playing: Boolean,
    columnState: LazyListState,
    rowState: LazyListState,
    onPreview: () -> Unit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    // Moving focus still updates the highlight immediately. Only a card you stay on
    // updates the large preview and standings after both lists finish moving.
    val highlighted = focused && !navigation.sliding
    var settled by remember(ev.id, highlighted) { mutableStateOf(false) }
    if (highlighted) {
        LaunchedEffect(ev.id, columnState, rowState) {
            delay(ROW_PREVIEW_DELAY_MS)
            // The glide's last stretch is under a couple of pixels. Do not hold the preview for it.
            kotlinx.coroutines.withTimeoutOrNull(GLIDE_TAIL_MS) {
                snapshotFlow { !columnState.isScrollInProgress && !rowState.isScrollInProgress }.first { it }
            }
            if (focused) { settled = true; onPreview() }
        }
    }
    val accent = NuvioTheme.colors.Secondary
    val league = SportsCatalog.league(ev.leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val sides = remember(ev, sport) { ev.ordered(sport) }
    val look = remember(ev, league) { if (sides.size != 2) eventLook(ev, league) else null }
    val premium = look?.premium == true
    Column(
        modifier
            .width(226.dp)
            .height(94.dp)
            .sportsFrame(highlighted, premium, accent, radius = 12.dp, scaleOnFocus = false)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        FollowingCardBody(ev, league, sport, sides, look, follows, now, use24h, hideScores, channel, playing, settled)
    }
}

// The focus frame changes on every D-pad step. Keep the match artwork, score and labels
// in a skippable scope until either the data changes or focus settles for a marquee.
@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.FollowingCardBody(
    ev: SportsEvent, league: League?, sport: Sport, sides: List<Side>, look: EventLook?,
    follows: SportsFollows, now: Long, use24h: Boolean, hideScores: Boolean,
    channel: String?, playing: Boolean, settled: Boolean
) {
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    if (!plainFace(ev, sides, playing, hideScores, rtl)) {
        FollowingCardPieces(ev, league, sport, sides, look, follows, now, use24h, hideScores, channel, playing, settled)
        return
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val (round, place) = remember(ev.subtitle) { splitSubtitle(ev) }
    val accent = NuvioTheme.colors.Secondary
    val time = cardTime(ev, now, use24h, hideScores)
    val content = remember(ev, league, sides, follows.teams, now, time, hideScores, channel, accent, context,
        teamColor(sides[0].team), teamColor(sides[1].team)) {
        val badge = when (ev.state) {
            GameState.LIVE -> FaceBadge.LIVE
            GameState.PRE -> when (dayDiff(ev.startMs, now)) { 0 -> FaceBadge.TODAY; 1 -> FaceBadge.TOMORROW; else -> null }
            else -> null
        }
        faceContent(
            ev, sides, follows, hideScores, wide = false,
            title = listOfNotNull(league?.name, roundText(context, ev, round)).joinToString(" · "),
            time = time, note = place ?: displayNote(context, ev), channel = channel.takeIf { !hideScores },
            badge = badge, badgeText = when (badge) {
                FaceBadge.LIVE -> context.getString(R.string.iptv_sports_live_badge)
                FaceBadge.TODAY -> context.getString(R.string.iptv_sports_today_badge)
                FaceBadge.TOMORROW -> context.getString(R.string.iptv_sports_tomorrow_badge)
                null -> ""
            }, reminder = false, accent = accent
        )
    }
    SportsCardFace(content, ev, league, sides[0].team, sides[1].team, settled, Modifier.fillMaxSize())
}

// The round or week in the language on screen, from the event's own number when the feed gave
// one; otherwise the part split out of the subtitle ("Matchday …" has no number to rebuild from).
private fun roundText(context: Context, ev: SportsEvent, written: String?): String? = when {
    ev.round != null -> context.getString(R.string.iptv_sports_round, ev.round)
    ev.week != null -> context.getString(R.string.iptv_sports_week, ev.week)
    else -> written
}

/** The same card from separate pieces: the look [SportsCardFace] matches, and the cards it leaves out. */
@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.FollowingCardPieces(
    ev: SportsEvent, league: League?, sport: Sport, sides: List<Side>, look: EventLook?,
    follows: SportsFollows, now: Long, use24h: Boolean, hideScores: Boolean,
    channel: String?, playing: Boolean, settled: Boolean
) {
    val premium = look?.premium == true
    val context = androidx.compose.ui.platform.LocalContext.current
    val (round, place) = remember(ev.subtitle) { splitSubtitle(ev) }
    val roundText = roundText(context, ev, round)
    Row(Modifier.fillMaxWidth().height(21.dp).padding(start = 8.dp, end = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        EventMark(ev, league, 14.dp)
        Spacer(Modifier.width(6.dp))
        OneLine(listOfNotNull(league?.name, roundText).joinToString(" · "), Color(0xFFB4B9C6), 9.sp, FontWeight.SemiBold, Modifier.weight(1f))
        CornerBadge(ev, now, playing)
    }
    if (sides.size == 2) {
        FaceOff(ev, sides, sport, hideScores, Modifier.fillMaxWidth().height(52.dp), follows, focused = settled)
    } else if (look != null) {
        val c = bandColor(look.color)
        Box(
            Modifier.fillMaxWidth().height(48.dp)
                .background(Brush.horizontalGradient(0f to c.copy(alpha = 0.92f), 0.72f to c.copy(alpha = 0.25f), 1f to c.copy(alpha = 0.04f)))
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Column {
                look.label?.let { LiveText(it, color = if (premium) Color(0xFFFFCE54) else Color.White.copy(alpha = 0.7f), size = 7.sp, weight = FontWeight.Black) }
                LiveText(look.headline, color = look.text, size = 15.sp, weight = FontWeight.Black, maxLines = 1, marquee = settled)
            }
        }
    }
    Row(Modifier.fillMaxWidth().weight(1f).padding(start = 8.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        LiveText(cardTime(ev, now, use24h, hideScores), color = Color.White, size = 9.sp, weight = FontWeight.Black)
        Box(Modifier.weight(1f)) {
            (place ?: displayNote(context, ev))?.let { OneLine(" · $it", SportsLook.Dim, 9.sp) }
        }
        if (!hideScores) channel?.let {
            LiveText(
                it,
                modifier = Modifier.widthIn(max = 72.dp).clip(RoundedCornerShape(5.dp)).background(Color.White.copy(alpha = 0.1f)).padding(horizontal = 5.dp, vertical = 1.dp),
                color = Color.White, size = 8.sp, weight = FontWeight.Black, maxLines = 1
            )
        }
    }
}

/** LIVE, PLAYING, TODAY or TOMORROW in a card's top corner. */
@Composable
private fun CornerBadge(ev: SportsEvent, now: Long, playing: Boolean) {
    val colors = NuvioTheme.colors
    when {
        playing -> PlayingBadge()
        ev.state == GameState.LIVE -> SportsBadge(stringResource(R.string.iptv_sports_live_badge), SportsLook.Live, Color.White)
        ev.state == GameState.PRE -> when (dayDiff(ev.startMs, now)) {
            0 -> OutlineBadge(stringResource(R.string.iptv_sports_today_badge), colors.Secondary)
            1 -> OutlineBadge(stringResource(R.string.iptv_sports_tomorrow_badge), colors.Secondary)
            else -> Unit
        }
        else -> Unit
    }
}

@Composable
private fun OutlineBadge(text: String, color: Color) {
    val shape = RoundedCornerShape(5.dp)
    LiveText(
        text,
        modifier = Modifier.clip(shape).background(color.copy(alpha = 0.16f)).border(1.dp, color.copy(alpha = 0.6f), shape).padding(horizontal = 5.dp, vertical = 1.dp),
        color = Color.White, size = 8.sp, weight = FontWeight.Black
    )
}

/**
 * Featured match with aligned scores and a broadcast panel. Left and right cycle games.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HeroCard(
    ev: SportsEvent,
    index: Int,
    count: Int,
    follows: SportsFollows,
    now: Long,
    use24h: Boolean,
    hideScores: Boolean,
    channel: String?,
    playing: Boolean,
    reminded: Boolean,
    modifier: Modifier,
    onStep: (Int) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val accent = NuvioTheme.colors.Secondary
    val context = androidx.compose.ui.platform.LocalContext.current
    val league = SportsCatalog.league(ev.leagueId)
    val sport = league?.sport ?: Sport.OTHER
    val sides = ev.ordered(sport)
    val mine = sides.firstOrNull { follows.followsTeam(ev.leagueId, it.team.id) }
    val label = when {
        ev.state == GameState.LIVE -> stringResource(R.string.iptv_sports_hero_live_now)
        ev.state == GameState.POST -> stringResource(R.string.iptv_sports_final_on_day, dayWord(context, ev.startMs, now).uppercase())
        mine != null -> stringResource(R.string.iptv_sports_next_for_team_day, mine.team.name.uppercase(), dayWord(context, ev.startMs, now).uppercase())
        else -> stringResource(R.string.iptv_sports_coming_up_day, dayWord(context, ev.startMs, now).uppercase())
    }
    val (round, place) = remember(ev.subtitle) { splitSubtitle(ev) }
    // The round or week in the language on screen, from the event's own number when the feed gave
    // one; otherwise the part split out of the subtitle ("Matchday …" has no number to rebuild from).
    val roundText = when {
        ev.round != null -> context.getString(R.string.iptv_sports_round, ev.round)
        ev.week != null -> context.getString(R.string.iptv_sports_week, ev.week)
        else -> round
    }
    Box(
        modifier
            .sportsFrame(focused, false, accent, radius = 16.dp)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    androidx.compose.ui.input.key.Key.DirectionLeft -> if (count > 1) { onStep(-1); true } else false
                    androidx.compose.ui.input.key.Key.DirectionRight -> if (count > 1) { onStep(1); true } else false
                    else -> false
                }
            }
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(33.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                EventMark(ev, league, 19.dp)
                Spacer(Modifier.width(7.dp))
                LiveText(label, Modifier.weight(1f),
                    color = if (ev.state == GameState.LIVE) SportsLook.Live else accent,
                    size = 12.sp, weight = FontWeight.Black)
                if (playing) PlayingBadge()
                if (reminded) LiveText("  🔔", size = 11.sp)
                if (count > 1) LiveText("    ◀    ${index+1} / $count    ▶", color = Color.White,
                    size = 12.sp, weight = FontWeight.Bold)
            }
            if (sides.size == 2) {
                FaceOff(ev, sides, sport, hideScores, Modifier.fillMaxWidth().weight(1f), follows,
                    large = true, focused = focused)
            } else EventBand(ev, league, sport, Modifier.fillMaxWidth().weight(1f), big = true, scroll = focused)
            Row(Modifier.fillMaxWidth().height(35.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LiveText(whenLabel(context, ev, now, use24h, hideScores), color = Color.White,
                    size = 13.sp, weight = FontWeight.Bold)
                OneLine(listOfNotNull(league?.name, roundText, place).joinToString("  ·  "),
                    SportsLook.Dim, 11.sp, FontWeight.Medium, Modifier.weight(1f))
                if (!hideScores) channel?.let {
                    LiveText(it, Modifier.widthIn(max = 128.dp), accent, 12.sp, FontWeight.Bold, marquee = focused)
                }
            }
        }
    }
}


@Composable
internal fun LeagueChip(league: League, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .height(32.dp)
            .clip(shape)
            .background(
                when {
                    selected -> NuvioTheme.colors.Secondary
                    focused -> SportsLook.CardRaised
                    else -> SportsLook.Card
                }
            )
            .border(if (focused) NuvioTheme.focusRing.border(2.dp) else androidx.compose.foundation.BorderStroke(1.dp, SportsLook.Border), shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(start = 5.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(22.dp).clip(RoundedCornerShape(11.dp)).background(if (selected) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
            LeagueMark(league, 18.dp)
        }
        Spacer(Modifier.width(6.dp))
        LiveText(league.short.takeIf { it.length <= 8 } ?: league.name, color = if (selected) NuvioTheme.colors.OnSecondary else Color.White, size = 12.sp, weight = FontWeight.ExtraBold, maxLines = 1)
    }
}

/** "Chelsea v Leeds United" (in the sport's order), or the event's own title (a race, a fight card). */
private fun gameName(ev: SportsEvent): String {
    val sport = SportsCatalog.league(ev.leagueId)?.sport ?: Sport.OTHER
    val sides = ev.ordered(sport)
    return if (sides.size == 2) sides.joinToString(if (sport.homeFirst) " v " else " at ") { it.team.name } else ev.title
}
