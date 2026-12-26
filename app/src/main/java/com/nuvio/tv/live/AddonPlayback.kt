package com.nuvio.tv.live

import com.nuvio.tv.data.remote.dto.StreamDto
import java.net.URLDecoder
import com.nuvio.tv.ui.screens.player.PlayerMediaSourceFactory

internal data class AddonLink(val url:String, val headers:Map<String,String>, val hls:Boolean)
private val headerName = Regex("[A-Za-z0-9_-]+")
private val forbidden = setOf("host","connection","content-length","transfer-encoding","upgrade","proxy-authorization","range","accept-encoding")
private val hlsLabel = Regex("""(?i)\bhls\b|\.m3u8""")
private val inlineKeys = setOf("referer","referrer","user-agent","origin")

internal fun addonLink(stream:StreamDto):AddonLink? {
    val raw = stream.url?.trim() ?: return null
    val inline = raw.substringAfter('|',"")
    val hasHeaders = inline.substringBefore('=').lowercase() in inlineKeys
    val url = web(if (hasHeaders) raw.substringBefore('|') else raw) ?: return null
    val headers = linkedMapOf<String,String>()
    fun add(key:String,value:String) {
        if(!headerName.matches(key) || key.lowercase() in forbidden ||
            value.isBlank() || !value.all { it.code in 32..126 }) return
        val name = when(key.lowercase()) {
            "user-agent" -> "User-Agent"
            "referer","referrer" -> "Referer"
            "origin" -> "Origin"
            else -> key
        }
        headers.keys.firstOrNull { it.equals(name,true) }?.let { headers.remove(it) }
        headers[name] = value
    }
    if(hasHeaders) for(pair in inline.split('&')) {
        val key = pair.substringBefore('=')
        if(key.lowercase() in inlineKeys)
            runCatching { URLDecoder.decode(pair.substringAfter('=',""),"UTF-8") }.getOrNull()?.let { add(key,it) }
    }
    val hints=stream.behaviorHints
    hints?.proxyHeaders?.request.orEmpty().forEach { (k,v) -> add(k,v) }
    val mime = PlayerMediaSourceFactory.inferMimeType(url,hints?.filename,hints?.proxyHeaders?.response)
    val hls = mime.equals("application/x-mpegURL",true) ||
        listOfNotNull(hints?.filename,stream.name,stream.title).any { hlsLabel.containsMatchIn(it) }
    return AddonLink(url,headers,hls)
}

// A proxy may redirect to a playlist without a file extension. Try the other
// demuxer once on a format error, never for authorization or network errors.
internal fun addonHls(url:String, hinted:Boolean):Boolean {
    val path=url.substringBefore('?').lowercase()
    return when {
        path.endsWith(".mpd") || path.endsWith(".ts") || path.endsWith(".mp4") -> false
        path.contains("m3u8") || path.contains("/hls/") -> true
        else -> hinted || url.substringAfter('?',"").lowercase().split('&').any {
            it in setOf("format=hls","type=hls","output=m3u8","format=m3u8") }
    }
}
