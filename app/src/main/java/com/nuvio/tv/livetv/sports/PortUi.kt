// Eclipse TV Sports port, 2026-12-24. See SPORTS-HUB.md for attribution and modifications.
package com.nuvio.tv.livetv.ui
import androidx.compose.foundation.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalView
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.flow.MutableStateFlow
object LiveTvAppOpens { val count = android.os.Process.myPid() }
object LiveTvFullscreen { val active = MutableStateFlow(false) }
@Composable internal fun KeepScreenAwake(on:Boolean) {
    val v=LocalView.current
    DisposableEffect(v,on) {
        val previous=v.keepScreenOn
        if(on)v.keepScreenOn=true
        onDispose { if(on)v.keepScreenOn=previous }
    }
}
@Composable internal fun LoadingSpinner() {
    androidx.compose.material3.CircularProgressIndicator(color=NuvioTheme.colors.Secondary)
}
internal inline fun <T> List<T>.filterOrSame(keep:(T)->Boolean):List<T> {
    val first=indexOfFirst{!keep(it)}
    if(first<0)return this
    return buildList { addAll(this@filterOrSame.subList(0,first))
        for(i in first+1 until this@filterOrSame.size) if(keep(this@filterOrSame[i]))add(this@filterOrSame[i])
    }
}
@Composable internal fun muiSheetColor(level:String)=ModernLook.Panel
@Composable internal fun Modifier.muiRowFocus(focused:Boolean,shape:androidx.compose.ui.graphics.Shape,idle:Color=Color.Transparent) =
    clip(shape).background(if(focused) ModernLook.CardRaised else idle,shape)
        .border(2.dp, if(focused) NuvioTheme.colors.Secondary else Color.Transparent,shape)
private val BACKUP_QUALITY_4K = Regex("""\b(4k|uhd|2160p?)\b""")
private val BACKUP_QUALITY_FHD = Regex("""\b(fhd|1080[pi]?)\b""")
private val BACKUP_QUALITY_HD = Regex("""\b(hd|720p?)\b""")
private val BACKUP_QUALITY_SD = Regex("""\bsd\b""")

/** The quality written in a channel's name ("4K", "FHD", "HD", "SD"), or null. */
internal fun backupQuality(name: String, matchers: ChannelNameMatchers? = null): String? {
    val n = name.lowercase()
    fun contains(pattern: Regex) = matchers?.forText(pattern, n)?.find() ?: pattern.containsMatchIn(n)
    return when {
        contains(BACKUP_QUALITY_4K) -> "4K"
        contains(BACKUP_QUALITY_FHD) -> "FHD"
        contains(BACKUP_QUALITY_HD) || n.contains("ᴴᴰ") -> "HD"
        contains(BACKUP_QUALITY_SD) -> "SD"
        else -> null
    }
}
