@file:OptIn(ExperimentalMaterial3Api::class)

package io.music_assistant.client.ui.compose.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.items.Album
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Artist
import io.music_assistant.client.data.model.client.items.Audiobook
import io.music_assistant.client.data.model.client.items.Genre
import io.music_assistant.client.data.model.client.items.Playlist
import io.music_assistant.client.data.model.client.items.Podcast
import io.music_assistant.client.data.model.client.items.PodcastEpisode
import io.music_assistant.client.data.model.client.items.RadioStation
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.data.model.client.stringResource
import io.music_assistant.client.nav.ScreenState
import io.music_assistant.client.settings.ViewMode
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.ui.compose.common.MultiSelectDialog
import io.music_assistant.client.ui.compose.common.SelectOption
import io.music_assistant.client.ui.compose.common.SettingsSheet
import io.music_assistant.client.ui.compose.common.items.AlbumWithMenu
import io.music_assistant.client.ui.compose.common.items.ArtistWithMenu
import io.music_assistant.client.ui.compose.common.items.AudiobookWithMenu
import io.music_assistant.client.ui.compose.common.items.CategoryRow
import io.music_assistant.client.ui.compose.common.items.GenreWithMenu
import io.music_assistant.client.ui.compose.common.items.LibraryActions
import io.music_assistant.client.ui.compose.common.items.PlayHandler
import io.music_assistant.client.ui.compose.common.items.PlaylistActions
import io.music_assistant.client.ui.compose.common.items.PlaylistWithMenu
import io.music_assistant.client.ui.compose.common.items.PodcastWithMenu
import io.music_assistant.client.ui.compose.common.items.ProgressActions
import io.music_assistant.client.ui.compose.common.items.RadioWithMenu
import io.music_assistant.client.ui.compose.common.items.TrackWithMenu
import io.music_assistant.client.ui.compose.common.items.lazyListOccurrenceKeys
import io.music_assistant.client.ui.compose.common.providers.ProviderIconFetcher
import io.music_assistant.client.ui.compose.common.providers.providerIconFetcher
import io.music_assistant.client.ui.compose.common.viewmodel.ActionsViewModel
import io.music_assistant.client.ui.compose.library.FilterAction
import io.music_assistant.client.ui.compose.nav.TopBarLayout
import io.music_assistant.client.ui.compose.provider.ProviderViewModel
import io.music_assistant.client.ui.utils.ToastHost
import io.music_assistant.client.ui.utils.ToastState
import io.music_assistant.client.ui.utils.clearFocusOnScroll
import io.music_assistant.client.ui.utils.rememberToastState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.filter_sources
import musicassistantclient.composeapp.generated.resources.genre_filter_media_type
import musicassistantclient.composeapp.generated.resources.search_error
import musicassistantclient.composeapp.generated.resources.search_in_library_only
import musicassistantclient.composeapp.generated.resources.search_no_results
import musicassistantclient.composeapp.generated.resources.search_query_label
import musicassistantclient.composeapp.generated.resources.search_source_library
import org.jetbrains.compose.resources.stringResource

@Composable
fun SearchScreen(
    searchViewModel: SearchViewModel,
    onNavigateToItem: (String, MediaType, String) -> Unit,
    actionsViewModel: ActionsViewModel,
    providerViewModel: ProviderViewModel,
    contentPadding: PaddingValues,
    state: SearchScreenState,
    autoFocus: Boolean,
    onAutoFocusHandled: () -> Unit,
    pendingSearch: GlobalSearchRequest? = null,
    onSearchConsumed: () -> Unit = {},
) {
    val searchState by searchViewModel.state.collectAsStateWithLifecycle()
    val recentSearches by searchViewModel.recentSearches.collectAsStateWithLifecycle()
    val toastState = rememberToastState()

    LaunchedEffect(Unit) {
        actionsViewModel.toasts.collect { toast ->
            toastState.showToast(toast)
        }
    }

    // Escalation from an empty in-library quick search (state hoisted in MainNavigationRoot,
    // which outlives the per-NavEntry SearchViewModel). Apply once, then clear.
    LaunchedEffect(pendingSearch) {
        pendingSearch?.let {
            searchViewModel.applyGlobalSearch(it)
            onSearchConsumed()
        }
    }

    TopBarLayout(
        topBar = {
            SearchTopBar(
                searchState.searchState,
                onQueryChanged = searchViewModel::onQueryChanged,
                onSearch = searchViewModel::onSearch,
                onFiltersChanged = searchViewModel::onFiltersChanged,
                autoFocus = autoFocus,
                onAutoFocusHandled = onAutoFocusHandled,
            )
        },
        topAppBarState = state.topAppBarState,
    ) {
        SearchContent(
            state = searchState,
            recentSearches = recentSearches,
            onRecentSearchClick = searchViewModel::onRecentSearchClick,
            onRecentSearchRemove = searchViewModel::onRecentSearchRemove,
            toastState = toastState,
            onItemClick = { item ->
                searchViewModel.onResultOpened()
                when (item) {
                    is Artist,
                    is Album,
                    is Playlist,
                    is Podcast,
                    is Audiobook,
                    is Genre,
                    is Track,
                    is PodcastEpisode,
                    is RadioStation,
                        -> {
                        onNavigateToItem(item.itemId, item.mediaType, item.provider)
                    }

                    else -> Unit
                }
            },
            onPlayClick = searchViewModel::onPlayClick,
            playlistActions = actionsViewModel,
            libraryActions = actionsViewModel,
            progressActions = actionsViewModel,
            providerIconFetcher = providerViewModel.providerIconFetcher(),
            contentPadding = contentPadding,
            lazyListState = state.lazyListState,
        )
    }
}

@Composable
private fun SearchTopBar(
    searchState: SearchViewModel.SearchState,
    onQueryChanged: (String) -> Unit,
    onSearch: () -> Unit,
    onFiltersChanged: (List<MediaType>, Boolean, List<String>?) -> Unit,
    autoFocus: Boolean,
    onAutoFocusHandled: () -> Unit,
) {
    TopAppBar(
        title = {
            SearchInput(
                query = searchState.query,
                onQueryChanged = onQueryChanged,
                onSearchAction = onSearch,
                placeholder = stringResource(Res.string.search_query_label),
                autoFocus = autoFocus,
                onAutoFocusHandled = onAutoFocusHandled,
            )
        },
        actions = {
            SearchFilterAction(
                searchState.mediaTypes.map { it.type },
                searchState.selectedMediaTypes,
                searchState.libraryOnly,
                searchState.sources,
                onFiltersChanged,
            )
        },
    )
}

/** On a server with [SearchSources], the source picker replaces the "In library only" switch. */
@Composable
private fun SearchFilterAction(
    mediaTypes: List<MediaType>,
    selectedMediaTypes: List<MediaType>,
    libraryOnly: Boolean,
    sources: SearchSources?,
    onFiltersChanged: (List<MediaType>, Boolean, List<String>?) -> Unit,
) {
    FilterAction(
        state = { SearchFilterState(selectedMediaTypes, libraryOnly, sources?.selected) },
        active = selectedMediaTypes.isNotEmpty() || libraryOnly || !sources?.selected.isNullOrEmpty(),
        onApply = { onFiltersChanged(it.selectedMediaTypes, it.libraryOnly.value, it.sources?.toList()) },
        canReset = { it.hasActive },
        onReset = { it.reset() },
    ) { state ->
        val workingSelectedMediaTypes = state.selectedMediaTypes
        var workingLibraryOnly by state.libraryOnly
        var pickingSources by remember { mutableStateOf(false) }

        SettingsSheet.MultiChoiceChipsRow(
            label = Res.string.genre_filter_media_type,
            options = mediaTypes,
            selected = workingSelectedMediaTypes.toList(),
            optionLabel = { it.stringResource() },
            onToggle = {
                if (workingSelectedMediaTypes.contains(it)) {
                    workingSelectedMediaTypes.remove(it)
                } else {
                    workingSelectedMediaTypes.add(it)
                }
            },
        )

        sources?.let { offered ->
            val workingSources = state.sources ?: return@let
            SettingsSheet.PickerRow(Res.string.filter_sources, workingSources.size) { pickingSources = true }
            if (pickingSources) {
                val library = SelectOption(SearchSources.LIBRARY, stringResource(Res.string.search_source_library))
                MultiSelectDialog(
                    title = Res.string.filter_sources,
                    optionsState = offered.providers
                        ?.let { DataState.Data(listOf(library) + it) }
                        ?: DataState.Loading(),
                    selected = workingSources.toSet(),
                    onConfirm = {
                        workingSources.clear()
                        workingSources.addAll(it)
                        pickingSources = false
                    },
                    onDismiss = { pickingSources = false },
                )
            }
        } ?: SettingsSheet.SwitchRow(
            label = Res.string.search_in_library_only,
            checked = workingLibraryOnly,
            onChange = { workingLibraryOnly = it },
        )
    }
}

private class SearchFilterState(
    selectedMediaTypes: List<MediaType>,
    libraryOnly: Boolean,
    sources: List<String>?,
) {
    val selectedMediaTypes = selectedMediaTypes.toMutableStateList()
    val libraryOnly = mutableStateOf(libraryOnly)

    // Null on a server without the source choice.
    val sources = sources?.toMutableStateList()

    val hasActive: Boolean
        get() = selectedMediaTypes.isNotEmpty() || libraryOnly.value || !sources.isNullOrEmpty()

    fun reset() {
        selectedMediaTypes.clear()
        libraryOnly.value = false
        sources?.clear()
    }
}

@Composable
private fun SearchContent(
    state: SearchViewModel.State,
    recentSearches: List<String>,
    onRecentSearchClick: (String) -> Unit,
    onRecentSearchRemove: (String) -> Unit,
    toastState: ToastState,
    onItemClick: (AppMediaItem) -> Unit,
    onPlayClick: PlayHandler<AppMediaItem>,
    playlistActions: PlaylistActions,
    libraryActions: LibraryActions,
    progressActions: ProgressActions? = null,
    providerIconFetcher: ProviderIconFetcher,
    contentPadding: PaddingValues,
    lazyListState: LazyListState,
) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Results
            when (val resultsState = state.resultsState) {
                is DataState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                is DataState.Error -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(Res.string.search_error),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }

                is DataState.Stale,
                is DataState.Data,
                    -> {
                    // Handle both Data and Stale - both contain valid search results
                    val results = when (resultsState) {
                        is DataState.Stale -> resultsState.data
                        is DataState.Data -> resultsState.data
                    }
                    when (results.nonEmptyLists.size) {
                        0 -> Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(stringResource(Res.string.search_no_results))
                        }

                        1 -> LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp)
                                .clearFocusOnScroll(),
                            state = lazyListState,
                            contentPadding = contentPadding,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val (title, items) = results.nonEmptyLists.first()
                            item {
                                Text(
                                    text = stringResource(title),
                                    style = MaterialTheme.typography.titleLarge,
                                )
                            }
                            item {
                                Spacer(modifier = Modifier.height(16.dp))
                            }
                            val itemKeys = items.lazyListOccurrenceKeys()
                            itemsIndexed(
                                items = items,
                                key = { index, _ -> itemKeys[index] },
                            ) { _, item ->
                                when (item) {
                                    is Track -> TrackWithMenu(
                                        viewMode = ViewMode.LIST,
                                        item = item,
                                        navigateToItem = onItemClick,
                                        onPlayOption = onPlayClick,
                                        libraryActions = libraryActions,
                                        providerIconFetcher = providerIconFetcher,
                                    )

                                    is Artist -> ArtistWithMenu(
                                        viewMode = ViewMode.LIST,
                                        item = item,
                                        onNavigateClick = onItemClick,
                                        onPlayOption = onPlayClick,
                                        libraryActions = libraryActions,
                                        providerIconFetcher = providerIconFetcher,
                                    )

                                    is Album -> AlbumWithMenu(
                                        viewMode = ViewMode.LIST,
                                        item = item,
                                        onNavigateClick = onItemClick,
                                        navigateToItem = onItemClick,
                                        onPlayOption = onPlayClick,
                                        playlistActions = playlistActions,
                                        libraryActions = libraryActions,
                                        providerIconFetcher = providerIconFetcher,
                                    )

                                    is Playlist -> PlaylistWithMenu(
                                        viewMode = ViewMode.LIST,
                                        item = item,
                                        onNavigateClick = onItemClick,
                                        onPlayOption = onPlayClick,
                                        libraryActions = libraryActions,
                                        providerIconFetcher = providerIconFetcher,
                                    )

                                    is Podcast -> PodcastWithMenu(
                                        viewMode = ViewMode.LIST,
                                        item = item,
                                        onNavigateClick = onItemClick,
                                        onPlayOption = onPlayClick,
                                        libraryActions = libraryActions,
                                        providerIconFetcher = providerIconFetcher,
                                    )

                                    is Audiobook -> AudiobookWithMenu(
                                        viewMode = ViewMode.LIST,
                                        item = item,
                                        onNavigateClick = onItemClick,
                                        onPlayOption = onPlayClick,
                                        playlistActions = playlistActions,
                                        libraryActions = libraryActions,
                                        providerIconFetcher = providerIconFetcher,
                                    )

                                    is RadioStation -> RadioWithMenu(
                                        viewMode = ViewMode.LIST,
                                        item = item,
                                        navigateToItem = onItemClick,
                                        onPlayOption = onPlayClick,
                                        libraryActions = libraryActions,
                                        providerIconFetcher = providerIconFetcher,
                                    )

                                    is Genre -> GenreWithMenu(
                                        viewMode = ViewMode.LIST,
                                        item = item,
                                        onNavigateClick = onItemClick,
                                        onPlayOption = onPlayClick,
                                        libraryActions = libraryActions,
                                        providerIconFetcher = providerIconFetcher,
                                    )

                                    else -> Unit
                                }
                            }
                        }

                        else -> {
                            val preparedItems = results.nonEmptyLists
                                .map { (title, items) -> Pair(stringResource(title), items) }
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clearFocusOnScroll(),
                                state = lazyListState,
                                contentPadding = contentPadding,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                preparedItems.forEach { (stringTitle, items) ->
                                    if (items.isNotEmpty()) {
                                        item(key = stringTitle, contentType = "category") {
                                            CategoryRow(
                                                title = stringTitle,
                                                onNavigateClick = onItemClick,
                                                onPlayClick = onPlayClick,
                                                mediaItems = items,
                                                playlistActions = playlistActions,
                                                libraryActions = libraryActions,
                                                progressActions = progressActions,
                                                providerIconFetcher = providerIconFetcher,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                is DataState.NoData -> RecentSearches(
                    recentSearches = recentSearches,
                    query = state.searchState.query,
                    onClick = onRecentSearchClick,
                    onRemove = onRecentSearchRemove,
                    contentPadding = contentPadding,
                )
            }
        }

        // Toast host
        ToastHost(
            toastState = toastState,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 48.dp),
        )
    }
}

class SearchScreenState(
    val topAppBarState: TopAppBarState,
    val lazyListState: LazyListState,
    val coroutineScope: CoroutineScope,
) : ScreenState {
    override fun reset() {
        topAppBarState.heightOffset = 0f
        coroutineScope.launch {
            lazyListState.animateScrollToItem(0)
        }
    }

    companion object {
        @Composable
        fun create(): SearchScreenState {
            val topAppBarState = rememberTopAppBarState()
            val lazyListState = rememberLazyListState()
            val coroutineScope = rememberCoroutineScope()
            return remember(topAppBarState, lazyListState, coroutineScope) {
                SearchScreenState(topAppBarState, lazyListState, coroutineScope)
            }
        }
    }
}
