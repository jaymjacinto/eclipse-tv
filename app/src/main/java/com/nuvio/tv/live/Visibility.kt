package com.nuvio.tv.live

import com.nuvio.tv.livetv.model.ChannelGroup

/** One line of the category list while its visibility is being managed, hidden categories included. */
internal data class CategoryRow(
    val group: ChannelGroup,
    val shown: Boolean,
    /** Channels to bring back with the category when hiding every one of them is what removed it. */
    val hiddenChannels: Set<String> = emptySet()
) {
    val id get() = group.id
}

internal val shortcutNames = listOf("favorites" to "Favorites", "recent" to "Recent", MOST_WATCHED to "Most Watched",
    "all" to "All channels", "sports" to "Live & upcoming")

/**
 * How a hidden category is saved. Settings sync between TVs, and an older version refuses a document with
 * a new field or an unprefixed ID, so My groups and Live & upcoming share the provider groups' "list:" form.
 */
internal fun hiddenKey(id: String) = when {
    id.startsWith("list:") -> id
    id == "sports" -> "list:shortcut:sports"
    else -> "list:$id"
}

/** True for a saved entry that stands for one of My groups or a shortcut, not for a playlist's own group. */
internal fun hiddenShortcut(key: String) = key.startsWith("list:custom:") || key == "list:shortcut:sports"

internal fun Choices.groupHidden(id: String): Boolean = when {
    id.startsWith("list:") -> id in hiddenGroups || "list:" + baseGroup(id) in hiddenGroups
    id.startsWith("custom:") || id == "sports" -> hiddenKey(id) in hiddenGroups
    else -> !directory.visible(id)
}

internal fun Choices.groupTitle(group: Group) =
    groupNames[group.key] ?: if (group.key.startsWith("list:")) groupLabel(group.key) else group.title

/** The whole directory with nothing hidden, in the order the guide uses. */
private fun everything(rows: List<Channel>, cfg: Choices, recent: List<String>, now: Long, visits: Map<String, Int>) =
    groups(rows, cfg.copy(hidden = emptySet(), hiddenGroups = emptySet(), hideNoListings = false), recent, now)
        .withWatchOrder(cfg.directory, visits)

internal fun categoryRows(rows: List<Channel>, cfg: Choices, recent: List<String>, now: Long,
                          visits: Map<String, Int> = emptyMap()): List<CategoryRow> {
    val all = everything(rows, cfg, recent, now, visits)
    fun row(group: Group, title: String, special: Boolean): CategoryRow {
        val open = group.rows.count { it.key !in cfg.hidden }
        // A provider group leaves the list by itself once each of its channels is hidden.
        val emptied = group.key.startsWith("list:") && group.rows.isNotEmpty() && open == 0
        return CategoryRow(ChannelGroup(group.key, title, open, special), !cfg.groupHidden(group.key) && !emptied,
            if (emptied) group.rows.mapTo(hashSetOf()) { it.key } else emptySet())
    }
    return shortcutNames.map { (id, name) -> row(all.firstOrNull { it.key == id } ?: Group(id, name, emptyList()), name, true) } +
        all.filter { it.key.startsWith("list:") || it.key.startsWith("custom:") }.map { row(it, cfg.groupTitle(it), false) }
}

/** Saves only the categories that changed. Hidden groups missing from today's playlist stay hidden. */
internal fun Choices.withCategories(rows: List<CategoryRow>, hidden: Set<String>): Choices {
    val changed = rows.filter { it.shown == (it.id in hidden) }
    if (changed.isEmpty()) return this
    var saved = hiddenGroups
    var channels = this.hidden
    var dir = directory
    for (row in changed) {
        val show = row.id !in hidden
        when (row.id) {
            "favorites" -> dir = dir.copy(favorites = show)
            "recent" -> dir = dir.copy(recent = show)
            MOST_WATCHED -> dir = dir.copy(mostWatched = show)
            "all" -> dir = dir.copy(all = show)
            else -> if (show) {
                val shared = "list:" + baseGroup(row.id)
                if (row.id.startsWith("list:") && shared in saved) {
                    // One entry can cover the same group in several playlists. Keep the others hidden.
                    saved = saved - shared + rows.filter { it.id != row.id && it.id in hidden &&
                        it.id.startsWith("list:") && "list:" + baseGroup(it.id) == shared }.map { it.id }
                }
                saved = saved - hiddenKey(row.id)
                channels = channels - row.hiddenChannels
            } else saved = saved + hiddenKey(row.id)
        }
    }
    return copy(hiddenGroups = saved, hidden = channels, directory = dir)
}

/**
 * Every channel of a category in its usual place, hidden ones included. Null when the category is gone.
 * [listed] is what the guide shows now, so channels without listings stay out when that filter is on.
 */
internal fun channelsToManage(rows: List<Channel>, cfg: Choices, recent: List<String>, now: Long,
                              visits: Map<String, Int>, id: String, listed: Group?): Group? {
    val group = everything(rows, cfg, recent, now, visits).firstOrNull { it.key == id } ?: return null
    if (!cfg.hideNoListings) return group
    return Group(group.key, group.title, group.rows.filter { it.key in cfg.hidden || (listed?.index(it.key) ?: -1) >= 0 })
}
