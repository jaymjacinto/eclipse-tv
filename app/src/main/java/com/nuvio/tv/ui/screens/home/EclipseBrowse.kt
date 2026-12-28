package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.nuvio.tv.EclipseChoice
import androidx.compose.ui.input.key.*
import com.nuvio.tv.Lagoon
import com.nuvio.tv.domain.model.*
import com.nuvio.tv.ui.util.asStable

internal object EclipseBrowse {
    var quick by mutableStateOf(false)
    var lastInput = android.os.SystemClock.elapsedRealtime()
    var revision by mutableIntStateOf(0)
    fun prefs(c: android.content.Context) = c.getSharedPreferences("eclipse_rows", 0)
    fun shape(c: android.content.Context, key: String): Int = prefs(c).getInt(key,0)
}

internal fun HeroCarouselRow.withShape(wide: Boolean): HeroCarouselRow =
    copy(items = items.list.map { card ->
        val meta = card.metaPreview
        if (meta == null) card else card.copy(imageUrl = if (wide)
            meta.landscapePoster ?: meta.backdropUrl ?: meta.poster else meta.poster ?: meta.backdropUrl,
            metaPreview = if (wide) meta else meta.copy(posterShape = PosterShape.POSTER))
    }.asStable())

private val runtimePattern = Regex("""(?:(\d+)\s*h(?:ours?)?\s*)?(?:(\d+)\s*(?:m|min|minutes?)?)?""")
internal fun eclipseMinutes(value: String?): Int? {
    val bits = runtimePattern.matchEntire(value?.trim()?.lowercase() ?: return null) ?: return null
    return ((bits.groupValues[1].toIntOrNull() ?: 0) * 60 +
        (bits.groupValues[2].toIntOrNull() ?: 0)).takeIf { it in 1..1440 }
}

@Composable
internal fun EclipseCountdown(name:String, close:()->Unit, start:()->Unit) {
    val action by rememberUpdatedState(start)
    val focus = remember { FocusRequester() }
    var seconds by remember { mutableIntStateOf(3) }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            com.nuvio.tv.ui.components.BrandWordmark(Modifier.width(205.dp).height(44.dp))
            Spacer(Modifier.height(24.dp))
            Text(name, color = Color.White, fontSize = 26.sp, maxLines = 1)
            Text(seconds.toString(), color = Lagoon, fontSize = 54.sp)
            Spacer(Modifier.height(16.dp))
            EclipseChoice("Skip countdown",Modifier.focusRequester(focus)) { action() }
        }
        LaunchedEffect(Unit) {
            focus.requestFocus()
            repeat(3) {
                kotlinx.coroutines.delay(1000)
                seconds--
            }
            action()
        }
    }
}
