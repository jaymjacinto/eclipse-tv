package com.nuvio.tv

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ComposeView
import coil3.asImage
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nuvio.tv.core.profile.ProtectedProfilePreferences
import com.nuvio.tv.live.*
import com.nuvio.tv.livetv.ui.LiveTvGuideScreen
import com.nuvio.tv.livetv.ui.LiveTvViewModel
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.android.asCoroutineDispatcher
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*

/** The top bar on narrow screens, Manage visibility in the guide and each page of Live TV settings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class, qualifiers="en-rUS-w960dp-h540dp-land-television-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Menus33Test {
    private lateinit var activity: ComponentActivity
    private lateinit var view: ComposeView
    private lateinit var recomposer: Recomposer
    private lateinit var render: CoroutineScope
    private val frames = BroadcastFrameClock()
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER
    private val left = KeyEvent.KEYCODE_DPAD_LEFT
    private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val up = KeyEvent.KEYCODE_DPAD_UP
    private val down = KeyEvent.KEYCODE_DPAD_DOWN
    private val back = KeyEvent.KEYCODE_BACK

    @Before fun open() {
        // Load the native buffer classes here. A background thread that asks first cannot find them and ends the run.
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.ByteBuffer.allocateDirect(4))
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().also { it.windowFocusChanged(true) }.get()
        render = CoroutineScope(Handler(Looper.getMainLooper()).asCoroutineDispatcher() + frames)
        recomposer = Recomposer(render.coroutineContext)
        render.launch { recomposer.runRecomposeAndApplyChanges() }
        view = ComposeView(activity)
        view.setParentCompositionContext(recomposer)
        activity.setContentView(view)
    }
    @After fun close() { view.disposeComposition(); recomposer.cancel(); render.cancel() }

    private fun advance(ms: Long) {
        val main = Shadows.shadowOf(Looper.getMainLooper())
        repeat((ms / 16).toInt().coerceAtLeast(1)) {
            main.idleFor(16, TimeUnit.MILLISECONDS)
            Snapshot.sendApplyNotifications(); main.idle()
            frames.sendFrame(SystemClock.elapsedRealtimeNanos()); main.idle()
            // Compose lays out again only when its view does. On a TV that happens before each picture is drawn.
            view.forceLayout(); view.getChildAt(0)?.forceLayout()
            view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, 1920, 1080)
        }
    }
    /** Directory work runs on a real background thread, outside the virtual clock. */
    private fun settle(done: () -> Boolean) {
        for (i in 0 until 200) { if (done()) break; Thread.sleep(10); advance(16) }
        assertTrue("Timed out", done())
        advance(300)
    }
    private fun pause() { repeat(12) { Thread.sleep(15); advance(48) } }
    private fun press(key: Int, hold: Boolean = false) {
        val at = SystemClock.uptimeMillis()
        activity.dispatchKeyEvent(KeyEvent(at, at, KeyEvent.ACTION_DOWN, key, 0)); advance(48)
        if (hold) for (n in 1..14) {
            activity.dispatchKeyEvent(KeyEvent(at, SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, key, n, 0, 0, 0,
                if (n == 10) KeyEvent.FLAG_LONG_PRESS else 0))
            advance(50)
        }
        activity.dispatchKeyEvent(KeyEvent(at, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, key, 0)); advance(96)
    }
    private fun save(name: String) {
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun show(style: EclipseStyle, content: @Composable () -> Unit) {
        view.setContent {
            val input = LocalInputModeManager.current
            SideEffect { input.requestInputMode(InputMode.Keyboard) }
            CompositionLocalProvider(LocalStyle provides style) { NuvioTheme { content() } }
        }
        advance(400)
        view.requestFocus(); advance(100)
    }

    @Test fun topBarKeepsWholeNames() {
        val style = EclipseStyle(activity, null, 1)
        style.prefs.edit().putInt("accent", GRAPHITE).apply(); style.refreshAppearance()
        show(style) {
            val base = LocalDensity.current
            Column(Modifier.fillMaxSize().background(Color(0xFF2B2B38)), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((width, font) in listOf(960 to 1f, 960 to 1.15f, 960 to 1.3f, 853 to 1f, 800 to 1.15f, 720 to 1f)) {
                    CompositionLocalProvider(LocalDensity provides Density(base.density, font)) {
                        Box(Modifier.width(width.dp).background(Color(0xFF17171F))) { Top(com.nuvio.tv.ui.navigation.Screen.Home.route) }
                    }
                }
            }
        }
        save("menus-top-bar")
    }

    private fun <T> LiveStore.put(name: String, value: T) {
        val field = LiveStore::class.java.getDeclaredField("$name\$delegate").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") (field.get(this) as MutableState<T>).value = value
    }
    private fun store(style: EclipseStyle): LiveStore {
        activity.getSharedPreferences("live_guest_1", 0).edit().putBoolean("enabled", true).putBoolean("sportsVisible", true).commit()
        val vault = mockk<ProtectedProfilePreferences>(relaxed = true)
        every { vault.read(any(), any()) } returns "[]"
        val store = LiveStore(activity, style) { _, _, _ -> vault }
        val now = System.currentTimeMillis()
        fun station(name: String) = Station(name, name, null, listOf(Show(now - 1_200_000, now + 1_500_000, "$name Tonight"), Show(now + 1_500_000, now + 6_000_000, "$name Late")))
        val names = mapOf("Sports" to listOf("ACC Network", "Altitude Sports", "Altitude Sports 2", "Bein Sports", "Big 12 Studios", "Big Ten Network", "Billiard TV", "CBS Sports Golazo Network"),
            "US Cable" to listOf("Fuse", "FX", "FX Movie", "Game Show Network", "Get TV"), "Local" to listOf("KIRO", "KOMO"))
        val streams = names.flatMap { (group, list) -> list.map { Stream(it, group, "", it, null, "https://example.invalid/$it") } }
        settle { store.ready }
        store.put("sources", listOf(Source("Home playlist", "https://example.invalid/list.m3u"), Source("Guide", "https://example.invalid/g.xml", onlyGuide = true)))
        store.put("lineup", channels(streams, streams.map { station(it.id) }, emptyMap(), true))
        store.change(store.options.copy(preview = false, custom = mapOf("Mine" to emptyList())))
        store.change(store.options.copy(sort = 0, groupNames = mapOf("custom:Mine" to "My picks")))
        store.change(store.options.copy(favorites = listOf(store.lineup[0].key)))
        settle { store.directory.any { it.key == "list:Sports" } }
        return store
    }

    @Test fun visibilityModesBringEverythingBack() {
        val style = EclipseStyle(activity, null, 1)
        style.prefs.edit().putInt("accent", 2).apply(); style.refreshAppearance()
        val store = store(style)
        store.lastGroup = "list:Sports"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val vm = LiveTvViewModel(activity, store, scope)
        fun key(name: String) = store.lineup.first { it.main.name == name }.key
        try {
            show(style) {
                CompositionLocalProvider(LocalLive provides store, LocalSidebarExpanded provides false) {
                    Box(Modifier.fillMaxSize().background(Color(0xFF17171F)).padding(top = 60.dp)) { LiveTvGuideScreen({}, {}, vm) }
                }
            }
            pause()
            assertEquals("list:Sports", vm.uiState.value.selectedGroupId)

            // Categories: hold OK on a shortcut, hide two, save, then open it again.
            fun reach(group: String) {
                for (i in 0 until 4) if (vm.uiState.value.selectedGroupId != group) { press(up); pause(); }
                assertEquals(group, vm.uiState.value.selectedGroupId)
            }
            press(left); pause()
            reach("custom:Mine"); reach("sports")
            save("menus-sidebar")
            press(ok, hold = true); pause()
            save("menus-categories")
            assertTrue("Opening the list changes nothing", store.options.hiddenGroups.isEmpty())
            press(right); press(back); pause()
            assertTrue("Saving without changes hides nothing", store.options.hiddenGroups.isEmpty())
            press(ok, hold = true); pause()
            press(down); press(ok); press(down); press(down); press(ok)
            save("menus-categories-hidden")
            press(back); pause()
            save("menus-categories-saved")
            val hidden = store.options.hiddenGroups
            println("HIDDEN $hidden")
            assertEquals(2, hidden.size)
            press(up); pause(); press(ok, hold = true); pause()
            save("menus-categories-again")
            press(right); press(back); pause()
            assertTrue("Show all brings every category back", store.options.hiddenGroups.isEmpty())

            // Channels: a group with every channel hidden still offers the way back.
            vm.selectGroup("custom:Mine")
            store.change(store.options.copy(custom = mapOf("Mine" to listOf(key("Fuse"), key("FX"), key("KIRO"))),
                hidden = setOf(key("Fuse"), key("FX"), key("KIRO"))))
            pause(); press(right); pause(); pause()
            save("menus-channels-all-hidden")
            press(ok); pause()
            save("menus-channels-manage")
            press(ok); press(back); pause()
            assertEquals(setOf(key("FX"), key("KIRO")), store.options.hidden)
            save("menus-channels-saved")
        } finally { scope.cancel() }
    }

    // One profile saves up to 1,500 channel choices. Going over used to drop every change without a word.
    @Test fun tooManyHiddenChannelsKeepTheListOpen() {
        val style = EclipseStyle(activity, null, 1)
        val store = store(style)
        store.lastGroup = "custom:Mine"
        val mine = store.lineup.take(3).map { it.key }
        store.change(store.options.copy(custom = mapOf("Mine" to mine), hidden = mine.toSet()))
        settle { store.directory.first { it.key == "all" }.index(mine[0]) == -1 }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val vm = LiveTvViewModel(activity, store, scope)
        try {
            show(style) {
                CompositionLocalProvider(LocalLive provides store, LocalSidebarExpanded provides false) {
                    Box(Modifier.fillMaxSize()) { LiveTvGuideScreen({}, {}, vm) }
                }
            }
            pause()
            fun dialog(): android.app.Dialog? = org.robolectric.shadows.ShadowDialog.getLatestDialog()
            press(ok); pause()
            // Another TV's choices arrive while the list is open and leave room for one more.
            val gone = (1..1499).map { it.toString(16).padStart(64, '0') }.toSet()
            assertTrue(store.change(store.options.copy(favorites = emptyList(), custom = emptyMap(), hidden = gone)))
            press(left); press(back); pause()
            assertEquals("Nothing is half saved", gone, store.options.hidden)
            assertTrue("It says why", dialog()?.isShowing == true && text(dialog()!!.window!!.decorView).any { it.first == "Too many hidden channels" })
            dialog()!!.onBackPressed(); pause()
            // Still in the list: show them all again, hide only the first, and that saves.
            press(right); press(ok); press(back); pause()
            assertEquals(1500, store.options.hidden.size)
        } finally { scope.cancel() }
    }
    /** Every text in a window, and whether the row that holds it has the focus. */
    private fun text(root: View): List<Pair<String, Boolean>> {
        val found = mutableListOf<Pair<String, Boolean>>()
        fun walk(node: androidx.compose.ui.semantics.SemanticsNode, lit: Boolean) {
            val on = lit || node.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Focused) { false } == true
            node.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }?.forEach { found += it.text to on }
            node.children.forEach { walk(it, on) }
        }
        fun views(v: View) {
            if (v is androidx.compose.ui.node.RootForTest) walk(v.semanticsOwner.unmergedRootSemanticsNode, false)
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) views(v.getChildAt(i))
        }
        views(root)
        return found
    }

    // Sports can play a channel that Live TV hides. Last channel and Resume step past it here.
    @Test fun lastChannelSkipsHiddenOnes() {
        val store = store(EclipseStyle(activity, null, 1))
        val (first, second, third) = store.lineup
        store.tune(third); store.tune(second); store.tune(first)
        store.change(store.options.copy(hidden = setOf(first.key, second.key), hiddenGroups = setOf("list:custom:Mine")))
        settle { store.directory.first { it.key == "all" }.index(first.key) == -1 }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            val vm = LiveTvViewModel(activity, store, scope)
            settle { vm.uiState.value.channels.isNotEmpty() }
            assertEquals(third.key, vm.previousChannel()?.key)
            assertEquals(third.key, vm.savedKey)
            // Reusing a hidden group's name shows that group again.
            vm.createGroupWith("Mine", vm.channelByKey(third.key))
            assertEquals(emptySet<String>(), store.options.hiddenGroups)
            assertEquals(listOf(third.key), store.options.custom["Mine"])
        } finally { scope.cancel() }
    }

    @Test fun teamColoursReachBehindTheTopBar() {
        val style = EclipseStyle(activity, null, 1)
        style.prefs.edit().putInt("accent", GRAPHITE).apply(); style.refreshAppearance()
        fun side(name: String, colour: Long, home: Boolean) = com.nuvio.tv.livetv.sports.Side(
            com.nuvio.tv.livetv.sports.TeamInfo("l", name, name, name, name, null, colour, null, null), "0", null, false, home)
        with(com.nuvio.tv.livetv.sports.TeamWashCheck) {
            show(style) {
                Box(Modifier.fillMaxSize()) {
                    Page(listOf(side("HOU", 0xffc8102e, false), side("ORE", 0xff00883e, true)))
                    Top(com.nuvio.tv.ui.navigation.Screen.Sports.route)
                }
            }
        }
        save("menus-sports-wash")
        val picture = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        fun far(a: Int, b: Int) = listOf(16, 8, 0).maxOf { kotlin.math.abs((a shr it and 255) - (b shr it and 255)) }
        for (x in listOf(8, 1912)) assertTrue("The bar and the page share one colour at $x", far(picture.getPixel(x, 107), picture.getPixel(x, 112)) < 6)
        for (x in listOf(8, 1912)) assertTrue("No break further up at $x", far(picture.getPixel(x, 4), picture.getPixel(x, 112)) < 12)
    }

    @Test fun sportsKeepsChannelsHiddenInLiveTv() {
        val style = EclipseStyle(activity, null, 1)
        val store = store(style)
        val hidden = store.lineup.first { it.main.name == "ACC Network" }.key
        store.change(store.options.copy(hidden = setOf(hidden), hiddenGroups = setOf("list:US Cable")))
        settle { store.directory.firstOrNull { it.key == "all" }?.index(hidden) == -1 }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            val channels = com.nuvio.tv.livetv.data.LiveTvChannelStore()
            val guide = com.nuvio.tv.livetv.data.LiveTvRepository(store, channels, com.nuvio.tv.livetv.data.EpgDatabase(), scope)
            settle { channels.allDisplayChannels.value.size == store.lineup.size }
            assertTrue(channels.allDisplayChannels.value.any { it.key == hidden })
            assertTrue(channels.allDisplayChannels.value.any { it.groupId == "list:US Cable" })
            // Hiding or favoriting doesn't read the whole playlist again for Sports. A new name does.
            val before = guide.guideGeneration.value
            store.change(store.options.copy(hidden = emptySet(), favorites = emptyList())); pause()
            assertEquals(before, guide.guideGeneration.value)
            store.change(store.options.copy(channelNames = mapOf(hidden to "Renamed")))
            settle { channels.allDisplayChannels.value.any { it.name == "Renamed" } }
        } finally { scope.cancel() }
    }

    @Test fun settingsPages() {
        val style = EclipseStyle(activity, null, 1)
        style.prefs.edit().putInt("accent", 2).apply(); style.refreshAppearance()
        val store = store(style)
        show(style) {
            CompositionLocalProvider(LocalLive provides store) {
                Box(Modifier.fillMaxSize().background(Color(0xFF2B2B48)).padding(start = 240.dp, top = 40.dp, end = 30.dp, bottom = 30.dp)) { LiveSettings() }
            }
        }
        press(down); press(down)
        for (page in listOf("sources", "guide", "groups", "channels", "playback", "sports")) {
            advance(200); save("menus-settings-$page"); if (page != "sports") press(down)
        }
        // The row of Sports tabs: Right and Left move along it, and Left from the first tab returns to the list.
        press(right); save("menus-sports-tab-0")
        press(right); save("menus-sports-tab-1")
        press(right); press(right); press(right); save("menus-sports-tab-3")
        press(down); press(up); save("menus-sports-tab-back")
        press(left); press(left); press(left); save("menus-sports-tab-first")
        press(left); save("menus-sports-list")
    }

    /** Jay, 2026-12-29: "Program posters aren't cropped well". Each picture has a red frame that must stay visible on all sides.
     *  2026-12-30: "I want it to remain the poster shape", then "lets try A".
     *  2026-12-30, 13:49: "I don't like the cropping of the picture". 14:22: "lets keep it simple. Lets use the guides default
     *  art/format. If nothing shows, use fallback, if there is no fallback use the channel logo". */
    @Test fun guidePostersAreShownWhole() {
        val sizes = mapOf("poster" to (400 to 600), "tall" to (450 to 600), "square" to (500 to 500), "still" to (640 to 360), "banner" to (758 to 140), "logo" to (320 to 200), "missing" to (1 to 1))
        fun picture(name: String): Bitmap {
            val (w, h) = sizes.getValue(name)
            val paint = android.graphics.Paint()
            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
                val c = Canvas(b)
                c.drawColor(android.graphics.Color.RED)
                paint.color = android.graphics.Color.rgb(0, 160, 0)
                val edge = w / 12f
                c.drawRect(edge, edge, w - edge, h - edge, paint)
                if (name == "logo") c.drawColor(android.graphics.Color.BLUE)
            }
        }
        coil3.SingletonImageLoader.setUnsafe(coil3.ImageLoader.Builder(activity).components {
            add(coil3.intercept.Interceptor { chain ->
                val name = chain.request.data.toString().substringAfterLast('/')
                if (name == "missing") return@Interceptor coil3.request.ErrorResult(null, chain.request, java.io.IOException("missing"))
                val full = picture(name)
                val fit = maxOf(240f / full.width, 320f / full.height)
                val image = Bitmap.createScaledBitmap(full, (full.width * fit).toInt(), (full.height * fit).toInt(), true)
                coil3.request.SuccessResult(image.asImage(), chain.request, coil3.decode.DataSource.MEMORY)
            })
        }.build())
        val style = EclipseStyle(activity, null, 1)
        val store = store(style)
        val now = System.currentTimeMillis()
        val channel = com.nuvio.tv.livetv.model.LiveChannel("a", "s", "Comedy", "", null, null, "https://example.invalid/logo", "all", "All", 1, "https://example.invalid/a")
        val spots = mutableMapOf<String, androidx.compose.ui.geometry.Rect>()
        show(style) {
            CompositionLocalProvider(LocalLive provides store) {
                Column(Modifier.fillMaxSize().background(Color(0xFF101030))) {
                    for (small in listOf(false, true)) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        for (name in sizes.keys - "logo") Box(Modifier.onSpot { spots["$name $small"] = it }) {
                            com.nuvio.tv.livetv.ui.ProgramCover(com.nuvio.tv.livetv.model.EpgProgram(title = name,
                                startMs = now - 1000, stopMs = now + 100000, icon = "https://example.invalid/$name"), channel, small)
                        }
                    }
                }
            }
        }
        advance(1500); pause()
        save("menus-posters")
        val out = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        for ((name, spot) in spots) {
            val inside = mutableListOf<Pair<Int, Int>>()
            for (x in spot.left.toInt() until spot.right.toInt()) for (y in spot.top.toInt() until spot.bottom.toInt()) {
                val p = out.getPixel(x, y)
                if (android.graphics.Color.red(p) > 200 && android.graphics.Color.green(p) < 60) inside.add(x to y)
            }
            val small = name.endsWith("true")
            val (pw, ph) = sizes.getValue(name.substringBefore(' '))
            val high = if (small) 180f else 220f
            if (name.startsWith("missing")) {
                assertTrue("$name shows a picture", inside.isEmpty())
                val p = out.getPixel(spot.center.x.toInt(), spot.center.y.toInt())
                assertTrue("$name has no logo", android.graphics.Color.blue(p) > 200 && android.graphics.Color.red(p) < 60)
                continue
            }
            assertEquals("$name place", high * (pw.toFloat() / ph).coerceAtMost(16f / 9), spot.width, 2f)
            assertTrue("$name has no picture", inside.isNotEmpty())
            val l = inside.minOf { it.first }; val r = inside.maxOf { it.first }; val t = inside.minOf { it.second }; val b = inside.maxOf { it.second }
            val (w, h) = sizes.getValue(name.substringBefore(' '))
            assertEquals("$name shape", w.toFloat() / h, (r - l + 1f) / (b - t + 1f), w.toFloat() / h * .06f)
        }
    }
    private fun Modifier.onSpot(at: (androidx.compose.ui.geometry.Rect) -> Unit) =
        this.then(Modifier.onGloballyPositioned { at(androidx.compose.ui.geometry.Rect(it.positionInRoot(), androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat()))) })
}
