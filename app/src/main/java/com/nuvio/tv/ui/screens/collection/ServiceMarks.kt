package com.nuvio.tv.ui.screens.collection

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import java.util.Locale

// Optically balance tall lockups and wide wordmarks. The transparent artwork
// is independent of the card dimensions and never uses a crop decoder.
internal enum class ServiceMark(val image: Int, val ink: Long, val width: Float, val white: Boolean = false) {
    NETFLIX(R.drawable.service_netflix,0xff170c18,.65f),
    PRIME(R.drawable.service_prime,0xff0757a2,.63f,true),
    DISNEY(R.drawable.service_disney,0xff0b3156,.55f,true),
    APPLE(R.drawable.service_appletv,0xff171e2a,.46f,true),
    HULU(R.drawable.service_hulu,0xff062b25,.49f),
    DISCOVERY(R.drawable.service_discovery,0xff0955aa,.71f,true),
    DISCOVERY_PLUS(R.drawable.service_discoveryplus,0xffdce9fe,.72f),
    MAX(R.drawable.service_max,0xff173cba,.53f,true),
    HBO(R.drawable.service_hbo,0xff211d40,.47f,true),
    HBO_MAX(R.drawable.service_hbomax,0xff392170,.54f,true),
    PARAMOUNT(R.drawable.service_paramount,0xff133dab,.68f,true),
    PEACOCK(R.drawable.service_peacock2,0xff171c2b,.66f,true),
    CRUNCHYROLL(R.drawable.service_crunchy,0xffad4311,.49f,true),
    TUBI(R.drawable.service_tubi,0xff392484,.48f),
    STARZ(R.drawable.service_starz,0xff113444,.62f,true),
    PLUTO(R.drawable.service_pluto,0xffffdc32,.62f)
}

// Only exact service names in provider rows get the built-in plates. Custom
// titles, other rows and explicit user logo layers still use addon artwork.
internal fun serviceMark(group: String?, title: String, custom: String?): ServiceMark? {
    if (!custom.isNullOrBlank()) return null
    val name = title.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() || it=='+' }
    if (name!="netflix" && group?.lowercase(Locale.ROOT)?.let {
            "stream" in it || "service" in it || "provider" in it || "platform" in it || "network" in it
        } != true) return null
    return when(name) {
        "netflix" -> ServiceMark.NETFLIX
        "primevideo","amazonprime","amazonprimevideo","prime" -> ServiceMark.PRIME
        "disney+","disneyplus","disney" -> ServiceMark.DISNEY
        "appletv","appletv+","appletvplus" -> ServiceMark.APPLE
        "discovery","discoverychannel" -> ServiceMark.DISCOVERY
        "discovery+","discoveryplus" -> ServiceMark.DISCOVERY_PLUS
        "paramount","paramount+","paramountplus" -> ServiceMark.PARAMOUNT
        "hbomax" -> ServiceMark.HBO_MAX
        "hbo" -> ServiceMark.HBO
        "max" -> ServiceMark.MAX
        "hulu" -> ServiceMark.HULU
        "peacock","peacocktv" -> ServiceMark.PEACOCK
        "starz" -> ServiceMark.STARZ
        "pluto","plutotv" -> ServiceMark.PLUTO
        "crunchyroll" -> ServiceMark.CRUNCHYROLL
        "tubi","tubitv" -> ServiceMark.TUBI
        else -> null
    }
}

@Composable
internal fun ServicePlate(mark: ServiceMark,title: String) {
    val ink=Color(mark.ink)
    val plate=androidx.compose.runtime.remember(mark) {
        Brush.linearGradient(listOf(lerp(ink,Color.White,.08f),ink,lerp(ink,Color.Black,.32f)))
    }
    Box(Modifier.fillMaxSize().background(plate),contentAlignment=Alignment.Center) {
        AsyncImage(model=mark.image,contentDescription=title,contentScale=ContentScale.Fit,
            alignment=Alignment.Center, colorFilter=when {
                mark.white -> ColorFilter.tint(Color.White)
                mark == ServiceMark.HULU -> ColorFilter.tint(Color(0xff1ce783))
                else -> null
            },
            modifier=Modifier.fillMaxWidth(mark.width).fillMaxHeight(.59f))
    }
}
