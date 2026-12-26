// Eclipse TV Sports port, 2026-12-24. See SPORTS-HUB.md for attribution and modifications.
package com.nuvio.tv.livetv.modern

import com.nuvio.tv.eclipseGlass
import com.nuvio.tv.livetv.sports.sportsPulse
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.nuvio.tv.livetv.ui.LiveCellColors
import com.nuvio.tv.livetv.ui.liveCellColors
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.livetv.sports.GameState
import com.nuvio.tv.livetv.sports.ScoreLabel
import com.nuvio.tv.livetv.sports.SportsCatalog
import com.nuvio.tv.livetv.sports.SportsEvent
import com.nuvio.tv.livetv.sports.SportsFollows
import com.nuvio.tv.livetv.sports.SportsLook
import com.nuvio.tv.livetv.sports.StateBadge
import com.nuvio.tv.livetv.sports.TeamLogo
import com.nuvio.tv.livetv.sports.bandColor

import com.nuvio.tv.livetv.sports.teamColor
import com.nuvio.tv.livetv.ui.LiveText
import com.nuvio.tv.livetv.ui.ModernLook
import com.nuvio.tv.ui.theme.NuvioTheme

/*
 * The shared pieces of the Modern Interface (Settings > Live TV > Look).
 * Everything here is flat colour and static drawing: no blur, nothing that animates by itself.
 * With Modern Interface off, none of these change anything.
 */
internal object ModernPrefs { const val scaleOn=true; const val cardGradient=true }
/** The Modern Interface's extra settings, copied in from LiveTvSettings by MainActivity. */
@Composable
internal fun ModernMatchCard(
    ev: SportsEvent,
    use24h: Boolean,
    hideScores: Boolean,
    focused: Boolean,
    modifier: Modifier = Modifier,
    playing: Boolean = false,
    follows: SportsFollows? = null,
    /** Fill the space given (the Sports strip's cards) instead of the 101 dp tall card. */
    fill: Boolean = false,
    /** A line along the bottom (the channel the game is on) instead of the game's status. */
    footer: String? = null
) {
    val league = SportsCatalog.league(ev.leagueId)
    val sides = if (league != null) ev.ordered(league.sport) else listOfNotNull(ev.away, ev.home)
    if (sides.size != 2) return
    val accent=NuvioTheme.colors.Secondary
    val shape=RoundedCornerShape(15.dp)
    val muted=Color(0xffb8bac5)
    val status=footer?.takeIf{it.isNotBlank()} ?: com.nuvio.tv.livetv.sports.displayStatus(LocalContext.current,ev,hideScores)
    Column(modifier.sportsPulse(focused).then(if(fill) Modifier.fillMaxSize() else Modifier.height(101.dp))
        .eclipseGlass(shape,accent,focused,playing).clip(shape)) {
        Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(if (fill) 74.dp else 82.dp).fillMaxHeight()
                .background(accent.copy(if (focused) .16f else .065f)).padding(horizontal = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)) {
                LiveText(league?.short ?: "SPORTS", color = accent, weight = FontWeight.Bold, size = 11.sp)
                StateBadge(ev, playing, use24h)
                if (!status.isNullOrBlank()) LiveText(status, color = muted, size = 11.sp, align = TextAlign.Center, maxLines = 2)
            }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                sides.forEachIndexed { index, side ->
                    if (index == 1) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(.08f)))
                    Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TeamLogo(side.team, if (fill) 21.dp else 25.dp)
                        LiveText(side.team.name, Modifier.weight(1f), color = Color.White, size = if (fill) 13.sp else 15.sp,
                            weight = FontWeight.SemiBold, marquee = focused)
                        if (follows?.followsTeam(ev.leagueId,side.team.id) == true) LiveText("★",color = accent,size = 11.sp)
                        if (!hideScores && ev.hasScore) ScoreLabel(ev.id,side.score.orEmpty(),dim=false,
                            size=if(fill)15.sp else 18.sp,teamId=side.team.id)
                    }
                }
            }
        }
        val progress = ev.progress
        if (ev.state == GameState.LIVE && progress != null && !hideScores) {
            Box(Modifier.fillMaxWidth().height(2.dp).background(Color.White.copy(.09f))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f,1f)).height(2.dp).background(accent))
            }
        }
    }
}
