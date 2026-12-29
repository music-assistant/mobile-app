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
import io.music_assistant.client.data.repository.fetchMediaItems
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.ui.compose.common.map
import io.music_assistant.client.ui.compose.item.ItemDetailsViewModel.Companion.ARTIST_SECTION_LIMIT
import io.music_assistant.client.ui.compose.item.ItemList
import io.music_assistant.client.ui.compose.item.select
import io.music_assistant.client.ui.compose.item.toRequests
import io.music_assistant.client.utils.combineState
import io.music_assistant.client.utils.mapState
import kotlinx.coroutines.Job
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
    private val userPreferences: UserPreferences,
    private val schemaVersion: () -> Int?,
) : ViewModel() {
    private val fetchArtistItemsUseCase = FetchArtistItemsUseCase(mediaItemRepository)

    // An author or a narrator has audiobooks where a singer has albums, and no top tracks.
    private val audiobookType = artist.artistType?.takeIf { artist.isAudiobookArtist }

    // The artist as the last update gives it: an update can make it a library artist.
    private val current = MutableStateFlow(artist)

    // Read on each use: the schema can arrive after the page opens.
    private val availableRows: List<ArtistRow> get() = availableRows(current.value)

    private fun availableRows(artist: Artist) = ArtistRow.available(
        audience = if (audiobookType != null) ArtistRow.Audience.AUDIOBOOK else ArtistRow.Audience.MUSIC,
        isLibraryItem = artist.isLibraryItem,
        libraryListings = supportsArtistAppearsOnAndDiscography(schemaVersion()),
    )

    // The layout of the last Done or reset, shown until the server holds it.
    private val pending = MutableStateFlow<RowsConfig?>(null)
    private val layout: StateFlow<RowsConfig> =
        userPreferences.rowsConfig(RowsConfig.ARTIST_KEY).combineState(pending) { saved, done -> done ?: saved }

    // The layout while the user edits the rows, null outside edit mode.
    private val editing = MutableStateFlow<RowsConfig?>(null)

    /** The rows the page shows, in the user's order. */
    val visibleRows: StateFlow<List<ArtistRow>> =
        layout.combineState(current) { saved, artist -> visibleArtistRows(availableRows(artist), saved) }

    /** In edit mode, every row the artist can have, each with its visibility, the visible rows first; else null. */
    val editedRows: StateFlow<List<Pair<ArtistRow, Boolean>>?> =
        editing.mapState { edited -> edited?.let { arrangeArtistRows(availableRows, it) } }

    private val discographyTypes = userPreferences.artistDiscographyTypes

    val albums = SourceRow(ArtistRow.ALBUMS, automatic = true)
    val singles = SourceRow(ArtistRow.SINGLES_EPS, automatic = true)
    val topTracks = SourceRow(ArtistRow.TOP_TRACKS) { items -> items.filterIsInstance<Track>() }
    val all = SourceRow(row = null) { items -> items.filterIsInstance<Audiobook>() }

    private val libraryItems = itemList(mediaItemRepository)
    val library = fixedRow(
        libraryItems,
        { artist -> audiobookType?.let { ItemList.ArtistLibraryAudiobooks(artist.itemId, it) } },
    ) { items -> items.filterIsInstance<Audiobook>() }

    private val appearsOnItems = itemList(mediaItemRepository)
    val appearsOn = fixedRow(appearsOnItems, { artist -> ItemList.ArtistAppearsOn(artist.itemId) })

    val discography = DiscographyRow(ArtistRow.DISCOGRAPHY)
    val discographySecond = DiscographyRow(ArtistRow.DISCOGRAPHY_SECOND)

    // What each loaded row was loaded with: a row loads when it shows the first time, and again
    // when that changes. The artist page reloads every row on an update of the artist.
    private val loaded = mutableMapOf<ArtistRow, Any>()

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
                            loaded.clear()
                            current.value = it.item as Artist
                            load(visibleRows.value, discographyTypes.value)
                        }
                    }

                    else -> {}
                }
            }
        }
    }

    /** Starts edit mode on the layout that the page shows. */
    fun startEditing() {
        editing.value = layout.value
    }

    /** Ends edit mode and drops the edit. */
    fun cancelEditing() {
        editing.value = null
    }

    fun setRowVisible(row: ArtistRow, visible: Boolean) {
        editing.update { it?.withHidden(row.key, hidden = !visible) }
    }

    /** Moves the visible [row] to the slot of the visible row [target]. */
    fun moveRow(row: ArtistRow, target: ArtistRow) {
        editing.update { edited ->
            edited ?: return@update null
            val shown = arrangeArtistRows(availableRows, edited).filter { it.second }.map { it.first }
            val from = shown.indexOf(row)
            val to = shown.indexOf(target)
            if (from < 0 || to < 0) return@update edited
            val moved = shown.toMutableList().apply { add(to, removeAt(from)) }
            edited.withOrder(moved.map { it.key }, availableRows.map { it.key }) ?: edited
        }
    }

    /**
     * Ends edit mode and saves the edit in one write. The write applies the edit to the server
     * value, so a change from the web that touches other rows stays.
     */
    fun saveEditing() {
        val edited = editing.value ?: return
        editing.value = null
        val rows = arrangeArtistRows(availableRows, edited)
        pending.value = edited
        viewModelScope.launch {
            userPreferences.editRowsConfig(RowsConfig.ARTIST_KEY) { saved ->
                (saved ?: RowsConfig()).withArtistRowsEdit(availableRows, rows)
            }
            pending.compareAndSet(edited, null)
        }
    }

    /** Ends edit mode and clears the layout, the row sources and the discography types, like the web. */
    fun resetRows() {
        editing.value = null
        val reset = RowsConfig()
        pending.value = reset
        viewModelScope.launch {
            userPreferences.resetArtistRows()
            pending.compareAndSet(reset, null)
            // A loaded row keeps the source it loaded with.
            loaded.clear()
            load(visibleRows.value, discographyTypes.value)
        }
    }

    /** Ticks or unticks [type] on the discography [row]; its last type stays. */
    fun toggleDiscographyType(row: ArtistRow, type: AlbumType) {
        viewModelScope.launch {
            userPreferences.editArtistDiscographyTypes(row.key) { row.withDiscographyTypeToggled(it, type) }
        }
    }

    private fun load(rows: List<ArtistRow>, types: Map<String, List<String>>) {
        val artist = current.value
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
                        val options = artist.sourceGroups().map { ItemList.ArtistAudiobooks(it, type) }
                        all.show(fetchArtistItemsUseCase.run(options))
                    }
                }
            }
        }
    }

    private fun loadReleases(artist: Artist) = viewModelScope.launch {
        // Both release rows list the same sources, so each source is fetched once.
        val sources = listOfNotNull(ItemList.ArtistLibrary(artist.itemId).takeIf { artist.isLibraryItem }) +
            artist.sourceGroups(ARTIST_ALBUMS_FEATURE).map { ItemList.ArtistAlbums(it) }
        val (albumItems, singleItems) = fetchArtistItemsUseCase.run(
            sources,
            ArtistReleases.entries.map { releases -> { source: ItemList -> source.withReleases(releases) } },
        )
        albums.show(albumItems)
        singles.show(singleItems)
    }

    private fun loadTopTracks(artist: Artist) = viewModelScope.launch {
        val providers = if (artist.isLibraryItem) loadedProviders() else emptyList()
        // The web falls back to the artist's own tracks when no top-tracks source answers: a
        // local files library has no top-tracks listing. A provider artist gets no fallback,
        // because on server 2.10.x a provider without an artist-tracks endpoint would make the
        // server fetch the tracks of every release.
        val items = fetchArtistItemsUseCase.run(artist.topTracksOptions(providers))
            ?: libraryTrackFallback(artist)
        topTracks.show(items)
    }

    /**
     * The artist's own library tracks for a library artist whose top-tracks sources are all
     * empty. The newest-first order comes from ItemList.select, so reloads keep it. Null for a
     * provider artist or without tracks.
     */
    private suspend fun libraryTrackFallback(artist: Artist): ArtistItems? {
        if (!artist.isLibraryItem) return null
        val items = fetchArtistItemsUseCase.run(listOf(ItemList.ArtistTracks(artist.itemId)))
            ?: return null
        return items
    }

    /** A row without a source picker; its "View all" list comes from the current artist. */
    private fun fixedRow(
        items: MediaItemDataMediator,
        itemList: (Artist) -> ItemList?,
        transform: (List<AppMediaItem>) -> List<AppMediaItem> = { it },
    ): StateFlow<DataState<Section<AppMediaItem>>> = items.asFlow()
        .combine(current) { state, artist ->
            state.map { Section(transform(it).take(ARTIST_SECTION_LIMIT), itemList(artist)) }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, DataState.Loading())

    /** A discography row: the releases of its types, which the user picks for each row. */
    inner class DiscographyRow(row: ArtistRow) {
        /** The saved types of the row. They change at once, before their releases load. */
        val types: StateFlow<List<AlbumType>> = discographyTypes.mapState(row::discographyTypes)

        private val items = itemList(mediaItemRepository)
        private val listing = MutableStateFlow<ItemList.ArtistDiscography?>(null)

        // A load for other types replaces the one in flight, so an old answer cannot land last.
        private var loading: Job? = null

        val section: StateFlow<DataState<Section<AppMediaItem>>> = items.asFlow()
            .combine(listing) { state, list ->
                state.map { Section((list?.select(it) ?: it).take(ARTIST_SECTION_LIMIT), list) }
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, DataState.Loading())

        // The row keeps its releases while other types load, so the type picker in its header
        // stays composed and its menu stays open.
        internal fun load(artist: Artist, types: List<AlbumType>) {
            val list = ItemList.ArtistDiscography(artist.itemId, types)
            val requests = list.toRequests()
            loading?.cancel()
            loading = viewModelScope.launch {
                mediaItemRepository.fetchMediaItems(requests)
                    .onSuccess {
                        listing.value = list
                        items.set(it, requests)
                    }
                    .onFailure { items.setError() }
            }
        }
    }

    /**
     * A row with a source picker: it shows the items of the selected [ItemList]. A library artist
     * keeps the source of a [row] in the `artist.rowSources` user preference that the web shares;
     * the saved source applies when the row loads. An [automatic] row offers
     * [RowSourceChoice.Automatic], which removes the saved source.
     */
    inner class SourceRow(
        private val row: ArtistRow?,
        private val automatic: Boolean = false,
        private val transform: (List<AppMediaItem>) -> List<AppMediaItem> = { it },
    ) {
        private val items = itemList(mediaItemRepository)
        private val providerFilter = MutableStateFlow<Section.ProviderFilter?>(null)

        // The source that the row shows without a saved one: the first source with items.
        private var defaultList: ItemList? = null

        private val savedKey: String? get() = row?.key?.takeIf { current.value.isLibraryItem }

        // Like the web: only a library artist with a provider gets a choice between them.
        private suspend fun offersAutomatic(): Boolean = automatic && savedKey != null &&
            current.value.sourceGroups(ARTIST_ALBUMS_FEATURE).isNotEmpty()

        val section: StateFlow<DataState<Section<AppMediaItem>>> = items.asFlow()
            .combine(providerFilter) { state, filter ->
                state.map {
                    val selected = filter?.current?.select(it) ?: it
                    Section(transform(selected).take(ARTIST_SECTION_LIMIT), filter?.current, filter)
                }
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, DataState.Loading())

        /** Shows a fetch of every source: its sources with items are the options. */
        internal suspend fun show(result: ArtistItems?) {
            result ?: return items.setEmpty()
            val options = result.options.keys.toList()
            val chosen = savedOption(options) ?: result.itemList
            offer(options, default = result.itemList, current = chosen)
            items.set(result.options.getValue(chosen), chosen.toRequests())
        }

        private suspend fun offer(options: List<ItemList>, default: ItemList, current: ItemList) {
            defaultList = default
            val choices = options.map(RowSourceChoice::Fixed)
            providerFilter.value = Section.ProviderFilter(
                current = current,
                options = if (offersAutomatic()) listOf(RowSourceChoice.Automatic) + choices else choices,
            )
        }

        private suspend fun savedOption(options: List<ItemList>): ItemList? =
            savedKey?.let { userPreferences.artistRowSources.value[it] }
                ?.let { saved -> savedSourceOption(options, saved, ::loadedProviders) }

        fun select(choice: RowSourceChoice) {
            val itemList = when (choice) {
                RowSourceChoice.Automatic -> defaultList
                is RowSourceChoice.Fixed -> choice.itemList
            } ?: return
            savedKey?.let { key ->
                val source = (choice as? RowSourceChoice.Fixed)?.itemList?.rowSource
                viewModelScope.launch { userPreferences.setArtistRowSource(key, source) }
            }
            providerFilter.update { it?.copy(current = itemList) }
            viewModelScope.launch { items.set(itemList.toRequests()) }
        }
    }

    /**
     * The provider groups that feed a row. A library artist gets the visible ones only; a provider
     * artist has only its own provider, which the user reached, so the web asks it directly.
     */
    private suspend fun Artist.sourceGroups(feature: String? = null) =
        if (isLibraryItem) visibleProviderGroups(loadedProviders(), feature) else providerGroups()

    private suspend fun loadedProviders() =
        providerRepository.providers.first { it !is DataState.Loading }.dataOrNull.orEmpty()

    data class Section<T : AppMediaItem>(
        val items: List<T>,
        val itemList: ItemList?,
        val providerFilter: ProviderFilter? = null,
    ) {
        data class ProviderFilter(
            val current: ItemList,
            val options: List<RowSourceChoice>,
        )
    }
}

private fun ItemList.withReleases(releases: ArtistReleases): ItemList = when (this) {
    is ItemList.ArtistAlbums -> copy(releases = releases)
    is ItemList.ArtistLibrary -> copy(releases = releases)
    else -> this
}
