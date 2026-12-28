package com.nuvio.tv
import android.app.Application
import android.graphics.*
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nuvio.tv.livetv.sports.*
import com.nuvio.tv.ui.theme.NuvioTheme
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

/** The one-piece card face against the card built from separate pieces, pixel by pixel. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="en-rUS-w960dp-h540dp-land-television-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SportsCardFaceTest {
    private val now = System.currentTimeMillis()

    private fun side(name: String, score: String?, home: Boolean, color: Long, rank: Int? = null) = Side(
        TeamInfo("football/nfl", name.take(3).uppercase(), name, name, name.take(3).uppercase(), null, color, null, null),
        score, null, false, home).let { if (rank != null) it.copy(collegeRank = rank) else it }

    private fun game(id: String, league: String, a: String, b: String, x: String?, y: String?, state: GameState,
                     start: Long = now - 3_600_000, subtitle: String? = null, status: String? = "3rd · 4:12", rank: Int? = null) =
        SportsEvent(id, league, start, true, state, "$a at $b", subtitle, status,
            side(a, x, false, 0xff254971, rank), side(b, y, true, 0xffda6a26), progress = .4f)

    private val games = listOf(
        game("live", "football/nfl", "Seahawks", "Rams", "24", "17", GameState.LIVE),
        game("three", "basketball/nba", "Spurs", "Knicks", "103", "98", GameState.LIVE, rank = 4),
        game("long", "football/nfl", "Northwestern Wildcats", "Massachusetts Minutemen", "7", "0", GameState.LIVE),
        game("cricket", "football/nfl", "India", "England", "245/6", "312", GameState.LIVE),
        game("runaway", "football/nfl", "India", "England", "245/6 & 188/9d", "312 & 120/4", GameState.LIVE),
        game("today", "hockey/nhl", "Kraken", "Canucks", null, null, GameState.PRE, now + 60_000, "Week 8 · Climate Pledge Arena, Seattle", null),
        game("tomorrow", "hockey/nhl", "Kings", "Sharks", null, null, GameState.PRE, now + 86_400_000, "Round 12 · Crypto.com Arena", null),
        game("later", "basketball/nba", "Celtics", "Bulls", null, null, GameState.PRE, now + 4 * 86_400_000L, "United Center", null),
        game("done", "basketball/nba", "Celtics", "Bulls", "110", "99", GameState.POST, now - 86_400_000, "TD Garden", "Final"),
        game("off", "basketball/nba", "Celtics", "Bulls", null, null, GameState.OFF, now, null, "Postponed"),
    )
    private val follows = SportsFollows(
        teams = listOf(FollowedTeam("football/nfl", "SEA", "Seahawks", "SEA", null, null)),
        reminders = listOf(SportsReminder("today", "Kraken at Canucks", now + 60_000)))
    private val channels = listOf("ESPN", null, "Fox Sports Regional Network Ultra HD", "")

    @Test fun oldAndNewFacesLookTheSame() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val style = EclipseStyle(activity, null, 1).also { it.refreshAppearance() }
        val view = androidx.compose.ui.platform.ComposeView(activity)
        activity.setContentView(view)
        var shown by mutableStateOf<@Composable () -> Unit>({})
        view.setContent {
            CompositionLocalProvider(LocalStyle provides style, LocalViewer provides "Viewer") {
                NuvioTheme { Box(Modifier.fillMaxSize().background(Color(0xff1c1c1f))) { shown() } }
            }
        }
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val quick = Canvas(Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888))
        val pixels = IntArray(1920 * 1080)
        fun shot(frames: Int = 4, then: () -> Unit = {}, content: @Composable () -> Unit): IntArray {
            shown = content
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            repeat(frames) { n ->
                if (n == 3) {  then(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
                view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
                view.layout(0, 0, 1920, 1080)
                // Compose lays out while drawing.
                quick.save(); quick.clipRect(0, 0, 1, 1); view.draw(quick); quick.restore()
            }
            bitmap.eraseColor(0); view.draw(Canvas(bitmap))
            bitmap.getPixels(pixels, 0, 1920, 0, 0, 1920, 1080)
            return pixels.clone()
        }
        @OptIn(ExperimentalLayoutApi::class)
        @Composable fun sheet(old: Boolean, wide: Boolean, hide: Boolean, channel: String?, settled: Boolean) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (ev in games) {
                    val league = SportsCatalog.league(ev.leagueId); val sport = league!!.sport; val sides = ev.ordered(sport)
                    if (wide) Box(Modifier.size(if (ev.id == "today") 330.dp else 437.dp, FIXTURE_HEIGHT)) {
                        if (old) FixturePieces(ev, follows, now, false, hide, false, channel, settled)
                        else FixtureBody(ev, follows, now, false, hide, false, channel, settled)
                    } else Column(Modifier.size(226.dp, 94.dp)) {
                        if (old) FollowingCardPieces(ev, league, sport, sides, null, follows, now, false, hide, channel, false, settled)
                        else FollowingCardBody(ev, league, sport, sides, null, follows, now, false, hide, channel, false, settled)
                    }
                }
            }
        }
        // A scrolling name never stops asking for frames, so the clock is stepped by hand.
        shot(4) {}
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        val report = StringBuilder()
        for (wide in listOf(false, true)) for (hide in listOf(false, true)) for (channel in channels) for (settled in listOf(false, true)) {
            // Settling happens on a card that is already on screen.
            var rest by mutableStateOf(false)
            val a = shot(8, { rest = settled }) { sheet(true, wide, hide, channel, rest) }
            val keep = if (!hide && channel == "ESPN") bitmap.copy(Bitmap.Config.ARGB_8888, false) else null
            rest = false
            shown = {}; shot(2) {}
            val b = shot(8, { rest = settled }) { sheet(false, wide, hide, channel, rest) }
            keep?.let {
                File("build/face-old-$wide-$settled.png").outputStream().use { o -> it.compress(Bitmap.CompressFormat.PNG, 100, o) }
                File("build/face-new-$wide-$settled.png").outputStream().use { o -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, o) }
            }
            shot(2) {}
            assertTrue("Nothing was drawn", a.distinct().size > 100)
            var off = 0; var worst = 0; val where = ArrayList<String>()
            for (i in a.indices) if (a[i] != b[i]) {
                val d = (0..2).maxOf { c -> abs((a[i] shr (8 * c) and 255) - (b[i] shr (8 * c) and 255)) }
                // Badge corners are painted directly instead of clipped: under 40 of 255 on a corner pixel.
                if (d > 40) { off++; if (where.size < 6) where += "${i % 1920},${i / 1920}:$d" }
                worst = maxOf(worst, d)
            }
            report.append("wide=$wide hide=$hide channel=$channel settled=$settled off=$off worst=$worst $where\n")
        }
        controller.pause().stop().destroy()
        // The old scrolling name sliced the last pixel off a name that fits exactly. That column is 5 pixels.
        val limit = Regex("settled=(\\w+) off=(\\d+)")
        for (line in report.lines().filter { it.isNotBlank() }) {
            val (settled, off) = limit.find(line)!!.destructured
            assertTrue(line, off.toInt() <= if (settled == "true") 8 else 0)
        }
    }
}
