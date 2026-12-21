package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.Lagoon

@Composable
internal fun HeroActions(payload:ModernPayload, primary:FocusRequester, rows:FocusRequester,
                         menu:(()->Unit)?, action:()->Unit, extra:(()->Unit)?) {
    var focus by remember { mutableStateOf(false) }
    var secondary by remember { mutableStateOf(false) }
    val label=when(payload) {
        is ModernPayload.ContinueWatching -> if(payload.item is ContinueWatchingItem.InProgress) "Resume" else "Play"
        is ModernPayload.Catalog -> "Details"
        is ModernPayload.CollectionFolder -> "Open"
    }
    val fg=Color(0xFF061522)
    Row(Modifier.padding(top=12.dp).onPreviewKeyEvent { e ->
        when(e.key) {
            Key.DirectionUp -> { if(e.type==KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount==0) menu?.invoke();true }
            Key.DirectionDown -> { if(e.type==KeyEventType.KeyDown) rows.requestFocus();true }
            else -> false
        }
    },verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
        Row(Modifier.focusRequester(primary).onFocusChanged {focus=it.isFocused}
            .height(46.dp).background(if(focus) Lagoon else Color.White,RoundedCornerShape(10.dp))
            .clickable(onClick=action).padding(horizontal=20.dp),verticalAlignment=Alignment.CenterVertically){
            Icon(Icons.Default.PlayArrow,null,Modifier.size(25.dp),tint=fg)
            Spacer(Modifier.width(9.dp))
            Text(label,color=fg,fontWeight=FontWeight.Bold,fontSize=18.sp)
        }
        if(extra!=null) Box(Modifier.size(44.dp).onFocusChanged{secondary=it.isFocused}
            .background(if(secondary)Lagoon else Color.Black.copy(.28f),CircleShape)
            .border(1.5.dp,if(secondary)Lagoon else Color.White,CircleShape)
            .clickable(onClick=extra),contentAlignment=Alignment.Center){
            Icon(Icons.Outlined.MoreHoriz,"More options",tint=if(secondary)fg else Color.White)
        }
    }
}
