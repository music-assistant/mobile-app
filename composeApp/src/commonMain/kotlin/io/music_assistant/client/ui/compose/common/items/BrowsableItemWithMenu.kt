package io.music_assistant.client.ui.compose.common.items

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import io.music_assistant.client.data.model.client.items.Album
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Artist
import io.music_assistant.client.data.model.client.items.Audiobook
import io.music_assistant.client.data.model.client.items.Genre
import io.music_assistant.client.data.model.client.items.MediaCollection
import io.music_assistant.client.data.model.client.items.Playlist
import io.music_assistant.client.data.model.client.items.Podcast
import io.music_assistant.client.data.model.client.items.RecommendationFolder
import io.music_assistant.client.settings.ViewMode
import io.music_assistant.client.ui.compose.common.ConfirmationDialog
import io.music_assistant.client.ui.compose.common.LocalDislikeSupported
import io.music_assistant.client.ui.compose.common.LocalGrantedScopes
import io.music_assistant.client.ui.compose.common.LocalPlayMediaSupport
import io.music_assistant.client.ui.compose.common.LocalTapSettings
import io.music_assistant.client.ui.compose.common.RemoveFromLibraryConfirmationDialog
import io.music_assistant.client.ui.compose.common.providers.ProviderIconFetcher
import io.music_assistant.client.ui.compose.common.tvFocusRing
import io.music_assistant.client.ui.utils.MenuItem
import io.music_assistant.client.ui.utils.menuHeightBound
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.action_open
import musicassistantclient.composeapp.generated.resources.action_remove
import musicassistantclient.composeapp.generated.resources.dialog_remove_from_playlist_message
import musicassistantclient.composeapp.generated.resources.dialog_remove_from_playlist_title
import org.jetbrains.compose.resources.stringResource

@Composable
fun AlbumWithMenu(
    item: Album,
    viewMode: ViewMode = ViewMode.GRID,
    onNavigateClick: (Album) -> Unit,
    navigateToItem: (AppMediaItem) -> Unit,
    containerItem: AppMediaItem? = null,
    onPlayOption: PlayHandler<Album>,
    playlistActions: PlaylistActions? = null,
    libraryActions: LibraryActions,
    providerIconFetcher: ProviderIconFetcher?,
    subtitle: AlbumSubtitle = AlbumSubtitle.ARTISTS,
    firstItemFocusRequester: FocusRequester? = null,
) {
    BrowsableItemWithMenu(
        modifier = when (viewMode) {
            ViewMode.GRID -> Modifier
            ViewMode.LIST -> Modifier.fillMaxWidth()
        },
        item = item,
        onNavigateClick = onNavigateClick,
        navigateToItem = navigateToItem,
        containerItem = containerItem,
        onPlayOption = onPlayOption,
        playlistActions = playlistActions,
        libraryActions = libraryActions,
        firstItemFocusRequester = firstItemFocusRequester,
    ) { mod, onClick, onLongClick ->
        when (viewMode) {
            ViewMode.LIST -> AlbumRowItem(
                modifier = mod,
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                providerIconFetcher = providerIconFetcher,
                subtitle = subtitle,
            )
            ViewMode.GRID -> AlbumGridItem(
                modifier = mod,
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                providerIconFetcher = providerIconFetcher,
                subtitle = subtitle,
            )
        }
    }
}

@Composable
fun ArtistWithMenu(
    item: Artist,
    viewMode: ViewMode = ViewMode.GRID,
    onNavigateClick: (Artist) -> Unit,
    onPlayOption: PlayHandler<Artist>,
    libraryActions: LibraryActions,
    providerIconFetcher: ProviderIconFetcher?,
    firstItemFocusRequester: FocusRequester? = null,
) {
    BrowsableItemWithMenu(
        modifier = when (viewMode) {
            ViewMode.GRID -> Modifier
            ViewMode.LIST -> Modifier.fillMaxWidth()
        },
        item = item,
        onNavigateClick = onNavigateClick,
        onPlayOption = onPlayOption,
        libraryActions = libraryActions,
        firstItemFocusRequester = firstItemFocusRequester,
    ) { mod, onClick, onLongClick ->
        when (viewMode) {
            ViewMode.LIST -> ArtistRowItem(
                modifier = mod,
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                providerIconFetcher = providerIconFetcher,
            )
            ViewMode.GRID -> ArtistGridItem(
                modifier = mod,
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                providerIconFetcher = providerIconFetcher,
            )
        }
    }
}

@Composable
fun PlaylistWithMenu(
    item: Playlist,
    viewMode: ViewMode = ViewMode.GRID,
    onNavigateClick: (Playlist) -> Unit,
    onPlayOption: PlayHandler<Playlist>,
    libraryActions: LibraryActions,
    providerIconFetcher: ProviderIconFetcher?,
    firstItemFocusRequester: FocusRequester? = null,
) {
    BrowsableItemWithMenu(
        modifier = when (viewMode) {
            ViewMode.GRID -> Modifier
            ViewMode.LIST -> Modifier.fillMaxWidth()
        },
        item = item,
        onNavigateClick = onNavigateClick,
        onPlayOption = onPlayOption,
        libraryActions = libraryActions,
        firstItemFocusRequester = firstItemFocusRequester,
    ) { mod, onClick, onLongClick ->
        when (viewMode) {
            ViewMode.LIST -> PlaylistRowItem(
                modifier = mod,
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                providerIconFetcher = providerIconFetcher,
            )
            ViewMode.GRID -> PlaylistGridItem(
                modifier = mod,
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                providerIconFetcher = providerIconFetcher,
            )
        }
    }
}

@Composable
fun AudiobookWithMenu(
    item: Audiobook,
    viewMode: ViewMode = ViewMode.GRID,
    onNavigateClick: (Audiobook) -> Unit,
    onPlayOption: PlayHandler<Audiobook>,
    playlistActions: PlaylistActions? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    libraryActions: LibraryActions,
    progressActions: ProgressActions? = null,
    providerIconFetcher: ProviderIconFetcher?,
    firstItemFocusRequester: FocusRequester? = null,
) {
    BrowsableItemWithMenu(
        modifier = when (viewMode) {
            ViewMode.GRID -> Modifier
            ViewMode.LIST -> Modifier.fillMaxWidth()
        },
        item = item,
        onNavigateClick = onNavigateClick,
        onPlayOption = onPlayOption,
        playlistActions = playlistActions,
        onRemoveFromPlaylist = onRemoveFromPlaylist,
        libraryActions = libraryActions,
        progressActions = progressActions,
        firstItemFocusRequester = firstItemFocusRequester,
    ) { mod, onClick, onLongClick ->
        when (viewMode) {
            ViewMode.LIST -> AudiobookRowItem(
                modifier = mod,
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                providerIconFetcher = providerIconFetcher,
            )
            ViewMode.GRID -> AudiobookGridItem(
                modifier = mod,
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                providerIconFetcher = providerIconFetcher,
            )
        }
    }
}

@Composable
fun MediaCollectionWithMenu(
    item: MediaCollection,
    viewMode: ViewMode = ViewMode.GRID,
    onNavigateClick: (MediaCollection) -> Unit,
    onPlayOption: PlayHandler<MediaCollection>,
    libraryActions: LibraryActions,
) {
    BrowsableItemWithMenu(
        modifier = when (viewMode) {
            ViewMode.GRID -> Modifier
            ViewMode.LIST -> Modifier.fillMaxWidth()
        },
        item = item,
        onNavigateClick = onNavigateClick,
        onPlayOption = onPlayOption,
        libraryActions = libraryActions,
    ) { mod, onClick, onLongClick ->
        when (viewMode) {
            ViewMode.LIST -> MediaCollectionRowItem(
                modifier = mod,
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            ViewMode.GRID -> MediaCollectionGridItem(
                modifier = mod,
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
            )
        }
    }
}

@Composable
fun GenreWithMenu(
    item: Genre,
    viewMode: ViewMode = ViewMode.GRID,
    onNavigateClick: (Genre) -> Unit,
    onPlayOption: PlayHandler<Genre>,
    libraryActions: LibraryActions,
    providerIconFetcher: ProviderIconFetcher?,
    firstItemFocusRequester: FocusRequester? = null,
) {
    BrowsableItemWithMenu(
        modifier = when (viewMode) {
            ViewMode.GRID -> Modifier
            ViewMode.LIST -> Modifier.fillMaxWidth()
        },
        item = item,
        onNavigateClick = onNavigateClick,
        onPlayOption = onPlayOption,
        libraryActions = libraryActions,
        firstItemFocusRequester = firstItemFocusRequester,
    ) { mod, onClick, onLongClick ->
        when (viewMode) {
            ViewMode.LIST -> GenreRowItem(
                modifier = mod,
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                providerIconFetcher = providerIconFetcher,
            )
            ViewMode.GRID -> GenreGridItem(
                modifier = mod,
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                providerIconFetcher = providerIconFetcher,
            )
        }
    }
}

@Composable
fun PodcastWithMenu(
    item: Podcast,
    viewMode: ViewMode = ViewMode.GRID,
    onNavigateClick: (Podcast) -> Unit,
    onPlayOption: PlayHandler<Podcast>,
    libraryActions: LibraryActions,
    providerIconFetcher: ProviderIconFetcher?,
    firstItemFocusRequester: FocusRequester? = null,
) {
    BrowsableItemWithMenu(
        modifier = when (viewMode) {
            ViewMode.GRID -> Modifier
            ViewMode.LIST -> Modifier.fillMaxWidth()
        },
        item = item,
        onNavigateClick = onNavigateClick,
        onPlayOption = onPlayOption,
        libraryActions = libraryActions,
        firstItemFocusRequester = firstItemFocusRequester,
    ) { mod, onClick, onLongClick ->
        when (viewMode) {
            ViewMode.LIST -> PodcastRowItem(
                modifier = mod,
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                providerIconFetcher = providerIconFetcher,
            )
            ViewMode.GRID -> PodcastGridItem(
                modifier = mod,
                item = item,
                onClick = onClick,
                onLongClick = onLongClick,
                providerIconFetcher = providerIconFetcher,
            )
        }
    }
}

/**
 * A playable browse folder offers the playback block on long press. Other folders (provider
 * roots, the ".." entry) are navigation only: no menu, and not dimmed.
 */
@Composable
fun FolderWithMenu(
    item: RecommendationFolder,
    viewMode: ViewMode = ViewMode.GRID,
    onNavigateClick: (RecommendationFolder) -> Unit,
    onPlayOption: PlayHandler<RecommendationFolder>,
    libraryActions: LibraryActions,
) {
    when {
        item.isPlayable -> BrowsableItemWithMenu(
            modifier = when (viewMode) {
                ViewMode.GRID -> Modifier
                ViewMode.LIST -> Modifier.fillMaxWidth()
            },
            item = item,
            onNavigateClick = onNavigateClick,
            onPlayOption = onPlayOption,
            libraryActions = libraryActions,
        ) { mod, onClick, onLongClick ->
            FolderCell(
                modifier = mod,
                item = item,
                viewMode = viewMode,
                onClick = onClick,
                onLongClick = onLongClick,
            )
        }

        else -> FolderCell(
            item = item,
            viewMode = viewMode,
            onClick = onNavigateClick,
            onLongClick = {},
        )
    }
}

/**
 * Browsable item with a long-press dropdown menu. A tap opens the item, or plays it when the
 * [LocalTapSettings] say so; the menu then starts with "Open".
 */
@Composable
private fun <T : AppMediaItem> BrowsableItemWithMenu(
    modifier: Modifier = Modifier,
    item: T,
    onNavigateClick: (T) -> Unit,
    navigateToItem: ((AppMediaItem) -> Unit)? = null,
    containerItem: AppMediaItem? = null,
    onPlayOption: PlayHandler<T>,
    playlistActions: PlaylistActions? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    libraryActions: LibraryActions,
    progressActions: ProgressActions? = null,
    // Android TV: attached to the actual focusable leaf built by itemComposable, not the outer
    // wrapper Box above -- that Box isn't focusable itself, so a requester there can't be used to
    // requestFocus() into this item (verified live: it silently does nothing). See CategoryRow.kt.
    firstItemFocusRequester: FocusRequester? = null,
    itemComposable: @Composable (
        modifier: Modifier,
        onClick: (T) -> Unit,
        onLongClick: (T) -> Unit,
    ) -> Unit,
) {
    val clickContext = LocalClickContext.current
    val tapPlayMode = (LocalTapSettings.current.tapActionFor(item, clickContext) as? TapAction.Play)?.mode
    var expandedItemId by remember { mutableStateOf<String?>(null) }
    var showPlaylistDialog by rememberSaveable { mutableStateOf(false) }
    var showRemoveConfirmation by remember { mutableStateOf(false) }
    var showRemovePlaylistConfirmation by remember { mutableStateOf(false) }

    val actions = resolveLongClickActions(
        item = item,
        clickContext = clickContext,
        canEditLibrary = LocalGrantedScopes.current.canEditLibrary,
        dislikeSupported = LocalDislikeSupported.current,
        librarySupported = item !is Genre && item !is RecommendationFolder && item !is MediaCollection,
        canAddToPlaylist = playlistActions != null && item.supportsAddToPlaylist,
        canRemoveFromPlaylist = onRemoveFromPlaylist != null,
        progressSupported = progressActions != null && item is Audiobook,
        playMediaSupport = LocalPlayMediaSupport.current,
    )

    // Built outside the DropdownMenu so the multi-artist chooser dialog survives its dismissal.
    val navOptions = navigateToItem
        ?.let { item.navigationOptions(it, containerItem) }
        ?: emptyList()

    // Android TV: this wrapper Box isn't itself the focusable node -- the real clickable target
    // is built several layers down by itemComposable (a different composable per media type/view
    // mode) -- so tvFocusRing needs trackDescendants to see focus land on any of them.
    Box(modifier = modifier.tvFocusRing(trackDescendants = true)) {
        // Browsable items stay navigable even when non-playable; dim + drop playback actions.
        // An external item mutes its artwork only (MediaArtwork), so its labels stay readable.
        val contentModifier = Modifier.align(Alignment.Center)
            .then(if (item.isPlayable || item.isExternalItem) Modifier else Modifier.alpha(DISABLED_ITEM_ALPHA))
            .then(
                if (firstItemFocusRequester != null) {
                    Modifier.focusRequester(firstItemFocusRequester)
                } else {
                    Modifier
                },
            )
        // A browsable row is never selectable, so it ignores taps and long presses while a
        // selection of the screen is active.
        val selecting = LocalItemSelection.current?.isActive == true
        itemComposable(
            contentModifier,
            { _: T ->
                when {
                    selecting -> Unit
                    tapPlayMode != null -> onPlayOption(item, tapPlayMode)
                    else -> onNavigateClick(item)
                }
            },
        ) { if (!selecting) expandedItemId = item.itemId }

        DropdownMenu(
            modifier = Modifier.menuHeightBound(),
            expanded = expandedItemId == item.itemId,
            onDismissRequest = { expandedItemId = null },
        ) {
            if (tapPlayMode != null) {
                val title = stringResource(Res.string.action_open)
                DropdownMenuItem(
                    text = { Text(title) },
                    onClick = {
                        expandedItemId = null
                        onNavigateClick(item)
                    },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = title) },
                )
                HorizontalDivider()
            }
            ItemActionMenuItems(clickContext, actions) { action ->
                expandedItemId = null
                when (action) {
                    is ItemAction.Play,
                    ItemAction.StartEndlessMix,
                    ItemAction.PlayFromHere,
                    ItemAction.PlayShuffled,
                    -> action.toPlayMode()?.let { onPlayOption(item, it) }
                    ItemAction.AddToLibrary -> libraryActions.onLibraryClick(item)
                    ItemAction.RemoveFromLibrary -> showRemoveConfirmation = true
                    is ItemAction.SetFavorite -> libraryActions.onFavoriteChange(item, action.favorite)
                    ItemAction.AddToPlaylist -> showPlaylistDialog = true
                    ItemAction.MarkPlayed -> progressActions?.onMarkPlayed(item)
                    ItemAction.MarkUnplayed -> progressActions?.onMarkUnplayed(item)
                    ItemAction.RemoveFromPlaylist -> showRemovePlaylistConfirmation = true
                    else -> Unit
                }
            }
            navOptions.forEach { it.MenuItem(onClose = { expandedItemId = null }) }
            ProviderMenuItems(item) { expandedItemId = null }
        }

        if (showPlaylistDialog && playlistActions != null) {
            AddToPlaylistDialog(
                item = item,
                playlistActions = playlistActions,
                onDismiss = { showPlaylistDialog = false },
            )
        }

        if (showRemoveConfirmation) {
            RemoveFromLibraryConfirmationDialog(
                item = item,
                onConfirm = { libraryActions.onLibraryClick(item) },
                onDismiss = { showRemoveConfirmation = false },
            )
        }

        if (showRemovePlaylistConfirmation && onRemoveFromPlaylist != null) {
            ConfirmationDialog(
                title = stringResource(Res.string.dialog_remove_from_playlist_title),
                message = stringResource(Res.string.dialog_remove_from_playlist_message, item.displayName),
                confirmLabel = stringResource(Res.string.action_remove),
                onConfirm = { onRemoveFromPlaylist.invoke() },
                onDismiss = { showRemovePlaylistConfirmation = false },
            )
        }
    }
}
