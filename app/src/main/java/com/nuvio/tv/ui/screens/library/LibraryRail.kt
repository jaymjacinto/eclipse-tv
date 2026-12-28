package com.nuvio.tv.ui.screens.library

import com.nuvio.tv.ui.util.dpadHoldScroll
import com.nuvio.tv.eclipseGlass
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.localizedTitle
import com.nuvio.tv.ui.components.BrowseButton
import com.nuvio.tv.ui.components.BrowsePicker

@Composable
private fun LibraryWatchedFilter.title() = stringResource(
    if (this == LibraryWatchedFilter.ALL) R.string.browse_all else labelResId
)

@Composable
private fun RailLabel(id: Int) {
    Spacer(Modifier.height(8.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(.15f)))
    Text(stringResource(id).uppercase(), Modifier.padding(start = 8.dp, top = 7.dp, bottom = 4.dp),
        fontSize = 11.sp, color = Color.White.copy(.68f))
}

@Composable
internal fun LibraryRail(
    state: LibraryUiState, mode: LibraryViewMode, modes: List<LibraryViewMode>, compact: Boolean,
    request: FocusRequester, onToggle: () -> Unit, onMode: (LibraryViewMode) -> Unit,
    onFilter: (LibraryWatchedFilter) -> Unit, onList: (String) -> Unit
) {
    val content = LocalContentFocusRequester.current
    val control = Modifier.fillMaxWidth()
    Column(Modifier.width(if (compact) 48.dp else 182.dp).fillMaxHeight().eclipseGlass(androidx.compose.foundation.shape.RoundedCornerShape(16.dp),opacity=.52f).padding(horizontal=5.dp)) {
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!compact) Text(stringResource(R.string.library_title), Modifier.weight(1f).padding(start = 7.dp),
                color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BrowseButton(stringResource(R.string.browse_sidebar), Modifier.focusRequester(request)
                .then(if (content != FocusRequester.Default) Modifier.focusRequester(content) else Modifier),
                Icons.Outlined.Menu, iconOnly = true, onClick = onToggle)
        }
        val holdState = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyColumn(state = holdState, modifier = Modifier.dpadHoldScroll(holdState).weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            items(modes, key = { "mode:$it" }) { tab ->
                val (name, icon) = when (tab) {
                    LibraryViewMode.Saved -> R.string.library_source_saved to Icons.Outlined.BookmarkBorder
                    LibraryViewMode.Cloud -> R.string.library_source_cloud to Icons.Outlined.Cloud
                    LibraryViewMode.Servers -> R.string.library_source_servers to Icons.Outlined.Dns
                }
                val count = when (tab) {
                    LibraryViewMode.Saved -> state.allItems.size
                    LibraryViewMode.Cloud -> state.cloudLibrary.items.size.takeIf { state.cloudLibrary.isLoaded && state.cloudLibrary.hasConnectedProvider }
                    LibraryViewMode.Servers -> null
                }
                BrowseButton(stringResource(name), control, icon, active = mode == tab,
                    iconOnly = compact, count = count) { onMode(tab) }
            }
            if (!compact) item { RailLabel(R.string.browse_quick) }
            items(listOf(LibraryWatchedFilter.ALL, LibraryWatchedFilter.IN_PROGRESS,
                LibraryWatchedFilter.UNWATCHED, LibraryWatchedFilter.WATCHED), key = { "quick:$it" }) { filter ->
                val icon = when (filter) {
                    LibraryWatchedFilter.ALL -> Icons.Outlined.GridView
                    LibraryWatchedFilter.IN_PROGRESS -> Icons.Outlined.PlayCircleOutline
                    LibraryWatchedFilter.UNWATCHED -> Icons.Outlined.RadioButtonUnchecked
                    LibraryWatchedFilter.WATCHED -> Icons.Outlined.CheckCircleOutline
                }
                BrowseButton(filter.title(), control, icon, active = mode == LibraryViewMode.Saved && filter == state.selectedWatchedFilter,
                    iconOnly = compact, count = state.quickCounts[filter]) { onFilter(filter) }
            }
            if (!compact && state.listTabs.isNotEmpty()) {
                item { RailLabel(R.string.browse_lists) }
                items(state.listTabs, key = { "list:${it.key}" }) { list ->
                    BrowseButton(list.localizedTitle(), control, Icons.Outlined.FolderOpen,
                        active = mode == LibraryViewMode.Saved && list.key == state.selectedListKey) { onList(list.key) }
                }
            }
        }
    }
}

@Composable
internal fun LibraryToolbar(
    state: LibraryUiState, mode: LibraryViewMode, filtersOpen: Boolean, onSort: (LibrarySortOption) -> Unit,
    onFilters: () -> Unit, onLayout: () -> Unit, onRefresh: () -> Unit
) {
    val label = when (mode) {
        LibraryViewMode.Saved -> state.selectedWatchedFilter.title()
        LibraryViewMode.Cloud -> stringResource(R.string.library_source_cloud)
        LibraryViewMode.Servers -> stringResource(R.string.library_source_servers)
    }
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontSize = 21.sp, color = Color.White, fontWeight = FontWeight.Bold)
        if (mode == LibraryViewMode.Saved) {
            val options = state.availableSortOptions.map {
                it.key to stringResource(if (it == LibrarySortOption.ADDED_DESC) R.string.browse_recent else it.labelResId)
            }
            if (options.isNotEmpty()) BrowsePicker(stringResource(R.string.library_filter_sort),
                options.firstOrNull { it.first == state.selectedSortOption.key }?.second ?: stringResource(R.string.library_filter_sort),
                options, state.selectedSortOption.key, Modifier.widthIn(max = 192.dp)) { key ->
                    state.availableSortOptions.firstOrNull { it.key == key }?.let(onSort)
                }
            BrowseButton(stringResource(R.string.browse_filters), icon = Icons.Outlined.Tune,
                active = filtersOpen || state.selectedGenre != null || state.selectedYear != null, onClick = onFilters)
            BrowseButton(stringResource(R.string.browse_layout), icon = Icons.Outlined.GridView, iconOnly = true, onClick = onLayout)
        } else if (mode == LibraryViewMode.Cloud) {
            BrowseButton(stringResource(R.string.library_source_cloud), icon = Icons.Outlined.Refresh, iconOnly = true, onClick = onRefresh)
        }
    }
}
