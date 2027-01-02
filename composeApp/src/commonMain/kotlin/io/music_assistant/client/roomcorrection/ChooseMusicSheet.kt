package io.music_assistant.client.roomcorrection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.items.Album
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Playlist
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.ui.compose.common.items.AlbumRowItem
import io.music_assistant.client.ui.compose.common.items.PlaylistRowItem
import io.music_assistant.client.ui.compose.common.items.TrackRowItem
import io.music_assistant.client.ui.compose.common.items.lazyListOccurrenceKeys
import io.music_assistant.client.ui.compose.search.RecentSearches
import io.music_assistant.client.ui.compose.search.SearchInput
import io.music_assistant.client.ui.compose.search.SearchViewModel
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.room_correction_choose_music
import musicassistantclient.composeapp.generated.resources.search_error
import musicassistantclient.composeapp.generated.resources.search_no_results
import musicassistantclient.composeapp.generated.resources.search_query_label
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Searches tracks, albums and playlists in the sources of the app's search, starting with its recent searches, and
 * hands the media URI of the tapped one to [onPick].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChooseMusicSheet(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val search = koinViewModel<SearchViewModel>(key = "room-correction-music")
    val state by search.state.collectAsStateWithLifecycle()
    val recentSearches by search.recentSearches.collectAsStateWithLifecycle()
    LaunchedEffect(search) {
        // Setting the types also searches, which a sheet opened again must not do on its own.
        if (state.searchState.selectedMediaTypes.toSet() != SEARCHED_TYPES) {
            search.onFiltersChanged(SEARCHED_TYPES.toList(), libraryOnly = false, sources = null)
        }
    }
    // Kept here because the search hands the text back a frame late, which on iOS puts the cursor before it.
    var query by remember { mutableStateOf(state.searchState.query) }
    val pick: (AppMediaItem) -> Unit = { item ->
        item.mediaUri?.let {
            search.onResultOpened()
            onPick(it)
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(Res.string.room_correction_choose_music), style = MaterialTheme.typography.titleLarge)
            SearchInput(
                query = query,
                onQueryChanged = {
                    query = it
                    search.onQueryChanged(it)
                },
                onSearchAction = search::onSearch,
                placeholder = stringResource(Res.string.search_query_label),
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (val results = state.resultsState) {
                    is DataState.NoData -> RecentSearches(
                        recentSearches,
                        query,
                        onClick = {
                            query = it
                            search.onRecentSearchClick(it)
                        },
                        onRemove = search::onRecentSearchRemove,
                        contentPadding = PaddingValues(0.dp),
                    )

                    is DataState.Data -> Results(results.data, pick)
                    is DataState.Stale -> Results(results.data, pick)
                    is DataState.Error -> CenteredText(stringResource(Res.string.search_error))
                    is DataState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
            }
        }
    }
}

@Composable
private fun Results(results: SearchViewModel.SearchResults, onPick: (AppMediaItem) -> Unit) {
    val items = results.nonEmptyLists.flatMap { it.items }
    if (items.isEmpty()) {
        CenteredText(stringResource(Res.string.search_no_results))
        return
    }
    val keys = remember(items) { items.lazyListOccurrenceKeys() }
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(items, key = { index, _ -> keys[index] }) { _, item ->
            when (item) {
                is Track -> TrackRowItem(
                    item = item,
                    showTrackNumber = false,
                    onClick = onPick,
                    onLongClick = onPick,
                    providerIconFetcher = null,
                )

                is Album -> AlbumRowItem(
                    item = item,
                    onClick = onPick,
                    onLongClick = onPick,
                    providerIconFetcher = null,
                )

                is Playlist -> PlaylistRowItem(
                    item = item,
                    onClick = onPick,
                    onLongClick = onPick,
                    providerIconFetcher = null,
                )

                else -> Unit
            }
        }
    }
}

@Composable
private fun CenteredText(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val SEARCHED_TYPES = setOf(MediaType.TRACK, MediaType.ALBUM, MediaType.PLAYLIST)
