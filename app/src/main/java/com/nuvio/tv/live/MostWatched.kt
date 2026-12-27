package com.nuvio.tv.live

import com.nuvio.tv.livetv.player.LivePlaybackState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*

internal const val MOST_WATCHED = "mostWatched"
internal const val WATCH_MS = 10_000L

// One visit per live tune. Buffering before qualification restarts the timer.
// Once qualified, pausing, retrying the same stream and opening fullscreen are free.
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal suspend fun StateFlow<LivePlaybackState>.trackVisits(record: (String) -> Unit) {
    fun LivePlaybackState.liveKey() = channelKey?.takeIf { catchupTitle == null }
    map { it.liveKey() }.distinctUntilChanged().collectLatest { key ->
        if (key == null) return@collectLatest
        map { it.liveKey() == key && it.isPlaying && !it.isBuffering && it.error == null }
            .distinctUntilChanged().transformLatest { playing ->
                if (playing) {
                    delay(WATCH_MS)
                    emit(Unit)
                }
            }.first()
        if (value.liveKey() == key) record(key)
    }
}

// Only walk watched IDs for the shortcut. The All index already applies visibility
// and listing filters. Ties follow the underlying playlist or saved manual order.
internal fun Group.mostWatched(counts: Map<String, Int>): Group {
    val ranked = counts.keys.mapNotNull { key -> rows.getOrNull(index(key)) }
        .sortedWith(compareByDescending<Channel> { counts[it.key] }.thenBy { index(it.key) })
    return Group(MOST_WATCHED, "Most Watched", ranked)
}

internal fun List<Group>.withWatchOrder(cfg: DirectoryOptions, counts: Map<String, Int>): List<Group> {
    val all = firstOrNull { it.key == "all" } ?: return this
    val watched = all.mostWatched(counts)
    return buildList {
        for (group in this@withWatchOrder) {
            val rank = when (group.key) {
                "favorites" -> cfg.watchOrder || cfg.watchFavorites
                "all" -> cfg.watchOrder
                else -> cfg.watchOrder && (group.key.startsWith("list:") || group.key.startsWith("custom:"))
            }
            if (rank && counts.isNotEmpty() && group.rows.size > 1) {
                // Sort only the watched subset, keeping unwatched rows in their original order.
                val seen = group.rows.filter { it.key in counts }
                if (seen.isNotEmpty()) {
                    val rows = ArrayList<Channel>(group.rows.size)
                    rows.addAll(seen.sortedByDescending { counts[it.key] })
                    group.rows.filterNotTo(rows) { it.key in counts }
                    add(Group(group.key, group.title, rows))
                } else add(group)
            } else add(group)
            if (group.key == "recent") add(watched)
        }
    }
}
