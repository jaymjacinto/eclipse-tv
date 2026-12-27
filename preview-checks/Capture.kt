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
 s.prefs.edit().putInt("nav_style",1).putInt("accent",2).putInt("gradient_collections",2).putInt("gradient_collections_tint",1).apply()
 s.refreshAppearance()
 val mode="Schedule"
 val content=FocusRequester()
 val owner=object:androidx.lifecycle.ViewModelStoreOwner {override val viewModelStore=a.viewModelStore}
 val v=androidx.compose.ui.platform.ComposeView(a)
 a.setContentView(v)
 println("DEVICE "+a.resources.displayMetrics+" "+a.packageName+" "+a.resources.getResourceName(R.drawable.totality_light))
 v.setContent {CompositionLocalProvider(LocalContentFocusRequester provides content,androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner provides owner,LocalStyle provides s,LocalViewer provides "Viewer") { NuvioTheme { val inputs=androidx.compose.ui.platform.LocalInputModeManager.current;LaunchedEffect(Unit){inputs.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard)}; Box(Modifier.fillMaxSize()) { ArenaDemo(content);Top(Screen.Sports.route) } } } }
 val b=Bitmap.createBitmap(1920,1080,Bitmap.Config.ARGB_8888)
 val canvas=Canvas(b)
 repeat(36){i->
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(25,TimeUnit.MILLISECONDS)
  v.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY))
  v.layout(0,0,1920,1080)
  if(i%6==0||i==35)v.draw(canvas)
  if(i==7){runCatching {content.requestFocus()}.onFailure{println(it)}}
  Thread.sleep(8)
 }
 File("build/$mode.png").outputStream().use{ b.compress(Bitmap.CompressFormat.PNG,100,it) }
 check(entry.requestFocus())
 fun press(k:Int){
    for(action in 0..1) a.dispatchKeyEvent(KeyEvent(action,k))
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(90,TimeUnit.MILLISECONDS)
 }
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
 controller.pause().stop().destroy()

 }
}
