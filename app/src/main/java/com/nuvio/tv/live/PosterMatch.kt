package com.nuvio.tv.live

import com.nuvio.tv.livetv.model.EpgProgram
import java.net.URLEncoder
import java.text.Normalizer
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

// Only the search string is cleaned. Never change EPG titles or identifiers.
private val release = Regex("""\s*[\[(]((?:19|20)\d\d)[\])]\s*$""")
private val season = Regex("""(?i)\s+(?:[-–—:]\s*)?[(\[]?(?:s\d{1,3}\s*e\d{1,4}|\d{1,2}x\d{1,3}|season\s+\d+\s*[,.: -]*\s*episode\s+\d+)\b.*$""")
private val badge = Regex("""(?i)^\s*\[(?:hd|4k|uhd|new|live|cc)\]\s*|\s*\[(?:hd|4k|uhd|new|live|cc)\]\s*$""")
private val divider = Regex("""\s+[-–—]\s+""")
private val unsafe = Regex("""(?i)://|www\.|@|(?:username|password|token|key)=|[\p{Cc}]""")
private val gaps = Regex("""[^\p{L}\p{N}+]+""")
private val movieTag = Regex("""(?i)\b(movie|film|movies|films|cinema)\b""")
private val seriesTag = Regex("""(?i)\b(series|episode|sitcom|soap)\b""")
internal fun canonical(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKC)
    .lowercase().replace("&"," and ").replace("’","").replace("'","").replace(gaps," ").trim()

private val decoration=Regex("""(?i)^(?:(?:live|new|replay|en vivo)\s*[:|]\s*)+|(?:\s*(?:\((?:live|new|repeat|replay|en vivo|hd|cc|uhd|4k)\)|ᴸᶦᵛᵉ|ᴺᴱᵂ|[|•]\s*(?:live|new|hd|4k)))+$""")
internal fun cleanTitle(raw:String):String {
    var value=raw.trim()
    repeat(3) {
        val next=value.replace(badge,"").replace(decoration,"").trim()
        if(next==value)return value
        value=next
    }
    return value
}

internal enum class Catalog { SERIES, MOVIE, TVMAZE }
internal data class PosterQuery(val title:String, val year:Int?, val catalogs:List<Catalog>) {
    val key = catalogs.first().name + "|" + year + "|" + canonical(title)
    fun endpoint(catalog:Catalog):String {
        val term = URLEncoder.encode(title,"UTF-8").replace("+","%20")
        return if(catalog==Catalog.TVMAZE) "https://api.tvmaze.com/search/shows?q=$term"
        else "https://v3-cinemeta.strem.io/catalog/${catalog.name.lowercase()}/top/search=$term.json"
    }
}

internal fun posterQuery(program:EpgProgram):PosterQuery? {
    val raw=program.title.trim()
    if(raw.length !in 2..180 || unsafe.containsMatchIn(raw)) return null
    val clean=cleanTitle(raw)
    val stamp=release.find(clean)
    val year=stamp?.groupValues?.get(1)?.toIntOrNull() ?: program.year
    val label=clean.replace(release,"").trim()
    val category=program.category.orEmpty()
    val movie=movieTag.containsMatchIn(category)
    val episodic=season.containsMatchIn(label) || seriesTag.containsMatchIn(category) ||
        !program.episode.isNullOrBlank()
    val shortened=if(movie) label else label.replace(season,"").trim()
    // XMLTV often puts both fields in <title>. Keep colons and internal hyphens,
    // including the complete series name in "Impractical Jokers: Inside Jokes".
    val split=if(!movie && (year==null || episodic)) divider.find(shortened) else null
    val title=(split?.let { shortened.take(it.range.first) } ?: shortened).trim()
    if(title.length !in 2..140 || canonical(title) in setOf("", "no listings","no information","to be announced","tba","off air","paid programming"))return null
    val catalogs=when {
        movie -> listOf(Catalog.MOVIE)
        episodic || split!=null -> listOf(Catalog.SERIES,Catalog.TVMAZE)
        year!=null -> listOf(Catalog.MOVIE,Catalog.SERIES,Catalog.TVMAZE)
        else -> listOf(Catalog.SERIES,Catalog.MOVIE,Catalog.TVMAZE)
    }
    return PosterQuery(title,year,catalogs)
}

private fun JsonObject.field(name:String)=(get(name) as? JsonPrimitive)?.contentOrNull
internal fun PosterQuery.match(catalog:Catalog, body:String):String? {
    val maze=catalog==Catalog.TVMAZE
    val root=Json.parseToJsonElement(body)
    val results=if(maze) root.jsonArray else root.jsonObject.getValue("metas").jsonArray
    val expected=canonical(title)
    val rows=results.mapNotNull { entry ->
        val obj=(if(maze) entry.jsonObject["show"] else entry) as? JsonObject ?: return@mapNotNull null
        if(canonical(cleanTitle(obj.field("name") ?: return@mapNotNull null))!=expected) return@mapNotNull null
        if(!maze && obj.field("type")?.lowercase()?.let { it!=catalog.name.lowercase() }==true) return@mapNotNull null
        val date=obj.field(if(maze)"premiered" else "releaseInfo")?.take(4)?.toIntOrNull()
        if(year!=null && date!=year)return@mapNotNull null
        val image=if(maze) (obj["image"] as? JsonObject)?.field("medium") else obj.field("poster")
        val url=image?.toHttpUrlOrNull() ?: return@mapNotNull null
        if(!url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty() ||
            url.host !in (if(maze) listOf("static.tvmaze.com") else listOf("images.metahub.space","images.cinemeta.strem.io","image.tmdb.org"))) return@mapNotNull null
        url.toString()
    }.distinct()
    // Avoid picking a random remake when multiple catalog records match.
    return rows.singleOrNull()
}

// Accept an IMDb identifier only from one unambiguous title/type/year match.
// This also works with an older Eclipse relay that only supports ID lookups.
internal fun PosterQuery.imdb(catalog:Catalog,body:String):String? {
    val maze=catalog==Catalog.TVMAZE
    val root=Json.parseToJsonElement(body)
    val rows=if(maze) root.jsonArray else root.jsonObject["metas"]?.jsonArray ?: return null
    return rows.mapNotNull { item ->
        val obj=(if(maze)item.jsonObject["show"] else item) as? JsonObject ?: return@mapNotNull null
        if(canonical(cleanTitle(obj.field("name").orEmpty()))!=canonical(title))return@mapNotNull null
        if(!maze && obj.field("type")?.lowercase()?.let{it!=catalog.name.lowercase()}==true)return@mapNotNull null
        if(year!=null && obj.field(if(maze)"premiered" else "releaseInfo")?.take(4)?.toIntOrNull()!=year)return@mapNotNull null
        val id=if(maze)(obj["externals"] as? JsonObject)?.field("imdb") else obj.field("imdb_id") ?: obj.field("id")
        id?.takeIf{it.matches(Regex("tt[0-9]{5,10}"))}
    }.distinct().singleOrNull()
}

internal fun PosterQuery.tmdbPath(imdb:String?):String =
    if(imdb!=null && imdb.matches(Regex("tt[0-9]{5,10}"))) "find/$imdb?external_source=imdb_id"
    else "search/multi?include_adult=false&query="+URLEncoder.encode(title,"UTF-8").replace("+","%20")

internal fun PosterQuery.tmdbImage(body:String):String? {
    val obj=Json.parseToJsonElement(body).jsonObject
    val matches=linkedSetOf<String>()
    for(field in listOf("results","tv_results","movie_results")){
        for(value in obj[field] as? JsonArray ?: continue) {
            val row=value as? JsonObject ?: continue
            val kind=if(field=="results")row.field("media_type") else field.substringBefore('_')
            if(kind!="tv" && kind!="movie" || row.field("adult")=="true")continue
            if(kind=="tv" && Catalog.SERIES !in catalogs || kind=="movie" && Catalog.MOVIE !in catalogs)continue
            val label=if(kind=="tv")"name" else "title"
            if(listOf(label,"original_$label").none { canonical(row.field(it).orEmpty())==canonical(title) })continue
            if(year!=null && row.field(if(kind=="tv")"first_air_date" else "release_date")?.take(4)?.toIntOrNull()!=year)continue
            val path=row.field("poster_path")?.takeIf { it.matches(Regex("""/[a-zA-Z0-9_-]{1,160}\.(jpg|png|webp)""")) } ?: continue
            matches+="https://image.tmdb.org/t/p/w342$path"
        }
    }
    return matches.singleOrNull()
}
