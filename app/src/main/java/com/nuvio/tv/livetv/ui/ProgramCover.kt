package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import coil3.Image
import coil3.compose.asPainter
import coil3.request.SuccessResult
import androidx.compose.foundation.Image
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
                try {
                    withTimeoutOrNull(17_500L){
                        val own=if(options.guide)guidePoster(context,tv,item.guideImages(null),options.save) else null
                        if(own==null && options.external) posterQuery(item)?.let { tv.posters.resolve(it,options,prefetch=true) }
                    }
                } catch(e:CancellationException){throw e} catch(_:Exception){ /* optional prefetch */ }
            }
        }
    }
}

/** The first of these pictures that loads. */
private suspend fun guidePoster(context:android.content.Context,tv:LiveStore,urls:List<String>,save:Boolean):Image? {
    for(url in urls) {
        if(!tv.posterHealth.usable(url))continue
        when(val result=withTimeoutOrNull(5_000){context.imageLoader.execute(guideRequest(context,url,save))}) {
            is SuccessResult -> if(result.image.width>0 && result.image.height>0) return result.image
            else -> tv.posterHealth.failed(url)
        }
    }
    return null
}

/** A poster from the services the viewer allows, looked up twice at most. */
private suspend fun fallbackPoster(context:android.content.Context,tv:LiveStore,query:PosterQuery,options:ArtworkOptions):Image? {
    repeat(2) { round ->
        try {
            val data=tv.posters.cached(query,options) ?: run {
                delay(if(round==0)280 else 15_000)
                withTimeoutOrNull(33_000){tv.posters.resolve(query,options)}
            }
            if(data!=null) {
                val result=context.imageLoader.execute(ImageRequest.Builder(context).data(data).size(240,320).scale(Scale.FILL).build())
                if(result is SuccessResult && result.image.width>0 && result.image.height>0) return result.image
                tv.posters.invalidate(query,options)
            }
        } catch(e:CancellationException){throw e} catch(_:Exception){ /* the logo stays */ }
    }
    return null
}

/** The guide's picture in its own shape, then a poster from the fallbacks, then the channel's logo. Never cropped. */
@Composable
internal fun ProgramCover(program:EpgProgram, channel:LiveChannel,compact:Boolean=false) {
    val logo=channel.logo
    val tv=LocalLive.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val options=tv.options.artwork
    if(!options.enabled)return
    val context=LocalContext.current
    val height=if(compact)90.dp else 110.dp
    // Keep the last picture's width while the next one loads, so the text beside it moves as little as possible.
    var width by remember { mutableStateOf(height*.75f) }
    key(tv,channel.key,program,options) {
        var poster by remember { mutableStateOf<Image?>(null) }
        var waited by remember { mutableStateOf(false) }
        val guide=if(options.guide)tv.posterGuide else null
        if(poster==null) LaunchedEffect(guide,lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // A saved poster is there at once. Only show the logo when it takes longer.
                launch { delay(350); waited=true }
                val own=if(options.guide)guidePoster(context,tv,program.guideImages(logo),options.save) else null
                val found=own ?: guide?.let {
                    delay(75)
                    val others=withContext(Dispatchers.Default) {
                        it.candidates(channel.stationId ?: channel.tvgId,channel.guideName ?: channel.name,program,logo)
                    }
                    guidePoster(context,tv,others,options.save)
                } ?: if(options.external)posterQuery(program)?.let { fallbackPoster(context,tv,it,options) } else null
                if(found!=null) {
                    width=height*(found.width.toFloat()/found.height).coerceIn(.6f,16f/9)
                    poster=found
                }
            }
        }
        Box(Modifier.size(width,height),contentAlignment=if(compact)Alignment.CenterEnd else Alignment.CenterStart) {
            val image=poster
            if(image!=null) {
                val shape=image.width.toFloat()/image.height
                val w=minOf(width,height*shape)
                Image(remember(image){image.asPainter(context)},program.title,Modifier.size(w,w/shape)
                    .clip(RoundedCornerShape(8.dp)),contentScale=ContentScale.FillBounds)
            } else Box(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))
                .background(Brush.linearGradient(listOf(tint(.33f),tint(.065f)))),contentAlignment=Alignment.Center) {
                if(waited) ChannelLogo(channel,if(compact)34.dp else 42.dp)
            }
        }
    }
}
