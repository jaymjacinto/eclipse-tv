package com.nuvio.tv.live

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.*

internal const val MINUTE = 60000L
internal const val HALF = 30 * MINUTE
internal const val DAY = 48 * HALF
internal data class Show(val start: Long, val end: Long, val title: String,
                         val episode: String = "", val category: String = "",
                         val description: String = "", val artwork: String = "", val alternateArt:String = "") {
    fun contains(t: Long) = t >= start && t < end
    private var sportsFlag: Boolean? = null
    fun sports(): Boolean = sportsFlag ?: (sport.containsMatchIn(category) || sport.containsMatchIn(title)).also { sportsFlag = it }
}
private val sport = Regex("""\b(sport[s]?|football|basketball|soccer|baseball|hockey|tennis|nba|nfl|mlb|nhl|mls|ncaa|nascar|f1|mma|boxing|golf|racing|cricket|rugby|fútbol)\b""", RegexOption.IGNORE_CASE)
internal data class Station(val id: String, val name: String, val icon: String?, val shows: List<Show>)
internal data class Stream(val name: String, val group: String, val number: String, val id: String,
                           val logo: String?, val url: String, val alias: String = "",
                           val headers: Map<String,String> = emptyMap(),
                           val archive: com.nuvio.tv.livetv.model.CatchupInfo? = null)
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

internal fun archiveInfo(fields: Map<String, String>): com.nuvio.tv.livetv.model.CatchupInfo? {
    val days = (fields["catchup-days"] ?: fields["timeshift"] ?: fields["tvg-rec"])?.toIntOrNull()
    val template = fields["catchup-source"]?.takeIf { it.length in 1..4096 }
    val type = fields["catchup"]?.lowercase()?.trim() ?: when {
        template != null -> "default"
        days != null && days > 0 -> "shift"
        else -> return null
    }
    if (type !in setOf("default","append","shift","timeshift","xc","xtream","flussonic","flussonic-hls","flussonic-ts","fs") ||
        type == "append" && template == null || days != null && days <= 0) return null
    return com.nuvio.tv.livetv.model.CatchupInfo(type, template, (days ?: 1).coerceAtMost(365))
}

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
internal fun playlist(input: InputStream, base: String, early: ((List<Stream>)->Unit)? = null): Playlist {
    val streams = ArrayList<Stream>()
    val guides = linkedSetOf<String>()
    val origin = base.toHttpUrlOrNull()
    fun link(raw: String?) = raw?.takeIf { it.isNotBlank() }?.let { web(origin?.resolve(it)?.toString()) }
    var archiveDefaults = emptyMap<String,String>()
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
            line.startsWith("#EXTM3U",true) -> attributes(line).also { attrs ->
                archiveDefaults = attrs.filterKeys { it.startsWith("catchup") || it == "timeshift" || it == "tvg-rec" }
            }.filterKeys {
                it == "x-tvg-url" || it == "url-tvg" || it == "tvg-url"
            }.values.flatMap { it.split(',',' ') }.mapNotNullTo(guides, ::link)
            line.startsWith("#EXTINF:",true) -> {
                val (fields, name) = splitInfo(line)
                info = fields
                title = name.ifBlank { fields["tvg-name"].orEmpty() }
                group = fields["group-title"].orEmpty()
                fields["user-agent"]?.let { headers["User-Agent"] = it }
            }
            line.startsWith("#EXTGRP:",true) -> group = line.substringAfter(':').trim()
            line.startsWith("#EXTHTTP:",true) -> runCatching {
                com.google.gson.JsonParser.parseString(line.substringAfter(':')).asJsonObject.entrySet().forEach { (name,value) ->
                    listOf("User-Agent","Referer","Origin").find { it.equals(name,true) }?.let { headers[it] = value.asString }
                }
            }
            line.startsWith("#EXTVLCOPT:http-user-agent=",true) -> headers["User-Agent"] = line.substringAfter('=')
            line.startsWith("#EXTVLCOPT:http-referrer=",true) -> headers["Referer"] = line.substringAfter('=')
            line.isNotBlank() && !line.startsWith('#') -> {
                // Options can stand before or after #EXTINF. They end with the address they belong to.
                val headers = headers.also { headers = mutableMapOf() }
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
                    headers.filterValues { it.isNotBlank() && it.all { c -> c in ' '..'~' } }, archiveInfo(if (archiveDefaults.isEmpty()) fields else archiveDefaults + fields)))
                if (streams.size==24) early?.invoke(streams.toList())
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

// Resolve only HTTP(S) program art against the final guide URL. Keep station
// branding separate even if a provider repeats it inside the programme.
private class GuideArt(base:String,private val now:Long) {
    private val origin=base.toHttpUrlOrNull()
    private val pool=HashMap<String,String>()
    private var budget=16_000_000
    var best=""; private set
    var other=""; private set
    private var rank=0
    private var otherRank=0
    fun reset(){best="";other="";rank=0;otherRank=0}
    fun add(raw:String?, priority:Int, start:Long, end:Long, logo:String?){
        val ref=raw?.trim()?.takeIf { it.length in 1..4096 } ?: return
        val link=web(origin?.resolve(ref)?.toString())?.takeIf { it.length<=4096 } ?: return
        if(link==logo)return
        if(link==best){rank=maxOf(rank,priority);return}
        if(link==other && priority<=otherRank)return
        if(priority<=otherRank)return
        val value=pool[link] ?: run {
            // Reserve most of the pool for current shows regardless of feed order.
            val reserve=when {
                start<=now && now<end && best.isEmpty() -> 0
                end>now && start<now+6*HALF && best.isEmpty() -> 8_000_000
                else -> 12_000_000
            }
            if(budget-link.length<reserve || pool.size>=(if(reserve>0)95000 else 155000))return
            budget-=link.length
            pool[link]=link
            link
        }
        if(priority>rank){
            other=best;otherRank=rank
            best=value;rank=priority
        }else { other=value;otherRank=priority }
    }
}

private fun Show.enrich(copy:Show):Show {
    if(copy.artwork.isEmpty() || !compatibleArt(copy))return this
    if(episode.isNotBlank() && copy.episode.isNotBlank() && !episode.equals(copy.episode,true))return this
    if(artwork.isEmpty())return this.copy(artwork=copy.artwork,alternateArt=copy.alternateArt)
    if(alternateArt.isNotEmpty())return this
    val alternative=if(artwork==copy.artwork)copy.alternateArt else copy.artwork
    return if(alternative.isBlank())this else this.copy(alternateArt=alternative)
}

private const val RELAXED = "http://xmlpull.org/v1/doc/features.html#relaxed"
// Stream XMLTV in a bounded window. Ignore DTDs and never load external entities.
internal fun guide(input: InputStream, xml: XmlPullParser, now: Long, base: String, publicFeed: Boolean = false,
                   trim: Boolean = true): List<Station> {
    val names = mutableMapOf<String,String>()
    val icons = mutableMapOf<String,String>()
    val window=ScheduleWindow(now)
    val listings=window.listings
    val time = GuideTimes()
    var channel: String? = null
    var pid: String? = null
    var start = 0L
    var end = 0L
    var title = ""
    var sub = ""
    var categories = ""
    var description = ""
    val art=GuideArt(base,now)
    var imageDepth=0
    var imageRank=0
    var programDepth=0
    var artContainer=0
    // Keep metadata bounded on memory-constrained TVs, prioritizing near-term shows.
    var remainingText = 9_000_000
    var tv = false
    val origin = base.toHttpUrlOrNull()
    fun attr(k: String) = xml.getAttributeValue(null,k)
    if (xml.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL)) xml.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL,false)
    require(!xml.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL))
    // Hand-made guides often hold a stray "&" or an unclosed tag. Read past those.
    if (!publicFeed) runCatching { xml.setFeature(RELAXED,true) }
    fun text(): String {
        val depth = xml.depth
        var first = ""
        var more: StringBuilder? = null
        while (true) when (xml.next()) {
            XmlPullParser.TEXT -> if (first.isEmpty()) first = xml.text.orEmpty()
                else (more ?: StringBuilder(first).also { more = it }).append(xml.text)
            XmlPullParser.END_TAG -> if (xml.depth <= depth) return more?.toString() ?: first
            XmlPullParser.END_DOCUMENT -> throw java.io.EOFException()
        }
    }
    xml.setInput(if (trim) CurrentShows(input,now) else input,null)
    try { while (xml.next() != XmlPullParser.END_DOCUMENT) {
        if (xml.eventType == XmlPullParser.TEXT && imageDepth>0 && xml.depth>=imageDepth) {
            art.add(xml.text,imageRank,start,end,icons[pid])
        } else if (xml.eventType == XmlPullParser.START_TAG) {
            val tag=xml.name.substringAfterLast(':').lowercase()
            when (tag) {
                "tv" -> tv = true
                "html" -> if (!tv && !publicFeed) throw SourceProblem("The guide link opened a web page")
                "channel" -> channel = attr("id")?.trim()?.takeIf { it.length in 1..512 }
                "display-name" -> channel?.let { if (names.size<60000 || publicFeed) names.putIfAbsent(it,text().trim().take(160)) }
                "images","artwork","posters" -> if(!publicFeed && pid!=null && xml.depth==programDepth+1) {
                    artContainer=xml.depth
                    art.add(attr("src") ?: attr("url"),2,start,end,icons[pid])
                }
                "icon","image","poster","thumbnail","cover","poster_url","poster-url" -> if(!publicFeed) {
                    val stationId=channel
                    if(stationId!=null && tag=="icon" && xml.depth==3){
                        (attr("src") ?: attr("url"))?.takeIf { it.isNotBlank() }
                            ?.let { web(origin?.resolve(it)?.toString()) }?.let { if (icons.size<60000 || publicFeed) icons.putIfAbsent(stationId,it) }
                    } else if(pid!=null && (xml.depth==programDepth+1 || artContainer>0 && xml.depth==artContainer+1)) {
                        // Never use rating badges or credit/actor icons as artwork.
                        val kind=(attr("type") ?: attr("kind")).orEmpty().lowercase()
                        imageRank=when {
                            tag.startsWith("poster") || tag=="cover" || kind in listOf("portrait","poster","cover") -> 5
                            kind=="logo" || kind=="channel" -> 0
                            tag=="image" -> 4
                            tag=="icon" -> 3
                            else -> 2
                        }
                        if(imageRank>0){
                            imageDepth=xml.depth
                            art.add(attr("src") ?: attr("url") ?: attr("href") ?: attr("xlink:href"),imageRank,start,end,icons[pid])
                        }
                    }
                }
                "desc" -> if(!publicFeed && pid != null && description.isEmpty() && remainingText > 0 &&
                    (remainingText > 3_000_000 || start < now + 6*HALF)) {
                    description = text().trim().take(280).replace('\n',' ').replace('\r',' ')
                    remainingText -= description.length
                }
                "programme" -> {
                    start = time.read(attr("start")) ?: 0L
                    end = time.read(attr("stop")) ?: (if(publicFeed) 0L else start + HALF)
                    pid = if ((!publicFeed || start > 0L) && start < now + 2*DAY && end > now - 2*HALF && end > start) attr("channel")?.trim()?.takeIf { it.length in 1..512 } else null
                    title = ""; sub = ""; categories = ""; description = ""
                    programDepth=xml.depth; imageDepth=0; artContainer=0; art.reset()
                    if(!publicFeed && pid!=null) art.add(attr("poster") ?: attr("image"),4,start,end,icons[pid])
                }
                "title" -> if (pid != null && title.isEmpty()) title = text().trim().take(180)
                "sub-title" -> if (pid != null && sub.isEmpty()) sub = text().trim().take(160)
                "category" -> if (pid != null && categories.length < 96) categories += " " + text().take(80)
            }
        } else if (xml.eventType == XmlPullParser.END_TAG) {
            if(xml.depth==imageDepth)imageDepth=0
            if(xml.depth==artContainer)artContainer=0
            when (xml.name.substringAfterLast(':').lowercase()) {
                "channel" -> channel = null
                "programme" -> {
                    pid?.let { id ->
                        if (title.isNotBlank()) {
                            window.add(id,Show(start,end,title,sub,categories.trim(),description,art.best,art.other))
                        }
                    }
                    pid = null
                }
            }
        }
        require(names.size <= 60000 && icons.size <= 60000)
    } } catch (e: Exception) {
        // One bad line near the end must not cost the whole guide.
        val broken = e is org.xmlpull.v1.XmlPullParserException || e is java.io.EOFException ||
            e is java.util.zip.ZipException || e is TooLarge
        if (publicFeed || !broken || listings.isEmpty()) throw e
    }
    require(tv && (listings.isNotEmpty() || names.isNotEmpty() || icons.isNotEmpty()))
    return (names.keys + icons.keys + listings.keys).map { id ->
        val sorted = listings.remove(id) ?: mutableListOf()
        sorted.sortBy { it.start }
        var n=0
        for (item in sorted) {
            if (n>0 && item.start == sorted[n-1].start) {
                sorted[n-1]=sorted[n-1].enrich(item)
                continue
            }
            if (n>0 && sorted[n-1].end > item.start) sorted[n-1]=sorted[n-1].copy(end=item.start)
            sorted[n++]=item
        }
        if (n<sorted.size) sorted.subList(n,sorted.size).clear()
        Station(id,names[id] ?: id,icons[id],sorted)
    }
}

private val quality = Regex("""(?i)\s*[|\[( -]*(?:uhd|fhd|hd|sd|4k|1080p|720p)[)\]]?\s*$""")
private val punctuation = Regex("""[^\p{L}\p{N}+]+""")
internal fun normalized(name:String):String {
    val lower=name.lowercase()
    // Common ASCII names have only punctuation and an optional quality suffix.
    // Keep the Unicode / decorated path identical for international identifiers.
    val end=when {
        lower.endsWith(" hd") || lower.endsWith(" sd") || lower.endsWith(" 4k") -> lower.length-3
        lower.endsWith(" uhd") || lower.endsWith(" fhd") -> lower.length-4
        lower.lastOrNull()?.let { it in '0'..'9' }==true -> lower.length
        else -> return lower.replace(quality,"").replace(punctuation,"")
    }
    if(lower.any {it.code>127})return lower.replace(quality,"").replace(punctuation,"")
    return buildString(end) {
        for(i in 0 until end) {
            val c=lower[i]
            if(c in 'a'..'z' || c in '0'..'9' || c=='+')append(c)
        }
    }
}
/** Test build 1217 saved playlists with a channel's direct address before its HLS one. */
internal fun hlsFirst(list:List<Stream>):List<Stream> {
    var sorted:MutableList<Stream>?=null
    for(i in 0 until list.size-1) {
        val direct=(sorted ?: list)[i].url
        if(direct.endsWith(".ts") && list[i+1].url.let { it.endsWith(".m3u8") && it.dropLast(5)==direct.dropLast(3) }) {
            val copy=sorted ?: list.toMutableList().also { sorted=it }
            copy[i]=list[i+1].also { copy[i+1]=copy[i] }
        }
    }
    return sorted ?: list
}
internal fun channels(streams: List<Stream>, guides: List<Station>, assigned: Map<String,String>,
                      merge: Boolean): List<Channel> {
    // The screen's small ID cache thrashes and contends with Home on big playlists.
    // Keep its exact SHA-256 identifiers with a digest local to this import.
    val digest=java.security.MessageDigest.getInstance("SHA-256")
    val alphabet="0123456789abcdef"
    val chars=CharArray(64)
    val grouped=LinkedHashMap<String,MutableList<Stream>>(streams.size)
    // Two formats of one channel are never two channels, and keep the name that favorites were saved under.
    val hls=if(merge) emptySet() else streams.mapNotNullTo(HashSet()) { s -> s.url.takeIf { it.endsWith(".m3u8") } }
    fun address(url:String)=if(url.endsWith(".ts")) (url.dropLast(3)+".m3u8").takeIf { it in hls } ?: url else url
    var previous:Stream?=null
    var lastKey=""
    for(row in streams) {
        if(!merge || previous?.name!=row.name || previous.id!=row.id) {
            val name=normalized(row.name).ifBlank {row.name}
            val raw=row.id.lowercase()+"|"+name+if(merge)"" else "|"+address(row.url).substringBefore('?')
            val bytes=digest.digest(raw.toByteArray())
            for(i in bytes.indices){
                val part=bytes[i].toInt() and 255
                chars[2*i]=alphabet[part ushr 4]
                chars[2*i+1]=alphabet[part and 15]
            }
            lastKey=String(chars)
            previous=row
        }
        grouped.getOrPut(lastKey){ArrayList(2)}.add(row)
    }
    val rows=grouped.map { (key,list) ->
        val row=list.first()
        if(list.size==1) Channel(key,row,setOf(row.group),list,null)
        else hlsFirst(list.distinctBy { it.url }).let { Channel(key,it.first(),list.map { s -> s.group }.toSet(),it,null) }
    }
    return if(guides.isEmpty())rows else attachListings(rows,guides,assigned)
}

// Each XMLTV input is time ordered. Preserve the first source's intervals, including
// genuinely short shows. Lower-priority sources can supply artwork and uncovered time.
// Two monotone cursors avoid sorting or hashing a combined week of programmes.
internal fun mergeSchedule(primary: List<Show>, fallback: List<Show>): List<Show> {
    if (primary.isEmpty()) return fallback
    if (fallback.isEmpty()) return primary
    val result = ArrayList<Show>(primary.size)
    var next = 0
    var edge = Long.MIN_VALUE
    fun fillGap(until: Long) {
        while (next < fallback.size) {
            val item = fallback[next]
            if (item.start >= until) break
            val start = maxOf(item.start, edge)
            val end = minOf(item.end, until)
            if (start < end) {
                result.add(if (start == item.start && end == item.end) item
                    else item.copy(start = start, end = end))
                edge = end
            }
            if (item.end > until) break
            next++
        }
    }
    for (show in primary) {
        fillGap(show.start)
        var entry = show
        while (next < fallback.size && fallback[next].start < show.end) {
            val other = fallback[next]
            if (other.start == show.start) entry = entry.enrich(other)
            if (other.end > show.end) break
            next++
        }
        result.add(entry)
        edge = show.end
    }
    fillGap(Long.MAX_VALUE)
    return result
}

private fun combineStations(copies: List<Station>): Station {
    val first = copies.first()
    if (copies.size == 1) return first
    var schedule = first.shows
    for (i in 1 until copies.size) schedule = mergeSchedule(schedule, copies[i].shows)
    return first.copy(icon = copies.firstNotNullOfOrNull { it.icon }, shows = schedule)
}

// The channel identity, streams, group memberships and order don't change
// on an XMLTV refresh or an EPG reassignment.
internal fun attachListings(rows:List<Channel>, guides:List<Station>, assigned:Map<String,String>):List<Channel> {
    val stations = guides.groupBy { it.id.lowercase() }.mapValues { combineStations(it.value) }
    val byName by lazy(LazyThreadSafetyMode.NONE) { stations.values.groupBy { normalized(it.name) } }
    val regional by lazy(LazyThreadSafetyMode.NONE) {
        RegionalGuide<Station>().apply {
            for (station in stations.values) add("",station.id,station.name,station)
        }
    }
    return rows.map { c ->
        val row=c.main
        val match=if(stations.isEmpty()) null else assigned[c.key]?.let{stations[it.lowercase()]}
            ?: c.sources.firstNotNullOfOrNull { stations[it.id.lowercase()] }
            ?: sequenceOf(row.alias,row.name).filter { it.isNotBlank() }
                .firstNotNullOfOrNull { byName[normalized(it)]?.singleOrNull() }
            ?: if (row.url.startsWith(ADDON_REF)) {
                regional.find(RegionalGuide.region(row.name,row.group,Locale.getDefault().country),row.name)
            } else null
        if(match===c.station)c else c.copy(station=match)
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
