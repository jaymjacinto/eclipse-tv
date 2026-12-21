package com.nuvio.tv.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class NuvioRadiusTokens(
    val none: Dp,
    val xxs: Dp,
    val xs: Dp,
    val sm: Dp,
    val md: Dp,
    val lg: Dp,
    val xl: Dp,
    val xxl: Dp,
    val panel: Dp,
    val full: Dp
)

@Immutable
data class NuvioShapeTokens(
    val posterCard: Shape,
    val backdropCard: Shape,
    val collectionCard: Shape,
    val button: Shape,
    val iconButton: Shape,
    val chip: Shape,
    val badge: Shape,
    val dialog: Shape,
    val sidePanel: Shape,
    val sidebar: Shape,
    val navItem: Shape,
    val progress: Shape,
    val slider: Shape,
    val field: Shape,
    val menu: Shape,
    val circle: Shape
)

object NuvioRadii {
    val tokens = NuvioRadiusTokens(
        none = 0.dp,
        xxs = 2.dp,
        xs = 4.dp,
        sm = 7.dp,
        md = 10.dp,
        lg = 12.dp,
        xl = 14.dp,
        xxl = 16.dp,
        panel = 20.dp,
        full = 999.dp
    )
}

object NuvioShapes {
    val tokens = NuvioShapeTokens(
        posterCard = RoundedCornerShape(NuvioRadii.tokens.lg),
        backdropCard = RoundedCornerShape(NuvioRadii.tokens.xl),
        collectionCard = RoundedCornerShape(NuvioRadii.tokens.xl),
        button = RoundedCornerShape(NuvioRadii.tokens.xl),
        iconButton = RoundedCornerShape(NuvioRadii.tokens.xl),
        chip = RoundedCornerShape(NuvioRadii.tokens.xl),
        badge = RoundedCornerShape(NuvioRadii.tokens.xs),
        dialog = RoundedCornerShape(NuvioRadii.tokens.panel),
        sidePanel = RoundedCornerShape(NuvioRadii.tokens.panel),
        sidebar = RoundedCornerShape(16.dp),
        navItem = RoundedCornerShape(NuvioRadii.tokens.xl),
        progress = RoundedCornerShape(NuvioRadii.tokens.xxs),
        slider = RoundedCornerShape(NuvioRadii.tokens.full),
        field = RoundedCornerShape(NuvioRadii.tokens.xl),
        menu = RoundedCornerShape(NuvioRadii.tokens.panel),
        circle = CircleShape
    )
}
