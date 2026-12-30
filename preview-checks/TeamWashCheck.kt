package com.nuvio.tv.livetv.sports

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** The Sports page's own background and team colours, laid out as EclipseSports places them. */
internal object TeamWashCheck {
    @Composable fun Page(sides: List<Side>) {
        Box(Modifier.fillMaxSize().nightField().padding(top = SPORTS_BAR_ROOM)) {
            Box(Modifier.fillMaxSize().sportsPageClip()) { PageTeamColours(sides) }
        }
    }
}
