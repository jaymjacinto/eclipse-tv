package com.nuvio.tv

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text


// The picker uses the most recently active profile on this TV.
internal val gradients = listOf(
    "Ink" to Color(0xFF020203),
    "Graphite" to Color(0xFF35373D),
    "Midnight" to Color(0xFF104344),
    "Obsidian" to Color(0xFF291D41),
    "Carbon" to Color(0xFF24384B),
    "Eclipse" to Spotlight.panel, "Aurora" to Spotlight.mint
)
// IDs 0 through 6 are persisted in existing profiles. 5 keeps the original
// default for each surface. 7 exposes the other surface's wallpaper.
internal val accentNames = listOf("Mint","Ice blue","Purple","Red","Gold","Graphite")
internal val tintNames = listOf("Original","Match accent") + accentNames
internal val sceneOrder = listOf(5,6,7,8,0,1,2,3,4)
internal fun sceneName(id: Int, profile: Boolean = false) = when(id) {
    5 -> if(profile) "Dusk" else "Forest"
    6 -> "Aurora"
    7 -> if(profile) "Forest" else "Eclipse"
    8 -> "Corona"
    else -> gradients[id].first
}

private fun sceneKey(profile: Boolean) = if(profile) "gradient_profiles" else "gradient_collections"

@Composable
internal fun sceneValue(profile: Boolean, tint: Boolean = false): Int {
    val style = LocalStyle.current
    return remember(style, style.revision, profile, tint) {
        val key = sceneKey(profile)
        if (tint) style.prefs.getInt(key + "_tint",1).takeIf { it in tintNames.indices } ?: 0
        else style.prefs.getInt(key,5).takeIf { it in sceneOrder } ?: 5
    }
}

@Composable
internal fun ScenePicker(profile: Boolean) {
    val prefs = LocalStyle.current.prefs
    val choice = sceneValue(profile)
    val tint = sceneValue(profile,true)
    val key = sceneKey(profile)
    Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
        Text(if (profile) "Profiles  ·  Background" else "Collections  ·  Background",
            modifier=Modifier.weight(1f),color=Color.White)
        Box(Modifier.size(96.dp,54.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))) {
            EclipseScene(choice,profile)
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        sceneOrder.forEach { index ->
            EclipseChoice(sceneName(index,profile), selected = choice == index) {
                prefs.edit().putInt(key, index).apply()
            }
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        tintNames.forEachIndexed { index, label ->
            EclipseChoice(label,selected=tint==index) { prefs.edit().putInt(key+"_tint",index).apply() }
        }
    }
}

@Composable
internal fun HaloSky(profile: Boolean) = EclipseScene(sceneValue(profile),profile)

@Composable
internal fun Wallpaper(id:Int, modifier:Modifier=Modifier, filter: ColorFilter? = null) {
    Image(androidx.compose.ui.res.painterResource(id),null,modifier.fillMaxSize(),
        colorFilter=filter,contentScale=androidx.compose.ui.layout.ContentScale.Crop)
}

// The existing plates are cyan/green. Map their luminous green and blue
// channels to the chosen hue, preserving neutral highlights and black levels.
// This is a draw-time filter. Original bypasses it and no images are rewritten.
private fun sceneFilter(color: Color): ColorFilter {
    val m = sceneMatrix(color)
    return ColorFilter.colorMatrix(ColorMatrix(m))
}

internal fun sceneMatrix(color: Color): FloatArray {
    val m = FloatArray(20)
    val lowest = minOf(color.red,color.green,color.blue)
    val highest = maxOf(color.red,color.green,color.blue)
    // A near-grey accent has no hue to stretch, so it turns the plate grey. Every other accent is unchanged.
    val hue = ((highest-lowest) / .25f).coerceAtMost(1f)
    listOf(color.red,color.green,color.blue).forEachIndexed { i,channel ->
        val vivid = .13f + .87f * (channel-lowest)/(highest-lowest).coerceAtLeast(.001f)
        val amount = .9f + (vivid-.9f) * hue
        m[i*5] = 1f-amount
        m[i*5+1] = .76f*amount
        m[i*5+2] = .24f*amount
    }
    m[18] = 1f
    return m
}

@Composable
internal fun rememberSceneFilter(color: Color?): ColorFilter? =
    remember(color) { color?.let(::sceneFilter) }

@Composable
internal fun EclipseScene(index:Int, profile:Boolean=false) {
    val tint=sceneValue(profile,true)
    val color=when(tint) {
        0 -> null
        1 -> Lagoon
        else -> accents[tint-2]
    }
    // Existing profiles may restore scene 5 from sync before the chooser opens.
    if (profile && index == 5) {
        Dusk(color ?: Color(0xFF455379))
        return
    }
    if (index >= 5) {
        val id=when(index) {
            6 -> R.drawable.b3_aurora
            8 -> R.drawable.b3_corona
            else -> if((index==5)==profile) R.drawable.b3_orb else R.drawable.b3_pines
        }
        Wallpaper(id, filter = rememberSceneFilter(color))
        return
    }
    val shade=gradients[index].second
    val end = if(color==null) shade else androidx.compose.ui.graphics.lerp(shade,color,.35f)
    Box(Modifier.fillMaxSize().background(Spotlight.ink).then(
        if (index == 0 && color==null) Modifier else Modifier.background(Brush.linearGradient(
            0f to Spotlight.ink, .52f to Spotlight.panel, 1f to end,
            start = androidx.compose.ui.geometry.Offset(0f, Float.POSITIVE_INFINITY),
            end = androidx.compose.ui.geometry.Offset(Float.POSITIVE_INFINITY, 0f)
        ))
    ))
}

@Composable
private fun Dusk(shade: Color) {
    val wash = remember(shade) {
        // The blue-black base would turn graphite navy, so that one gets a neutral base.
        val grey = shade == accents[GRAPHITE]
        Brush.verticalGradient(listOf(
            androidx.compose.ui.graphics.lerp(if (grey) Spotlight.ink else Color(0xFF10121B), shade, .12f),
            if (grey) Color(0xFF080809) else Color(0xFF06070C)
        ))
    }
    Box(Modifier.fillMaxSize().background(wash))
}

/** The profile page's gradient, in graphite, behind a new profile's first choices. */
@Composable
internal fun SetupBackdrop() = Dusk(accents[GRAPHITE])
