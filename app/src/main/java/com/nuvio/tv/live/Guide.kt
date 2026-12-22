package com.nuvio.tv.live

import com.nuvio.tv.styleId
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.*

internal const val MINUTE = 60000L
internal const val HALF = 30 * MINUTE
internal const val DAY = 48 * HALF
internal data class Show(val start: Long, val end: Long, val title: String,
                         val episode: String = "", val category: String = "") {
    fun contains(t: Long) = t >= start && t < end
    private var sportsFlag: Boolean? = null
    fun sports(): Boolean = sportsFlag ?: (sport.containsMatchIn(category) || sport.containsMatchIn(title)).also { sportsFlag = it }
}
private val sport = Regex("""\b(sport[s]?|football|basketball|soccer|baseball|hockey|tennis|nba|nfl|mlb|nhl|mls|ncaa|nascar|f1|mma|boxing|golf|racing|cricket|rugby|fútbol)\b""", RegexOption.IGNORE_CASE)
internal data class Station(val id: String, val name: String, val icon: String?, val shows: List<Show>)
internal data class Stream(val name: String, val group: String, val number: String, val id: String,
                           val logo: String?, val url: String, val alias: String = "",
                           val headers: Map<String,String> = emptyMap())
internal data class Playlist(val streams: List<Stream>, val guides: List<String>)
internal data class Channel(val key: String, val main: Stream, val groups: Set<String>,
                            val sources: List<Stream>, val station: Station?) {
    val numberValue = main.number.toDoubleOrNull() ?: Double.MAX_VALUE
    val logo get() = station?.icon ?: main.logo
    val shows get() = station?.shows.orEmpty()
    fun at(t: Long): Show? {
        val i = shows.binarySearchBy(t) { it.start }
        return shows.getOrNull(if (i < 0) -i-2 else i)?.takeIf { it.contains(t) }
    }
}
internal fun web(url: String?) = url?.trim()?.toHttpUrlOrNull()?.takeIf {
    it.username.isEmpty() && it.password.isEmpty()
}?.toString()

private val attribute = Regex("""([\w-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,]+))""")
private fun attributes(text: String) = attribute.findAll(text).associate { m ->
    m.groupValues[1].lowercase() to m.groupValues.drop(2).joinToString("").trim()
}
private fun splitInfo(line: String): Pair<Map<String,String>,String> {
    var quote = ' '
    for ((i,c) in line.withIndex()) {
        if (quote != ' ') { if (c == quote) quote = ' ' }
        else if (c == '"' || c == '\'') quote = c
        else if (c == ',') return attributes(line.take(i)) to line.substring(i+1).trim()
    }
    return attributes(line) to ""
}
internal fun playlist(input: InputStream, base: String): Playlist {
    val streams = ArrayList<Stream>()
    val guides = linkedSetOf<String>()
    val origin = base.toHttpUrlOrNull()
    fun link(raw: String?) = raw?.takeIf { it.isNotBlank() }?.let { web(origin?.resolve(it)?.toString()) }
    var info: Map<String,String>? = null
    var title = ""
    var group = ""
    var headers = mutableMapOf<String,String>()
    val reader = input.bufferedReader()
    val lineBuffer = StringBuilder()
    val chars=CharArray(8192)
    var pos=0
    var size=0
    fun boundedLine(): String? {
        lineBuffer.setLength(0)
        while (true) {
            if(pos>=size){size=reader.read(chars);pos=0}
            val ch=if(size<0)-1 else chars[pos++].code
            if (ch == -1 && lineBuffer.isEmpty()) return null
            if (ch == -1 || ch == 10 || ch == 13) return lineBuffer.toString()
            require(lineBuffer.length < 65536) { "Playlist line too long" }
            lineBuffer.append(ch.toChar())
        }
    }
    generateSequence(::boundedLine).forEach forEachLine@ { data ->
        val line = data.trim().removePrefix("\uFEFF")
        when {
            line.startsWith("#EXTM3U",true) -> attributes(line).filterKeys {
                it == "x-tvg-url" || it == "url-tvg" || it == "tvg-url"
            }.values.flatMap { it.split(',',' ') }.mapNotNullTo(guides, ::link)
            line.startsWith("#EXTINF:",true) -> {
                val (fields, name) = splitInfo(line)
                info = fields
                title = name.ifBlank { fields["tvg-name"].orEmpty() }
                group = fields["group-title"].orEmpty()
                headers = mutableMapOf()
            }
            line.startsWith("#EXTGRP:",true) -> group = line.substringAfter(':').trim()
            line.startsWith("#EXTVLCOPT:http-user-agent=") -> headers["User-Agent"] = line.substringAfter('=')
            line.startsWith("#EXTVLCOPT:http-referrer=") -> headers["Referer"] = line.substringAfter('=')
            line.isNotBlank() && !line.startsWith('#') -> {
                val fields = info ?: return@forEachLine
                info = null
                val url = link(line.substringBefore('|')) ?: return@forEachLine
                val path = url.substringBefore('?').lowercase()
                if (path.endsWith(".mp4") || path.endsWith(".mkv") ||
                    path.contains("/movie/") || path.contains("/series/") || title.isBlank()) return@forEachLine
                line.substringAfter('|',"").split('&').forEach { part ->
                    val key = listOf("User-Agent","Referer","Origin").find { it.equals(part.substringBefore('='),true) }
                    if (key != null) headers[key] = runCatching {
                        java.net.URLDecoder.decode(part.substringAfter('='),"UTF-8")
                    }.getOrDefault("")
                }
                streams.add(Stream(title.take(160),group.ifBlank { "Other" }.take(90),
                    fields["tvg-chno"].orEmpty().take(8),fields["tvg-id"].orEmpty().trim(),
                    link(fields["tvg-logo"]),url,fields["tvg-name"].orEmpty(),
                    headers.filterValues { it.isNotBlank() && it.all { c -> c in ' '..'~' } }))
                require(streams.size <= 60000)
            }
        }
    }
    require(streams.isNotEmpty())
    return Playlist(streams,guides.take(6))
}

private val twelveOrFourteen = intArrayOf(12,14)
internal class GuideTimes {
    private val format = SimpleDateFormat("yyyyMMddHHmmss Z",Locale.US).apply { isLenient = false }
    private val cache = mutableMapOf<String,Long>()
    fun read(value: String?): Long? {
        if (value == null) return null
        cache[value]?.let { return it }
        val raw = value.trim()
        val digits = raw.takeWhile { it.isDigit() }
        if (digits.length !in twelveOrFourteen) return null
        val zone = raw.drop(digits.length).trim().replace(":","")
        val offset = when(zone) { "", "Z", "UTC", "GMT" -> "+0000"; else -> zone }
        val result = runCatching { format.parse(digits.padEnd(14,'0')+" "+offset)?.time }.getOrNull() ?: return null
        if (cache.size < 4096) cache[value] = result
        return result
    }
}

// Stream XMLTV in a bounded window. Ignore DTDs and never load external entities.
internal fun guide(input: InputStream, xml: XmlPullParser, now: Long, base: String): List<Station> {
    val names = mutableMapOf<String,String>()
    val icons = mutableMapOf<String,String>()
    val listings = mutableMapOf<String, MutableList<Show>>()
    val time = GuideTimes()
    var channel: String? = null
    var pid: String? = null
    var start = 0L
    var end = 0L
    var title = ""
    var sub = ""
    var categories = ""
    var count = 0
    var tv = false
    val origin = base.toHttpUrlOrNull()
    fun attr(k: String) = xml.getAttributeValue(null,k)
    if (xml.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL)) xml.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL,false)
    require(!xml.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL))
    xml.setInput(input,null)
    while (xml.next() != XmlPullParser.END_DOCUMENT) {
        if (xml.eventType == XmlPullParser.START_TAG) {
            when (xml.name) {
                "tv" -> tv = true
                "channel" -> channel = attr("id")?.trim()?.takeIf { it.length in 1..512 }
                "display-name" -> channel?.let { names.putIfAbsent(it,xml.nextText().trim().take(160)) }
                "icon" -> channel?.let { id ->
                    attr("src")?.takeIf { it.isNotBlank() }?.let { web(origin?.resolve(it)?.toString()) }
                        ?.let { icons.putIfAbsent(id,it) }
                }
                "programme" -> {
                    start = time.read(attr("start")) ?: 0L
                    end = time.read(attr("stop")) ?: (start + HALF)
                    pid = if (start < now + 2*DAY && end > now - 2*HALF && end > start) attr("channel")?.trim()?.takeIf { it.length in 1..512 } else null
                    title = ""; sub = ""; categories = ""
                }
                "title" -> if (pid != null && title.isEmpty()) title = xml.nextText().trim().take(180)
                "sub-title" -> if (pid != null && sub.isEmpty()) sub = xml.nextText().trim().take(160)
                "category" -> if (pid != null && categories.length < 96) categories += " " + xml.nextText().take(80)
            }
        } else if (xml.eventType == XmlPullParser.END_TAG) {
            when (xml.name) {
                "channel" -> channel = null
                "programme" -> {
                    pid?.let { id ->
                        if (title.isNotBlank() && count < 155000) {
                            listings.getOrPut(id) { mutableListOf() }.add(Show(start,end,title,sub,categories))
                            count++
                        }
                    }
                    pid = null
                }
            }
        }
        require(names.size <= 60000 && icons.size <= 60000)
    }
    require(tv && (listings.isNotEmpty() || names.isNotEmpty() || icons.isNotEmpty()))
    return (names.keys + icons.keys + listings.keys).map { id ->
        val sorted = listings.remove(id) ?: mutableListOf()
        sorted.sortBy { it.start }
        var n=0
        for (item in sorted) {
            if (n>0 && item.start == sorted[n-1].start) continue
            if (n>0 && sorted[n-1].end > item.start) sorted[n-1]=sorted[n-1].copy(end=item.start)
            sorted[n++]=item
        }
        if (n<sorted.size) sorted.subList(n,sorted.size).clear()
        Station(id,names[id] ?: id,icons[id],sorted)
    }
}

private val quality = Regex("""(?i)\s*[|\[( -]*(?:uhd|fhd|hd|sd|4k|1080p|720p)[)\]]?\s*$""")
private val punctuation = Regex("""[^\p{L}\p{N}+]+""")
internal fun normalized(name: String) = name.lowercase().replace(quality,"").replace(punctuation,"")
internal fun channels(streams: List<Stream>, guides: List<Station>, assigned: Map<String,String>,
                      merge: Boolean): List<Channel> {
    val stations = guides.groupBy { it.id.lowercase() }.mapValues { (_,copies) ->
        if (copies.size == 1) copies.first() else copies.first().copy(
            icon = copies.firstNotNullOfOrNull { it.icon },
            shows = copies.flatMap { it.shows }.distinctBy { it.start }.sortedBy { it.start })
    }
    val byName = stations.values.groupBy { normalized(it.name) }
    val grouped = streams.groupBy { row ->
        val name = normalized(row.name).ifBlank { row.name }
        val id = row.id.lowercase()
        // Do not conflate distinct local affiliates that share a generic network ID.
        styleId("$id|$name" + if (merge) "" else "|"+row.url.substringBefore('?'))
    }
    return grouped.map { (key,list) ->
        val row = list.first()
        val matched = assigned[key]?.let { stations[it.lowercase()] }
            ?: list.firstNotNullOfOrNull { stations[it.id.lowercase()] }
            ?: sequenceOf(row.alias,row.name).filter { it.isNotBlank() }
                .firstNotNullOfOrNull { byName[normalized(it)]?.singleOrNull() }
        Channel(key,row,list.map { it.group }.toSet(),list.distinctBy { it.url },matched)
    }
}

internal fun windowStart(time: Long) = time - time % HALF
internal fun gridShows(shows: List<Show>, from: Long, until: Long): List<Show> = buildList {
    var edge = from
    // Lists are sorted at import. Seek the first intersecting cell instead of
    // walking the entire station history every time the cursor moves.
    var i=0
    var hi=shows.size
    while(i<hi){
        val mid=(i+hi) ushr 1
        if(shows[mid].end<=from)i=mid+1 else hi=mid
    }
    while (i > 0 && shows[i-1].end > from) i--
    while (i < shows.size) {
        val show = shows[i++]
        if (show.start >= until) break
        if (show.end <= edge) continue
        if (show.start > edge) add(Show(edge,show.start,"No listings"))
        add(if(show.start>=edge && show.end<=until)show else show.copy(start = maxOf(edge,show.start), end = minOf(until,show.end)))
        edge = show.end
    }
    if (edge < until) add(Show(edge,until,"No listings"))
}
