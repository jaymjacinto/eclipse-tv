package com.nuvio.tv

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.components.NuvioScrollDefaults
import com.nuvio.tv.ui.util.dpadHoldScroll
import com.nuvio.tv.ui.util.dpadRepeatThrottle
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowChoreographer

/** The held Up and Down shared by Library, Search, Settings, stream lists and the rest. */
@RunWith(RobolectricTestRunner::class)
// Compose keeps one frame clock per class loader. Its own SDK keeps this apart from Capture's.
@Config(sdk = [33], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
@OptIn(ExperimentalFoundationApi::class)
class HoldScroll31Test {
    private var focused = ""
    private val clicked = mutableListOf<String>()
    private lateinit var activity: ComponentActivity
    private lateinit var view: ComposeView
    private val first = FocusRequester()

    private fun Modifier.card(name: String) = then(if (name == "0") Modifier.focusRequester(first) else Modifier)
        .onFocusChanged { if (it.isFocused) focused = name }.clickable { clicked += name }

    private val canvas = Canvas(Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888))

    private fun frame() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
        view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 1920, 1080)
        view.draw(canvas) // Compose lays out new rows while drawing
    }

    private var page by mutableStateOf<Pair<Int, @Composable () -> Unit>>(0 to {})

    private fun start() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        controller.windowFocusChanged(true)
        activity = controller.get()
        view = ComposeView(activity)
        activity.setContentView(view)
        view.setContent {
            val inputs = LocalInputModeManager.current
            CompositionLocalProvider(LocalBringIntoViewSpec provides NuvioScrollDefaults.smoothScrollSpec) {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.size(200.dp, 40.dp).card("header"))
                    key(page.first) { page.second() }
                }
            }
            LaunchedEffect(page.first) {
                inputs.requestInputMode(InputMode.Keyboard)
                while (page.first > 0 && focused != "0") { withFrameNanos { }; runCatching { first.requestFocus() } }
            }
        }
        repeat(10) { frame() }
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
    }

    private fun show(list: @Composable () -> Unit) {
        focused = ""
        page = page.first + 1 to list
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        repeat(20) { frame() }
        assertEquals("0", focused)
    }

    // One activity for every case. Compose keeps its frame clock for the whole process.
    @Test fun heldKeysOnEveryKindOfList() {
        start()
        listGlidesLandsOnScreenAndStopsAtItsEnds()
        okDuringAHoldOpensNothingAndALostReleaseStillLands()
        gridKeepsItsColumn()
        rowsOfCardsWithTailPaddingStopOnTheLastRow()
        guideGlideComesToRestOnItsRow()
        aHomeWithoutCardsReachesTheMenu()
    }

    private fun aHomeWithoutCardsReachesTheMenu() {
        var opened = 0
        val content = FocusRequester()
        focused = "0" // Nothing here reports a card.
        page = page.first + 1 to {
            CompositionLocalProvider(LocalEclipseMenu provides { opened++ }, LocalContentFocusRequester provides content) {
                com.nuvio.tv.ui.screens.home.EmptyHome("No add-ons")
            }
        }
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        repeat(20) { frame() }
        send(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_DOWN); send(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_UP); frame()
        assertEquals(0, opened)
        send(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.ACTION_DOWN); send(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.ACTION_UP); frame()
        assertEquals(1, opened)
    }

    /** The Live TV guide: every move ends still, on a whole row, with no input needed to stop it. */
    private fun guideGlideComesToRestOnItsRow() {
        val state = LazyListState()
        lateinit var glide: com.nuvio.tv.livetv.ui.GuideGlide
        show {
            val scope = rememberCoroutineScope()
            glide = remember { com.nuvio.tv.livetv.ui.GuideGlide(state, scope) }
            Box(Modifier.size(1.dp).card("0"))
            LazyColumn(Modifier.fillMaxWidth().height(330.dp), state, userScrollEnabled = false) {
                items(60) { Box(Modifier.fillMaxWidth().height(56.dp)) }
            }
        }
        fun spot() = state.firstVisibleItemIndex * 112 + state.firstVisibleItemScrollOffset
        fun settle(top: Int) {
            val from = spot()
            val sign = if (top * 112 >= from) 1 else -1
            var at = from
            repeat(60) {
                frame()
                assertTrue("Turned back from $at to ${spot()} on the way to row $top", (spot() - at) * sign >= 0)
                at = spot()
            }
            assertEquals("Row $top", top * 112, at)
            repeat(60) { frame(); assertEquals("Moved after coming to rest", at, spot()) }
            assertFalse(state.isScrollInProgress)
        }
        // One press down, one up, then a held key that keeps moving the destination.
        glide.to(1, 5); settle(1)
        glide.to(2, 6); settle(2)
        glide.to(1, 1); settle(1)
        for (n in 2..20) { glide.to(n, n + 2); repeat(4) { frame() } }
        settle(20)
        // Reversing halfway through a row still ends on a whole one.
        glide.to(24, 26); repeat(6) { frame() }
        glide.to(18, 20); repeat(8) { frame() }
        settle(18)
        // Both ends of the channel list.
        glide.to(0, 0); settle(0)
    }

    private fun send(key: Int, action: Int, repeat: Int = 0) {
        val now = SystemClock.uptimeMillis()
        activity.dispatchKeyEvent(KeyEvent(now, now, action, key, repeat))
    }

    /** Holds [key], checks every frame moves one way, and returns once everything settles. */
    private fun hold(key: Int, repeats: Int, position: () -> Int, release: Boolean = true) {
        val sign = if (key == KeyEvent.KEYCODE_DPAD_DOWN) 1 else -1
        var at = position()
        fun step() {
            frame()
            val now = position()
            // Home's spring settles with a pixel or two of give.
            assertTrue("Moved back from $at to $now", (now - at) * sign >= -4)
            at = now
        }
        send(key, KeyEvent.ACTION_DOWN)
        repeat(20) { step() }
        repeat(repeats) { send(key, KeyEvent.ACTION_DOWN, it + 1); repeat(3) { step() } }
        if (release) send(key, KeyEvent.ACTION_UP)
        repeat(90) { step() }
    }

    private fun spot(s: LazyListState) = s.firstVisibleItemIndex *
        (s.layoutInfo.visibleItemsInfo.first().size + s.layoutInfo.mainAxisItemSpacing) + s.firstVisibleItemScrollOffset

    private fun listGlidesLandsOnScreenAndStopsAtItsEnds() {
        val state = LazyListState()
        show {
            LazyColumn(Modifier.dpadHoldScroll(state).fillMaxSize(), state, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(80) { Box(Modifier.fillMaxWidth().height(60.dp).card("$it")) }
            }
        }
        hold(KeyEvent.KEYCODE_DPAD_DOWN, 20, { spot(state) })
        val landed = focused.toInt()
        assertTrue("Landed on $landed", landed in 8..30)
        val row = state.layoutInfo.visibleItemsInfo.first { it.index == landed }
        // Home's line is 42% of the way down.
        assertEquals(state.layoutInfo.viewportSize.height * .42f, row.offset + row.size / 2f, 14f)
        hold(KeyEvent.KEYCODE_DPAD_DOWN, 160, { spot(state) })
        assertEquals("79", focused)
        hold(KeyEvent.KEYCODE_DPAD_UP, 180, { spot(state) })
        assertEquals("Held Up ran past the first row", "0", focused)
        // Letting go and pressing again still leaves the list.
        send(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.ACTION_DOWN); send(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.ACTION_UP)
        frame()
        assertEquals("header", focused)
    }

    private fun okDuringAHoldOpensNothingAndALostReleaseStillLands() {
        val state = LazyListState()
        show {
            LazyColumn(Modifier.dpadHoldScroll(state).fillMaxSize(), state) {
                items(80) { Box(Modifier.fillMaxWidth().height(90.dp).card("$it")) }
            }
        }
        send(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_DOWN)
        repeat(8) { send(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_DOWN, it + 1); repeat(3) { frame() } }
        send(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN); send(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_UP)
        repeat(60) { frame() }
        assertEquals(emptyList<String>(), clicked)
        val before = focused.toInt()
        assertTrue(before > 2)
        hold(KeyEvent.KEYCODE_DPAD_DOWN, 10, { spot(state) }, release = false)
        assertTrue(focused.toInt() > before + 3)
        assertTrue(state.layoutInfo.visibleItemsInfo.any { it.index == focused.toInt() })
    }

    private fun gridKeepsItsColumn() {
        val state = LazyGridState()
        show {
            LazyVerticalGrid(GridCells.Fixed(6), Modifier.dpadHoldScroll(state).dpadRepeatThrottle().fillMaxSize(), state,
                verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(300) { Box(Modifier.fillMaxWidth().height(190.dp).card("$it")) }
            }
        }
        repeat(3) { send(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.ACTION_DOWN); send(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.ACTION_UP); frame() }
        assertEquals("3", focused)
        fun at() = state.firstVisibleItemIndex / 6 * 404 + state.firstVisibleItemScrollOffset
        hold(KeyEvent.KEYCODE_DPAD_DOWN, 20, ::at)
        assertTrue(focused.toInt() > 40)
        assertEquals("Landed on $focused", 3, focused.toInt() % 6)
        assertTrue(state.layoutInfo.visibleItemsInfo.any { it.index == focused.toInt() && it.offset.y >= 0 })
        hold(KeyEvent.KEYCODE_DPAD_UP, 60, ::at)
        assertEquals("3", focused)
    }

    private fun rowsOfCardsWithTailPaddingStopOnTheLastRow() {
        val state = LazyListState()
        show {
            LazyColumn(Modifier.dpadHoldScroll(state).fillMaxSize(), state, contentPadding = PaddingValues(bottom = 400.dp)) {
                items(20) { row ->
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(12) { Box(Modifier.size(150.dp, 220.dp).card(if (row == 0 && it == 0) "0" else "$row/$it")) }
                    }
                }
            }
        }
        hold(KeyEvent.KEYCODE_DPAD_DOWN, 12, { spot(state) })
        assertTrue(focused, focused.substringBefore('/').toInt() in 5..14)
        hold(KeyEvent.KEYCODE_DPAD_DOWN, 60, { spot(state) })
        assertTrue(focused, focused.startsWith("19/"))
        assertTrue(state.layoutInfo.visibleItemsInfo.isNotEmpty())
    }
}
