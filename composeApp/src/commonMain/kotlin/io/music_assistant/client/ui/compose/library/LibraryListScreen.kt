package io.music_assistant.client.ui.compose.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.data.model.client.ArtistType
import io.music_assistant.client.data.model.client.LibraryFilters
import io.music_assistant.client.data.model.client.MAX_M3U_FILE_BYTES
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.SortOffer
import io.music_assistant.client.data.model.client.SortOption
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.settings.SeriesGrouping
import io.music_assistant.client.settings.ViewMode
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.ui.compose.common.LocalGrantedScopes
import io.music_assistant.client.ui.compose.common.SelectOption
import io.music_assistant.client.ui.compose.common.items.ItemSortChip
import io.music_assistant.client.ui.compose.common.viewmodel.ActionsViewModel
import io.music_assistant.client.ui.compose.item.ViewModeToggle
import io.music_assistant.client.ui.compose.item.ViewModeViewModel
import io.music_assistant.client.ui.compose.nav.TopBarLayout
import io.music_assistant.client.ui.compose.nav.TwoRowTopAppBar
import io.music_assistant.client.ui.compose.search.SearchInput
import io.music_assistant.client.ui.utils.TextFileKind
import io.music_assistant.client.ui.utils.ToastHost
import io.music_assistant.client.ui.utils.rememberTextFilePicker
import io.music_assistant.client.ui.utils.rememberToastState
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.cd_add_by_url
import musicassistantclient.composeapp.generated.resources.cd_close
import musicassistantclient.composeapp.generated.resources.common_back
import musicassistantclient.composeapp.generated.resources.library_quick_search
import musicassistantclient.composeapp.generated.resources.media_type_albums
import musicassistantclient.composeapp.generated.resources.media_type_artists
import musicassistantclient.composeapp.generated.resources.media_type_audiobooks
import musicassistantclient.composeapp.generated.resources.media_type_genres
import musicassistantclient.composeapp.generated.resources.media_type_playlists
import musicassistantclient.composeapp.generated.resources.media_type_podcasts
import musicassistantclient.composeapp.generated.resources.media_type_radio
import musicassistantclient.composeapp.generated.resources.media_type_tracks
import musicassistantclient.composeapp.generated.resources.search_query_label
import org.jetbrains.compose.resources.stringResource

@Composable
fun LibraryListScreen(
    libraryListViewModel: LibraryListViewModel,
    viewModeViewModel: ViewModeViewModel,
    contentPadding: PaddingValues,
    actionsViewModel: ActionsViewModel,
    onNavigateClick: (AppMediaItem) -> Unit,
    onGlobalSearch: (query: String) -> Unit,
    onBack: () -> Unit,
) {
    val toastState = rememberToastState()
    // Collect toasts
    LaunchedEffect(Unit) {
        actionsViewModel.toasts.collect { toast ->
            toastState.showToast(toast)
        }
    }
    LaunchedEffect(Unit) {
        libraryListViewModel.toasts.collect { toast ->
            toastState.showToast(toast)
        }
    }

    val state by libraryListViewModel.state.collectAsStateWithLifecycle()
    val providerOptions by libraryListViewModel.providerOptions.collectAsStateWithLifecycle()
    val genreOptions by libraryListViewModel.genreOptions.collectAsStateWithLifecycle()
    val audiobookArtistTypes by libraryListViewModel.audiobookArtistTypes.collectAsStateWithLifecycle()
    val viewMode by viewModeViewModel.viewModeFor(state.mediaType).collectAsStateWithLifecycle()
    val importSources by libraryListViewModel.importSources.collectAsStateWithLifecycle()
    val pickPlaylistFile = rememberTextFilePicker(
        TextFileKind.PLAYLIST,
        MAX_M3U_FILE_BYTES,
        libraryListViewModel::onPlaylistFilePicked,
    )
    val canEditPlaylists = state.mediaType == MediaType.PLAYLIST && LocalGrantedScopes.current.canEditLibrary
    val canAddByUrl = (state.mediaType == MediaType.RADIO || state.mediaType == MediaType.TRACK) &&
        LocalGrantedScopes.current.canEditLibrary
    var showAddByUrlDialog by rememberSaveable { mutableStateOf(false) }

    if (canAddByUrl && showAddByUrlDialog) {
        AddByUrlDialog(
            mediaType = state.mediaType,
            onDismiss = { showAddByUrlDialog = false },
            onAdd = { url, name ->
                showAddByUrlDialog = false
                libraryListViewModel.addByUrl(url, name)
            },
        )
    }

    state.importDraft?.let { draft ->
        ImportPlaylistDialog(
            draft = draft,
            sources = importSources,
            onDismiss = libraryListViewModel::dismissImport,
            onImport = libraryListViewModel::importPlaylist,
        )
    }

    TopBarLayout(
        topBar = {
            LibraryListTopBar(
                onBack = onBack,
                onToggleViewMode = { viewModeViewModel.toggleFor(state.mediaType) },
                viewMode = viewMode,
                seriesGrouping = state.seriesGrouping,
                onToggleSeriesGrouping = libraryListViewModel::onSeriesGroupingToggled,
                searchQuery = state.searchQuery,
                onSearchQueryChanged = libraryListViewModel::onSearchQueryChanged,
                onSearch = libraryListViewModel::onSearch,
                onSortChanged = { libraryListViewModel.onSortChanged(it) },
                mediaType = state.mediaType,
                sortOption = state.sortOption,
                sortOffers = state.sortMenu?.offers.orEmpty(),
                filters = state.filters,
                onFiltersChange = libraryListViewModel::setFilters,
                providerOptions = providerOptions,
                genreOptions = genreOptions,
                audiobookArtistTypes = audiobookArtistTypes,
                onLoadFilterOptions = libraryListViewModel::loadFilterOptions,
                onAddByUrl = { showAddByUrlDialog = true }.takeIf { canAddByUrl },
            )
        },
    ) {
        ItemListContent(
            data = state.dataState,
            onNavigateClick = onNavigateClick,
            onPlayClick = libraryListViewModel::onPlayClick,
            onCreatePlaylist = libraryListViewModel::createPlaylist.takeIf { canEditPlaylists },
            onImportPlaylist = pickPlaylistFile.takeIf { canEditPlaylists },
            playlistActions = actionsViewModel,
            libraryActions = actionsViewModel,
            progressActions = actionsViewModel,
            contentPadding = contentPadding,
            viewMode = viewMode,
            hasMore = state.hasMore,
            isLoadingMore = state.isLoadingMore,
            onLoadMore = libraryListViewModel::loadMore,
            onGlobalSearch = state.searchQuery.let {
                if (it.isNotBlank()) {
                    { onGlobalSearch(it) }
                } else {
                    null
                }
            },
        )

        ToastHost(
            toastState = toastState,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 48.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LibraryListTopBar(
    onBack: () -> Unit,
    onToggleViewMode: () -> Unit,
    viewMode: ViewMode,
    seriesGrouping: SeriesGrouping,
    onToggleSeriesGrouping: () -> Unit,
    searchQuery: String,
    onSearchQueryChanged: (String) -> Unit,
    onSearch: () -> Unit,
    onSortChanged: (SortOption) -> Unit,
    mediaType: MediaType,
    sortOption: SortOption,
    sortOffers: List<SortOffer>,
    filters: LibraryFilters,
    onFiltersChange: (LibraryFilters) -> Unit,
    providerOptions: DataState<List<SelectOption<String>>>,
    genreOptions: DataState<List<SelectOption<Int>>>,
    audiobookArtistTypes: List<ArtistType>,
    onLoadFilterOptions: () -> Unit,
    onAddByUrl: (() -> Unit)? = null,
) {
    var showSearch by remember { mutableStateOf(searchQuery.isNotEmpty()) }
    Column {
        TwoRowTopAppBar(
            title = {
                if (showSearch) {
                    SearchInput(
                        query = searchQuery,
                        onQueryChanged = onSearchQueryChanged,
                        onSearchAction = onSearch,
                        placeholder = stringResource(Res.string.search_query_label),
                    )
                } else {
                    val title = when (mediaType) {
                        MediaType.ARTIST -> stringResource(
                            Res.string.media_type_artists,
                        )

                        MediaType.ALBUM -> stringResource(Res.string.media_type_albums)
                        MediaType.TRACK -> stringResource(Res.string.media_type_tracks)
                        MediaType.PLAYLIST -> stringResource(
                            Res.string.media_type_playlists,
                        )

                        MediaType.AUDIOBOOK -> stringResource(
                            Res.string.media_type_audiobooks,
                        )

                        MediaType.PODCAST -> stringResource(
                            Res.string.media_type_podcasts,
                        )

                        MediaType.RADIO -> stringResource(Res.string.media_type_radio)
                        MediaType.GENRE -> stringResource(Res.string.media_type_genres)
                        else -> {
                            throw IllegalArgumentException("Invalid MediaType for ItemListScreen!")
                        }
                    }

                    Text(title)
                }
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        stringResource(Res.string.common_back),
                    )
                }
            },
            actions = {
                if (!showSearch) {
                    onAddByUrl?.let {
                        IconButton(onClick = it) {
                            Icon(Icons.Default.Add, stringResource(Res.string.cd_add_by_url))
                        }
                    }
                    LibraryFilterAction(
                        mediaType = mediaType,
                        filters = filters,
                        providerOptions = providerOptions,
                        genreOptions = genreOptions,
                        audiobookArtistTypes = audiobookArtistTypes,
                        onLoadOptions = onLoadFilterOptions,
                        onApply = {
                            onFiltersChange(it)
                        },
                    )
                }
                IconButton(
                    onClick = {
                        if (showSearch) {
                            onSearchQueryChanged("")
                            showSearch = false
                        } else {
                            showSearch = true
                        }
                    },
                ) {
                    if (showSearch) {
                        Icon(Icons.Default.Close, stringResource(Res.string.cd_close))
                    } else {
                        Icon(Icons.Default.Search, stringResource(Res.string.library_quick_search))
                    }
                }
            },
            secondRow = {
                ItemSortChip(
                    sortOption = sortOption,
                    offers = sortOffers,
                    onSortChanged = { onSortChanged(it) },
                )

                // Series grouping applies to the books, not to the authors or narrators.
                if (mediaType == MediaType.AUDIOBOOK && filters.audiobookArtistType == null) {
                    SeriesGroupingToggle(
                        grouping = seriesGrouping,
                        onToggle = onToggleSeriesGrouping,
                    )
                }

                ViewModeToggle(
                    viewMode = viewMode,
                    onToggleViewMode = onToggleViewMode,
                )
            },
        )
    }
}
