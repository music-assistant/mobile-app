package io.music_assistant.client.ui.compose.item

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.data.model.client.AlbumType
import io.music_assistant.client.data.model.client.AppMediaItemFixtures
import io.music_assistant.client.data.model.client.Bookmark
import io.music_assistant.client.data.model.client.Chapter
import io.music_assistant.client.data.model.client.ChapterListRow
import io.music_assistant.client.data.model.client.ChapterPlayback
import io.music_assistant.client.data.model.client.ImageType
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.NewPlaylist
import io.music_assistant.client.data.model.client.PlaylistTarget
import io.music_assistant.client.data.model.client.ProviderDetails
import io.music_assistant.client.data.model.client.SortField
import io.music_assistant.client.data.model.client.SortOffer
import io.music_assistant.client.data.model.client.SortOption
import io.music_assistant.client.data.model.client.SubItemContext
import io.music_assistant.client.data.model.client.canPlayBookmark
import io.music_assistant.client.data.model.client.itemDescription
import io.music_assistant.client.data.model.client.items.Album
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Artist
import io.music_assistant.client.data.model.client.items.Audiobook
import io.music_assistant.client.data.model.client.items.Genre
import io.music_assistant.client.data.model.client.items.MediaCollection
import io.music_assistant.client.data.model.client.items.PlayableItem
import io.music_assistant.client.data.model.client.items.Playlist
import io.music_assistant.client.data.model.client.items.Podcast
import io.music_assistant.client.data.model.client.items.PodcastEpisode
import io.music_assistant.client.data.model.client.items.RadioStation
import io.music_assistant.client.data.model.client.items.RefreshItemAction
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.data.model.client.navigationChapters
import io.music_assistant.client.data.model.client.stringResource
import io.music_assistant.client.data.model.client.toClickContext
import io.music_assistant.client.data.model.server.ServerMediaItem
import io.music_assistant.client.data.play.PlayMode
import io.music_assistant.client.nav.BackHandler
import io.music_assistant.client.settings.PlayedFilter
import io.music_assistant.client.settings.ViewMode
import io.music_assistant.client.ui.compose.common.BookmarkEditDialogs
import io.music_assistant.client.ui.compose.common.BookmarkRow
import io.music_assistant.client.ui.compose.common.CenteredProgress
import io.music_assistant.client.ui.compose.common.CenteredText
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.ui.compose.common.EditableRow
import io.music_assistant.client.ui.compose.common.ExtractedColors
import io.music_assistant.client.ui.compose.common.ExtractedColorsSource
import io.music_assistant.client.ui.compose.common.NoOverscroll
import io.music_assistant.client.ui.compose.common.icons.PlayIcon
import io.music_assistant.client.ui.compose.common.items.AlbumWithMenu
import io.music_assistant.client.ui.compose.common.items.ArtistWithMenu
import io.music_assistant.client.ui.compose.common.items.AudiobookWithMenu
import io.music_assistant.client.ui.compose.common.items.CategoryRow
import io.music_assistant.client.ui.compose.common.items.ItemCategory
import io.music_assistant.client.ui.compose.common.items.ItemSelection
import io.music_assistant.client.ui.compose.common.items.ItemSortChip
import io.music_assistant.client.ui.compose.common.items.LibraryActions
import io.music_assistant.client.ui.compose.common.items.LocalClickContext
import io.music_assistant.client.ui.compose.common.items.LocalItemSelection
import io.music_assistant.client.ui.compose.common.items.MediaItemWithMenu
import io.music_assistant.client.ui.compose.common.items.PlayHandler
import io.music_assistant.client.ui.compose.common.items.PlaylistActions
import io.music_assistant.client.ui.compose.common.items.PodcastEpisodeWithMenu
import io.music_assistant.client.ui.compose.common.items.ProgressActions
import io.music_assistant.client.ui.compose.common.items.RadioWithMenu
import io.music_assistant.client.ui.compose.common.items.SelectableItems
import io.music_assistant.client.ui.compose.common.items.SelectionBar
import io.music_assistant.client.ui.compose.common.items.SelectionKey
import io.music_assistant.client.ui.compose.common.items.TrackWithMenu
import io.music_assistant.client.ui.compose.common.items.lazyListOccurrenceKeys
import io.music_assistant.client.ui.compose.common.items.playableLazyListOccurrenceKeys
import io.music_assistant.client.ui.compose.common.items.rememberSelectionTopAppBarState
import io.music_assistant.client.ui.compose.common.items.supportsAddToPlaylist
import io.music_assistant.client.ui.compose.common.providers.ProviderIconFetcher
import io.music_assistant.client.ui.compose.common.providers.providerIconFetcher
import io.music_assistant.client.ui.compose.common.rememberAnimatedPlayerColors
import io.music_assistant.client.ui.compose.common.rememberDynamicColorsEnabled
import io.music_assistant.client.ui.compose.common.rememberExtractedColorsSource
import io.music_assistant.client.ui.compose.common.viewmodel.ActionsViewModel
import io.music_assistant.client.ui.compose.grid.gridItemMinSize
import io.music_assistant.client.ui.compose.home.players.LyricsSheet
import io.music_assistant.client.ui.compose.home.players.LyricsSheetKind
import io.music_assistant.client.ui.compose.item.artist.ArtistDetailsViewModel
import io.music_assistant.client.ui.compose.item.artist.ArtistDetailsViewModel.Section
import io.music_assistant.client.ui.compose.item.artist.ArtistRow
import io.music_assistant.client.ui.compose.item.artist.ArtistRowSemantics
import io.music_assistant.client.ui.compose.item.artist.ArtistRowsEditBar
import io.music_assistant.client.ui.compose.item.artist.DiscographyTypePicker
import io.music_assistant.client.ui.compose.item.artist.RowSourceChoice
import io.music_assistant.client.ui.compose.nav.TopBarLayout
import io.music_assistant.client.ui.compose.provider.ProviderViewModel
import io.music_assistant.client.ui.fullBleed
import io.music_assistant.client.ui.theme.AppTheme
import io.music_assistant.client.ui.utils.DisplayString
import io.music_assistant.client.ui.utils.isTelevisionDevice
import io.music_assistant.client.ui.utils.toDisplayString
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.album_disc_header
import musicassistantclient.composeapp.generated.resources.album_disc_header_with_subtitle
import musicassistantclient.composeapp.generated.resources.artist_section_albums
import musicassistantclient.composeapp.generated.resources.artist_section_all_audiobooks
import musicassistantclient.composeapp.generated.resources.artist_section_appears_on
import musicassistantclient.composeapp.generated.resources.artist_section_discography
import musicassistantclient.composeapp.generated.resources.artist_section_in_library
import musicassistantclient.composeapp.generated.resources.artist_section_singles_eps
import musicassistantclient.composeapp.generated.resources.artist_section_top
import musicassistantclient.composeapp.generated.resources.artist_source_all
import musicassistantclient.composeapp.generated.resources.artist_source_automatic
import musicassistantclient.composeapp.generated.resources.artist_source_library
import musicassistantclient.composeapp.generated.resources.bookmarks
import musicassistantclient.composeapp.generated.resources.cd_fully_played
import musicassistantclient.composeapp.generated.resources.cd_in_progress
import musicassistantclient.composeapp.generated.resources.cd_playing
import musicassistantclient.composeapp.generated.resources.cd_provider_filter
import musicassistantclient.composeapp.generated.resources.chapter_filter_all
import musicassistantclient.composeapp.generated.resources.chapters_and_bookmarks
import musicassistantclient.composeapp.generated.resources.discography_types_empty
import musicassistantclient.composeapp.generated.resources.item_error
import musicassistantclient.composeapp.generated.resources.item_no_data
import musicassistantclient.composeapp.generated.resources.item_tab_other_episodes
import musicassistantclient.composeapp.generated.resources.item_tab_similar_tracks
import musicassistantclient.composeapp.generated.resources.item_tab_versions
import musicassistantclient.composeapp.generated.resources.library_empty
import musicassistantclient.composeapp.generated.resources.library_error
import musicassistantclient.composeapp.generated.resources.media_type_audiobooks
import musicassistantclient.composeapp.generated.resources.media_type_chapters
import musicassistantclient.composeapp.generated.resources.media_type_episodes
import musicassistantclient.composeapp.generated.resources.search_no_results
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

// Android TV: initial-focus landing on the primary play button once the item finishes loading.
// The platform can drop the first requestFocus on this hardware, so retry until the button
// actually holds focus (mirrors the settings form / player dialog cold-start handling).
private const val DETAIL_FOCUS_RETRIES = 5
private const val DETAIL_FOCUS_RETRY_DELAY = 100L

@Composable
fun ItemDetailsScreen(
    itemDetailsViewModel: ItemDetailsViewModel,
    viewModeViewModel: ViewModeViewModel,
    actionsViewModel: ActionsViewModel,
    providerViewModel: ProviderViewModel,
    onBack: () -> Unit,
    onNavigateToItem: (String, MediaType, String) -> Unit,
    onNavigateToList: (String, ItemList) -> Unit,
    contentPadding: PaddingValues,
    onEditingRowsChanged: (Boolean) -> Unit = {},
) {
    val state by itemDetailsViewModel.state.collectAsStateWithLifecycle()
    val refreshAction by itemDetailsViewModel.refreshAction.collectAsStateWithLifecycle()
    val chapterPlayback by itemDetailsViewModel.chapterPlayback.collectAsStateWithLifecycle()

    ItemDetails(
        contentPadding = contentPadding,
        state = state,
        chapterPlayback = chapterPlayback,
        onBack = onBack,
        viewModeProvider = { type ->
            viewModeViewModel.viewModeFor(type).collectAsStateWithLifecycle().value
        },
        onToggleViewMode = viewModeViewModel::toggleFor,
        onNavigateToItem = onNavigateToItem,
        onNavigateToList = onNavigateToList,
        geEditablePlaylists = actionsViewModel::getEditablePlaylists,
        createPlaylist = actionsViewModel::createPlaylist,
        playlistTargets = actionsViewModel::getPlaylistTargets,
        addToPlaylist = actionsViewModel::addToPlaylist,
        onLibraryClick = actionsViewModel::onLibraryClick,
        onFavoriteChange = actionsViewModel::onFavoriteChange,
        onMarkPlayed = actionsViewModel::onMarkPlayed,
        onMarkUnplayed = actionsViewModel::onMarkUnplayed,
        onRemoveFromPlaylist = { id, items ->
            actionsViewModel.removeFromPlaylist(id, items, itemDetailsViewModel::reloadPlaylistTracks)
        },
        providerIconFetcher = providerViewModel.providerIconFetcher(),
        onPlayClick = itemDetailsViewModel::onPlayClick,
        onChapterClick = itemDetailsViewModel::onChapterClick,
        bookmarkActions = itemDetailsViewModel,
        onChildPlayClick = itemDetailsViewModel::onPlayClick,
        onPlayItems = actionsViewModel::onPlayItemsClick,
        onPlayableItemsSortChanged = itemDetailsViewModel::onPlayableItemsSortChanged,
        onPlayableItemsQueryChanged = itemDetailsViewModel::onPlayableItemsQueryChanged,
        onEpisodesPlayedFilterToggled = itemDetailsViewModel::onEpisodesPlayedFilterToggled,
        onTabSelected = itemDetailsViewModel::onTabSelected,
        onLoadSimilarArtists = itemDetailsViewModel::loadSimilarArtists,
        onRefreshPlaylist = itemDetailsViewModel::refreshPlaylistTracks,
        refreshAction = refreshAction,
        onRefreshItem = itemDetailsViewModel::refreshItem,
        onExportPlaylist = itemDetailsViewModel::exportPlaylist,
        providerDetails = providerViewModel::getProviderDetails,
        onEditingRowsChanged = onEditingRowsChanged,
    )
}

@Composable
fun ItemDetails(
    contentPadding: PaddingValues = PaddingValues(),
    state: ItemDetailsViewModel.State,
    onBack: () -> Unit = {},
    viewModeProvider: @Composable (MediaType) -> ViewMode = { ViewMode.LIST },
    onToggleViewMode: (MediaType) -> Unit = {},
    onNavigateToItem: (String, MediaType, String) -> Unit = { _, _, _ -> },
    onNavigateToList: (String, ItemList) -> Unit = { _, _ -> },
    geEditablePlaylists: suspend () -> List<Playlist> = suspend { emptyList() },
    fetchColors: ExtractedColorsSource? = null,
    createPlaylist: suspend (NewPlaylist) -> Playlist? = { null },
    playlistTargets: () -> List<PlaylistTarget> = { emptyList() },
    addToPlaylist: (List<String>, Playlist) -> Unit = { _, _ -> },
    onLibraryClick: (AppMediaItem) -> Unit = {},
    onFavoriteChange: (AppMediaItem, Boolean?) -> Unit = { _, _ -> },
    onMarkPlayed: (AppMediaItem) -> Unit = {},
    onMarkUnplayed: (AppMediaItem) -> Unit = {},
    onRemoveFromPlaylist: (String, List<PlayableItem>) -> Unit = { _, _ -> },
    providerIconFetcher: ProviderIconFetcher = { _, _, _ -> },
    onPlayClick: (PlayMode) -> Unit = {},
    onChapterClick: (Chapter) -> Unit = {},
    bookmarkActions: BookmarkListActions = BookmarkListActions.None,
    onChildPlayClick: PlayHandler<AppMediaItem> = { _, _ -> },
    onPlayItems: (List<AppMediaItem>, PlayMode) -> Unit = { _, _ -> },
    onPlayableItemsSortChanged: (SubItemContext, SortOption) -> Unit = { _, _ -> },
    onPlayableItemsQueryChanged: (String?) -> Unit = {},
    onEpisodesPlayedFilterToggled: () -> Unit = {},
    onTabSelected: (ItemDetailsTab) -> Unit = {},
    onLoadSimilarArtists: () -> Unit = {},
    onRefreshPlaylist: () -> Unit = {},
    refreshAction: RefreshItemAction? = null,
    onRefreshItem: () -> Unit = {},
    onExportPlaylist: (chooserTitle: String) -> Unit = {},
    providerDetails: (String) -> ProviderDetails? = { null },
    // Says whether the artist page edits its rows, so the caller can hide what covers them.
    onEditingRowsChanged: (Boolean) -> Unit = {},
    chapterPlayback: ChapterPlayback = ChapterPlayback(),
) {
    val playlistActions = object : PlaylistActions {
        override suspend fun getEditablePlaylists(): List<Playlist> {
            return geEditablePlaylists()
        }

        override fun addToPlaylist(
            itemUris: List<String>,
            playlist: Playlist,
        ) {
            addToPlaylist(itemUris, playlist)
        }

        override fun getPlaylistTargets(): List<PlaylistTarget> = playlistTargets()

        override suspend fun createPlaylist(playlist: NewPlaylist): Playlist? =
            createPlaylist(playlist)
    }

    val libraryActions = object : LibraryActions {
        override fun onLibraryClick(item: AppMediaItem) {
            onLibraryClick(item)
        }

        override fun onFavoriteChange(item: AppMediaItem, favorite: Boolean?) {
            onFavoriteChange(item, favorite)
        }
    }

    val progressActions = object : ProgressActions {
        override fun onMarkPlayed(item: AppMediaItem) {
            onMarkPlayed(item)
        }

        override fun onMarkUnplayed(item: AppMediaItem) {
            onMarkUnplayed(item)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (val itemState = state.itemState) {
            is DataState.Loading -> CenteredProgress()

            is DataState.Error -> CenteredText(
                text = stringResource(Res.string.item_error),
                color = MaterialTheme.colorScheme.error,
            )

            is DataState.Stale,
            is DataState.Data,
                -> {
                val item = when (itemState) {
                    is DataState.Data -> itemState.data
                    is DataState.Stale -> itemState.data
                }
                // Multi-select covers the tracks and episodes of these pages only.
                val itemSelection = remember(item.itemId) {
                    ItemSelection(if (item is Playlist) SelectionKey.POSITION else SelectionKey.URI)
                }.takeIf {
                    item is Album || item is Artist || item is Playlist || item is Podcast || item is PodcastEpisode
                }
                CompositionLocalProvider(LocalItemSelection provides itemSelection) {
                    ItemContent(
                        item = item,
                        state = state,
                        onNavigateClick = { item: AppMediaItem ->
                            when (item) {
                                is Artist,
                                is Album,
                                is Playlist,
                                is Podcast,
                                is Audiobook,
                                is MediaCollection,
                                is Genre,
                                is Track,
                                is RadioStation,
                                is PodcastEpisode,
                                    -> {
                                    onNavigateToItem(item.itemId, item.mediaType, item.provider)
                                }

                                else -> Unit
                            }
                        },
                        onNavigateToList = onNavigateToList,
                        onPlayItemClick = onPlayClick,
                        onPlayChildClick = onChildPlayClick,
                        onPlayItems = onPlayItems,
                        onChapterClick = onChapterClick,
                        bookmarkActions = bookmarkActions,
                        playlistActions = playlistActions,
                        progressActions = progressActions,
                        onRemoveFromPlaylist = onRemoveFromPlaylist,
                        libraryActions = libraryActions,
                        providerIconFetcher = providerIconFetcher,
                        fetchColors = fetchColors,
                        onBack = onBack,
                        viewModeProvider = viewModeProvider,
                        onToggleViewMode = onToggleViewMode,
                        onPlayableItemsSortChanged = onPlayableItemsSortChanged,
                        onPlayableItemsQueryChanged = onPlayableItemsQueryChanged,
                        onEpisodesPlayedFilterToggled = onEpisodesPlayedFilterToggled,
                        contentPadding = contentPadding,
                        onTabSelected = onTabSelected,
                        onLoadSimilarArtists = onLoadSimilarArtists,
                        onRefreshPlaylist = onRefreshPlaylist,
                        refreshAction = refreshAction,
                        onRefreshItem = onRefreshItem,
                        onExportPlaylist = onExportPlaylist,
                        providerDetails = providerDetails,
                        onEditingRowsChanged = onEditingRowsChanged,
                        chapterPlayback = chapterPlayback,
                    )
                }
            }

            is DataState.NoData -> CenteredText(stringResource(Res.string.item_no_data))
        }
    }
}

/** Tab label. Chapters have a dedicated string; every other tab borrows its media-type label. */
private fun ItemDetailsTab.stringResource(chapterFilters: List<ChapterFilter>): StringResource? = when (this) {
    ItemDetailsTab.CHAPTERS -> when {
        chapterFilters.size > 1 -> Res.string.chapters_and_bookmarks
        chapterFilters.singleOrNull() == ChapterFilter.BOOKMARKS -> Res.string.bookmarks
        else -> Res.string.media_type_chapters
    }
    ItemDetailsTab.PODCAST_EPISODES -> Res.string.media_type_episodes
    ItemDetailsTab.OTHER_EPISODES -> Res.string.item_tab_other_episodes
    ItemDetailsTab.COLLECTION_ITEMS -> Res.string.media_type_audiobooks
    ItemDetailsTab.TRACK_VERSIONS,
    ItemDetailsTab.RADIO_VERSIONS,
    -> Res.string.item_tab_versions
    ItemDetailsTab.SIMILAR_TRACKS -> Res.string.item_tab_similar_tracks
    else -> viewMediaType?.stringResource()
}

@Composable
private fun ItemContent(
    item: AppMediaItem,
    state: ItemDetailsViewModel.State,
    onNavigateClick: (AppMediaItem) -> Unit,
    onNavigateToList: (String, ItemList) -> Unit,
    onPlayItemClick: (PlayMode) -> Unit,
    onPlayChildClick: PlayHandler<AppMediaItem>,
    onPlayItems: (List<AppMediaItem>, PlayMode) -> Unit,
    onChapterClick: (Chapter) -> Unit,
    bookmarkActions: BookmarkListActions,
    playlistActions: PlaylistActions,
    progressActions: ProgressActions?,
    onRemoveFromPlaylist: (String, List<PlayableItem>) -> Unit,
    libraryActions: LibraryActions,
    providerIconFetcher: ProviderIconFetcher,
    fetchColors: ExtractedColorsSource?,
    onBack: () -> Unit,
    viewModeProvider: @Composable (MediaType) -> ViewMode,
    onToggleViewMode: (MediaType) -> Unit,
    onPlayableItemsSortChanged: (SubItemContext, SortOption) -> Unit,
    onPlayableItemsQueryChanged: (String?) -> Unit,
    onEpisodesPlayedFilterToggled: () -> Unit,
    contentPadding: PaddingValues,
    onTabSelected: (ItemDetailsTab) -> Unit,
    onLoadSimilarArtists: () -> Unit,
    onRefreshPlaylist: () -> Unit,
    refreshAction: RefreshItemAction?,
    onRefreshItem: () -> Unit,
    onExportPlaylist: (chooserTitle: String) -> Unit,
    providerDetails: (String) -> ProviderDetails?,
    onEditingRowsChanged: (Boolean) -> Unit,
    chapterPlayback: ChapterPlayback,
) {
    // Tabs, the loading gate, and the selected tab are all derived in ItemDetailsViewModel.State.
    val tabs = state.tabs

    // Similar-artists sheet visibility. Saveable so it survives rotation; the load is driven by the
    // effect below rather than the click, so after process death the reopened sheet re-fetches
    // (VM state reset to NoData) instead of showing a blank list.
    var showSimilarArtists by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(showSimilarArtists) {
        if (showSimilarArtists) onLoadSimilarArtists()
    }
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showDescription by rememberSaveable { mutableStateOf(false) }
    val description = remember(item) { item.itemDescription() }
    val itemSelection = LocalItemSelection.current
    // A playlist can change on the server while the user selects items by position.
    LaunchedEffect(itemSelection, state.listedPlayableItems) {
        if (item is Playlist) {
            state.listedPlayableItems?.let { itemSelection?.retainListed(it.filterIsInstance<AppMediaItem>()) }
        }
    }

    // The screen holds the rows of an artist page, because their edit mode replaces the top bar.
    val artistDetailsViewModel = (item as? Artist)?.let { koinViewModel<ArtistDetailsViewModel> { parametersOf(it) } }
    val editingRows = artistDetailsViewModel?.editedRows?.collectAsStateWithLifecycle()?.value != null
    BackHandler(enabled = editingRows) { artistDetailsViewModel?.cancelEditing() }
    DisposableEffect(editingRows) {
        onEditingRowsChanged(editingRows)
        onDispose { onEditingRowsChanged(false) }
    }

    // Artwork-driven header colors. Library items carry no server palette, so colors are
    // extracted locally from the thumbnail (cached by DominantColorViewModel) — same path
    // as the player. The fetcher is Koin-backed, so fall back to a no-op when one isn't
    // supplied and there's no Koin graph (under @Preview or in tests).
    val resolvedColorsSource: ExtractedColorsSource = fetchColors
        ?: if (LocalInspectionMode.current) {
            object : ExtractedColorsSource {
                override fun peek(imageUrl: String): ExtractedColors? = null
                override suspend fun fetch(imageUrl: String): ExtractedColors? = null
            }
        } else {
            rememberExtractedColorsSource()
        }
    val colors by rememberAnimatedPlayerColors(
        imageUrl = item.image(ImageType.THUMB)?.url,
        fallback = MaterialTheme.colorScheme.primaryContainer,
        source = resolvedColorsSource,
        enabled = rememberDynamicColorsEnabled(),
    )

    // Android TV: land D-pad focus on the page's primary action once the item finishes loading,
    // instead of leaving it on the left nav rail (two presses of detour before "Play now"). This
    // hardware can drop the first requestFocus, so retry until the button actually holds focus.
    // While the Android view is in touch mode (a cold start or a mouse/touch click) requestFocus
    // is a no-op too, so the loop first asks the input mode manager to leave touch mode — the
    // same pattern the nav-rail landing in MainNavRoot uses.
    //
    // The hero lives in the LazyGrid, and the grid is replaced wholesale when the tab-loading
    // gate opens (selectedTab null → loaded): that recreation drops the focused play button back
    // to the nav rail, so the landing re-runs once more when the gate opens.
    val inputModeManager = LocalInputModeManager.current
    val playButtonFocusRequester = remember { FocusRequester() }
    val playButtonFocused = remember { mutableStateOf(false) }

    val isTv = isTelevisionDevice()

    suspend fun landPlayButtonFocus() {
        if (!isTv || !item.isPlayable) return
        var attempt = 0
        while (attempt++ < DETAIL_FOCUS_RETRIES && !playButtonFocused.value) {
            inputModeManager.requestInputMode(InputMode.Keyboard)
            playButtonFocusRequester.requestFocus()
            delay(DETAIL_FOCUS_RETRY_DELAY)
        }
    }

    // Initial landing while the tab-loading gate is closed (hero shown in the loading grid).
    LaunchedEffect(Unit) {
        landPlayButtonFocus()
    }

    // The tab-loading gate (selectedTab null → loaded) replaces the whole LazyGrid, which drops
    // the focused play button back to the nav rail. Re-land exactly once when the gate opens.
    // Keying on the gate value re-runs this on every recomposition where it changes; tab
    // switches after that keep the same grid, so the guard keeps them from stealing focus.
    var gateOpened by remember { mutableStateOf(false) }
    LaunchedEffect(state.selectedTab) {
        if (!gateOpened && state.selectedTab != null) {
            gateOpened = true
            landPlayButtonFocus()
        }
    }

    val heroSlot: @Composable () -> Unit = {
        AnimatedVisibility(
            visible = state.playableItemsQuery == null,
            enter = expandVertically(),
            exit = shrinkVertically(),
        ) {
            ItemHeader(
                item = item,
                colors = colors,
                providerIconFetcher = providerIconFetcher,
                onPlayClick = onPlayItemClick,
                navigateToItem = onNavigateClick,
                playButtonFocusRequester = playButtonFocusRequester,
                playButtonFocused = playButtonFocused,
                genres = state.genres,
                playableSummary = state.playableSummary,
                ownerLine = state.playlistOwnerLine,
                providerDetails = providerDetails,
                series = state.series,
                description = description,
                onOpenDescription = { showDescription = true },
            )
        }
    }

    // A playlist selection is keyed by position, which is what the server removes by.
    val editablePlaylistId = (item as? Playlist)?.takeIf { it.isEditable }?.itemId
    val removeSelectedItems: (List<AppMediaItem>) -> Unit = { items ->
        editablePlaylistId?.let { id ->
            onRemoveFromPlaylist(id, items.filterIsInstance<PlayableItem>())
        }
    }

    TopBarLayout(
        topAppBarState = rememberSelectionTopAppBarState(itemSelection),
        topBar = {
            itemSelection?.takeIf { it.isActive }?.let {
                SelectionBar(
                    selection = it,
                    onPlay = onPlayItems,
                    playlistActions = playlistActions,
                    onRemoveFromPlaylist = removeSelectedItems.takeIf { editablePlaylistId != null },
                )
            } ?: artistDetailsViewModel?.takeIf { editingRows }?.let { viewModel ->
                ArtistRowsEditBar(
                    onCancel = viewModel::cancelEditing,
                    onReset = viewModel::resetRows,
                    onDone = viewModel::saveEditing,
                )
            } ?: ItemTopBar(
                item = item,
                colors = colors,
                onBack = onBack,
                libraryActions = libraryActions,
                playlistActions = playlistActions.takeIf { item.supportsAddToPlaylist },
                navigateToItem = onNavigateClick,
                onSimilarArtistsClick = { showSimilarArtists = true },
                onEditRowsClick = artistDetailsViewModel?.let { it::startEditing },
                onLyricsClick = state.lyrics?.let { { showLyrics = true } },
                // force_refresh is a playlist-tracks-only server argument, so no other
                // media type gets the action.
                onRefresh = onRefreshPlaylist.takeIf { item is Playlist },
                refreshAction = refreshAction,
                refreshingItem = state.refreshingItem,
                onRefreshItem = onRefreshItem,
                // The server exports a library playlist only.
                onExportPlaylist = onExportPlaylist.takeIf { item is Playlist && item.isLibraryItem },
                query = state.playableItemsQuery,
                onQueryChanged = onPlayableItemsQueryChanged.takeIf {
                    item is Album || item is Playlist || item is Podcast
                },
            )
        },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // selectedTab is null exactly while sub-lists load (for an item that has tabs), so it
            // doubles as the loading gate: show the hero + a single spinner, tabs hidden.
            val currentTab = state.selectedTab

            val gridState = rememberLazyGridState()
            if (item is Artist && artistDetailsViewModel != null) {
                ArtistContent(
                    artist = item,
                    artistDetailsViewModel = artistDetailsViewModel,
                    onNavigateClick = onNavigateClick,
                    onNavigateToList = onNavigateToList,
                    onPlayChildClick = onPlayChildClick,
                    playlistActions = playlistActions,
                    libraryActions = libraryActions,
                    providerIconFetcher = providerIconFetcher,
                    contentPadding = contentPadding,
                    heroSlot = heroSlot,
                    providerDetails = providerDetails,
                    controlTint = colors.controlTint,
                )
            } else if (tabs.isEmpty()) {
                heroSlot()
            } else {
                if (currentTab == null) {
                    Box(modifier = Modifier.weight(1f)) {
                        DetailGrid(
                            contentPadding = contentPadding,
                            heroSlot = heroSlot,
                            tabsSlot = null,
                            gridState = gridState,
                        ) {
                            fullSpanItem(DETAIL_LOADING_KEY) { InlineProgress() }
                        }
                    }
                } else {
                    val safeIndex = tabs.indexOf(currentTab).coerceAtLeast(0)
                    val tabsSlot: @Composable () -> Unit = {
                        TabsBar(
                            tabs = tabs,
                            chapterFilters = state.chapterFilters,
                            selectedIndex = safeIndex,
                            controlTint = colors.controlTint,
                            onTabSelected = { onTabSelected(tabs[it]) },
                            albumsSortOption = state.albumsSortOption,
                            playableItemsSortOption = state.playableItemsSortOption,
                            playableItemsSortOffers = state.playableItemsSortOffers,
                            onPlayableItemsSortChanged = onPlayableItemsSortChanged,
                            episodesPlayedFilter = state.episodesPlayedFilter,
                            onEpisodesPlayedFilterToggled = onEpisodesPlayedFilterToggled,
                            viewModeProvider = viewModeProvider,
                            onToggleViewMode = onToggleViewMode,
                        )
                    }
                    val tabContext = currentTab.sortContext?.toClickContext()
                    Box(modifier = Modifier.weight(1f)) {
                        CompositionLocalProvider(LocalClickContext provides tabContext) {
                            TabContent(
                                tab = currentTab,
                                item = item,
                                state = state,
                                viewModeProvider = viewModeProvider,
                                onNavigateClick = onNavigateClick,
                                onPlayChildClick = onPlayChildClick,
                                onChapterClick = onChapterClick,
                                bookmarkActions = bookmarkActions,
                                playlistActions = playlistActions,
                                progressActions = progressActions,
                                onRemoveFromPlaylist = onRemoveFromPlaylist,
                                libraryActions = libraryActions,
                                providerIconFetcher = providerIconFetcher,
                                contentPadding = contentPadding,
                                heroSlot = heroSlot,
                                tabsSlot = tabsSlot,
                                gridState = gridState,
                                controlTint = colors.controlTint,
                                chapterPlayback = chapterPlayback,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSimilarArtists) {
        SimilarArtistsSheet(
            state = state.similarArtistsState,
            viewMode = viewModeProvider(MediaType.ARTIST),
            onNavigateClick = onNavigateClick,
            onPlayClick = onPlayChildClick,
            playlistActions = playlistActions,
            libraryActions = libraryActions,
            onDismiss = { showSimilarArtists = false },
        )
    }

    state.lyrics?.takeIf { showLyrics }?.let { lyrics ->
        LyricsSheet(
            lyrics = lyrics,
            livePositionFlow = null,
            onDismiss = { showLyrics = false },
            kind = if (item is PodcastEpisode) LyricsSheetKind.TRANSCRIPT else LyricsSheetKind.LYRICS,
        )
    }

    description?.takeIf { showDescription }?.let {
        ItemDescriptionSheet(description = it, onDismiss = { showDescription = false })
    }
}

@Composable
private fun TabsBar(
    tabs: List<ItemDetailsTab>,
    chapterFilters: List<ChapterFilter>,
    selectedIndex: Int,
    controlTint: Color,
    onTabSelected: (Int) -> Unit,
    albumsSortOption: SortOption?,
    playableItemsSortOption: SortOption?,
    playableItemsSortOffers: List<SortOffer>?,
    onPlayableItemsSortChanged: (SubItemContext, SortOption) -> Unit,
    episodesPlayedFilter: PlayedFilter,
    onEpisodesPlayedFilterToggled: () -> Unit,
    viewModeProvider: @Composable (MediaType) -> ViewMode,
    onToggleViewMode: (MediaType) -> Unit,
) {
    val currentTab = tabs[selectedIndex]
    val sortCtx = currentTab.sortContext
    val currentSort: SortOption? = when (sortCtx) {
        SubItemContext.ARTIST_ALBUMS -> albumsSortOption
        SubItemContext.ARTIST_TRACKS,
        SubItemContext.ALBUM_TRACKS,
        SubItemContext.PLAYLIST_ITEMS,
        SubItemContext.RADIO_TRACKS,
        SubItemContext.PODCAST_EPISODES,
        SubItemContext.COLLECTION_ITEMS,
        SubItemContext.ARTIST_TOP_TRACKS,
        SubItemContext.ARTIST_ALL_ALBUMS,
        SubItemContext.ARTIST_LIBRARY_ALBUMS,
        SubItemContext.ARTIST_APPEARS_ON,
        SubItemContext.ARTIST_DISCOGRAPHY,
        SubItemContext.ARTIST_AUDIOBOOKS,
            -> playableItemsSortOption

        null -> null
    }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PrimaryScrollableTabRow(
                selectedTabIndex = selectedIndex,
                containerColor = Color.Transparent,
                contentColor = controlTint,
                edgePadding = 0.dp,
                // Underline under the active tab only, tinted to the control accent (the default
                // PrimaryIndicator is colorScheme.primary). No full-width bottom divider.
                indicator = {
                    TabRowDefaults.PrimaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(selectedIndex),
                        color = controlTint,
                    )
                },
                divider = {},
                modifier = Modifier.weight(1f),
            ) {
                tabs.forEachIndexed { i, tab ->
                    val selected = i == selectedIndex
                    Tab(
                        selected = selected,
                        onClick = { onTabSelected(i) },
                        text = {
                            Text(
                                text = tab.stringResource(chapterFilters)?.let { stringResource(it) }.orEmpty(),
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = controlTint,
                            )
                        },
                    )
                }
            }

            if (sortCtx == SubItemContext.PODCAST_EPISODES) {
                PlayedFilterToggle(
                    filter = episodesPlayedFilter,
                    onToggle = onEpisodesPlayedFilterToggled,
                )
            }

            if (sortCtx != null && currentSort != null) {
                val onSortChanged = { opt: SortOption -> onPlayableItemsSortChanged(sortCtx, opt) }
                // Only an album or a playlist page gets server offers, and its tracks are its only tab.
                if (playableItemsSortOffers != null) {
                    ItemSortChip(currentSort, playableItemsSortOffers, onSortChanged)
                } else {
                    ItemSortChip(currentSort, sortCtx, onSortChanged)
                }
            }

            currentTab.viewMediaType?.let { viewMediaType ->
                ViewModeToggle(
                    viewMode = viewModeProvider(viewMediaType),
                    onToggleViewMode = { onToggleViewMode(viewMediaType) },
                )
            }
        }
    }
}

@Composable
private fun TabContent(
    tab: ItemDetailsTab,
    item: AppMediaItem,
    state: ItemDetailsViewModel.State,
    viewModeProvider: @Composable (MediaType) -> ViewMode,
    onNavigateClick: (AppMediaItem) -> Unit,
    onPlayChildClick: PlayHandler<AppMediaItem>,
    onChapterClick: (Chapter) -> Unit,
    bookmarkActions: BookmarkListActions,
    playlistActions: PlaylistActions,
    progressActions: ProgressActions?,
    onRemoveFromPlaylist: (String, List<PlayableItem>) -> Unit,
    libraryActions: LibraryActions,
    providerIconFetcher: ProviderIconFetcher,
    contentPadding: PaddingValues,
    heroSlot: @Composable () -> Unit,
    tabsSlot: @Composable () -> Unit,
    gridState: LazyGridState,
    controlTint: Color,
    chapterPlayback: ChapterPlayback,
) {
    when (tab) {
        ItemDetailsTab.GENRE_ALBUMS,
        ItemDetailsTab.TRACK_ALBUMS,
            -> AlbumsTabContent(
            albumsState = state.albumsState,
            parentItem = item,
            viewModeProvider = viewModeProvider,
            onNavigateClick = onNavigateClick,
            onPlayChildClick = onPlayChildClick,
            playlistActions = playlistActions,
            libraryActions = libraryActions,
            providerIconFetcher = providerIconFetcher,
            contentPadding = contentPadding,
            heroSlot = heroSlot,
            tabsSlot = tabsSlot,
            gridState = gridState,
        )

        ItemDetailsTab.ALBUM_TRACKS,
        ItemDetailsTab.PLAYLIST_ITEMS,
        ItemDetailsTab.RADIO_TRACKS,
        ItemDetailsTab.PODCAST_EPISODES,
        ItemDetailsTab.OTHER_EPISODES,
        ItemDetailsTab.COLLECTION_ITEMS,
            -> PlayablesTabContent(
            playableItemsState = state.playableItemsState,
            parentItem = item,
            playableItemsSortOption = state.playableItemsSortOption,
            playableItemsQuery = state.playableItemsQuery,
            viewModeProvider = viewModeProvider,
            onNavigateClick = onNavigateClick,
            onPlayChildClick = onPlayChildClick,
            playlistActions = playlistActions,
            progressActions = progressActions,
            onRemoveFromPlaylist = onRemoveFromPlaylist,
            libraryActions = libraryActions,
            providerIconFetcher = providerIconFetcher,
            contentPadding = contentPadding,
            heroSlot = heroSlot,
            tabsSlot = tabsSlot,
            gridState = gridState,
            controlTint = controlTint,
        )

        ItemDetailsTab.TRACK_VERSIONS,
        ItemDetailsTab.SIMILAR_TRACKS,
        ItemDetailsTab.RADIO_VERSIONS,
            -> PlayablesTabContent(
            playableItemsState = when (tab) {
                ItemDetailsTab.TRACK_VERSIONS -> state.trackVersionsState
                ItemDetailsTab.SIMILAR_TRACKS -> state.similarTracksState
                ItemDetailsTab.RADIO_VERSIONS -> state.radioVersionsState
            },
            parentItem = item,
            playableItemsSortOption = null,
            playableItemsQuery = null,
            viewModeProvider = viewModeProvider,
            onNavigateClick = onNavigateClick,
            onPlayChildClick = onPlayChildClick,
            playlistActions = playlistActions,
            progressActions = progressActions,
            onRemoveFromPlaylist = onRemoveFromPlaylist,
            libraryActions = libraryActions,
            providerIconFetcher = providerIconFetcher,
            contentPadding = contentPadding,
            heroSlot = heroSlot,
            tabsSlot = tabsSlot,
            gridState = gridState,
            controlTint = controlTint,
        )

        ItemDetailsTab.GENRE_ARTISTS -> ArtistsTabContent(
            artistsState = state.artistsState,
            viewModeProvider = viewModeProvider,
            onNavigateClick = onNavigateClick,
            onPlayChildClick = onPlayChildClick,
            libraryActions = libraryActions,
            providerIconFetcher = providerIconFetcher,
            contentPadding = contentPadding,
            heroSlot = heroSlot,
            tabsSlot = tabsSlot,
            gridState = gridState,
        )

        ItemDetailsTab.GENRE_TRACKS,
        ItemDetailsTab.GENRE_PLAYLISTS,
        ItemDetailsTab.GENRE_RADIOS,
        ItemDetailsTab.GENRE_PODCASTS,
        ItemDetailsTab.GENRE_AUDIOBOOKS,
            -> GenreItemsTabContent(
            itemsState = state.genreItems(tab),
            viewMode = tab.viewMediaType?.let { viewModeProvider(it) } ?: ViewMode.LIST,
            onNavigateClick = onNavigateClick,
            onPlayChildClick = onPlayChildClick,
            playlistActions = playlistActions,
            progressActions = progressActions,
            libraryActions = libraryActions,
            providerIconFetcher = providerIconFetcher,
            contentPadding = contentPadding,
            heroSlot = heroSlot,
            tabsSlot = tabsSlot,
            gridState = gridState,
        )

        ItemDetailsTab.CHAPTERS -> ChaptersTabContent(
            item = item,
            chapters = (item as? PlayableItem)?.navigationChapters().orEmpty(),
            rows = state.chapterRows,
            chapterFilters = state.chapterFilters,
            chapterFilter = state.chapterFilter,
            chapterPlayback = chapterPlayback,
            onChapterClick = onChapterClick,
            bookmarkActions = bookmarkActions,
            contentPadding = contentPadding,
            heroSlot = heroSlot,
            tabsSlot = tabsSlot,
            gridState = gridState,
            controlTint = controlTint,
        )
    }
}

/**
 * Emits the shared full-span header rows: the hero (bled out of the grid's [gridPadding] so its
 * gradient reaches the real edges) and — unless [tabsSlot] is null (loading state) — the tabs bar.
 * [gridPadding] must be the same value passed to the grid's `contentPadding`, so the bleed exactly
 * cancels the inset.
 */
private fun LazyGridScope.detailHeaderItems(
    gridPadding: PaddingValues,
    heroSlot: @Composable () -> Unit,
    tabsSlot: (@Composable () -> Unit)?,
) {
    fullSpanItem(DETAIL_HERO_KEY) {
        Box(modifier = Modifier.fullBleed(gridPadding)) { heroSlot() }
    }
    tabsSlot?.let { slot ->
        fullSpanItem(DETAIL_TABS_KEY) { slot() }
    }
}

/**
 * The grid scaffold shared by every tab and by the loading state: identical columns/padding/spacing
 * and the [heroSlot] + optional [tabsSlot] header, then [body]. Centralizing it keeps the hero's
 * geometry identical across loading → loaded, so nothing shifts when the tabs appear.
 */
@Composable
private fun DetailGrid(
    contentPadding: PaddingValues,
    heroSlot: @Composable () -> Unit,
    tabsSlot: (@Composable () -> Unit)?,
    gridState: LazyGridState,
    body: LazyGridScope.() -> Unit,
) {
    val gridPadding = contentPadding + PaddingValues(4.dp)
    NoOverscroll {
        LazyVerticalGrid(
            state = gridState,
            modifier = Modifier.fillMaxSize().testTag(ItemDetailsScreenSemantics.LIST_TAG),
            columns = GridCells.Adaptive(minSize = gridItemMinSize()),
            contentPadding = gridPadding,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            detailHeaderItems(gridPadding, heroSlot, tabsSlot)
            body()
        }
    }
}

private fun LazyGridScope.fullSpanItem(
    key: String,
    content: @Composable () -> Unit,
) = item(
    key = key,
    span = { GridItemSpan(maxLineSpan) },
) { content() }

/**
 * Resolves a list tab's [state] to grid rows: Error → error message, empty (or NoData) → empty
 * message, otherwise delegates to [items]. Loading isn't handled here — it's gated out before the
 * tab is ever shown.
 */
private inline fun <T> LazyGridScope.tabListBody(
    state: DataState<List<T>>,
    emptyText: StringResource = Res.string.library_empty,
    crossinline items: LazyGridScope.(List<T>) -> Unit,
) {
    if (state is DataState.Error) {
        fullSpanItem(DETAIL_ERROR_KEY) {
            CenteredText(
                text = stringResource(Res.string.library_error),
                color = MaterialTheme.colorScheme.error,
            )
        }
        return
    }
    val data = state.tabRows()
    if (data.isEmpty()) {
        fullSpanItem(DETAIL_EMPTY_KEY) { CenteredText(stringResource(emptyText)) }
    } else {
        items(data)
    }
}

/** The rows that [tabListBody] passes to its content: empty for every state without data. */
private fun <T> DataState<List<T>>.tabRows(): List<T> = when (this) {
    is DataState.Data -> data
    is DataState.Stale -> data
    else -> emptyList()
}

@Composable
private fun AlbumsTabContent(
    albumsState: DataState<List<Album>>,
    parentItem: AppMediaItem,
    viewModeProvider: @Composable (MediaType) -> ViewMode,
    onNavigateClick: (AppMediaItem) -> Unit,
    onPlayChildClick: PlayHandler<AppMediaItem>,
    playlistActions: PlaylistActions,
    libraryActions: LibraryActions,
    providerIconFetcher: ProviderIconFetcher,
    contentPadding: PaddingValues,
    heroSlot: @Composable () -> Unit,
    tabsSlot: @Composable () -> Unit,
    gridState: LazyGridState,
) {
    val viewMode = viewModeProvider(MediaType.ALBUM)
    // Built here because the grid content below is not a @Composable scope.
    val albumRows = albumsState.tabRows()
    val albumKeys = remember(albumRows) { albumRows.lazyListOccurrenceKeys() }
    DetailGrid(contentPadding, heroSlot, tabsSlot, gridState) {
        tabListBody(albumsState) { albums ->
            itemsIndexed(
                items = albums,
                key = { index, _ -> albumKeys[index] },
                span = when (viewMode) {
                    ViewMode.LIST -> { _, _ -> GridItemSpan(maxLineSpan) }
                    ViewMode.GRID -> null
                },
            ) { _, album ->
                AlbumWithMenu(
                    item = album,
                    viewMode = viewMode,
                    onNavigateClick = onNavigateClick,
                    navigateToItem = onNavigateClick,
                    containerItem = parentItem,
                    onPlayOption = onPlayChildClick,
                    playlistActions = playlistActions,
                    libraryActions = libraryActions,
                    providerIconFetcher = providerIconFetcher,
                )
            }
        }
    }
}

@Composable
private fun ArtistsTabContent(
    artistsState: DataState<List<Artist>>,
    viewModeProvider: @Composable (MediaType) -> ViewMode,
    onNavigateClick: (AppMediaItem) -> Unit,
    onPlayChildClick: PlayHandler<AppMediaItem>,
    libraryActions: LibraryActions,
    providerIconFetcher: ProviderIconFetcher,
    contentPadding: PaddingValues,
    heroSlot: @Composable () -> Unit,
    tabsSlot: @Composable () -> Unit,
    gridState: LazyGridState,
) {
    val viewMode = viewModeProvider(MediaType.ARTIST)
    val artistRows = artistsState.tabRows()
    val artistKeys = remember(artistRows) { artistRows.lazyListOccurrenceKeys() }
    DetailGrid(contentPadding, heroSlot, tabsSlot, gridState) {
        tabListBody(artistsState) { artists ->
            itemsIndexed(
                items = artists,
                key = { index, _ -> artistKeys[index] },
                span = when (viewMode) {
                    ViewMode.LIST -> { _, _ -> GridItemSpan(maxLineSpan) }
                    ViewMode.GRID -> null
                },
            ) { _, artist ->
                ArtistWithMenu(
                    item = artist,
                    viewMode = viewMode,
                    onNavigateClick = onNavigateClick,
                    onPlayOption = onPlayChildClick,
                    libraryActions = libraryActions,
                    providerIconFetcher = providerIconFetcher,
                )
            }
        }
    }
}

/** A genre row after artists and albums. The rows hold one media type each, in the order of the server. */
@Composable
private fun GenreItemsTabContent(
    itemsState: DataState<List<AppMediaItem>>,
    viewMode: ViewMode,
    onNavigateClick: (AppMediaItem) -> Unit,
    onPlayChildClick: PlayHandler<AppMediaItem>,
    playlistActions: PlaylistActions,
    progressActions: ProgressActions?,
    libraryActions: LibraryActions,
    providerIconFetcher: ProviderIconFetcher,
    contentPadding: PaddingValues,
    heroSlot: @Composable () -> Unit,
    tabsSlot: @Composable () -> Unit,
    gridState: LazyGridState,
) {
    val rows = itemsState.tabRows()
    SelectableItems(rows)
    val keys = remember(rows) { rows.lazyListOccurrenceKeys() }
    DetailGrid(contentPadding, heroSlot, tabsSlot, gridState) {
        tabListBody(itemsState) { items ->
            itemsIndexed(
                items = items,
                key = { index, _ -> keys[index] },
                span = when (viewMode) {
                    ViewMode.LIST -> { _, _ -> GridItemSpan(maxLineSpan) }
                    ViewMode.GRID -> null
                },
            ) { _, item ->
                MediaItemWithMenu(
                    item = item,
                    viewMode = viewMode,
                    onNavigateClick = onNavigateClick,
                    onPlayClick = onPlayChildClick,
                    playlistActions = playlistActions,
                    libraryActions = libraryActions,
                    progressActions = progressActions,
                    providerIconFetcher = providerIconFetcher,
                )
            }
        }
    }
}

@Composable
private fun PlayablesTabContent(
    playableItemsState: DataState<List<PlayableItem>>,
    parentItem: AppMediaItem,
    playableItemsSortOption: SortOption?,
    playableItemsQuery: String?,
    viewModeProvider: @Composable (MediaType) -> ViewMode,
    onNavigateClick: (AppMediaItem) -> Unit,
    onPlayChildClick: PlayHandler<AppMediaItem>,
    playlistActions: PlaylistActions,
    progressActions: ProgressActions?,
    onRemoveFromPlaylist: (String, List<PlayableItem>) -> Unit,
    libraryActions: LibraryActions,
    providerIconFetcher: ProviderIconFetcher,
    contentPadding: PaddingValues,
    heroSlot: @Composable () -> Unit,
    tabsSlot: @Composable () -> Unit,
    gridState: LazyGridState,
    controlTint: Color,
) {
    val viewMode = viewModeProvider(MediaType.TRACK)
    // Shared row body for both the flat and the disc-sectioned layouts.
    val canEditPlaylist = parentItem is Playlist && parentItem.isEditable
    val trackItem: @Composable (track: PlayableItem) -> Unit = { track ->
        // Removal keys on the server position, so filtering or re-sorting the visible
        // list can never target the wrong item.
        val onRemove = track.position
            ?.takeIf { canEditPlaylist }
            ?.let { { onRemoveFromPlaylist(parentItem.itemId, listOf(track)) } }
        when (track) {
            is Track -> TrackWithMenu(
                item = track,
                viewMode = viewMode,
                showTrackNumber = parentItem is Album,
                navigateToItem = onNavigateClick,
                containerItem = parentItem,
                onPlayOption = onPlayChildClick,
                playlistActions = playlistActions,
                onRemoveFromPlaylist = onRemove,
                libraryActions = libraryActions,
                providerIconFetcher = providerIconFetcher,
            )

            is PodcastEpisode -> PodcastEpisodeWithMenu(
                item = track,
                viewMode = viewMode,
                navigateToItem = onNavigateClick,
                containerItem = parentItem,
                onPlayOption = onPlayChildClick,
                playlistActions = playlistActions,
                onRemoveFromPlaylist = onRemove,
                libraryActions = libraryActions,
                progressActions = progressActions,
                providerIconFetcher = providerIconFetcher,
            )

            is RadioStation -> RadioWithMenu(
                item = track,
                viewMode = viewMode,
                navigateToItem = onNavigateClick,
                onPlayOption = onPlayChildClick,
                playlistActions = playlistActions,
                onRemoveFromPlaylist = onRemove,
                libraryActions = libraryActions,
                providerIconFetcher = providerIconFetcher,
            )

            is Audiobook -> AudiobookWithMenu(
                item = track,
                viewMode = viewMode,
                onNavigateClick = onNavigateClick,
                onPlayOption = onPlayChildClick,
                playlistActions = playlistActions,
                onRemoveFromPlaylist = onRemove,
                libraryActions = libraryActions,
                progressActions = progressActions,
                providerIconFetcher = providerIconFetcher,
            )
        }
    }
    val listSpan: (LazyGridItemSpanScope.() -> GridItemSpan)? =
        if (viewMode == ViewMode.LIST) ({ GridItemSpan(maxLineSpan) }) else null
    val emptyText = if (playableItemsQuery.isNullOrBlank()) {
        Res.string.library_empty
    } else {
        Res.string.search_no_results
    }
    val trackRows = playableItemsState.tabRows()
    SelectableItems(trackRows.filterIsInstance<AppMediaItem>())
    val trackKeys = remember(trackRows) { trackRows.playableLazyListOccurrenceKeys() }
    // Section a multi-disc album by disc, but only in its disc order ("Original", or "Track
    // number" on server 2.11) — any other sort intentionally mixes discs, so headers would lie.
    // Requiring every track to carry a disc number avoids a bogus "Disc null" header on partial tags.
    val isDiscOrder = playableItemsSortOption?.field in setOf(SortField.ORIGINAL, SortField.TRACK_NUMBER)
    val sectionByDisc = remember(trackRows, parentItem is Album, isDiscOrder) {
        parentItem is Album && isDiscOrder &&
                trackRows.all { it is Track && it.discNumber != null } &&
                trackRows.mapNotNull { (it as? Track)?.discNumber }.distinct().size > 1
    }
    DetailGrid(contentPadding, heroSlot, tabsSlot, gridState) {
        tabListBody(playableItemsState, emptyText) { tracks ->
            if (sectionByDisc) {
                tracks.forEachIndexed { index, track ->
                    // Gate guarantees a non-null disc.
                    val albumTrack = track as? Track ?: return@forEachIndexed
                    val disc = albumTrack.discNumber ?: return@forEachIndexed
                    val prevDisc = (tracks.getOrNull(index - 1) as? Track)?.discNumber
                    if (index == 0 || disc != prevDisc) {
                        // Keyed by its track: the server owns the order, so a disc can come more than once.
                        fullSpanItem("disc-header-${trackKeys[index]}") {
                            DiscHeader(disc, albumTrack.discSubtitle, controlTint)
                        }
                    }
                    item(key = trackKeys[index], span = listSpan) { trackItem(track) }
                }
            } else {
                itemsIndexed(
                    items = tracks,
                    key = { index, _ -> trackKeys[index] },
                    span = when (viewMode) {
                        ViewMode.LIST -> { _, _ -> GridItemSpan(maxLineSpan) }
                        ViewMode.GRID -> null
                    },
                ) { _, track -> trackItem(track) }
            }
        }
    }
}

@Composable
private fun DiscHeader(disc: Int, subtitle: String?, controlTint: Color) {
    val discLabel = stringResource(Res.string.album_disc_header, disc)
    val label = subtitle?.trim()?.takeIf { it.isNotEmpty() }?.let {
        stringResource(Res.string.album_disc_header_with_subtitle, discLabel, it)
    } ?: discLabel
    Text(
        text = label,
        style = MaterialTheme.typography.titleSmall,
        color = controlTint,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun ArtistContent(
    artist: Artist,
    artistDetailsViewModel: ArtistDetailsViewModel,
    onNavigateClick: (AppMediaItem) -> Unit,
    onNavigateToList: (String, ItemList) -> Unit,
    onPlayChildClick: PlayHandler<AppMediaItem>,
    playlistActions: PlaylistActions,
    libraryActions: LibraryActions,
    providerIconFetcher: ProviderIconFetcher,
    contentPadding: PaddingValues,
    heroSlot: @Composable () -> Unit,
    providerDetails: (String) -> ProviderDetails?,
    controlTint: Color,
) {
    // The rows leave the composition when the list scrolls, so the screen offers the top tracks here.
    val topTracks by artistDetailsViewModel.topTracks.section.collectAsStateWithLifecycle()
    SelectableItems(topTracks.dataOrNull?.items.orEmpty())
    val visibleRows by artistDetailsViewModel.visibleRows.collectAsStateWithLifecycle()
    // In edit mode every row shows, each with its switch.
    val editedRows by artistDetailsViewModel.editedRows.collectAsStateWithLifecycle()
    val rows = editedRows ?: visibleRows.map { it to true }

    val listState = rememberLazyListState()
    val reorderableState = rememberReorderableLazyListState(listState) { from, to ->
        val row = ArtistRow.entries.firstOrNull { it.key == from.key }
        val target = ArtistRow.entries.firstOrNull { it.key == to.key }
        if (row != null && target != null) artistDetailsViewModel.moveRow(row, target)
    }

    NoOverscroll {
        LazyColumn(
            modifier = Modifier.testTag(ItemDetailsScreenSemantics.LIST_TAG),
            state = listState,
            contentPadding = contentPadding,
        ) {
            item { heroSlot() }
            rows.forEach { (row, visible) ->
                item(key = row.key) {
                    val content = artistRowContent(artistDetailsViewModel, row)
                    val sectionData by content.section.collectAsStateWithLifecycle()
                    val types = content.types?.collectAsStateWithLifecycle()?.value
                    val sectionRow: @Composable () -> Unit = {
                        SectionRow(
                            artist = artist,
                            sectionData = sectionData,
                            id = row.key,
                            title = content.title.toDisplayString(),
                            onNavigateClick = onNavigateClick,
                            onNavigateToList = onNavigateToList,
                            onFilterSelected = content.onSourceSelected,
                            onPlayChildClick = onPlayChildClick,
                            playlistActions = playlistActions,
                            libraryActions = libraryActions,
                            providerIconFetcher = providerIconFetcher,
                            providerDetails = providerDetails,
                            viewAllColor = controlTint,
                            // A discography row shows without releases, so its types can change.
                            emptyText = Res.string.discography_types_empty.toDisplayString()
                                .takeIf { row.isDiscography },
                            headerActions = {
                                types?.let {
                                    DiscographyTypePicker(row, it) { type ->
                                        artistDetailsViewModel.toggleDiscographyType(row, type)
                                    }
                                }
                            },
                        )
                    }
                    editedRows?.let {
                        ReorderableItem(reorderableState, key = row.key) {
                            EditableRow(
                                visible = visible,
                                onVisibleChange = { artistDetailsViewModel.setRowVisible(row, it) },
                                switchTag = ArtistRowSemantics.rowSwitchTag(row),
                            ) {
                                // A row that has not loaded, or that shows nothing, shows its title.
                                val shows = sectionData.dataOrNull?.let { it.items.isNotEmpty() || row.isDiscography }
                                if (shows == true) sectionRow() else RowTitle(content.title)
                            }
                        }
                    } ?: sectionRow()
                }
            }
        }
    }
}

/** The row title of an artist row in edit mode, at the height of a row header. */
@Composable
private fun RowTitle(title: StringResource) {
    Text(
        text = stringResource(title),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.heightIn(min = 56.dp).padding(start = 16.dp, top = 16.dp),
    )
}

private fun artistRowContent(viewModel: ArtistDetailsViewModel, row: ArtistRow): ArtistRowContent = when (row) {
    ArtistRow.TOP_TRACKS ->
        ArtistRowContent(Res.string.artist_section_top, viewModel.topTracks.section, viewModel.topTracks::select)

    ArtistRow.ALBUMS ->
        ArtistRowContent(Res.string.artist_section_albums, viewModel.albums.section, viewModel.albums::select)

    ArtistRow.SINGLES_EPS ->
        ArtistRowContent(Res.string.artist_section_singles_eps, viewModel.singles.section, viewModel.singles::select)

    ArtistRow.APPEARS_ON -> ArtistRowContent(Res.string.artist_section_appears_on, viewModel.appearsOn)
    ArtistRow.DISCOGRAPHY -> viewModel.discography.let {
        ArtistRowContent(Res.string.artist_section_discography, it.section, types = it.types)
    }

    ArtistRow.DISCOGRAPHY_SECOND -> viewModel.discographySecond.let {
        ArtistRowContent(Res.string.artist_section_discography, it.section, types = it.types)
    }

    ArtistRow.AUDIOBOOKS -> ArtistRowContent(Res.string.artist_section_in_library, viewModel.library)
    ArtistRow.AUDIOBOOKS_ALL ->
        ArtistRowContent(Res.string.artist_section_all_audiobooks, viewModel.all.section, viewModel.all::select)
}

/**
 * One row of an artist page. A row without [onSourceSelected] has no source picker, and a row
 * without [types] has no release type picker.
 */
private class ArtistRowContent(
    val title: StringResource,
    val section: StateFlow<DataState<Section<AppMediaItem>>>,
    val onSourceSelected: (RowSourceChoice) -> Unit = {},
    val types: StateFlow<List<AlbumType>>? = null,
)

@Composable
private fun <T : AppMediaItem> SectionRow(
    artist: Artist,
    sectionData: DataState<Section<T>>,
    id: String,
    title: DisplayString,
    onNavigateClick: (AppMediaItem) -> Unit,
    onNavigateToList: (String, ItemList) -> Unit,
    onFilterSelected: (RowSourceChoice) -> Unit = {},
    onPlayChildClick: PlayHandler<AppMediaItem>,
    playlistActions: PlaylistActions,
    libraryActions: LibraryActions,
    providerIconFetcher: ProviderIconFetcher,
    providerDetails: (String) -> ProviderDetails?,
    viewAllColor: Color,
    emptyText: DisplayString?,
    headerActions: @Composable () -> Unit,
) {
    // The library albums are one source among the providers. A library listing of another
    // type merges every provider.
    val sourceName: (ItemList) -> DisplayString = { itemList ->
        when {
            itemList is ItemList.ArtistLibrary -> Res.string.artist_source_library.toDisplayString()
            itemList.providerDomain == ServerMediaItem.LIBRARY_PROVIDER -> Res.string.artist_source_all.toDisplayString()
            else -> (providerDetails(itemList.providerDomain)?.name ?: itemList.providerDomain).toDisplayString()
        }
    }
    val choiceName: (RowSourceChoice) -> DisplayString = { choice ->
        when (choice) {
            RowSourceChoice.Automatic -> Res.string.artist_source_automatic.toDisplayString()
            is RowSourceChoice.Fixed -> sourceName(choice.itemList)
        }
    }

    CategoryRow(
        data = sectionData,
        containerItem = artist,
        itemCategoryProvider = { section ->
            ItemCategory(
                id = id,
                title = title,
                items = section.items,
                list = section.itemList,
                emptyText = emptyText,
                filter = if (section.providerFilter != null) {
                    ItemCategory.Filter(
                        label = sourceName(section.providerFilter.current),
                        options = section.providerFilter.options,
                        labelTransform = choiceName,
                        contentDescription = Res.string.cd_provider_filter,
                    )
                } else {
                    null
                },
            )
        },
        onNavigateClick = onNavigateClick,
        onNavigateToList = onNavigateToList,
        onOptionSelected = onFilterSelected,
        onPlayClick = onPlayChildClick,
        playlistActions = playlistActions,
        libraryActions = libraryActions,
        providerIconFetcher = providerIconFetcher,
        viewAllColor = viewAllColor,
        headerActions = headerActions,
    )
}

@Composable
private fun ChaptersTabContent(
    item: AppMediaItem,
    chapters: List<Chapter>,
    rows: List<ChapterListRow>,
    chapterFilters: List<ChapterFilter>,
    chapterFilter: ChapterFilter,
    chapterPlayback: ChapterPlayback,
    onChapterClick: (Chapter) -> Unit,
    bookmarkActions: BookmarkListActions,
    contentPadding: PaddingValues,
    heroSlot: @Composable () -> Unit,
    tabsSlot: @Composable () -> Unit,
    gridState: LazyGridState,
    controlTint: Color,
) {
    var renaming by remember { mutableStateOf<Bookmark?>(null) }
    var deleting by remember { mutableStateOf<Bookmark?>(null) }
    DetailGrid(contentPadding, heroSlot, tabsSlot, gridState) {
        if (chapterFilters.size > 1) {
            fullSpanItem(CHAPTER_FILTERS_KEY) {
                ChapterFilterRow(chapterFilters, chapterFilter, bookmarkActions::onChapterFilterSelected)
            }
        }
        if (rows.isEmpty()) {
            fullSpanItem(DETAIL_EMPTY_KEY) { CenteredText(stringResource(Res.string.library_empty)) }
        } else {
            rows.forEach { row ->
                fullSpanItem(chapterListGridKey(row)) {
                    when (row) {
                        is ChapterListRow.ChapterRow -> ChapterRow(
                            chapter = row.chapter,
                            isCurrent = chapterPlayback.isCurrent(row.chapter),
                            isResumePoint = chapterPlayback.isResume(row.chapter),
                            isPlayed = chapterPlayback.isPlayed(chapters, row.index),
                            onClick = { onChapterClick(row.chapter) },
                            controlTint = controlTint,
                        )

                        is ChapterListRow.BookmarkRow -> BookmarkRow(
                            bookmark = row.bookmark,
                            enabled = item.canPlayBookmark(row.bookmark),
                            tint = controlTint,
                            onClick = { bookmarkActions.onBookmarkClick(row.bookmark) },
                            onRename = { renaming = row.bookmark },
                            onDelete = { deleting = row.bookmark },
                            modifier = Modifier.padding(start = 42.dp, end = 4.dp),
                        )
                    }
                }
            }
        }
    }
    BookmarkEditDialogs(
        renaming = renaming,
        deleting = deleting,
        onRename = bookmarkActions::renameBookmark,
        onDelete = bookmarkActions::deleteBookmark,
        onDismiss = {
            renaming = null
            deleting = null
        },
    )
}

@Composable
private fun ChapterFilterRow(
    filters: List<ChapterFilter>,
    selected: ChapterFilter,
    onSelect: (ChapterFilter) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        filters.forEach { filter ->
            FilterChip(
                selected = filter == selected,
                onClick = { onSelect(filter) },
                label = {
                    Text(
                        stringResource(
                            when (filter) {
                                ChapterFilter.ALL -> Res.string.chapter_filter_all
                                ChapterFilter.CHAPTERS -> Res.string.media_type_chapters
                                ChapterFilter.BOOKMARKS -> Res.string.bookmarks
                            },
                        ),
                    )
                },
            )
        }
    }
}

@Composable
private fun InlineProgress() {
    Box(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun ChapterRow(
    chapter: Chapter,
    isCurrent: Boolean,
    isResumePoint: Boolean,
    isPlayed: Boolean,
    onClick: () -> Unit,
    controlTint: Color,
) {
    val emphasized = isCurrent || isResumePoint
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            modifier = Modifier.padding(end = 8.dp).size(18.dp),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isCurrent -> Icon(
                    imageVector = PlayIcon,
                    contentDescription = stringResource(Res.string.cd_playing, chapter.name),
                    tint = controlTint,
                    modifier = Modifier.size(18.dp),
                )

                isResumePoint -> Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = stringResource(Res.string.cd_in_progress),
                    tint = controlTint,
                    modifier = Modifier.size(18.dp),
                )

                isPlayed -> Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = stringResource(Res.string.cd_fully_played),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Text(
            text = chapter.name,
            style = MaterialTheme.typography.bodyLarge,
            color = when {
                emphasized -> controlTint
                isPlayed -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> Color.Unspecified
            },
            fontWeight = if (emphasized) FontWeight.Bold else null,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val durationMinutes = (chapter.duration / 60).toInt()
        if (durationMinutes > 0) {
            Text(
                text = "${durationMinutes}m",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

object ItemDetailsScreenSemantics {
    const val LIST_TAG = "LazyVerticalGrid"
}

@Preview
@Composable
private fun PreviewLoading() {
    AppTheme(darkTheme = false) {
        Scaffold {
            ItemDetails(
                state = ItemDetailsViewModel.State(
                    DataState.Loading(),
                    DataState.Loading(),
                    DataState.Loading(),
                ),
                geEditablePlaylists = suspend { emptyList() },
            )
        }
    }
}

@Preview
@Composable
private fun PreviewArtist(isRowMode: Boolean = true) {
    val artist = AppMediaItemFixtures.artist("Artist")

    AppTheme(darkTheme = false) {
        Scaffold {
            ItemDetails(
                state = ItemDetailsViewModel.State(
                    DataState.Data(artist),
                    DataState.Data(
                        listOf(
                            AppMediaItemFixtures.album(name = "Album 1", artist = artist),
                            AppMediaItemFixtures.album(name = "Album 2", artist = artist),
                        ),
                    ),
                    DataState.NoData(),
                ),
                viewModeProvider = { if (isRowMode) ViewMode.LIST else ViewMode.GRID },
                geEditablePlaylists = suspend { emptyList() },
            )
        }
    }
}

@Preview
@Composable
private fun PreviewArtistGrid() {
    PreviewArtist(isRowMode = false)
}

// Item loaded, sub-lists still loading: hero visible, tabs hidden, single spinner.
@Preview
@Composable
private fun PreviewArtistTabsLoading() {
    val artist = AppMediaItemFixtures.artist("Artist")
    AppTheme(darkTheme = false) {
        Scaffold {
            ItemDetails(
                state = ItemDetailsViewModel.State(
                    DataState.Data(artist),
                    DataState.Loading(),
                    DataState.Loading(),
                ),
                geEditablePlaylists = suspend { emptyList() },
            )
        }
    }
}

// No albums but has tracks → auto-selects the Tracks tab (Albums tab would show the empty state).
@Preview
@Composable
private fun PreviewArtistTracksOnly() {
    val artist = AppMediaItemFixtures.artist("Artist")
    AppTheme(darkTheme = false) {
        Scaffold {
            ItemDetails(
                state = ItemDetailsViewModel.State(
                    DataState.Data(artist),
                    DataState.Data(emptyList()),
                    DataState.Data(AppMediaItemFixtures.tracks(listOf("Track 1", "Track 2"))),
                ),
                geEditablePlaylists = suspend { emptyList() },
            )
        }
    }
}

@Preview
@Composable
private fun PreviewAlbum(isRowMode: Boolean = true) {
    val artist = AppMediaItemFixtures.artist("Artist")
    val album = AppMediaItemFixtures.album(name = "Title", artist = artist)

    AppTheme(darkTheme = false) {
        ItemDetails(
            state = ItemDetailsViewModel.State(
                DataState.Data(album),
                DataState.NoData(),
                DataState.Data(
                    AppMediaItemFixtures.tracks(
                        listOf("Track 1", "Track 2"),
                        album = album,
                    ),
                ),
            ),
            viewModeProvider = { if (isRowMode) ViewMode.LIST else ViewMode.GRID },
            geEditablePlaylists = suspend { emptyList() },
        )
    }
}

@Preview
@Composable
private fun PreviewAlbumGrid() {
    PreviewAlbum(isRowMode = false)
}

@Preview
@Composable
private fun PreviewPlaylist(isRowMode: Boolean = true) {
    AppTheme(darkTheme = false) {
        ItemDetails(
            state = ItemDetailsViewModel.State(
                DataState.Data(AppMediaItemFixtures.playlist("Title", "blah")),
                DataState.NoData(),
                DataState.Data(AppMediaItemFixtures.tracks(listOf("Track 1", "Track 2"))),
            ),
            viewModeProvider = { if (isRowMode) ViewMode.LIST else ViewMode.GRID },
            geEditablePlaylists = suspend { emptyList() },
        )
    }
}

@Preview
@Composable
private fun PreviewPlaylistGrid() {
    PreviewPlaylist(isRowMode = false)
}

@Preview
@Composable
private fun PreviewPodcast(isRowMode: Boolean = true) {
    val podcast = AppMediaItemFixtures.podcast()
    AppTheme(darkTheme = false) {
        ItemDetails(
            state = ItemDetailsViewModel.State(
                DataState.Data(podcast),
                DataState.NoData(),
                DataState.Data(
                    AppMediaItemFixtures.episodes(
                        listOf("Episode 1", "Episode 2"),
                        podcast = podcast,
                    ),
                ),
            ),
            viewModeProvider = { if (isRowMode) ViewMode.LIST else ViewMode.GRID },
            geEditablePlaylists = suspend { emptyList() },
        )
    }
}

@Preview
@Composable
private fun PreviewPodcastGrid() {
    PreviewPodcast(isRowMode = false)
}

@Preview
@Composable
private fun PreviewAudiobook(isRowMode: Boolean = true) {
    AppTheme(darkTheme = false) {
        ItemDetails(
            state = ItemDetailsViewModel.State(
                DataState.Data(
                    AppMediaItemFixtures.audiobook(
                        name = "Title",
                        chapters = listOf("Chapter 1", "Chapter 2"),
                    ),
                ),
                DataState.NoData(),
                DataState.NoData(),
            ),
            viewModeProvider = { if (isRowMode) ViewMode.LIST else ViewMode.GRID },
            geEditablePlaylists = suspend { emptyList() },
        )
    }
}

@Preview
@Composable
private fun PreviewAudiobookGrid() {
    PreviewAudiobook(isRowMode = false)
}

internal fun chapterGridKey(index: Int): String = DETAIL_CHAPTER_KEY_PREFIX + index

/** A chapter keeps [chapterGridKey]; a bookmark is unique by its copy and its start. */
private fun chapterListGridKey(row: ChapterListRow): String = when (row) {
    is ChapterListRow.ChapterRow -> chapterGridKey(row.index)
    is ChapterListRow.BookmarkRow -> DETAIL_BOOKMARK_KEY_PREFIX + row.bookmark.key
}

private const val DETAIL_HERO_KEY = "detail:hero"
private const val DETAIL_TABS_KEY = "detail:tabs"
private const val DETAIL_ERROR_KEY = "detail:error"
private const val DETAIL_EMPTY_KEY = "detail:empty"
private const val DETAIL_LOADING_KEY = "detail:loading"
private const val DETAIL_CHAPTER_KEY_PREFIX = "detail:chapter:"
private const val DETAIL_BOOKMARK_KEY_PREFIX = "detail:bookmark:"
private const val CHAPTER_FILTERS_KEY = "detail:chapter_filters"
