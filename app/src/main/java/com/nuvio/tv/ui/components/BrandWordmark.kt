package com.nuvio.tv.ui.components

import androidx.compose.foundation.Image
import com.nuvio.tv.R
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.brandWordmarkResource

@Composable
fun BrandWordmark(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = 1f,
    drawableOverride: Int? = null
) {
    val base = drawableOverride ?: NuvioTheme.currentTheme.brandWordmarkResource
    val resource = if (base != R.drawable.eclipse_wordmark) base else when (
        com.nuvio.tv.accents.indexOf(com.nuvio.tv.Lagoon)
    ) {
        1 -> R.drawable.eclipse_wordmark_ice
        2 -> R.drawable.eclipse_wordmark_purple
        3 -> R.drawable.eclipse_wordmark_red
        4 -> R.drawable.eclipse_wordmark_gold
        else -> base
    }
    Image(
        painter = painterResource(id = resource),
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        alpha = alpha
    )
}
