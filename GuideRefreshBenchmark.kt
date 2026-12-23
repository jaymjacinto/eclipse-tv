package com.nuvio.tv.live

fun main() {
    val opts=Choices()
    val count=13058
    val streams=List(count){i->Stream("Station $i","Group ${i%150}","$i","id$i",null,"https://example.org/$i")}
    fun guide(seed:Int)=(0..3).associate { n ->
        "$n" to (n until count step 4).map { i -> Station("id$i","Station $i",null,List(8){ t->Show(t*HALF,(t+1)*HALF,"Listing $seed-$i-$t") }) }
    }
    val saved=guide(1)
    val fresh=guide(2)
    val rows=channels(streams,saved.values.flatten(),emptyMap(),true)
    fun simulate(current:Boolean):Long {
        val feeds=saved.toMutableMap()
        val start=System.nanoTime()
        var data=rows
        for((k,station) in fresh){
            feeds[k]=station
            if(current && k!="3") continue
            val merged=feeds.values.flatten()
            data=attachListings(data,merged,emptyMap())
            check(merged.distinctBy{it.id}.sortedBy{it.name}.size==count)
            if(current)check(matchedPrograms(data,feeds).values.sum()==count*8)
            val index=if(current)groups(data,opts,emptyList(),0L) else previousGroups(data,opts,emptyList(),0L)
            check(index[2].index(data.last().key)==count-1)
        }
        val duration=(System.nanoTime()-start)/1000000
        check(data.withIndex().all{(i,c)->c.shows.last().title=="Listing 2-$i-7"})
        return duration
    }
    repeat(4){simulate(false);simulate(true)}
    val a=mutableListOf<Long>()
    val b=mutableListOf<Long>()
    repeat(10){i->if(i%2==0){a.add(simulate(false));b.add(simulate(true))}else{b.add(simulate(true));a.add(simulate(false))}}
    println("Previous $a   Current $b")
}
private fun previousGroups(rows: List<Channel>, prefs: Choices, recent: List<String>, now: Long): List<Group> {
    val visible = if (prefs.hidden.isEmpty()) rows else rows.filterNot { it.key in prefs.hidden }
    val matching = if(prefs.hideNoListings) visible.filter { it.hasListingNow(now) } else visible
    val sorted = when (prefs.sort) {
        1 -> matching.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.main.name })
        2 -> matching.sortedBy { it.numberValue }
        else -> matching
    }
    val categories = linkedMapOf<String,MutableList<Channel>>()
    if(prefs.hideNoListings && prefs.sort==0)
        visible.forEach { row -> row.groups.forEach { categories.getOrPut(it) { mutableListOf() } } }
    sorted.forEach { row -> row.groups.forEach { categories.getOrPut(it) { mutableListOf() }.add(row) } }
    if(prefs.hideNoListings && prefs.sort!=0)
        visible.forEach { row -> row.groups.forEach { categories.getOrPut(it) { mutableListOf() } } }
    val ordered = if (prefs.order.isEmpty()) sorted else buildList {
        val moved=prefs.order.toHashSet()
        val movedRows=HashMap<String,Channel>()
        for (c in sorted) if (c.key in moved) movedRows[c.key]=c
        prefs.order.mapNotNullTo(this, movedRows::get)
        for (c in sorted) if (c.key !in moved) add(c)
    }
    // Reuse the All channels index for shortcuts and custom lists.
    val all=Group("all","All channels",ordered)
    fun lookup(key:String)=ordered.getOrNull(all.index(key))
    return buildList {
        add(Group("favorites","Favorites",prefs.favorites.mapNotNull(::lookup)))
        add(Group("recent","Recent",recent.mapNotNull(::lookup)))
        add(all)
        val sports = sorted.mapNotNull { c ->
            c.shows.firstOrNull { it.end>now && it.start<now+DAY && it.sports() }?.let { c to it.start }
        }
        add(Group("sports","Live & upcoming",sports.sortedBy { it.second }.map { it.first }))
        prefs.custom.forEach { (name,keys) -> add(Group("custom:$name",name,keys.mapNotNull(::lookup))) }
        val entries=when(prefs.groupSort) {
            1 -> categories.entries.sortedBy { it.key.lowercase() }
            2 -> categories.entries.sortedByDescending { it.value.size }
            else -> categories.entries.toList()
        }
        entries.forEach { (name,channels) -> if("list:$name" !in prefs.hiddenGroups) add(Group("list:$name",name,channels)) }
    }.let { groups ->
        val ranks=prefs.categoryOrder.withIndex().associate { it.value to it.index }
        if (ranks.isEmpty()) groups else groups.take(4) +
            groups.drop(4).sortedBy { ranks[it.key] ?: Int.MAX_VALUE }
    }
}
