package io.music_assistant.client.ui.compose.item.artist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.UserPreferences
import io.music_assistant.client.data.model.client.AlbumType
import io.music_assistant.client.data.model.client.ArtistReleases
import io.music_assistant.client.data.model.client.RowsConfig
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Artist
import io.music_assistant.client.data.model.client.items.Audiobook
import io.music_assistant.client.data.model.client.items.FetchArtistItemsUseCase
import io.music_assistant.client.data.model.client.items.FetchArtistItemsUseCase.ArtistItems
import io.music_assistant.client.data.model.client.items.MediaItemDataMediator
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.data.model.client.items.itemList
import io.music_assistant.client.data.model.server.supportsArtistAppearsOnAndDiscography
import io.music_assistant.client.data.repository.MediaItemChange
import io.music_assistant.client.data.repository.MediaItemRepository
import io.music_assistant.client.data.repository.ProviderRepository
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.ui.compose.common.map
import io.music_assistant.client.ui.compose.item.ItemDetailsViewModel.Companion.ARTIST_SECTION_LIMIT
import io.music_assistant.client.ui.compose.item.ItemList
import io.music_assistant.client.ui.compose.item.select
import io.music_assistant.client.ui.compose.item.toRequests
import io.music_assistant.client.utils.mapState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The rows of an artist page. A singer has [albums], [singles], [appearsOn], [discography],
 * [discographySecond] and [topTracks]. An author or a narrator has [library] and [all].
 * [visibleRows] gives the rows the page shows, from the `artist.rows` user preference that the
 * web frontend shares, and only those rows load.
 */
class ArtistDetailsViewModel(
    private val artist: Artist,
    private val mediaItemRepository: MediaItemRepository,
    private val providerRepository: ProviderRepository,
    userPreferences: UserPreferences,
    schemaVersion: () -> Int?,
) : ViewModel() {
    private val fetchArtistItemsUseCase = FetchArtistItemsUseCase(mediaItemRepository)

    // An author or a narrator has audiobooks where a singer has albums, and no top tracks.
    private val audiobookType = artist.artistType?.takeIf { artist.isAudiobookArtist }

    private val availableRows = ArtistRow.available(
        audience = if (audiobookType != null) ArtistRow.Audience.AUDIOBOOK else ArtistRow.Audience.MUSIC,
        isLibraryItem = artist.isLibraryItem,
        libraryListings = supportsArtistAppearsOnAndDiscography(schemaVersion()),
    )

    /** The rows the page shows, in the user's order. */
    val visibleRows: StateFlow<List<ArtistRow>> =
        userPreferences.rowsConfig(RowsConfig.ARTIST_KEY).mapState { visibleArtistRows(availableRows, it) }

    private val discographyTypes = userPreferences.artistDiscographyTypes

    val albums = SourceRow()
    val singles = SourceRow()
    val topTracks = SourceRow { items -> items.filterIsInstance<Track>() }
    val all = SourceRow { items -> items.filterIsInstance<Audiobook>() }

    private val libraryItems = itemList(mediaItemRepository)
    val library = fixedRow(
        libraryItems,
        audiobookType?.let { ItemList.ArtistLibraryAudiobooks(artist.itemId, it) },
    ) { items -> items.filterIsInstance<Audiobook>() }

    private val appearsOnItems = itemList(mediaItemRepository)
    val appearsOn = fixedRow(appearsOnItems, ItemList.ArtistAppearsOn(artist.itemId))

    val discography = DiscographyRow()
    val discographySecond = DiscographyRow()

    // What each loaded row was loaded with: a row loads when it shows the first time, and again
    // when that changes. The artist page reloads every row on an update of the artist.
    private val loaded = mutableMapOf<ArtistRow, Any>()
    private var current = artist

    init {
        viewModelScope.launch {
            visibleRows.combine(discographyTypes) { rows, types -> rows to types }
                .collect { (rows, types) -> load(rows, types) }
        }

        viewModelScope.launch {
            mediaItemRepository.itemChanges.collect {
                when (it) {
                    is MediaItemChange.Updated -> {
                        if (artist.hasAnyMappingFrom(it.item)) {
                            current = it.item as Artist
                            loaded.clear()
                            load(visibleRows.value, discographyTypes.value)
                        }
                    }

                    else -> {}
                }
            }
        }
    }

    private fun load(rows: List<ArtistRow>, types: Map<String, List<String>>) {
        val artist = current
        rows.forEach { row ->
            val key: Any = if (row.isDiscography) row.discographyTypes(types) else Unit
            if (loaded[row] == key) return@forEach
            loaded[row] = key
            when (row) {
                ArtistRow.TOP_TRACKS -> loadTopTracks(artist)
                ArtistRow.ALBUMS, ArtistRow.SINGLES_EPS -> {
                    // One fetch feeds both release rows.
                    loaded[ArtistRow.ALBUMS] = Unit
                    loaded[ArtistRow.SINGLES_EPS] = Unit
                    loadReleases(artist)
                }

                ArtistRow.APPEARS_ON -> viewModelScope.launch {
                    appearsOnItems.set(listOf(Request.Artist.getAppearsOn(artist.itemId)))
                }

                ArtistRow.DISCOGRAPHY -> discography.load(artist, row.discographyTypes(types))
                ArtistRow.DISCOGRAPHY_SECOND -> discographySecond.load(artist, row.discographyTypes(types))
                ArtistRow.AUDIOBOOKS -> audiobookType?.let { type ->
                    viewModelScope.launch {
                        val request = Request.Artist.getAudiobooks(
                            artist.itemId,
                            artist.provider,
                            type.serverValue,
                            inLibraryOnly = true,
                        )
                        libraryItems.set(listOf(request))
                    }
                }

                ArtistRow.AUDIOBOOKS_ALL -> audiobookType?.let { type ->
                    viewModelScope.launch {
                        val options = artist.providerGroups().map { ItemList.ArtistAudiobooks(it, type) }
                        all.show(fetchArtistItemsUseCase.run(options))
                    }
                }
            }
        }
    }

    private fun loadReleases(artist: Artist) = viewModelScope.launch {
        // Both release rows list the same sources, so each source is fetched once.
        val sources = listOfNotNull(ItemList.ArtistLibrary(artist.itemId).takeIf { artist.isLibraryItem }) +
            artist.providerGroups().map { ItemList.ArtistAlbums(it) }
        val (albumItems, singleItems) = fetchArtistItemsUseCase.run(
            sources,
            ArtistReleases.entries.map { releases -> { source: ItemList -> source.withReleases(releases) } },
        )
        albums.show(albumItems)
        singles.show(singleItems)
    }

    private fun loadTopTracks(artist: Artist) = viewModelScope.launch {
        val providers = if (artist.isLibraryItem) {
            providerRepository.providers.first { it !is DataState.Loading }.dataOrNull.orEmpty()
        } else {
            emptyList()
        }
        // The web falls back to the artist's own tracks when no top-tracks source answers: a
        // local files library has no top-tracks listing. A provider artist gets no fallback,
        // because on server 2.10.x a provider without an artist-tracks endpoint would make the
        // server fetch the tracks of every release.
        val items = fetchArtistItemsUseCase.run(artist.topTracksOptions(providers))
            ?: libraryTrackFallback()
        topTracks.show(items)
    }

    /**
     * The artist's own library tracks for a library artist whose top-tracks sources are all
     * empty. The newest-first order comes from ItemList.select, so reloads keep it. Null for a
     * provider artist or without tracks.
     */
    private suspend fun libraryTrackFallback(): ArtistItems? {
        if (!artist.isLibraryItem) return null
        val items = fetchArtistItemsUseCase.run(listOf(ItemList.ArtistTracks(artist.itemId)))
            ?: return null
        return items
    }

    /** A row without a source picker. */
    private fun fixedRow(
        items: MediaItemDataMediator,
        itemList: ItemList?,
        transform: (List<AppMediaItem>) -> List<AppMediaItem> = { it },
    ): StateFlow<DataState<Section<AppMediaItem>>> = items.asFlow()
        .map { state -> state.map { Section(transform(it).take(ARTIST_SECTION_LIMIT), itemList) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, DataState.Loading())

    /** A discography row: the releases of its types, which the user picks for each row. */
    inner class DiscographyRow {
        private val items = itemList(mediaItemRepository)
        private val listing = MutableStateFlow<ItemList.ArtistDiscography?>(null)

        val section: StateFlow<DataState<Section<AppMediaItem>>> = items.asFlow()
            .combine(listing) { state, list ->
                state.map { Section((list?.select(it) ?: it).take(ARTIST_SECTION_LIMIT), list) }
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, DataState.Loading())

        internal fun load(artist: Artist, types: List<AlbumType>) {
            val list = ItemList.ArtistDiscography(artist.itemId, types)
            listing.value = list
            viewModelScope.launch { items.set(list.toRequests()) }
        }
    }

    /** A row with a source picker: it shows the items of the selected [ItemList]. */
    inner class SourceRow(
        private val transform: (List<AppMediaItem>) -> List<AppMediaItem> = { it },
    ) {
        private val items = itemList(mediaItemRepository)
        private val providerFilter = MutableStateFlow<Section.ProviderFilter?>(null)

        val section: StateFlow<DataState<Section<AppMediaItem>>> = items.asFlow()
            .combine(providerFilter) { state, filter ->
                state.map {
                    val selected = filter?.current?.select(it) ?: it
                    Section(transform(selected).take(ARTIST_SECTION_LIMIT), filter?.current, filter)
                }
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, DataState.Loading())

        internal fun show(result: ArtistItems?) {
            result?.let {
                providerFilter.value = Section.ProviderFilter(it.itemList, it.options)
                items.set(it.items, it.itemList.toRequests())
            } ?: items.setEmpty()
        }

        fun select(itemList: ItemList) {
            providerFilter.update { it?.copy(current = itemList) }
            viewModelScope.launch { items.set(itemList.toRequests()) }
        }
    }

    data class Section<T : AppMediaItem>(
        val items: List<T>,
        val itemList: ItemList?,
        val providerFilter: ProviderFilter? = null,
    ) {
        data class ProviderFilter(
            val current: ItemList,
            val options: List<ItemList>,
        )
    }
}

private fun ItemList.withReleases(releases: ArtistReleases): ItemList = when (this) {
    is ItemList.ArtistAlbums -> copy(releases = releases)
    is ItemList.ArtistLibrary -> copy(releases = releases)
    else -> this
}
