// Eclipse TV Sports port, 2026-12-24. See SPORTS-HUB.md for attribution and modifications.
package com.nuvio.tv.livetv.modern

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.nuvio.tv.livetv.ui.LiveCellColors
import com.nuvio.tv.livetv.ui.liveCellColors
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.border
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import com.nuvio.tv.R
import com.nuvio.tv.livetv.sports.SportsLook
import com.nuvio.tv.livetv.sports.bandColor

import com.nuvio.tv.livetv.sports.teamColor
import com.nuvio.tv.livetv.ui.ModernLook

/*
 * The shared pieces of the Modern Interface (Settings > Live TV > Look).
 * Everything here is flat colour and static drawing: no blur, nothing that animates by itself.
 * With Modern Interface off, none of these change anything.
 */
internal object ModernPrefs { const val scaleOn=true; const val cardGradient=true }
