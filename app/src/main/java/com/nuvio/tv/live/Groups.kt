package com.nuvio.tv.live

internal class Group(val key: String, val title: String, val rows: List<Channel>) {
    private val positions = if (rows.size > 128) HashMap<String,Int>(rows.size).apply {
        rows.forEachIndexed { index, row -> putIfAbsent(row.key,index) }
    } else null
    fun index(key:String?):Int = if (key==null) -1 else positions?.getOrDefault(key,-1) ?: rows.indexOfFirst { it.key==key }
}
// A reversible browsing filter. Never modify the provider list, manual
// visibility, favorites or history. Keep empty categories editable.
internal fun Channel.hasListingNow(now:Long):Boolean {
    val label=at(now)?.title?.trim() ?: return false
    return label.isNotEmpty() && !label.equals("No listings",true) &&
        !label.equals("No listings available",true) && !label.equals("No information",true) &&
        !label.equals("No program information",true)
}
internal fun groups(rows: List<Channel>, prefs: Choices, recent: List<String>, now: Long): List<Group> {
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

internal fun <T> List<T>.flip(item: T) = if (item in this) this-item else this+item
internal fun <T> List<T>.move(item: T, delta: Int): List<T> {
    val index = indexOf(item)
    if (index < 0 || index+delta !in indices) return this
    return toMutableList().apply { removeAt(index); add(index+delta,item) }
}

// Keep the selection's existing relative order, even for disjoint selections.
internal fun moveProviders(order:List<String>, chosen:Set<String>, destination:Int):List<String> {
    if(chosen.isEmpty()) return order
    val (moving,rest)=order.partition { it in chosen }
    return rest.toMutableList().apply { addAll(destination.coerceIn(0,size),moving) }
}
