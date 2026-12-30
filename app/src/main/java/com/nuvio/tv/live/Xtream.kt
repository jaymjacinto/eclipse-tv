package com.nuvio.tv.live

import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

internal class SourceProblem(val note:String): IOException(note)
internal class HttpFailure(val code:Int): IOException()
internal fun problem(e:Exception):String = when(e) {
    is SourceProblem -> e.note
    is TooLarge -> "This playlist is too large to load."
    is UnknownHostException -> "Server name not found. Check the address."
    is SSLException -> "Secure connection failed. Check HTTPS and the port."
    is InterruptedIOException -> "Server timed out. Try refreshing."
    is HttpFailure -> when(e.code) {
        401,403 -> "Access refused. Check credentials or the provider’s user agent."
        404 -> "Provider endpoint not found. Check server URL and port."
        else -> "Provider returned HTTP ${e.code}."
    }
    else -> "Couldn’t load channels. Check the server, port and playlist."
}

internal fun Source.cleaned():Source {
    val raw=address.trim()
    val server=if (xtream && raw.isNotEmpty() && !raw.contains("://")) "http://$raw" else raw
    val name=label.trim().ifBlank { web(server)?.toHttpUrl()?.host?.take(48).orEmpty() }
    return copy(label=name,address=server,user=user.trim(),agent=agent.trim(),epg=epg.trim())
}

internal fun Source.base() = address.toHttpUrl().newBuilder().query(null).fragment(null).apply {
    val segments=address.toHttpUrl().pathSegments
    var i=segments.lastIndex
    while(i>=0 && segments[i].isBlank()) i--
    if(i>=0 && segments[i].lowercase() in setOf("get.php","player_api.php","xmltv.php","panel_api.php")) i--
    encodedPath("/"+address.toHttpUrl().encodedPathSegments.take(i+1).joinToString("/"))
}

private fun Source.api(action:String?=null) = endpoint("player_api.php").apply {
    if(action!=null) addQueryParameter("action",action)
}.build().toString()

// Stream one row at a time. Large providers can include many unused fields per channel.
private fun rows(input:InputStream, consume:(Map<String,String>)->Unit) {
    val r=JsonReader(input.bufferedReader())
    require(r.peek()==JsonToken.BEGIN_ARRAY)
    r.beginArray()
    while(r.hasNext()) {
        if(r.peek()!=JsonToken.BEGIN_OBJECT) { r.skipValue(); continue }
        r.beginObject()
        val row=mutableMapOf<String,String>()
        while(r.hasNext()) {
            val k=r.nextName()
            when(r.peek()) {
                JsonToken.STRING,JsonToken.NUMBER -> row[k]=r.nextString().trim()
                else -> r.skipValue()
            }
        }
        r.endObject()
        consume(row)
    }
    r.endArray()
}

private fun Source.formats(format:Int):List<String> {
    if(format==1) return listOf("ts")
    if(format==2) return listOf("m3u8")
    // HLS keeps about half a minute saved up. A direct stream often arrives no faster than it plays, so on a shaky
    // line it stops again and again (LiveStall32Test, shaky). It stays the backup.
    return listOf("m3u8","ts")
}

private fun Source.authorize(format:Int):List<String> {
    val desired=formats(format)
    val info=download(api(), 1024L*1024,agent) { input,_ ->
        JsonParser.parseReader(input.bufferedReader()).asJsonObject.getAsJsonObject("user_info")
    } ?: return desired
    val status=info["status"]?.takeIf { it.isJsonPrimitive }?.asString?.lowercase()
    if(status in setOf("expired","disabled","banned","inactive","suspended"))
        throw SourceProblem("Xtream account is $status. Check with your provider.")
    if(info["auth"]?.takeIf { it.isJsonPrimitive }?.asString in setOf("0","false"))
        throw SourceProblem("Xtream login rejected. Check username and password.")
    val allowed=info["allowed_output_formats"]?.takeIf { it.isJsonArray }?.asJsonArray
        ?.mapNotNull { if(it.isJsonPrimitive) it.asString.lowercase() else null }.orEmpty()
    return if(format==0) desired.filter { it in allowed }.ifEmpty { desired } else desired
}

private fun Source.liveStreams(formats:List<String>,early:((List<Stream>)->Unit)?):Playlist {
    val categories=mutableMapOf<String,String>()
    try {
        download(api("get_live_categories"),8L shl 20,agent) { input,_ ->
            rows(input) { r ->
                val id=r["category_id"] ?: return@rows
                r["category_name"]?.let { categories[id]=it.take(90) }
            }
        }
    } catch (_:Exception) { /* Category metadata is optional. */ }
    val streams=ArrayList<Stream>()
    val server=base().build()
    val prefix=base().addPathSegment("live").addPathSegment(user).addPathSegment(password).build().toString()
    val headers=if(agent.isBlank()) emptyMap() else mapOf("User-Agent" to agent)
    download(api("get_live_streams"),96L shl 20,agent) { input,_ ->
        rows(input) { r ->
            val id=r["stream_id"]?.toLongOrNull()?.takeIf { it>0 } ?: return@rows
            val name=r["name"]?.takeIf { it.isNotBlank() }?.take(160) ?: return@rows
            val group=(categories[r["category_id"]] ?: r["category_name"]).orEmpty().ifBlank { "Other" }
            val icon=r["stream_icon"]?.takeUnless { it.isBlank() || it=="null" }?.let { web(server.resolve(it)?.toString()) }
            val epg=r["epg_channel_id"].orEmpty().takeUnless { it=="null" }.orEmpty()
            val days = r["tv_archive_duration"]?.toIntOrNull() ?: 1
            val archive = if (r["tv_archive"]=="1" && days>0)
                com.nuvio.tv.livetv.model.CatchupInfo("xc", null, days.coerceAtMost(365)) else null
            for(ext in formats) {
                streams.add(Stream(name,group.take(90),r["num"].orEmpty().take(8),epg,icon,
                    "$prefix/$id.$ext",headers=headers,archive=archive))
            }
            if (streams.size==24*formats.size) early?.invoke(streams.toList())
            require(streams.size<=120000)
        }
    }
    if(streams.isEmpty()) throw SourceProblem("Provider returned no live channels.")
    return Playlist(streams,emptyList())
}

private fun Source.fromM3u(format:Int,early:((List<Stream>)->Unit)?):Playlist {
    val data=download(playlistUrl(format),64L shl 20,agent) { input,base ->
        playlist(input,base) { rows ->
            early?.invoke(if(agent.isBlank()) rows else rows.map { it.copy(headers=mapOf("User-Agent" to agent)+it.headers) })
        }
    }
    return if(agent.isBlank()) data else data.copy(streams=data.streams.map {
        it.copy(headers=mapOf("User-Agent" to agent)+it.headers)
    })
}

private val panelHls=Regex("(https?://[^/?]+/(?:live/)?[^/?]+/[^/?]+/\\d+)\\.m3u8")

/** A playlist link can list a provider's channels as HLS. The same address usually answers as a direct stream, which makes a backup. */
internal fun withDirect(streams:List<Stream>):List<Stream> {
    val known=streams.mapTo(HashSet()) { it.url }
    return streams.flatMap { stream ->
        val direct=panelHls.matchEntire(stream.url)?.let { it.groupValues[1]+".ts" }
        if(direct==null || direct in known) listOf(stream) else listOf(stream,stream.copy(url=direct))
    }
}

internal fun Source.fetch(format:Int,early:((List<Stream>)->Unit)?=null):Playlist {
    if(!xtream) return fromM3u(format,early).let { if(format==0) it.copy(streams=withDirect(it.streams)) else it }
    val outputs=try { authorize(format) }
        catch (e:SourceProblem) { throw e }
        catch (e:UnknownHostException) { throw e }
        catch (e:SSLException) { throw e }
        catch (_:Exception) { formats(format) } // Some panels only expose actions or playlists.
    try { return liveStreams(outputs,early) }
    catch (primary:Exception) {
        var failure:Exception=primary
        for(output in outputs) {
            try {
                val data=fromM3u(if(output=="ts") 1 else 2,early)
                if(outputs.size<2) return data
                return data.copy(streams=data.streams.flatMap { stream ->
                    val path=stream.url.substringBefore('?')
                    if(!path.endsWith(".m3u8",true)) listOf(stream)
                    else listOf(stream,stream.copy(url=path.dropLast(5)+".ts"+stream.url.removePrefix(path)))
                })
            } catch(e:Exception) { if(primary !is SourceProblem) failure=e }
        }
        throw failure
    }
}

/** How many connections the provider allows for a login, and how many it counts right now. */
internal data class Connections(val used:Int?,val allowed:Int?) {
    val text get()=when {
        // Some providers keep counting 0 while a TV is playing, so 0 says nothing.
        used!=null && used>0 && allowed!=null -> "$allowed allowed, $used counted"
        allowed!=null -> "$allowed allowed"
        used!=null && used>0 -> "$used counted"
        else -> "Not listed"
    }
}

/** The login most channels use. A playlist link from a provider carries it in every channel's address. */
internal fun Source.login(streams:List<Stream>):Source? = if(xtream) this else streams.asSequence().take(5000).mapNotNull { stream ->
    val url=web(stream.url)?.toHttpUrl() ?: return@mapNotNull null
    val parts=url.pathSegments.let { if(it.firstOrNull()=="live") it.drop(1) else it }
    if(parts.size!=3 || parts[0].isBlank() || parts[1].isBlank() || parts[2].substringBefore('.').toLongOrNull()==null) null
    else Source("",url.newBuilder().encodedPath("/").query(null).build().toString(),parts[0],parts[1],agent=agent)
}.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

/** Null when the provider doesn't answer that question. */
internal fun Source.connections():Connections? = try {
    download(api(),1024L*1024,agent) { input,_ ->
        JsonParser.parseReader(input.bufferedReader()).asJsonObject.getAsJsonObject("user_info")
    }?.let { info ->
        fun number(name:String)=info[name]?.takeIf { it.isJsonPrimitive }?.asString?.toIntOrNull()
        Connections(number("active_cons"),number("max_connections")?.takeIf { it>0 })
    }
} catch(_:Exception) { null }
