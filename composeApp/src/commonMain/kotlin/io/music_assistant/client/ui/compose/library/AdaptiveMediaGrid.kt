package io.music_assistant.client.ui.compose.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.settings.ViewMode
import io.music_assistant.client.ui.compose.common.items.AlbumSubtitle
import io.music_assistant.client.ui.compose.common.items.LibraryActions
import io.music_assistant.client.ui.compose.common.items.MediaItemWithMenu
import io.music_assistant.client.ui.compose.common.items.PlayHandler
import io.music_assistant.client.ui.compose.common.items.PlaylistActions
import io.music_assistant.client.ui.compose.common.items.ProgressActions
import io.music_assistant.client.ui.compose.common.items.lazyListOccurrenceKeys
import io.music_assistant.client.ui.compose.grid.gridItemMinSize

@Composable
fun AdaptiveMediaGrid(
    modifier: Modifier = Modifier,
    items: List<AppMediaItem>,
    isLoadingMore: Boolean = false,
    hasMore: Boolean = true,
    viewMode: ViewMode = ViewMode.GRID,
    onNavigateClick: (AppMediaItem) -> Unit,
    onPlayClick: PlayHandler<AppMediaItem>,
    onLoadMore: () -> Unit = {},
    gridState: LazyGridState = rememberLazyGridState(),
    playlistActions: PlaylistActions,
    libraryActions: LibraryActions,
    progressActions: ProgressActions? = null,
    contentPadding: PaddingValues,
    albumSubtitle: AlbumSubtitle = AlbumSubtitle.ARTISTS,
) {
    val isRow = viewMode == ViewMode.LIST
    val itemKeys = remember(items) { items.lazyListOccurrenceKeys() }

    // derivedStateOf tracks only State reads; plain parameters would stay at their first values.
    val currentHasMore by rememberUpdatedState(hasMore)
    val currentIsLoadingMore by rememberUpdatedState(isLoadingMore)

    // Detect when we're near the end and trigger load more
    val shouldLoadMore by remember {
        derivedStateOf {
            val layoutInfo = gridState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0

            // Load more when we're within 10 items of the end
            currentHasMore && !currentIsLoadingMore && totalItems > 0 && lastVisibleItem >= totalItems - 10
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            onLoadMore()
        }
    }

    LazyVerticalGrid(
        modifier = modifier,
        state = gridState,
        columns = GridCells.Adaptive(minSize = gridItemMinSize()),
        contentPadding = contentPadding + PaddingValues(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(
            items = items,
            key = { index, _ -> itemKeys[index] },
            span = if (isRow) {
                { _, _ -> GridItemSpan(maxLineSpan) }
            } else {
                null
            },
        ) { _, item ->
            MediaItemWithMenu(
                item = item,
                viewMode = viewMode,
                onNavigateClick = onNavigateClick,
                onPlayClick = onPlayClick,
                playlistActions = playlistActions,
                libraryActions = libraryActions,
                progressActions = progressActions,
                albumSubtitle = albumSubtitle,
            )
        }

        // Loading indicator at the bottom
        if (isLoadingMore) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
        }
    }
}
