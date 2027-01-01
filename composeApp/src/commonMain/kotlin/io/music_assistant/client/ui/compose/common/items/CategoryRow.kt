package io.music_assistant.client.ui.compose.common.items

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import io.music_assistant.client.data.model.client.NewPlaylist
import io.music_assistant.client.data.model.client.PlaylistTarget
import io.music_assistant.client.data.model.client.items.Album
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Artist
import io.music_assistant.client.data.model.client.items.Audiobook
import io.music_assistant.client.data.model.client.items.Genre
import io.music_assistant.client.data.model.client.items.MediaCollection
import io.music_assistant.client.data.model.client.items.Playlist
import io.music_assistant.client.data.model.client.items.Podcast
import io.music_assistant.client.data.model.client.items.PodcastEpisode
import io.music_assistant.client.data.model.client.items.RadioStation
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.settings.ViewMode
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.ui.compose.common.providers.ProviderIconFetcher
import io.music_assistant.client.ui.compose.grid.GridItem
import io.music_assistant.client.ui.compose.grid.gridItemMinSize
import io.music_assistant.client.ui.compose.item.ItemList
import io.music_assistant.client.ui.utils.DisplayString
import io.music_assistant.client.ui.utils.menuHeightBound
import io.music_assistant.client.ui.utils.toDisplayString
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.action_view_all
import musicassistantclient.composeapp.generated.resources.cd_view_all
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun <T, U> CategoryRow(
    data: DataState<T>,
    itemCategoryProvider: (T) -> ItemCategory<U>,
    onNavigateClick: (AppMediaItem) -> Unit,
    containerItem: AppMediaItem? = null,
    onNavigateToList: (String, ItemList) -> Unit = { _, _ -> },
    onOptionSelected: (U) -> Unit = {},
    onPlayClick: PlayHandler<AppMediaItem>,
    playlistActions: PlaylistActions,
    libraryActions: LibraryActions,
    progressActions: ProgressActions? = null,
    providerIconFetcher: ProviderIconFetcher,
    bottomFocusRequester: FocusRequester? = null,
    viewAllColor: Color = MaterialTheme.colorScheme.primary,
    headerActions: @Composable () -> Unit = {},
) {
    if (data is DataState.Data) {
        CategoryRow(
            itemCategory = itemCategoryProvider(data.data),
            headerActions = headerActions,
            onNavigateClick = onNavigateClick,
            containerItem = containerItem,
            onNavigateToList = onNavigateToList,
            onOptionSelected = onOptionSelected,
            onPlayClick = onPlayClick,
            playlistActions = playlistActions,
            libraryActions = libraryActions,
            progressActions = progressActions,
            providerIconFetcher = providerIconFetcher,
            bottomFocusRequester = bottomFocusRequester,
            viewAllColor = viewAllColor,
        )
    } else if (data is DataState.Loading) {
        val placeholderColor by rememberInfiniteTransition().animateColor(
            initialValue = Color.Gray.copy(alpha = 0.1f),
            targetValue = Color.Gray.copy(alpha = 0.3f),
            animationSpec = infiniteRepeatable(
                animation = tween(2000),
                repeatMode = RepeatMode.Reverse,
            ),
        )

        RowWithTitle(
            title = {
                PlaceHolderText(Modifier.widthIn(gridItemMinSize()), placeholderColor, LocalTextStyle.current)
            },
            actions = {},
            bottomFocusRequester = bottomFocusRequester,
            row = {
                repeat(PLACEHOLDER_ITEMS) {
                    item {
                        PlaceholderGridItem(placeholderColor)
                    }
                }
            },
        )
    }
}

@Composable
fun <T> CategoryRow(
    itemCategory: ItemCategory<T>,
    onNavigateClick: (AppMediaItem) -> Unit,
    containerItem: AppMediaItem? = null,
    onNavigateToList: (String, ItemList) -> Unit = { _, _ -> },
    onOptionSelected: (T) -> Unit = {},
    onPlayClick: PlayHandler<AppMediaItem>,
    playlistActions: PlaylistActions,
    libraryActions: LibraryActions,
    progressActions: ProgressActions? = null,
    providerIconFetcher: ProviderIconFetcher,
    bottomFocusRequester: FocusRequester? = null,
    viewAllColor: Color = MaterialTheme.colorScheme.primary,
    // Shown before the filter, for a row-specific control.
    headerActions: @Composable () -> Unit = {},
) {
    if (itemCategory.items.isEmpty() && itemCategory.filter == null && itemCategory.emptyText == null) {
        return
    }

    val title = itemCategory.title.string()
    CategoryRow(
        title = title,
        subtitle = itemCategory.subtitle?.string(),
        emptyText = itemCategory.emptyText?.string(),
        actions = {
            headerActions()
            if (itemCategory.filter != null) {
                FilterSelector(
                    label = itemCategory.filter.label.string(),
                    rowTitle = title,
                    onOptionSelected = onOptionSelected,
                    options = itemCategory.filter.options,
                    optionLabels = { itemCategory.filter.labelTransform(it).string() },
                    contentDescriptionResource = itemCategory.filter.contentDescription,
                )
            }

            if (itemCategory.list != null) {
                ViewAllButton(
                    rowTitle = title,
                    onNavigateToList = onNavigateToList,
                    itemList = itemCategory.list,
                    color = viewAllColor,
                )
            }
        },
        onNavigateClick = onNavigateClick,
        containerItem = containerItem,
        onPlayClick = onPlayClick,
        mediaItems = itemCategory.items,
        playlistActions = playlistActions,
        libraryActions = libraryActions,
        progressActions = progressActions,
        providerIconFetcher = providerIconFetcher,
        rowTag = itemCategory.tag,
        bottomFocusRequester = bottomFocusRequester,
    )
}

@Composable
fun CategoryRow(
    title: String,
    subtitle: String? = null,
    // Shown in place of the items when there are none.
    emptyText: String? = null,
    actions: @Composable () -> Unit = {},
    onNavigateClick: (AppMediaItem) -> Unit,
    containerItem: AppMediaItem? = null,
    onPlayClick: PlayHandler<AppMediaItem>,
    mediaItems: List<AppMediaItem>,
    playlistActions: PlaylistActions,
    libraryActions: LibraryActions,
    progressActions: ProgressActions? = null,
    providerIconFetcher: ProviderIconFetcher,
    rowTag: String? = null,
    // Android TV: set by a caller only on its last visible row, to route D-pad DOWN out of this
    // row's LazyRow to a fixed element below the scrolling content (e.g. the persistent
    // mini-player), since that element isn't a normal sibling default focus search can reach.
    bottomFocusRequester: FocusRequester? = null,
    // Android TV: set by a caller that needs to land D-pad focus on this row's first item
    // programmatically (e.g. once async search results appear, when nothing upstream is a
    // reliable relative-focus anchor -- see SearchScreen.kt). Only applied to the first item.
    firstItemFocusRequester: FocusRequester? = null,
) {
    val modifier = if (rowTag != null) {
        Modifier.testTag(rowTag)
    } else {
        Modifier
    }

    // Recommendation rows are server-curated and can repeat canonical item
    // Key by occurrence to avoid Compose's duplicate-key crash
    val itemKeys = remember(mediaItems) { mediaItems.lazyListOccurrenceKeys() }

    // A row of tap-to-play items shows list items, two in each column.
    val stackedPairs = remember(mediaItems) {
        mediaItems.takeIf { items -> items.isNotEmpty() && items.all { it.playsOnTap } }?.chunked(2)
    }

    // Stacked list items keep one title line, so both items of a column have the same height.
    val tile: @Composable (AppMediaItem, ViewMode, FocusRequester?) -> Unit = { item, viewMode, itemFocusRequester ->
        when (item) {
            is Artist -> ArtistWithMenu(
                item = item,
                onNavigateClick = onNavigateClick,
                onPlayOption = onPlayClick,
                libraryActions = libraryActions,
                providerIconFetcher = providerIconFetcher,
                firstItemFocusRequester = itemFocusRequester,
            )

            is Album -> AlbumWithMenu(
                item = item,
                onNavigateClick = onNavigateClick,
                navigateToItem = onNavigateClick,
                containerItem = containerItem,
                onPlayOption = onPlayClick,
                playlistActions = playlistActions,
                libraryActions = libraryActions,
                providerIconFetcher = providerIconFetcher,
                // Inside an artist the artist name repeats on every album, so show the year.
                subtitle = if (containerItem is Artist) AlbumSubtitle.YEAR else AlbumSubtitle.ARTISTS,
                firstItemFocusRequester = itemFocusRequester,
            )

            is Playlist -> PlaylistWithMenu(
                item = item,
                onNavigateClick = onNavigateClick,
                onPlayOption = onPlayClick,
                libraryActions = libraryActions,
                providerIconFetcher = providerIconFetcher,
                firstItemFocusRequester = itemFocusRequester,
            )

            is Podcast -> PodcastWithMenu(
                item = item,
                onNavigateClick = onNavigateClick,
                onPlayOption = onPlayClick,
                libraryActions = libraryActions,
                providerIconFetcher = providerIconFetcher,
                firstItemFocusRequester = itemFocusRequester,
            )

            is Track -> TrackWithMenu(
                item = item,
                viewMode = viewMode,
                navigateToItem = onNavigateClick,
                containerItem = containerItem,
                onPlayOption = onPlayClick,
                playlistActions = playlistActions,
                libraryActions = libraryActions,
                providerIconFetcher = providerIconFetcher,
                firstItemFocusRequester = itemFocusRequester,
            )

            is PodcastEpisode -> PodcastEpisodeWithMenu(
                item = item,
                viewMode = viewMode,
                navigateToItem = onNavigateClick,
                containerItem = containerItem,
                onPlayOption = onPlayClick,
                playlistActions = playlistActions,
                libraryActions = libraryActions,
                progressActions = progressActions,
                providerIconFetcher = providerIconFetcher,
            )

            is Audiobook -> AudiobookWithMenu(
                item = item,
                onNavigateClick = onNavigateClick,
                onPlayOption = onPlayClick,
                playlistActions = playlistActions,
                libraryActions = libraryActions,
                progressActions = progressActions,
                providerIconFetcher = providerIconFetcher,
                firstItemFocusRequester = itemFocusRequester,
            )

            // Audiobookshelf "Continue series" / "Recent series" rows.
            is MediaCollection -> MediaCollectionWithMenu(
                item = item,
                onNavigateClick = onNavigateClick,
                onPlayOption = onPlayClick,
                libraryActions = libraryActions,
            )

            is RadioStation -> RadioWithMenu(
                item = item,
                viewMode = viewMode,
                navigateToItem = onNavigateClick,
                onPlayOption = onPlayClick,
                playlistActions = playlistActions,
                libraryActions = libraryActions,
                providerIconFetcher = providerIconFetcher,
                firstItemFocusRequester = itemFocusRequester,
            )

            is Genre -> GenreWithMenu(
                item = item,
                onNavigateClick = onNavigateClick,
                onPlayOption = onPlayClick,
                libraryActions = libraryActions,
                providerIconFetcher = providerIconFetcher,
                firstItemFocusRequester = itemFocusRequester,
            )

            else -> {}
        }
    }

    BoxWithConstraints {
        // A column is a fraction of the row viewport (the width inside the content padding), with a cap.
        // fillParentMaxWidth ignores the incoming constraints, so the cap needs one explicit width.
        val stackedColumnWidth = min((maxWidth - ROW_PADDING * 2) * STACKED_COLUMN_FRACTION, STACKED_COLUMN_MAX_WIDTH)
        RowWithTitle(
            modifier = modifier,
            title = {
                Column {
                    // A title above a subtitle keeps one line, so the subtitled rows keep one header height.
                    Text(
                        text = title,
                        maxLines = if (subtitle == null) Int.MAX_VALUE else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    subtitle?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            actions = actions,
            // In a stacked row, DOWN from an upper item goes to the item below it.
            bottomFocusRequester = bottomFocusRequester.takeIf { stackedPairs == null },
        ) {
            emptyText?.takeIf { mediaItems.isEmpty() }?.let { text ->
                item(contentType = "Empty") {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            }
            stackedPairs?.let { pairs ->
                itemsIndexed(
                    items = pairs,
                    key = { index, _ -> itemKeys[index * 2] },
                    contentType = { _, _ -> "PlayablePair" },
                ) { index, pair ->
                    // The next column shows at the edge, and a wide window gets several columns.
                    Column(
                        modifier = Modifier.width(stackedColumnWidth),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val cardColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                        pair.forEachIndexed { pairIndex, item ->
                            // The card shape matches the ripple shape of RowItem.
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(cardColor)
                                    .downTo(bottomFocusRequester.takeIf { pairIndex == pair.lastIndex }),
                            ) {
                                tile(
                                    item,
                                    ViewMode.LIST,
                                    if (index == 0 && pairIndex == 0) firstItemFocusRequester else null,
                                )
                            }
                        }
                    }
                }
            } ?: itemsIndexed(
                items = mediaItems,
                key = { index, _ -> itemKeys[index] },
                contentType = { _, item ->
                    when (item) {
                        is Track -> "Track"
                        is Artist -> "Artist"
                        is Album -> "Album"
                        is Playlist -> "Playlist"
                        is Audiobook -> "Audiobook"
                        is MediaCollection -> "Collection"
                        is Podcast -> "Podcast"
                        is PodcastEpisode -> "Episode"
                        is RadioStation -> "RadioStation"
                        is Genre -> "Genre"
                        else -> "Unknown"
                    }
                },
            ) { index, item -> tile(item, ViewMode.GRID, if (index == 0) firstItemFocusRequester else null) }
        }
    }
}

/**
 * Android TV: sends D-pad DOWN to [requester]. The preview phase catches the key for every focused
 * descendant, where a FocusProperties.down on a container covers the container itself only.
 */
private fun Modifier.downTo(requester: FocusRequester?): Modifier = requester?.let {
    onPreviewKeyEvent { event ->
        event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && it.requestFocus()
    }
} ?: this

@Composable
private fun RowWithTitle(
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit,
    actions: @Composable () -> Unit,
    bottomFocusRequester: FocusRequester? = null,
    row: LazyListScope.() -> Unit,
) {
    Column(modifier) {
        Row(
            modifier = Modifier
                // The header grows past 56 dp for a subtitle at a large font scale, instead of a clip.
                .heightIn(min = 56.dp)
                .fillMaxWidth()
                .padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The title yields to the actions, so a long title or subtitle ends in an ellipsis.
            Box(Modifier.weight(1f, fill = false)) {
                ProvideTextStyle(
                    value = MaterialTheme.typography.titleMedium,
                ) {
                    title()
                }
            }

            Row {
                actions()
            }
        }

        val rowListState = rememberLazyListState()
        LazyRow(
            modifier = Modifier.downTo(bottomFocusRequester),
            state = rowListState,
            contentPadding = PaddingValues(horizontal = ROW_PADDING),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            row()
        }
    }
}

data class ItemCategory<T>(
    val id: String,
    val title: DisplayString,
    val items: List<AppMediaItem>,
    // An optional line under the title, from the server (recommendation rows).
    val subtitle: DisplayString? = null,
    val list: ItemList? = null,
    val filter: Filter<T>? = null,
    // Keeps the row on screen without items, with this text in place of them.
    val emptyText: DisplayString? = null,
    val lazyListKey: String = id,
    val tag: String? = null,
) {
    data class Filter<T>(
        val label: DisplayString,
        val options: List<T>,
        val labelTransform: (T) -> DisplayString,
        val contentDescription: StringResource? = null,
    )
}

@Composable
private fun ViewAllButton(
    rowTitle: String,
    onNavigateToList: (String, ItemList) -> Unit,
    itemList: ItemList,
    color: Color,
) {
    val viewAllContentDescription = stringResource(Res.string.cd_view_all, rowTitle)
    TextButton(
        modifier = Modifier.semantics {
            contentDescription = viewAllContentDescription
        },
        onClick = {
            onNavigateToList(rowTitle, itemList)
        },
    ) {
        Text(
            text = stringResource(Res.string.action_view_all),
            color = color,
        )
    }
}

@Composable
private fun <T> FilterSelector(
    label: String,
    rowTitle: String,
    onOptionSelected: (T) -> Unit,
    options: List<T>,
    optionLabels: @Composable (T) -> String,
    contentDescriptionResource: StringResource? = null,
) {
    Box {
        var expanded by remember { mutableStateOf(false) }

        val chipContentDescription = if (contentDescriptionResource != null) {
            stringResource(
                contentDescriptionResource,
                rowTitle,
                label,
            )
        } else {
            null
        }

        FilterChip(
            modifier = Modifier
                .semantics {
                    if (chipContentDescription != null) {
                        contentDescription = chipContentDescription
                    }
                },
            selected = true,
            onClick = { expanded = true },
            label = {
                Text(
                    label,
                    modifier = Modifier.widthIn(max = 96.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        )

        DropdownMenu(
            modifier = Modifier.menuHeightBound(),
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach {
                DropdownMenuItem(
                    text = { Text(optionLabels(it)) },
                    onClick = {
                        expanded = false
                        onOptionSelected(it)
                    },
                )
            }
        }
    }
}

private const val PLACEHOLDER_ITEMS = 10
private const val STACKED_COLUMN_FRACTION = 0.7f
private val STACKED_COLUMN_MAX_WIDTH = 360.dp
private val ROW_PADDING = 16.dp

@Preview
@Composable
fun PreviewCategoryRowEmpty() {
    CategoryRow(
        title = "Category",
        onNavigateClick = {},
        onPlayClick = { _, _ -> },
        mediaItems = emptyList(),
        playlistActions = object : PlaylistActions {
            override suspend fun getEditablePlaylists(): List<Playlist> {
                TODO("Not yet implemented")
            }

            override fun addToPlaylist(itemUris: List<String>, playlist: Playlist) {
                TODO("Not yet implemented")
            }

            override fun getPlaylistTargets(): List<PlaylistTarget> = emptyList()

            override suspend fun createPlaylist(playlist: NewPlaylist): Playlist? {
                TODO("Not yet implemented")
            }
        },
        libraryActions = object : LibraryActions {
            override fun onLibraryClick(item: AppMediaItem) {
                TODO("Not yet implemented")
            }

            override fun onFavoriteChange(item: AppMediaItem, favorite: Boolean?) {
                TODO("Not yet implemented")
            }
        },
        providerIconFetcher = { _, _, _ -> },
    )
}

@Preview
@Composable
fun PreviewCategoryLoading() {
    CategoryRow(
        data = DataState.Loading<List<AppMediaItem>>(),
        itemCategoryProvider = {
            ItemCategory<Nothing>(
                id = "blah",
                title = "blah".toDisplayString(),
                items = it,
            )
        },
        onNavigateClick = {},
        onPlayClick = { _, _ -> },
        playlistActions = object : PlaylistActions {
            override suspend fun getEditablePlaylists(): List<Playlist> {
                TODO("Not yet implemented")
            }

            override fun addToPlaylist(itemUris: List<String>, playlist: Playlist) {
                TODO("Not yet implemented")
            }

            override fun getPlaylistTargets(): List<PlaylistTarget> = emptyList()

            override suspend fun createPlaylist(playlist: NewPlaylist): Playlist? {
                TODO("Not yet implemented")
            }
        },
        libraryActions = object : LibraryActions {
            override fun onLibraryClick(item: AppMediaItem) {
                TODO("Not yet implemented")
            }

            override fun onFavoriteChange(item: AppMediaItem, favorite: Boolean?) {
                TODO("Not yet implemented")
            }
        },
        providerIconFetcher = { _, _, _ -> },
    )
}

@Preview
@Composable
fun PreviewCategoryNoData() {
    CategoryRow(
        data = DataState.NoData<List<AppMediaItem>>(),
        itemCategoryProvider = {
            ItemCategory<Nothing>(
                id = "blah",
                title = "blah".toDisplayString(),
                items = it,
            )
        },
        onNavigateClick = {},
        onPlayClick = { _, _ -> },
        playlistActions = object : PlaylistActions {
            override suspend fun getEditablePlaylists(): List<Playlist> {
                TODO("Not yet implemented")
            }

            override fun addToPlaylist(itemUris: List<String>, playlist: Playlist) {
                TODO("Not yet implemented")
            }

            override fun getPlaylistTargets(): List<PlaylistTarget> = emptyList()

            override suspend fun createPlaylist(playlist: NewPlaylist): Playlist? {
                TODO("Not yet implemented")
            }
        },
        libraryActions = object : LibraryActions {
            override fun onLibraryClick(item: AppMediaItem) {
                TODO("Not yet implemented")
            }

            override fun onFavoriteChange(item: AppMediaItem, favorite: Boolean?) {
                TODO("Not yet implemented")
            }
        },
        providerIconFetcher = { _, _, _ -> },
    )
}

@Composable
fun PlaceholderGridItem(
    color: Color,
) {
    GridItem(
        description = null,
        onClick = {  },
        onLongClick = {  },
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(color)
                .fillMaxWidth()
                .aspectRatio(1f),
        )

        Spacer(Modifier.height(4.dp))

        PlaceHolderText(Modifier.fillMaxWidth(fraction = 0.9f), color, mediaItemTitleStyle())
        PlaceHolderText(Modifier.fillMaxWidth(fraction = 0.5f), color, mediaItemSubtitleStyle())
    }
}

@Composable
private fun PlaceHolderText(modifier: Modifier, color: Color, textStyle: TextStyle) {
    val padding = 2.dp
    val bodyMediumHeight = with(LocalDensity.current) {
        textStyle.lineHeight.toDp() - padding * 2
    }

    Box(
        modifier = modifier
            .padding(padding)
            .clip(RoundedCornerShape(8.dp))
            .background(color)
            .height(bodyMediumHeight),
    )
}
