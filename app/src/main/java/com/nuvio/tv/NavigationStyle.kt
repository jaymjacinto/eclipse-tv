package com.nuvio.tv

import android.app.Activity
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.runtime.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

internal enum class NavStyle(val label:String) {
    TRANSPARENT("Transparent"),GLASS("Glass"),SOLID("Solid"),ADAPTIVE("Adaptive");
    val adjustable get()=this==GLASS || this==ADAPTIVE

    companion object {
        val default = TRANSPARENT
        fun fromPreference(index: Int) = entries.getOrNull(index) ?: default
    }
}

internal data class BarLook(val style:NavStyle,val opacity:Int) {
    fun alpha(brightness:Float) = when(style) {
        NavStyle.TRANSPARENT -> 0f
        NavStyle.SOLID -> 1f
        NavStyle.GLASS -> opacity/100f
        NavStyle.ADAPTIVE -> opacity/100f*(.46f+.54f*(brightness*1.5f).coerceIn(0f,1f))
    }
}

@Composable
internal fun navigationLook():BarLook {
    val owner=LocalStyle.current
    return remember(owner,owner.revision) {
        BarLook(NavStyle.fromPreference(owner.prefs.getInt("nav_style", NavStyle.default.ordinal)),
            owner.prefs.getInt("nav_opacity",86).coerceIn(0,100))
    }
}

internal fun Modifier.barSurface(look:BarLook,light:Float,accent:Color):Modifier {
    val strength=look.alpha(light)
    if(strength==0f) return this
    val shape=RoundedCornerShape(50)
    val base=lerp(Spotlight.ink,accent,.065f)
    if(look.style==NavStyle.SOLID) return background(base,shape)
    return eclipseGlass(shape, accent, opacity = strength, base = base)
}

// Only the adaptive bar observes the artwork key. Sample an unobstructed
// strip directly beneath the bar once after a scene change, never per frame.
internal object BarScene { var key by mutableStateOf<String?>(null) }

@Composable
internal fun barBrightness(route:String?):Float {
    val view=LocalView.current
    val owner=LocalStyle.current
    var level by remember(owner){ mutableFloatStateOf(.60f) }
    val scene=sceneValue(false)
    val tint=sceneValue(false,true)
    LaunchedEffect(view,route,BarScene.key,scene,tint,Lagoon) {
        if(Build.VERSION.SDK_INT<26) return@LaunchedEffect
        delay(335)
        val activity=generateSequence(view.context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull() ?: return@LaunchedEffect
        if(!view.isAttachedToWindow || activity.isDestroyed || view.width<40 || view.height<100) return@LaunchedEffect
        val y=(view.height*.122f).toInt()
        val area=Rect(view.width/5,y,view.width*9/10,y+5)
        val sample=Bitmap.createBitmap(32,1,Bitmap.Config.ARGB_8888)
        val job=coroutineContext[kotlinx.coroutines.Job]
        try {
            PixelCopy.request(activity.window, area, sample, { result ->
                if(result==PixelCopy.SUCCESS && job?.isActive==true){
                    var max=0f
                    var sum=0f
                    for(i in 0..31){
                        val p=sample.getPixel(i,0)
                        val l=((p shr 16 and 255)*.213f+(p shr 8 and 255)*.715f+(p and 255)*.072f)/255f
                        max=maxOf(max,l)
                        sum+=l
                    }
                    level=.6f*max+.4f*sum/32f
                }
                sample.recycle()
            },Handler(Looper.getMainLooper()))
        } catch (_:IllegalArgumentException) { sample.recycle() }
    }
    return androidx.compose.animation.core.animateFloatAsState(level,
        androidx.compose.animation.core.tween(200),label="Artwork contrast").value
}
