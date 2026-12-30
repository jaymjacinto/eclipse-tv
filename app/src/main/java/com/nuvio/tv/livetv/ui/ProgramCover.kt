package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import com.nuvio.tv.live.*
import com.nuvio.tv.livetv.model.EpgProgram
import com.nuvio.tv.livetv.model.LiveChannel
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.CachePolicy
import coil3.size.Scale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*

private fun EpgProgram.guideImages(logo:String?) =
    listOfNotNull(icon,alternateArt).filter { it.isNotBlank() && it!=logo }.distinct()

private fun guideRequest(context:android.content.Context, url:String, save:Boolean) =
    ImageRequest.Builder(context).data(url).size(240,320).scale(Scale.FILL)
        .diskCachePolicy(if(save) CachePolicy.ENABLED else CachePolicy.DISABLED).build()

// A short dwell avoids searching every title while the user holds the D-pad.
// Only prefetch immediate neighbors, sequentially, and only with explicit consent.
@Composable
internal fun PreloadLiveCovers(previous:EpgProgram?, next:EpgProgram?) {
    val tv=LocalLive.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val options=tv.options.artwork
    val context=LocalContext.current
    if(!options.preload || !options.enabled) return
    LaunchedEffect(tv,previous,next,lifecycle,options) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            delay(1100)
            for(item in listOfNotNull(next,previous)) {
                val source=if(options.guide) item.guideImages(null).firstOrNull {tv.posterHealth.usable(it)} else null
                try {
                    withTimeoutOrNull(17_500L){
                        if(source!=null) context.imageLoader.execute(guideRequest(context,source,options.save))
                        else if(options.external) posterQuery(item)?.let { tv.posters.resolve(it,options,prefetch=true) }
                    }
                } catch(e:CancellationException){throw e} catch(_:Exception){ /* optional prefetch */ }
            }
        }
    }
}

@Composable
internal fun ProgramCover(program:EpgProgram, channel:LiveChannel,compact:Boolean=false) {
    val logo=channel.logo
    val tv=LocalLive.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val options=tv.options.artwork
    if(!options.enabled)return
    val context=LocalContext.current
    val enabled=options.external
    val direct=remember(tv,program.icon,program.alternateArt,logo,options.guide){
        if(options.guide) program.guideImages(logo).filter{tv.posterHealth.usable(it)} else emptyList()
    }
    val query=remember(program,enabled){if(enabled) posterQuery(program) else null}
    key(tv,channel.key,program,options,direct) {
        var index by remember { mutableIntStateOf(0) }
        var extra by remember { mutableStateOf<Any?>(null) }
        var failures by remember { mutableIntStateOf(0) }
        val guide=if(options.guide && index>=direct.size)tv.posterGuide else null
        val recovered by key(guide) {
            produceState<List<String>?>(if(guide==null)emptyList() else null) {
                if(guide==null)return@produceState
                delay(75)
                value=withContext(Dispatchers.Default) {
                    guide.candidates(channel.stationId ?: channel.tvgId,channel.guideName ?: channel.name,program,logo)
                        .filter { tv.posterHealth.usable(it) }.take(2)
                }
            }
        }
        // Each failure advances once. Keep the candidate list stable while
        // this program is focused, even if a slow request finishes late.
        var attempt by remember(guide) { mutableIntStateOf(0) }
        val primary=direct.getOrNull(index) ?: recovered?.getOrNull(attempt)
        var loaded by remember(primary){mutableStateOf(false)}
        fun skip(url:String) {
            if((direct.getOrNull(index) ?: recovered?.getOrNull(attempt))!=url)return
            tv.posterHealth.failed(url)
            if(index<direct.size)index++ else attempt++
        }
        if(primary!=null && !loaded) {
            LaunchedEffect(primary,lifecycle) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    delay(5000)
                    if(!loaded)skip(primary)
                }
            }
        }
        if(primary==null && recovered!=null && query!=null && failures<2) {
            LaunchedEffect(lifecycle,failures) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    try {
                        if(failures>0) tv.posters.invalidate(query,options)
                        extra=tv.posters.cached(query,options)
                        if(extra==null) {
                            delay(280)
                            extra=withTimeoutOrNull(33_000){tv.posters.resolve(query,options)}
                            if(extra==null) {
                                delay(15_000)
                                extra=withTimeoutOrNull(33_000){tv.posters.resolve(query,options)}
                            }
                        }
                    } catch(e:CancellationException){throw e} catch(_:Exception){ /* retain fallback */ }
                }
            }
        }
        val model=remember(context,primary,extra,options.save){
            if(primary!=null) guideRequest(context,primary,options.save) else extra
        }
        // Guides mostly send 3:4 posters. A frame of that shape shows them whole, and every other picture fills it.
        Box(Modifier.width(if(compact)67.5.dp else 82.5.dp).height(if(compact)90.dp else 110.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.linearGradient(listOf(tint(.33f),tint(.065f)))),contentAlignment=Alignment.Center) {
            Icon(Icons.Outlined.LiveTv,null,Modifier.size(if(compact)24.dp else 30.dp),tint=mint.copy(alpha=.72f))
            if(model!=null) key(model) { AsyncImage(model=model,contentDescription=program.title,contentScale=ContentScale.Crop,
                modifier=Modifier.fillMaxSize(),onSuccess={loaded=true},onError={
                    if(primary!=null) skip(primary)
                    else if(primary==null && extra==model){extra=null;failures++}
                }) }
        }
    }
}
