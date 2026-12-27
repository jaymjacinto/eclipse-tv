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
 v.setContent {CompositionLocalProvider(LocalContentFocusRequester provides content,androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner provides owner,LocalStyle provides s,LocalViewer provides "Viewer") { NuvioTheme { check(navigationLook().style == NavStyle.TRANSPARENT); val inputs=androidx.compose.ui.platform.LocalInputModeManager.current;LaunchedEffect(Unit){inputs.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard)}; Box(Modifier.fillMaxSize()) { ArenaDemo(remote);Top(Screen.Sports.route) } } } }
 val b=Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888)
 val canvas=Canvas(b)
 fun frame(draw: Boolean = false) {
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(25,TimeUnit.MILLISECONDS)
  v.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY))
  v.layout(0,0,1920,1080)
  if(draw) v.draw(canvas)
 }
 repeat(36) { i ->
    frame(i % 6 == 0 || i == 35)
 }
 File("build/$mode.png").outputStream().use{ b.compress(Bitmap.CompressFormat.PNG,100,it) }

 fun press(k:Int){
    for(action in 0..1) a.dispatchKeyEvent(KeyEvent(action,k))
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(90,TimeUnit.MILLISECONDS)
 }
 fun expectGame(id: String) {
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    check(remote.gamesOpened == listOf(id)) { "Expected $id, opened ${remote.gamesOpened}" }
    remote.gamesOpened.clear()
 }
 expectGame("football/nfl:SEA")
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
 // Advance vsync only with the virtual clock. Auto-vsync can spin in a TV spring
 // before the next layout consumes a fractional scroll delta.
 org.robolectric.shadows.ShadowChoreographer.setPaused(true)
 org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
 remote.following = true
 repeat(10) { frame(draw = true) }
 check(remote.focused == "hero") { "Expected hero, got ${remote.focused}" }
 press(KeyEvent.KEYCODE_DPAD_DOWN)
 frame(draw = true)
 expectGame("game0-0")
 repeat(7) {
     press(KeyEvent.KEYCODE_DPAD_RIGHT)
     frame(draw = true)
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
 controller.pause().stop().destroy()

 }
}
