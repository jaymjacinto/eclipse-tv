package com.nuvio.tv.live

internal class Group(val key: String, val title: String, val rows: List<Channel>) {
    private val positions = if (rows.size > 128) HashMap<String,Int>(rows.size).apply {
        rows.forEachIndexed { index, row -> putIfAbsent(row.key,index) }
    } else null
    fun index(key:String?):Int = if (key==null) -1 else positions?.getOrDefault(key,-1) ?: rows.indexOfFirst { it.key==key }
}
internal fun groups(rows: List<Channel>, prefs: Choices, recent: List<String>, now: Long): List<Group> {
    val visible = rows.filterNot { it.key in prefs.hidden }
    val sorted = when (prefs.sort) {
        1 -> visible.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.main.name })
        2 -> visible.sortedBy { it.numberValue }
        else -> visible
    }
    val table = sorted.associateBy { it.key }
    val categories = linkedMapOf<String,MutableList<Channel>>()
    sorted.forEach { row -> row.groups.forEach { categories.getOrPut(it) { mutableListOf() }.add(row) } }
    val ordered = if (prefs.order.isEmpty()) sorted else buildList {
        prefs.order.mapNotNullTo(this, table::get)
        val moved=prefs.order.toHashSet()
        for (c in sorted) if (c.key !in moved) add(c)
    }
    return buildList {
        add(Group("favorites","Favorites",prefs.favorites.mapNotNull(table::get)))
        add(Group("all","All channels",ordered))
        if (recent.isNotEmpty()) add(Group("recent","Recent",recent.mapNotNull(table::get)))
        val sports = sorted.mapNotNull { c ->
            c.shows.firstOrNull { it.end>now && it.start<now+DAY && it.sports() }?.let { c to it.start }
        }
        if (sports.isNotEmpty()) add(Group("sports","Live & upcoming",sports.sortedBy { it.second }.map { it.first }))
        prefs.custom.forEach { (name,keys) -> add(Group("custom:$name",name,keys.mapNotNull(table::get))) }
        val entries=when(prefs.groupSort) {
            1 -> categories.entries.sortedBy { it.key.lowercase() }
            2 -> categories.entries.sortedByDescending { it.value.size }
            else -> categories.entries.toList()
        }
        entries.forEach { (name,channels) -> add(Group("list:$name",name,channels)) }
    }.let { groups ->
        val ranks=prefs.categoryOrder.withIndex().associate { it.value to it.index }
        if(ranks.isEmpty()) groups else groups.sortedBy { ranks[it.key] ?: Int.MAX_VALUE }
    }
}

internal fun <T> List<T>.flip(item: T) = if (item in this) this-item else this+item
internal fun <T> List<T>.move(item: T, delta: Int): List<T> {
    val index = indexOf(item)
    if (index < 0 || index+delta !in indices) return this
    return toMutableList().apply { removeAt(index); add(index+delta,item) }
}
