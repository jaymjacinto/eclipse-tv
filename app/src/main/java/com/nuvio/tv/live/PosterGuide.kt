package com.nuvio.tv.live

import com.nuvio.tv.livetv.model.EpgProgram

/** One ceiling per feed. A late station's current listings displace far-future
 * entries, even when the file has been sorted by station instead of time. */
internal class ScheduleWindow(private val now:Long, private val limit:Int=155000) {
    val listings = mutableMapOf<String,MutableList<Show>>()
    private val buckets = Array(7){java.util.ArrayDeque<String>()}
    private var count=0
    private fun rank(item:Show):Int = when {
        item.contains(now) -> 0
        item.end <= now -> 5
        item.start <= now+6*HALF -> 1
        item.start <= now+12*HALF -> 2
        item.artwork.isNotEmpty() -> 3
        item.start < now+DAY -> 4
        else -> 6
    }
    fun add(id:String, show:Show) {
        val priority=rank(show)
        if(count>=limit) {
            val lowest=buckets.indexOfLast { it.isNotEmpty() }
            if(lowest<=priority)return
            val drop=buckets[lowest].removeLast()
            val list=listings.getValue(drop)
            list.removeAt(list.indexOfLast { rank(it)==lowest })
            if(list.isEmpty())listings.remove(drop)
        } else count++
        buckets[priority].addLast(id)
        listings.getOrPut(id){ArrayList()}.add(show)
    }
}

internal data class Coverage(val current:Int, val currentArt:Int, val listings:Int, val withArt:Int)
internal fun coverage(stations:List<Station>, now:Long):Coverage {
    var current=0;var currentArt=0;var listings=0;var withArt=0
    for(station in stations)for(show in station.shows) {
        val hasArt=show.artwork.isNotEmpty() || show.alternateArt.isNotEmpty()
        listings++
        if(hasArt)withArt++
        if(show.contains(now)) { current++;if(hasArt)currentArt++ }
    }
    return Coverage(current,currentArt,listings,withArt)
}

private fun Show.lookupKey()=posterQuery(EpgProgram(start,end,title,category=category,episode=episode.ifBlank{null}))
private val nonspecific=setOf("news","sports","movie","live","local news","news update","programming","special","preview","live event","upcoming","weather","infomercial","unknown")
internal fun PosterQuery.usable():Boolean=canonical(title) !in nonspecific

// Only borrow art. Do not replace a schedule, change a manual assignment or
// show a station logo as a poster. Older and future episodes use the same series key.
internal fun Show.compatibleArt(other:Show):Boolean {
    if(title.equals(other.title,true))return true
    val a=lookupKey() ?: return false
    val b=other.lookupKey() ?: return false
    return a.usable() && a.key==b.key && canonical(cleanTitle(title))==canonical(cleanTitle(other.title))
}

private fun stationName(name:String)=normalized(name).takeIf{ it.isNotBlank() && it.length>=3 }
private val regionSuffix=Regex("""\.([a-z]{2})$""")
private fun region(id:String)=regionSuffix.find(id.lowercase())?.groupValues?.get(1)

/** Index stations, not hundreds of thousands of programs. A lookup inspects
 * only local guide entries for the focused station, off the UI thread. */
internal class PosterGuide(stations:List<Station>) {
    private val ids=stations.filter { s->s.shows.any{it.artwork.isNotBlank() || it.alternateArt.isNotBlank()} }.groupBy { it.id.lowercase() }
    private val names=ids.values.asSequence().flatten().groupBy { stationName(it.name) }
    fun candidates(id:String?, name:String?, program:EpgProgram, logo:String?):List<String> {
        if(ids.isEmpty())return emptyList()
        val q=posterQuery(program)?.takeIf{it.usable()} ?: return emptyList()
        val key=q.key
        val direct=ids[id?.lowercase()].orEmpty()
        val country=id?.let(::region)
        val byName=stationName(name.orEmpty())?.let { names[it] }.orEmpty()
        val nearby=byName.filter { station->
            !station.id.equals(id,true) && (country==null || region(station.id)==null || region(station.id)==country)
        }
        // A name collision must not silently choose a different affiliate.
        val sources=if(nearby.distinctBy { it.id.lowercase() }.size==1) direct+nearby else direct
        val same=linkedSetOf<String>()
        val series=linkedSetOf<String>()
        val exact=canonical(cleanTitle(program.title))
        for(station in sources.take(16)) {
            val sameId=station.id.equals(id,true)
            for(other in station.shows) {
                if(other.artwork.isBlank() && other.alternateArt.isBlank()) continue
                val aligned=kotlin.math.abs(program.startMs-other.start)<=5*MINUTE &&
                    other.end>program.startMs && other.start<program.stopMs
                if(!sameId && !aligned)continue
                val candidate=other.lookupKey() ?: continue
                if(candidate.key!=key)continue
                val identical=canonical(cleanTitle(other.title))==exact
                // Do not borrow individual episode stills across episodes. Prefer
                // series-level artwork, including TMS brand assets, when available.
                val differentEpisode=!program.episode.isNullOrBlank() && other.episode.isNotBlank() &&
                    !program.episode.equals(other.episode,true)
                val target=if(identical && aligned && !differentEpisode) same else series
                if(!identical && (q.year!=null || q.catalogs.first()==Catalog.MOVIE))continue
                for(url in listOf(other.artwork,other.alternateArt)) {
                    if(url.isBlank() || url==logo || url==station.icon || url==program.icon || url==program.alternateArt)continue
                    if(target===series && ("_e_v" in url || "_e_h" in url || "/episodes/" in url))continue
                    if(!aligned && q.catalogs.first()==Catalog.MOVIE && q.year==null)continue
                    if(target.size<4) target.add(url)
                }
                if(same.size>=4)break
            }
        }
        return (same+series).take(4)
    }
}

/** Real posters are between 2:3 and 3:4. Stills, banners and square logos are not. */
internal fun posterShaped(width:Int,height:Int)=width>0 && height>0 && width.toFloat()/height in 0.55f..0.82f

// A failing CDN image should not be hit on every keypress. Keep retries
// per viewer, in memory and bounded. No URLs go into logs or preferences.
internal class PosterHealth {
    private val broken=object:LinkedHashMap<String,Long>() {
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,Long>?)=size>256
    }
    // Pictures of another shape. That doesn't change, so they are not asked for again.
    private val other=object:LinkedHashMap<String,Boolean>() {
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,Boolean>?)=size>1024
    }
    @Synchronized fun notPoster(url:String){other[url]=true}
    @Synchronized fun failed(url:String,now:Long=System.nanoTime()/1_000_000L){broken[url]=now+5*MINUTE}
    @Synchronized fun usable(url:String,now:Long=System.nanoTime()/1_000_000L)=url !in other && (broken[url] ?: Long.MIN_VALUE)<=now
    @Synchronized fun clear(){broken.clear();other.clear()}
}
