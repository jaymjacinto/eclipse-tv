package com.nuvio.tv.livetv.ui
import com.nuvio.tv.live.Show
import com.nuvio.tv.livetv.model.EpgProgram

// Test one traversal of a large guide. Each new row needs a two-hour window and its focused program.
private const val halfHour = 1800000L
private val pages = List(3000) { station ->
    List(336) { i ->
        Show(i*halfHour,(i+1L)*halfHour,"Station $station, programme $i",description = "Information")
    }
}
private fun pass(indexed: Boolean): Long {
    var hash=0L
    for ((i,row) in pages.withIndex()) {
        val start = (240L+i%60)*halfHour
        val stop = start + 4L*halfHour
        val cursor = start + 360000L
        val shows = if (indexed) ProgramList(row) else row.map {
            EpgProgram(it.start,it.end,it.title,description=it.description.ifBlank{null},
                icon=it.artwork.ifBlank{null},alternateArt=it.alternateArt.ifBlank{null},
                category=it.category.ifBlank{null},episode=it.episode.ifBlank{null})
        }
        val matched = if (indexed) shows.atTime(cursor) else shows.firstOrNull { it.isLive(cursor) }
        val visible = if (indexed) shows.inWindow(start,stop) else shows.filter { it.stopMs>start && it.startMs<stop }
        hash+=matched!!.title.hashCode()
        for (slot in visible) hash+=slot.title.hashCode()
    }
    return hash
}
fun main(){
    val expected=pass(false)
    check(expected==pass(true))
    val times=Array(2){mutableListOf<Long>()}
    for (trial in 0..13) for (j in 0..1) {
        val index=(j+trial)%2
        val t=System.nanoTime()
        check(expected==pass(index==1))
        if(trial>=4)times[index].add((System.nanoTime()-t)/1000)
    }
    println("3,000-channel walk, seven days x 48 shows per day, same guide results, 10 samples in microseconds")
    for ((idx,values) in times.withIndex()) {
        val ordered=values.sorted()
        println("indexed="+(idx==1)+" samples="+values+" median="+(ordered[4]+ordered[5])/2.0)
    }
}
