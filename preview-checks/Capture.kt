package com.nuvio.tv
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.navigation.Screen
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.*
import java.io.File
import java.util.concurrent.TimeUnit

@Composable
fun Top(route:String){
 val items=remember {listOf(DrawerItem(Screen.Home.route,"Home"),DrawerItem(Screen.LiveTV.route,"Live TV"),DrawerItem(Screen.Sports.route,"Sports"),DrawerItem(Screen.CollectionHub.route,"Collections"),DrawerItem(Screen.Discover.route,"Discover"),DrawerItem(Screen.Search.route,"Search"),DrawerItem(Screen.Library.route,"Library"),DrawerItem(Screen.Settings.route,"Settings"))}
 val req=remember { items.associate{it.route to FocusRequester()} }
 EclipseTopBar(items,route,req,false,{1f},{},{},{},{})
}
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Application::class,qualifiers="en-rUS-w960dp-h540dp-land-television-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Capture{
 @Test fun shot(){
 val controller=Robolectric.buildActivity(ComponentActivity::class.java).setup().visible();controller.windowFocusChanged(true);val a=controller.get()
 val s=EclipseStyle(a,null,1)
 s.prefs.edit().remove("nav_style").putInt("accent",2).putInt("gradient_collections",2).putInt("gradient_collections_tint",1).apply()
 s.refreshAppearance()
 val mode="Schedule"
 val remote = RemoteFixture()
 val visits = remote.visits
 val entry = remote.entry
 val content=FocusRequester()
 val owner=object:androidx.lifecycle.ViewModelStoreOwner {override val viewModelStore=a.viewModelStore}
 val v=androidx.compose.ui.platform.ComposeView(a)
 a.setContentView(v)
 println("DEVICE "+a.resources.displayMetrics+" "+a.packageName+" "+a.resources.getResourceName(R.drawable.totality_light))
 v.setContent {CompositionLocalProvider(LocalContentFocusRequester provides content,androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner provides owner,LocalStyle provides s,LocalViewer provides "Viewer") { NuvioTheme { val inputs=androidx.compose.ui.platform.LocalInputModeManager.current;LaunchedEffect(Unit){inputs.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard)}; Box(Modifier.fillMaxSize()) { ArenaDemo(remote);Top(Screen.Sports.route) } } } }
 val b=Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888)
 val canvas=Canvas(b)
 fun frame(draw: Boolean = false, ms: Long = 25) {
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(ms,TimeUnit.MILLISECONDS)
  v.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY))
  v.layout(0,0,1920,1080)
  if(draw) v.draw(canvas)
 }
 repeat(36) { i ->
    frame(i % 6 == 0 || i == 35)
 }
 File("build/$mode.png").outputStream().use{ b.compress(Bitmap.CompressFormat.PNG,100,it) }
 // Sample empty space between tabs in the two bars. The underlying field should
 // remain visible with either transparent navigation or zero opacity.
 fun surfaces() = listOf(b.getPixel(368,55), b.getPixel(1070,174))
 val defaultBars = surfaces()
 fun setBars(style: NavStyle, opacity: Int): List<Int> {
    s.prefs.edit().putInt("nav_style",style.ordinal).putInt("nav_opacity",opacity).apply()
    s.refreshAppearance()
    repeat(5) { frame(draw = true) }
    return surfaces()
 }
 check(defaultBars == setBars(NavStyle.TRANSPARENT,86))
 check(defaultBars == setBars(NavStyle.GLASS,0))
 check(defaultBars == setBars(NavStyle.ADAPTIVE,0))
 val solid = setBars(NavStyle.SOLID,0)
 val glass = setBars(NavStyle.GLASS,85)
 val adaptive = setBars(NavStyle.ADAPTIVE,85)
 for (i in defaultBars.indices) {
    check(setOf(defaultBars[i],solid[i],glass[i],adaptive[i]).size == 4) {
        "Bar $i failed to change with the profile: $defaultBars $solid $glass $adaptive"
    }
 }
 check(defaultBars == setBars(NavStyle.TRANSPARENT,86))

 fun press(k:Int){
    for(action in 0..1) a.dispatchKeyEvent(KeyEvent(action,k))
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(90,TimeUnit.MILLISECONDS)
 }
 fun expectGame(id: String) {
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    check(remote.gamesOpened == listOf(id)) { "Expected $id, opened ${remote.gamesOpened}" }
    remote.gamesOpened.clear()
 }
 fun androidx.compose.foundation.lazy.LazyListState.atStart() = firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0
 expectGame("football/nfl:SEA")
 check(remote.schedule.atStart())
 press(KeyEvent.KEYCODE_DPAD_RIGHT)
 expectGame("basketball/nba:SAS")
 press(KeyEvent.KEYCODE_DPAD_DOWN)
 expectGame("football/nfl:BAL")
 press(KeyEvent.KEYCODE_DPAD_LEFT)
 expectGame("hockey/nhl:SEA")
 // Traverse well beyond the viewport, then reverse without a focus reset.
 repeat(10) {
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    frame(draw = true)
 }
 expectGame("extra-16")
 repeat(11) {
    press(KeyEvent.KEYCODE_DPAD_UP)
    frame(draw = true)
 }
 expectGame("football/nfl:SEA")
 fun restore(columns: Int, target: String, expected: String) {
    remote.columns = columns
    remote.target = target
    // Compose needs actual layout passes after changing the list or scrolling offscreen.
    var frames = 0
    while (remote.target != null && frames < 24) {
        frame(draw = true)
        frames++
    }
    check(remote.target == null) { "No focus response for $target after $frames frames" }
    println("Returned to $target after $frames frames")
    frame()
    expectGame(expected)
 }
 restore(1, "extra-17", "extra-17")
 restore(2, "extra-3", "extra-3")
 restore(2, "expired", "football/nfl:SEA")
 // Advance vsync only with the virtual clock. Auto-vsync can spin in a TV spring
 // before the next layout consumes a fractional scroll delta.
 org.robolectric.shadows.ShadowChoreographer.setPaused(true)
 org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
 fun drag(key: Int, list: androidx.compose.foundation.lazy.LazyListState, steps: Int = 13, release: Boolean = true) {
     val start = android.os.SystemClock.uptimeMillis()
     fun send(action: Int, repeat: Int) {
         a.dispatchKeyEvent(KeyEvent(start, android.os.SystemClock.uptimeMillis(), action, key, repeat))
     }
     fun position() = list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset
     send(KeyEvent.ACTION_DOWN, 0)
     repeat(3) { frame() }
     send(KeyEvent.ACTION_DOWN, 1)
     val intermediate = mutableSetOf<Pair<Int, Int>>()
     repeat(4) { frame(); intermediate += position() }
     check(intermediate.size >= 3) { "No continuous movement between repeats: $intermediate" }
     repeat(steps) {
         send(KeyEvent.ACTION_DOWN, it + 2)
         repeat(3) { frame() }
     }
     if (release) send(KeyEvent.ACTION_UP, 0)
     repeat(70) { frame() }
     check(!list.isScrollInProgress) { "Held direction did not stop" }
     val stopped = position()
     repeat(5) { frame() }
     check(stopped == position())
     println("Vertical $key release=$release intermediate=$intermediate stopped=$stopped")
 }
 repeat(20) { frame() }
 press(KeyEvent.KEYCODE_DPAD_RIGHT)
 drag(KeyEvent.KEYCODE_DPAD_DOWN, remote.schedule)
 expectGame("extra-17")
 drag(KeyEvent.KEYCODE_DPAD_UP, remote.schedule)
 expectGame("basketball/nba:SAS")
 restore(1, "football/nfl:SEA", "football/nfl:SEA")
 drag(KeyEvent.KEYCODE_DPAD_DOWN, remote.schedule, steps = 1, release = false)
 check(remote.schedule.canScrollForward && remote.schedule.canScrollBackward)
 press(KeyEvent.KEYCODE_DPAD_CENTER)
 val timeoutGame = remote.gamesOpened.single()
 val visible = remote.schedule.layoutInfo
 check(timeoutGame != "football/nfl:SEA" && visible.visibleItemsInfo.any {
     it.key == "live_$timeoutGame" && it.offset >= visible.viewportStartOffset &&
         it.offset + it.size <= visible.viewportEndOffset
 }) { "Timeout landed on $timeoutGame with rows ${visible.visibleItemsInfo.map { it.key }}" }
 remote.gamesOpened.clear()
 // Reverse before the previous direction's Up arrives, then interrupt with OK.
 val heldAt = android.os.SystemClock.uptimeMillis()
 fun repeatKey(code: Int, action: Int = KeyEvent.ACTION_DOWN) {
     a.dispatchKeyEvent(KeyEvent(heldAt, android.os.SystemClock.uptimeMillis(), action, code, 1))
 }
 repeat(3) {
     repeatKey(KeyEvent.KEYCODE_DPAD_DOWN)
     repeat(3) { frame() }
 }
 val turn = remote.schedule.firstVisibleItemIndex
 repeatKey(KeyEvent.KEYCODE_DPAD_UP)
 repeatKey(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.ACTION_UP)
 repeat(5) { frame() }
 check(remote.schedule.firstVisibleItemIndex < turn) { "Stale release cancelled the reversal" }
 press(KeyEvent.KEYCODE_DPAD_CENTER)
 repeatKey(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.ACTION_UP)
 repeat(20) { frame() }
 check(remote.gamesOpened.isEmpty()) { "OK opened a stale selection during a drag" }
 check(!remote.schedule.isScrollInProgress)
 press(KeyEvent.KEYCODE_DPAD_CENTER)
 check(remote.gamesOpened.size == 1)
 remote.gamesOpened.clear()
 check(entry.requestFocus())
 val routes=listOf("all","mine","tables","networks","live","multi","follow","more")
 visits.clear()
 for(i in routes.indices){
    if(i>0) press(KeyEvent.KEYCODE_DPAD_RIGHT)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
 }
 for(i in routes.lastIndex-1 downTo 0) {
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
 }
 println("Sports toolbar routes $visits")
 check(visits==routes+routes.dropLast(1).reversed())
 s.prefs.edit().putInt("accent",4).apply()
 s.refreshAppearance()
 remote.following = true
 repeat(10) { frame(draw = true) }
 check(remote.focused == "hero") { "Expected hero, got ${remote.focused}" }
 press(KeyEvent.KEYCODE_DPAD_DOWN)
 frame(draw = true)
 expectGame("game0-0")
 val row = remote.followingRows.getValue("row0")
 File("build/Following.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
 check(defaultBars.zip(surfaces()).all { (old, new) -> old != new })
 repeat(7) { i ->
     press(KeyEvent.KEYCODE_DPAD_RIGHT)
     frame(draw = true)
     check(remote.followingColumn.atStart()) { "Moving along a row moved the page" }
     println("Following moved to ${remote.focused}")
 }
 expectGame("game0-7")
 repeat(4) {
     press(KeyEvent.KEYCODE_DPAD_DOWN)
     frame(draw = true)
 }
 check(remote.focused?.startsWith("row4|") == true) { "Expected row4, got ${remote.focused}" }
 repeat(4) {
     press(KeyEvent.KEYCODE_DPAD_UP)
     frame(draw = true)
 }
 check(remote.focused == "row0|game0-7") { "Expected game0-7, got ${remote.focused}" }
 expectGame("game0-7")
 println("Following returned to ${remote.focused}")
 repeat(20) { frame() }
 remote.focusedGames.clear()
 drag(KeyEvent.KEYCODE_DPAD_DOWN, remote.followingColumn, steps = 16)
 expectGame("game13-0")
 check(remote.focusedGames == listOf("row1|game1-0", "row13|game13-0")) {
     "Held Down selected intermediate games: ${remote.focusedGames}"
 }
 drag(KeyEvent.KEYCODE_DPAD_UP, remote.followingColumn, steps = 16)
 expectGame("game0-7")
 // Start the reverse move with the preceding card completely off screen.
 repeat(32) { frame() }
 row.requestScrollToItem(7, 48)
 repeat(3) { frame(draw = true) }
 val stride = row.layoutInfo.visibleItemsInfo.first().size + row.layoutInfo.mainAxisItemSpacing
 fun position() = row.firstVisibleItemIndex * stride + row.firstVisibleItemScrollOffset
 val before = position()
 println("Reverse from ${row.firstVisibleItemIndex} at $before")
 // The lazy cache may still list a card outside the viewport.
 println(row.layoutInfo.visibleItemsInfo.map { it.index to it.offset })
 check(row.layoutInfo.visibleItemsInfo.none { it.index == 6 && it.offset + it.size > row.layoutInfo.viewportStartOffset })
 fun hold(key: Int, expected: List<Int>) {
     val start = android.os.SystemClock.uptimeMillis()
     expected.forEachIndexed { n, index ->
         a.dispatchKeyEvent(KeyEvent(start, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, key, n))
         val reversing = key == KeyEvent.KEYCODE_DPAD_LEFT && n == 0 && index == 6
         if (reversing) check(position() == before) { "Jump from $before to ${position()} on key down" }
         var inBetween = false
         repeat(4) {
             frame()
             if (reversing) {
                 println("Reverse frame at ${position()}")
                 if (position() in (index * stride + 1) until before) inBetween = true
             }
         }
         if (reversing) check(inBetween) { "Expected intermediate movement before reaching the previous card" }
         println("Held $key, repeat $n at ${position()} focused ${remote.focused}")
         check(remote.focused == "row0|game0-$index")
     }
     a.dispatchKeyEvent(KeyEvent(start, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, key, 0))
 }
 hold(KeyEvent.KEYCODE_DPAD_LEFT, listOf(6, 5, 4, 3))
 hold(KeyEvent.KEYCODE_DPAD_RIGHT, (4..13).toList() + 13)
 repeat(30) { frame() }
 expectGame("game0-13")
 hold(KeyEvent.KEYCODE_DPAD_LEFT, (12 downTo 0).toList() + 0)
 repeat(30) { frame() }
 expectGame("game0-0")
 // Every tap settles with the focused card at the row's leading edge, like Home, until the
 // last cards fill the screen. The final glide never reverses.
 check(row.atStart())
 for ((n, index) in ((1..7).toList() + (6 downTo 0).toList()).withIndex()) {
     val sign = if (n < 7) 1 else -1
     // One layout for every vsync, as on a TV.
     for (action in 0..1) a.dispatchKeyEvent(KeyEvent(action, if (sign > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT))
     var at = position()
     repeat(70) {
         frame(draw = true, ms = 16)
         check((position() - at) * sign >= -4) { "Card $index reversed from $at to ${position()}" }
         at = position()
     }
     check(remote.focused == "row0|game0-$index")
     check(kotlin.math.abs(position() - index * stride) <= 2) { "Card $index settled at ${position()}" }
 }
 controller.pause().stop().destroy()

 }
}
