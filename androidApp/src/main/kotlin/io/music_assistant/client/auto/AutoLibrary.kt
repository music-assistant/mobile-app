package io.music_assistant.client.auto

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.support.v4.media.MediaBrowserCompat.MediaItem
import android.support.v4.media.MediaDescriptionCompat
import androidx.annotation.DrawableRes
import androidx.media.MediaBrowserServiceCompat
import androidx.media.utils.MediaConstants
import co.touchlab.kermit.Logger
import io.music_assistant.client.R
import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.api.fetchAllPages
import io.music_assistant.client.data.MainDataSource
import io.music_assistant.client.data.executeLocalPlayerDispatch
import io.music_assistant.client.data.factory.MediaItemFactory
import io.music_assistant.client.data.model.client.ImageType
import io.music_assistant.client.data.model.client.ItemKind
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.QueueOption
import io.music_assistant.client.data.model.client.SortConfig
import io.music_assistant.client.data.model.client.SortField
import io.music_assistant.client.data.model.client.SortOption
import io.music_assistant.client.data.model.client.SubItemContext
import io.music_assistant.client.data.model.client.clientSorted
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.EpisodeNumberFormat
import io.music_assistant.client.data.model.client.items.Genre
import io.music_assistant.client.data.model.client.items.RecommendationFolder
import io.music_assistant.client.data.model.client.items.isAiRadioShow
import io.music_assistant.client.data.model.client.items.subtitleWith
import io.music_assistant.client.data.model.client.toItemKind
import io.music_assistant.client.data.model.server.ListSort
import io.music_assistant.client.data.model.server.SearchResult
import io.music_assistant.client.data.model.server.ServerMediaItem
import io.music_assistant.client.data.model.server.aiRadioStationUri
import io.music_assistant.client.data.planLocalPlayerDispatch
import io.music_assistant.client.data.play.PlayDispatcher
import io.music_assistant.client.data.repository.AiRadioRepository
import io.music_assistant.client.data.repository.LibrarySortRepository
import io.music_assistant.client.data.repository.MediaItemRepository
import io.music_assistant.client.data.repository.fetchRecommendationFolders
import io.music_assistant.client.settings.CarPlatform
import io.music_assistant.client.settings.DefaultClickOption
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.settings.carBulkActions
import io.music_assistant.client.settings.carTapAction
import io.music_assistant.client.settings.toCarDispatch
import io.music_assistant.client.ui.Timings
import io.music_assistant.client.ui.compose.common.items.lazyListKey
import io.music_assistant.client.ui.compose.home.isHomeRowItem
import io.music_assistant.client.ui.compose.home.visibleHomeFolders
import io.music_assistant.client.ui.compose.library.LibraryCategory
import io.music_assistant.client.ui.compose.library.reconcileCarTabs
import io.music_assistant.client.ui.compose.library.visibleCategories
import io.music_assistant.client.utils.resultAs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.media_error_local_player_off
import org.jetbrains.compose.resources.getString
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds

// Unified tag for all Android Auto logs (browse / voice / playback). Filter
// logcat with `AndroidAuto:V *:S` to see the full pipeline. Shared across the
// browse library and the playback service to avoid scattered withTag() calls.
internal val androidAutoLog = Logger.withTag("AndroidAuto")

@OptIn(FlowPreview::class)
class AutoLibrary(
    private val context: Context,
    private val apiClient: ServiceClient,
    private val settingsRepository: SettingsRepository,
    private val mediaItemFactory: MediaItemFactory,
    private val mainDataSource: MainDataSource,
    private val aiRadioRepository: AiRadioRepository,
    private val mediaItemRepository: MediaItemRepository,
    private val playDispatcher: PlayDispatcher,
    private val librarySortRepository: LibrarySortRepository,
) {
    private val scope = CoroutineScope(Dispatchers.IO)
    private val searchFlow: MutableStateFlow<Pair<String, MediaBrowserServiceCompat.Result<List<MediaItem>>>?> =
        MutableStateFlow(null)
    private val defaultIconUri = R.drawable.baseline_library_music_24.toUri(context)

    // AA hosts re-subscribe browse parents aggressively (on metadata / playback /
    // focus changes). With 27 browsable nodes (6 tabs + 5*4 sub-lists + radio
    // header) every reconnect would otherwise issue 21 server list requests in
    // one burst. Cache is invalidated explicitly from the service on reconnect.
    private val itemCache = ConcurrentHashMap<String, CacheEntry>()
    private val cacheTtlMs = 5 * 60_000L

    // The whole list of each lettered sub-list (see LETTERED_SUB_LISTS), keyed by its sub-list id,
    // grouped by first letter, with its fetch time. The sub-list and each letter folder read it, so
    // opening the letters costs no extra request.
    private val letterFolders = ConcurrentHashMap<String, Pair<List<LetterFolder>, Long>>()

    // Raw resolved home rows with their fetch time. Kept apart from itemCache because the
    // user's home row config is applied on every read: a row toggle in the app needs no refetch.
    @Volatile
    private var homeFolders: Pair<List<RecommendationFolder>, Long>? = null

    // getItems() is synchronous, so the disabled-state label is resolved once up front,
    // mirroring how SharedMediaSessionManager preloads MediaSessionStrings. Seeded with the
    // source-language text so a host that browses before the load lands never sees a blank
    // row (the tab titles in this file are hardcoded for the same reason).
    @Volatile
    private var localPlayerOffLabel: String = "Local player is not enabled"

    @Volatile
    private var episodeNumbers: EpisodeNumberFormat = EpisodeNumberFormat.SOURCE

    init {
        scope.launch {
            localPlayerOffLabel = getString(Res.string.media_error_local_player_off)
            episodeNumbers = EpisodeNumberFormat.load()
        }
        scope.launch {
            searchFlow
                .filterNotNull()
                .filter { it.first.isNotEmpty() }
                .debounce(Timings.INPUT_DEBOUNCE.milliseconds)
                .collect { (query, result) ->
                    val answer = apiClient.sendRequest(
                        request = Request.Library.search(
                            query = query,
                            mediaTypes = listOf(
                                MediaType.TRACK,
                                MediaType.ARTIST,
                                MediaType.ALBUM,
                                MediaType.PLAYLIST,
                                MediaType.RADIO,
                            ),
                            limit = 5,
                            libraryOnly = false,
                        ),
                    )
                    answer.resultAs<SearchResult>()?.let {
                        result.sendResult(it.toAutoMediaItems(mediaItemFactory, defaultIconUri, episodeNumbers))
                    } ?: result.sendResult(null)
                }
        }
    }

    fun getItems(
        id: String,
        result: MediaBrowserServiceCompat.Result<List<MediaItem>>,
    ) {
        androidAutoLog.i { "Items for $id" }
        // No local player means nothing in the tree is playable. Serve one explanatory row
        // at the root and nothing anywhere else, instead of a library full of dead ends.
        if (!settingsRepository.sendspinEnabled.value) {
            result.sendResult(
                if (id == MediaIds.ROOT) listOf(localPlayerOffItem()) else emptyList(),
            )
            return
        }
        when {
            id == MediaIds.ROOT -> result.sendResult(rootChildren())
            id == MediaIds.TAB_AI_RADIO -> handleAiRadioStations(result)
            id == MediaIds.TAB_HOME -> handleHome(result) { folders -> folders.map(::homeRowItem) }
            MediaIds.isHomeRowId(id) -> handleHome(result) { folders ->
                folders.firstOrNull { MediaIds.homeRowIdOf(it) == id }?.let(::homeRowChildren)
            }
            MediaIds.parseLetterFolderId(id) != null -> handleLetterFolder(id, result)
            MediaIds.parseSubListId(id) != null -> handleSubList(id, result)
            MediaIds.tabMediaTypeOf(id) != null -> handleTabContent(id, result)
            else -> handleDrillDown(id, result)
        }
    }

    fun invalidateCache() {
        itemCache.clear()
        letterFolders.clear()
        homeFolders = null
    }

    // Neither browsable nor playable: the host draws it as an inert row.
    private fun localPlayerOffItem(): MediaItem = MediaItem(
        MediaDescriptionCompat.Builder()
            .setMediaId(MediaIds.LOCAL_PLAYER_OFF)
            .setTitle(localPlayerOffLabel)
            .setIconUri(defaultIconUri)
            .build(),
        0,
    )

    // Default order/visibility when the user hasn't customized the Auto tabs
    // (Settings → Car → Tabs). Tracks/Genres are intentionally not exposed in AA.
    // Keyed by LibraryCategory rather than MediaType: AI Radio has no MediaType, so a
    // MediaType-keyed map would silently drop it.
    private val defaultAutoTabs: List<Pair<LibraryCategory, String>> = listOf(
        LibraryCategory.HOME to "Home",
        LibraryCategory.ARTISTS to "Artists",
        LibraryCategory.ALBUMS to "Albums",
        LibraryCategory.PLAYLISTS to "Playlists",
        LibraryCategory.PODCASTS to "Podcasts",
        LibraryCategory.RADIOS to "Radio",
        LibraryCategory.AUDIOBOOKS to "Audiobooks",
        LibraryCategory.AI_RADIO to "AI Radio",
    )

    private fun rootChildren(): List<MediaItem> {
        val titles = defaultAutoTabs.toMap()
        val ordered = visibleCategories(
            reconcileCarTabs(settingsRepository.carTabsConfig.value),
            mainDataSource.aiRadioAvailable.value,
        ).filter { (category, enabled) -> enabled && category in titles }
        return ordered.map { (category, _) ->
            rootTabItem(titles.getValue(category), MediaIds.tabIdOf(category))
        }
    }

    /**
     * Stations of the optional `ai_radio` plugin, as playable rows. Their media id carries the
     * station id, so [play] routes them by their id prefix. A station has no artwork of its
     * own, so each row borrows the cover of the playlist its station plays from.
     */
    private fun handleAiRadioStations(result: MediaBrowserServiceCompat.Result<List<MediaItem>>) {
        if (!mainDataSource.aiRadioAvailable.value) {
            result.sendResult(emptyList())
            return
        }
        result.detach()
        scope.launch {
            val items = cachedOrFetch(MediaIds.TAB_AI_RADIO) {
                val stations = aiRadioRepository.stations()
                    .onFailure { androidAutoLog.w(it) { "AI Radio: station list failed" } }
                    .getOrNull() ?: return@cachedOrFetch null
                // Awaited rather than filled in later: the browse tree has no per-item update.
                // Each lookup is bounded inside the repository, and the result lands in the
                // item cache, so the cost is paid once per cache window.
                val artwork = aiRadioRepository.artworkUrls(stations)
                stations.map { station ->
                    MediaItem(
                        MediaDescriptionCompat.Builder()
                            .setMediaId(MediaIds.aiRadioStationIdOf(station.id))
                            .setTitle(station.name)
                            .setIconUri(
                                artwork[station.id]?.let(AndroidAutoArtwork::uriFor)
                                    ?: defaultIconUri,
                            )
                            .build(),
                        MediaItem.FLAG_PLAYABLE,
                    )
                }
            }
            result.sendResult(items)
        }
    }

    /**
     * The in-app home page: [render] gets the rows the app shows, filtered and ordered by the
     * same rules and the same user config. A null from [render] (an unknown row) or a failed
     * fetch sends null.
     */
    private fun handleHome(
        result: MediaBrowserServiceCompat.Result<List<MediaItem>>,
        render: (List<RecommendationFolder>) -> List<MediaItem>?,
    ) {
        result.detach()
        scope.launch {
            val folders = loadHomeFolders()
                ?.let { visibleHomeFolders(it, mainDataSource.userPreferences.discoverRows.value) }
            result.sendResult(folders?.let(render))
        }
    }

    private suspend fun loadHomeFolders(): List<RecommendationFolder>? {
        val now = System.currentTimeMillis()
        homeFolders?.let { (cached, ts) -> if (now - ts < cacheTtlMs) return cached }
        return mediaItemRepository.fetchRecommendationFolders()
            .onFailure { androidAutoLog.w(it) { "Home: recommendations failed" } }
            .getOrNull()
            ?.also { homeFolders = it to now }
    }

    private fun homeRowItem(folder: RecommendationFolder): MediaItem = MediaItem(
        MediaDescriptionCompat.Builder()
            .setMediaId(MediaIds.homeRowIdOf(folder))
            .setTitle(folder.displayName)
            .setIconUri(
                folder.image(ImageType.THUMB)?.url?.let(AndroidAutoArtwork::uriFor)
                    ?: defaultIconUri,
            )
            .build(),
        MediaItem.FLAG_BROWSABLE,
    )

    // Server order, as in the app. Genres are left out: AA exposes them nowhere else and has no
    // genre browse, so a genre row would be a dead end.
    private fun homeRowChildren(folder: RecommendationFolder): List<MediaItem> =
        folder.items.orEmpty()
            .filter { it.isHomeRowItem() && it !is Genre && it.isPlayable }
            .map { it.toAutoMediaItem(allowBrowse = true, defaultIconUri, episodeNumbers) }

    // Populates AA's "For You" surface. Without this, AA scrapes the top of the
    // browse tree to derive its own suggestions. We serve favourite tracks ordered
    // by last-played descending — directly playable in one tap, no nested browsing.
    private fun handleTabContent(
        tabId: String,
        result: MediaBrowserServiceCompat.Result<List<MediaItem>>,
    ) {
        val mediaType = MediaIds.tabMediaTypeOf(tabId) ?: run {
            result.sendResult(null)
            return
        }
        if (mediaType != MediaType.RADIO) {
            // Collection tabs return only stateless sub-list browsables. The
            // selection is encoded in the parentId — no settings, no parent
            // invalidation, no re-fetch loop.
            result.sendResult(AutoSubList.entries.map { subListBrowsable(mediaType, it) })
            return
        }
        // Radio: a flat list (sorted by recently played) with a single
        // Favorites browsable header.
        result.detach()
        scope.launch {
            val items = cachedOrFetch(tabId) {
                val sorted = loadTabItems(
                    MediaType.RADIO,
                    SortOption(SortField.LAST_PLAYED, descending = true),
                    favoritesOnly = false,
                ) ?: return@cachedOrFetch null
                listOf(subListBrowsable(MediaType.RADIO, AutoSubList.FAVORITES)) + sorted
            }
            result.sendResult(items?.withinBinderBudget())
        }
    }

    private fun handleSubList(
        id: String,
        result: MediaBrowserServiceCompat.Result<List<MediaItem>>,
    ) {
        val (mediaType, key) = MediaIds.parseSubListId(id) ?: run {
            result.sendResult(null)
            return
        }
        val spec = subListSpec(mediaType, key) ?: run {
            result.sendResult(null)
            return
        }
        result.detach()
        scope.launch {
            if (key in LETTERED_SUB_LISTS) {
                result.sendResult(letteredChildren(id, mediaType, spec))
                return@launch
            }
            val items = cachedOrFetch(id) {
                loadTabItems(mediaType, spec.sort, spec.favoritesOnly)
            }
            result.sendResult(items?.withinBinderBudget())
        }
    }

    // A short list stays flat. A long one gets one folder for each first letter, because the
    // whole list of a large library does not fit in one binder answer (see CAR_LIST_BYTE_BUDGET).
    private suspend fun letteredChildren(
        subListId: String,
        mediaType: MediaType,
        spec: SubListSpec,
    ): List<MediaItem>? {
        val folders = loadLetterFolders(subListId, mediaType, spec) ?: return null
        val all = folders.flatMap { it.items }
        return when {
            all.size <= LETTERED_FLAT_MAX -> all
            else -> folders.map { letterFolderBrowsable(subListId, it) }.withinBinderBudget()
        }
    }

    private fun handleLetterFolder(
        id: String,
        result: MediaBrowserServiceCompat.Result<List<MediaItem>>,
    ) {
        val ref = MediaIds.parseLetterFolderId(id) ?: run {
            result.sendResult(null)
            return
        }
        val spec = subListSpec(ref.mediaType, ref.subList) ?: run {
            result.sendResult(null)
            return
        }
        result.detach()
        scope.launch {
            val folders = loadLetterFolders(MediaIds.subListIdOf(ref.mediaType, ref.subList), ref.mediaType, spec)
            // A letter that is gone after a refetch is an empty folder, not an error.
            result.sendResult(
                folders?.let { all -> all.firstOrNull { it.key == ref.letter }?.items.orEmpty().withinBinderBudget() },
            )
        }
    }

    private suspend fun loadLetterFolders(
        subListId: String,
        mediaType: MediaType,
        spec: SubListSpec,
    ): List<LetterFolder>? {
        val now = System.currentTimeMillis()
        letterFolders[subListId]?.let { (cached, ts) -> if (now - ts < cacheTtlMs) return cached }
        val items = loadTabAppItems(mediaType, spec.sort, spec.favoritesOnly) ?: return null
        // The letter follows the name that the server sorts on, so the folders keep its order.
        // The preview uses the display name without the heart that a favorite row title carries.
        return groupByNameBucket(items) { it.sortName ?: it.name }
            .map { bucket ->
                LetterFolder(
                    key = bucket.key,
                    preview = namePreview(bucket.items.map { it.displayName }),
                    items = bucket.items.map { it.toAutoItem() },
                )
            }
            .also { letterFolders[subListId] = it to now }
    }

    private fun letterFolderBrowsable(subListId: String, folder: LetterFolder): MediaItem =
        MediaItem(
            MediaDescriptionCompat.Builder()
                .setTitle(folder.key)
                .setSubtitle(folder.preview)
                .setMediaId(MediaIds.letterFolderIdOf(subListId, folder.key))
                .build(),
            MediaItem.FLAG_BROWSABLE,
        )

    private suspend fun cachedOrFetch(
        cacheKey: String,
        fetch: suspend () -> List<MediaItem>?,
    ): List<MediaItem>? {
        val now = System.currentTimeMillis()
        itemCache[cacheKey]?.let { (cached, ts) ->
            if (now - ts < cacheTtlMs) return cached
        }
        val items = fetch() ?: return null
        itemCache[cacheKey] = CacheEntry(items, now)
        return items
    }

    private data class SubListSpec(val sort: SortOption, val favoritesOnly: Boolean)

    private fun subListSpec(type: MediaType, key: AutoSubList): SubListSpec? {
        // Radio only exposes FAVORITES as a sub-list; other keys are not valid.
        if (type == MediaType.RADIO && key != AutoSubList.FAVORITES) return null
        return when (key) {
            AutoSubList.RECENT ->
                SubListSpec(SortOption(SortField.LAST_PLAYED, descending = true), false)

            AutoSubList.FAVORITES ->
                SubListSpec(SortOption(SortField.NAME), true)

            AutoSubList.NEW -> if (type == MediaType.PODCAST) {
                // For podcasts, "New" means recently updated (i.e. has new episodes).
                SubListSpec(SortOption(SortField.DATE_MODIFIED, descending = true), false)
            } else {
                SubListSpec(SortOption(SortField.DATE_ADDED, descending = true), false)
            }

            AutoSubList.BY_NAME ->
                SubListSpec(SortOption(SortField.NAME), false)
        }
    }

    private fun handleDrillDown(
        id: String,
        result: MediaBrowserServiceCompat.Result<List<MediaItem>>,
    ) {
        val parent = ParentRef.parse(id) ?: run {
            result.sendResult(null)
            return
        }
        val context = parent.subItemContext() ?: run {
            result.sendResult(null)
            return
        }
        result.detach()
        scope.launch {
            val items = loadSubItems(context, parent, SortConfig.defaultFor(context)) ?: run {
                result.sendResult(null)
                return@launch
            }
            val actions = parent.type.toItemKind()?.let { actionsForItem(id, it) }.orEmpty()
            result.sendResult((actions + items).withinBinderBudget())
        }
    }

    // The rows of a list that is cut to the binder budget, so the pages after the cut are not fetched.
    private suspend fun loadTabItems(
        mediaType: MediaType,
        sort: SortOption,
        favoritesOnly: Boolean,
    ): List<MediaItem>? = loadTabAppItems(mediaType, sort, favoritesOnly) { items ->
        items.map { it.toAutoItem() }.exceedsBinderBudget()
    }?.map { it.toAutoItem() }

    private fun AppMediaItem.toAutoItem(): MediaItem = toAutoMediaItem(true, defaultIconUri, episodeNumbers)

    private suspend fun loadTabAppItems(
        mediaType: MediaType,
        sort: SortOption,
        favoritesOnly: Boolean,
        isEnough: (List<AppMediaItem>) -> Boolean = { false },
    ): List<AppMediaItem>? {
        val listSort = listSort(mediaType, sort)
        val favorite = favoritesOnly.takeIf { it }
        val request = when (mediaType) {
            MediaType.ARTIST -> Request.Artist.listLibrary(sort = listSort, favorite = favorite)
            MediaType.ALBUM -> Request.Album.listLibrary(sort = listSort, favorite = favorite)
            MediaType.PLAYLIST -> Request.Playlist.listLibrary(
                sort = listSort,
                favorite = favorite,
            )

            MediaType.PODCAST -> Request.Podcast.listLibrary(sort = listSort, favorite = favorite)
            MediaType.RADIO -> Request.RadioStation.listLibrary(
                sort = listSort,
                favorite = favorite,
            )

            MediaType.AUDIOBOOK -> Request.Audiobook.listLibrary(
                sort = listSort,
                favorite = favorite,
            )

            else -> return null
        }
        return request
            .fetchAllPages(isEnough = { isEnough(it.toCarItems()) }) {
                apiClient.sendRequest(it).resultAs<List<ServerMediaItem>>()
            }
            ?.toCarItems()
    }

    private fun List<ServerMediaItem>.toCarItems(): List<AppMediaItem> =
        mediaItemFactory.createList(this).filter { it.isPlayable && !it.isAiRadioShow }

    /** [sort] in the form of the connected server, or the list default if the server does not offer it. */
    private suspend fun listSort(mediaType: MediaType, sort: SortOption): ListSort =
        librarySortRepository.menu(mediaType).let { it.sortFor(it.resolve(sort)) }

    private suspend fun loadSubItems(
        context: SubItemContext,
        parent: ParentRef,
        sort: SortOption,
    ): List<MediaItem>? {
        // Fetch in natural order and sort client-side, like ItemDetailsViewModel before server 2.11
        // (which sorts album and playlist tracks on the server, with a chip). The car sends no sort,
        // so this order is also the order that a car play request plays. The context-aware clientSorted is what makes SortField.ORIGINAL mean track/disc number
        // (albums) or playlist position rather than server name order.
        val request = when (context) {
            SubItemContext.ARTIST_ALBUMS ->
                Request.Artist.getAlbums(parent.itemId, parent.provider)

            SubItemContext.ALBUM_TRACKS ->
                Request.Album.getTracks(parent.itemId, parent.provider)

            SubItemContext.PLAYLIST_ITEMS ->
                Request.Playlist.getTracks(parent.itemId, parent.provider)

            SubItemContext.PODCAST_EPISODES ->
                Request.Podcast.getEpisodes(parent.itemId, parent.provider)

            SubItemContext.ARTIST_TRACKS,
            SubItemContext.ARTIST_TOP_TRACKS,
            SubItemContext.ARTIST_ALL_ALBUMS,
            SubItemContext.ARTIST_LIBRARY_ALBUMS,
            SubItemContext.ARTIST_APPEARS_ON,
            SubItemContext.ARTIST_DISCOGRAPHY,
            SubItemContext.ARTIST_AUDIOBOOKS,
            SubItemContext.COLLECTION_ITEMS,
            SubItemContext.RADIO_TRACKS,
            -> return null
        }
        val items = mediaItemRepository.fetchAllMediaItems(request) ?: return null
        val sorted = items.clientSorted(sort, context)
        // Tracks inside an album/playlist carry the container URI so a PLAY_FROM_HERE tap can
        // play the whole container starting from the tapped track.
        val parentUri = parent.uri.takeIf {
            context == SubItemContext.ALBUM_TRACKS || context == SubItemContext.PLAYLIST_ITEMS
        }
        return sorted.filter { it.isPlayable }
            .map { it.toAutoMediaItem(true, defaultIconUri, episodeNumbers, parentUri = parentUri) }
    }

    private fun actionsForItem(itemId: String, kind: ItemKind): List<MediaItem> =
        settingsRepository.carBrowsableBulkActions.value
            .carBulkActions(kind, CarPlatform.ANDROID_AUTO)
            .map { action ->
                MediaItem(
                    MediaDescriptionCompat.Builder()
                        .setTitle(action.bulkTitle())
                        .setMediaId(itemId)
                        .setIconUri(action.bulkIcon().toUri(context))
                        .setExtras(Bundle().apply { putString(MediaIds.ACTION_KEY, action.name) })
                        .build(),
                    MediaItem.FLAG_PLAYABLE,
                )
            }

    // Bulk-button labels/icons. AA titles are hard-coded English to match the rest of this
    // library (tab names, sub-lists). "All" framing because the action applies to the container.
    private fun DefaultClickOption.bulkTitle(): String = when (this) {
        DefaultClickOption.PLAY_NOW -> "Play all"
        DefaultClickOption.INSERT_NEXT_AND_PLAY -> "Play all next"
        DefaultClickOption.INSERT_NEXT -> "Add all next"
        DefaultClickOption.ADD_TO_QUEUE -> "Add all to queue"
        DefaultClickOption.START_ENDLESS_MIX -> "Start endless mix"
        DefaultClickOption.PLAY_SHUFFLED -> "Play all shuffled"
        else -> throw IllegalArgumentException("$name not supported by Android Auto!")
    }

    @DrawableRes
    private fun DefaultClickOption.bulkIcon(): Int = when (this) {
        DefaultClickOption.PLAY_NOW, DefaultClickOption.INSERT_NEXT_AND_PLAY ->
            android.R.drawable.ic_media_play
        DefaultClickOption.INSERT_NEXT, DefaultClickOption.ADD_TO_QUEUE ->
            android.R.drawable.ic_menu_add
        DefaultClickOption.START_ENDLESS_MIX -> android.R.drawable.ic_menu_compass
        DefaultClickOption.PLAY_SHUFFLED -> R.drawable.baseline_shuffle_24
        else -> throw IllegalArgumentException("$name not supported by Android Auto!")
    }

    fun search(
        query: String,
        result: MediaBrowserServiceCompat.Result<List<MediaItem>>,
    ) {
        if (!settingsRepository.sendspinEnabled.value) {
            result.sendResult(emptyList())
            return
        }
        result.detach()
        // converting to flow for filtering and debouncing
        searchFlow.update { Pair(query, result) }
    }

    fun searchAndPlay(query: String, extras: Bundle?) {
        if (!settingsRepository.sendspinEnabled.value) {
            androidAutoLog.w { "Local player disabled — ignoring searchAndPlay." }
            return
        }
        scope.launch {
            // Readiness/recovery is driven at the request choke point: every play* path
            // below issues `apiClient.sendRequest`, which gates on `ensureReadyForCommands`
            // (kicking reconnect from a stale/errored session). No passive pre-wait here.
            // MediaStore.Audio.{Artists,Albums,Media,Playlists,Genres}.ENTRY_CONTENT_TYPE
            // are deprecated in MediaStore itself but remain the canonical EXTRA_MEDIA_FOCUS
            // values Google Assistant emits, with no documented replacement. Suppress here
            // so the warnings don't bury real ones.
            @Suppress("DEPRECATION")
            val focus = extras?.getString(MediaStore.EXTRA_MEDIA_FOCUS)
            androidAutoLog.i {
                @Suppress("DEPRECATION")
                val artistExtra = extras?.getString(MediaStore.EXTRA_MEDIA_ARTIST)

                @Suppress("DEPRECATION")
                val albumExtra = extras?.getString(MediaStore.EXTRA_MEDIA_ALBUM)

                @Suppress("DEPRECATION")
                val titleExtra = extras?.getString(MediaStore.EXTRA_MEDIA_TITLE)

                @Suppress("DEPRECATION")
                val playlistExtra = extras?.getString(MediaStore.EXTRA_MEDIA_PLAYLIST)

                @Suppress("DEPRECATION")
                val genreExtra = extras?.getString(MediaStore.EXTRA_MEDIA_GENRE)
                "searchAndPlay focus=$focus query=\"$query\" " +
                        "extras{artist=$artistExtra album=$albumExtra title=$titleExtra " +
                        "playlist=$playlistExtra genre=$genreExtra}"
            }
            @Suppress("DEPRECATION")
            when (focus) {
                MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE ->
                    playArtist(
                        artistName = extras.getString(MediaStore.EXTRA_MEDIA_ARTIST) ?: query,
                    )

                MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE ->
                    playAlbum(
                        albumName = extras.getString(MediaStore.EXTRA_MEDIA_ALBUM) ?: query,
                        artistName = extras.getString(MediaStore.EXTRA_MEDIA_ARTIST),
                    )

                MediaStore.Audio.Media.ENTRY_CONTENT_TYPE ->
                    playTrack(
                        title = extras.getString(MediaStore.EXTRA_MEDIA_TITLE) ?: query,
                        artistName = extras.getString(MediaStore.EXTRA_MEDIA_ARTIST),
                    )

                MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE ->
                    playPlaylist(
                        playlistName = extras.getString(MediaStore.EXTRA_MEDIA_PLAYLIST) ?: query,
                    )

                MediaStore.Audio.Genres.ENTRY_CONTENT_TYPE -> {
                    androidAutoLog.i { "Genre focus → unstructured search on genre keyword" }
                    playUnstructured(
                        query = extras.getString(MediaStore.EXTRA_MEDIA_GENRE) ?: query,
                    )
                }

                else -> if (query.isBlank()) {
                    androidAutoLog.i { "No focus + blank query → random favorites" }
                    playRandomFavorites()
                } else {
                    androidAutoLog.i { "No focus + non-blank query → unstructured cascade" }
                    playUnstructured(query)
                }
            }
        }
    }

    private suspend fun playArtist(artistName: String) {
        androidAutoLog.i { "playArtist(\"$artistName\")" }
        val sr = sendLogged("search ARTIST=\"$artistName\"") {
            Request.Library.search(
                query = artistName,
                mediaTypes = listOf(MediaType.ARTIST),
                libraryOnly = false,
            )
        }?.resultAs<SearchResult>()
        androidAutoLog.i { "  → artists found: ${sr?.artists?.size ?: 0}" }
        val artist = sr?.artists?.firstOrNull()
        if (artist == null) {
            androidAutoLog.i { "No artist match for \"$artistName\" — nothing to play." }
            return
        }
        androidAutoLog.i {
            "  → matched artist=${artist.name} item_id=${artist.itemId} provider=${artist.provider} uri=${artist.uri}"
        }
        playArtistTracksShuffled(artist)
    }

    private suspend fun playAlbum(albumName: String, artistName: String?) {
        androidAutoLog.i { "playAlbum(\"$albumName\", artist=\"$artistName\")" }
        val combinedQuery = listOfNotNull(albumName, artistName).joinToString(" ")
        val sr = sendLogged("search ALBUM=\"$combinedQuery\"") {
            Request.Library.search(
                query = combinedQuery,
                mediaTypes = listOf(MediaType.ALBUM),
                libraryOnly = false,
            )
        }?.resultAs<SearchResult>()
        androidAutoLog.i { "  → albums found: ${sr?.albums?.size ?: 0}" }
        val match = artistName?.let { wanted ->
            sr?.albums?.firstOrNull { album ->
                album.artists?.any { it.name.equals(wanted, ignoreCase = true) } == true
            }
        } ?: sr?.albums?.firstOrNull()
        val uri = match?.uri
        if (uri == null) {
            androidAutoLog.i { "No album match (refined-by-artist=${artistName != null}) — nothing to play." }
            return
        }
        androidAutoLog.i { "  → matched album uri=$uri" }
        playUris(listOf(uri))
    }

    private suspend fun playTrack(title: String, artistName: String?) {
        androidAutoLog.i { "playTrack(\"$title\", artist=\"$artistName\")" }
        val combinedQuery = listOfNotNull(title, artistName).joinToString(" ")
        val sr = sendLogged("search TRACK=\"$combinedQuery\"") {
            Request.Library.search(
                query = combinedQuery,
                mediaTypes = listOf(MediaType.TRACK),
                libraryOnly = false,
            )
        }?.resultAs<SearchResult>()
        androidAutoLog.i { "  → tracks found: ${sr?.tracks?.size ?: 0}" }
        val match = artistName?.let { wanted ->
            sr?.tracks?.firstOrNull { track ->
                track.artists?.any { it.name.equals(wanted, ignoreCase = true) } == true
            }
        } ?: sr?.tracks?.firstOrNull()
        val uri = match?.uri
        if (uri == null) {
            androidAutoLog.i { "No track match (refined-by-artist=${artistName != null}) — nothing to play." }
            return
        }
        androidAutoLog.i { "  → matched track uri=$uri" }
        playUris(listOf(uri))
    }

    private suspend fun playPlaylist(playlistName: String) {
        androidAutoLog.i { "playPlaylist(\"$playlistName\")" }
        val sr = sendLogged("search PLAYLIST=\"$playlistName\"") {
            Request.Library.search(
                query = playlistName,
                mediaTypes = listOf(MediaType.PLAYLIST),
                libraryOnly = false,
            )
        }?.resultAs<SearchResult>()
        androidAutoLog.i { "  → playlists found: ${sr?.playlists?.size ?: 0}" }
        val uri = sr?.playlists?.firstOrNull()?.uri
        if (uri == null) {
            androidAutoLog.i { "No playlist match — nothing to play." }
            return
        }
        androidAutoLog.i { "  → matched playlist uri=$uri" }
        playUris(listOf(uri))
    }

    private suspend fun playUnstructured(query: String) {
        androidAutoLog.i { "playUnstructured(\"$query\")" }
        val sr = sendLogged("search UNSTRUCTURED=\"$query\"") {
            Request.Library.search(
                query = query,
                mediaTypes = listOf(
                    MediaType.TRACK,
                    MediaType.ARTIST,
                    MediaType.ALBUM,
                    MediaType.PLAYLIST,
                    MediaType.PODCAST,
                    MediaType.RADIO,
                ),
                libraryOnly = false,
            )
        }?.resultAs<SearchResult>()
        if (sr == null) {
            androidAutoLog.w { "Unstructured search returned null result — nothing to play." }
            return
        }
        androidAutoLog.i {
            "  → hits: tracks=${sr.tracks.size} artists=${sr.artists.size} " +
                    "albums=${sr.albums.size} playlists=${sr.playlists.size} " +
                    "podcasts=${sr.podcasts.size} radio=${sr.radio.size}"
        }
        // Track → Artist → Album → Playlist → Podcast → Radio. Artist match expands to
        // shuffled discography; podcast match plays latest episode; everything else
        // is queued by its own URI.
        sr.tracks.firstOrNull()?.uri?.let {
            androidAutoLog.i { "  → picked TRACK uri=$it" }
            playUris(listOf(it))
            return
        }
        sr.artists.firstOrNull()?.let {
            androidAutoLog.i { "  → picked ARTIST name=${it.name} item_id=${it.itemId} provider=${it.provider}" }
            playArtistTracksShuffled(it)
            return
        }
        sr.albums.firstOrNull()?.uri?.let {
            androidAutoLog.i { "  → picked ALBUM uri=$it" }
            playUris(listOf(it))
            return
        }
        sr.playlists.firstOrNull()?.uri?.let {
            androidAutoLog.i { "  → picked PLAYLIST uri=$it" }
            playUris(listOf(it))
            return
        }
        sr.podcasts.firstOrNull()?.let {
            androidAutoLog.i { "  → picked PODCAST item_id=${it.itemId} provider=${it.provider}" }
            playPodcastLatest(it)
            return
        }
        sr.radio.firstOrNull()?.uri?.let {
            androidAutoLog.i { "  → picked RADIO uri=$it" }
            playUris(listOf(it))
            return
        }
        androidAutoLog.i { "Unstructured search for \"$query\" produced zero hits across all media types." }
    }

    private suspend fun playArtistTracksShuffled(artist: ServerMediaItem) {
        val trackResult =
            sendLogged("Artist.getTracks item_id=${artist.itemId} provider=${artist.provider}") {
                Request.Artist.getTracks(artist.itemId, artist.provider)
            }
        val trackUris = trackResult?.resultAs<List<ServerMediaItem>>()
            ?.mapNotNull { it.uri }
            ?.shuffled()
            .orEmpty()
        androidAutoLog.i { "  → artist track count: ${trackUris.size}" }
        val media = trackUris.takeIf { it.isNotEmpty() } ?: listOfNotNull(artist.uri).also {
            if (it.isNotEmpty()) {
                androidAutoLog.i {
                    "Artist.getTracks returned empty — falling back to artist URI ${artist.uri}. " +
                            "Server expansion of artist URIs is provider-dependent."
                }
            }
        }
        if (media.isEmpty()) {
            androidAutoLog.i { "Artist has no playable URIs (tracks empty AND artist.uri null)." }
            return
        }
        playAndShuffle(media, shuffle = true)
    }

    private suspend fun playPodcastLatest(podcast: ServerMediaItem) {
        val episodes =
            sendLogged("Podcast.getEpisodes item_id=${podcast.itemId} provider=${podcast.provider}") {
                Request.Podcast.getEpisodes(podcast.itemId, podcast.provider)
            }?.resultAs<List<ServerMediaItem>>()
        androidAutoLog.i { "  → episode count: ${episodes?.size ?: 0}" }
        val latestUri = episodes?.maxByOrNull { it.metadata?.releaseDate.orEmpty() }?.uri
            ?: podcast.uri
        if (latestUri == null) {
            androidAutoLog.i { "Podcast has no playable URIs (no episodes AND podcast.uri null)." }
            return
        }
        androidAutoLog.i { "  → playing podcast uri=$latestUri" }
        playUris(listOf(latestUri))
    }

    private suspend fun playRandomFavorites() {
        androidAutoLog.i { "playRandomFavorites" }
        val favoriteUris = sendLogged("Track.list favorite=true limit=$RANDOM_POOL_SIZE") {
            Request.Track.list(favorite = true, limit = RANDOM_POOL_SIZE)
        }?.resultAs<List<ServerMediaItem>>()?.mapNotNull { it.uri }.orEmpty()
        androidAutoLog.i { "  → favorite tracks: ${favoriteUris.size}" }
        val pool = favoriteUris.ifEmpty {
            androidAutoLog.i { "  → favorites empty, falling back to last played" }
            val lastPlayed = listSort(MediaType.TRACK, SortOption(SortField.LAST_PLAYED, descending = true))
            sendLogged("Track.list sort=last_played desc limit=$RANDOM_POOL_SIZE") {
                Request.Track.list(sort = lastPlayed, limit = RANDOM_POOL_SIZE)
            }?.resultAs<List<ServerMediaItem>>()?.mapNotNull { it.uri }.orEmpty()
        }
        if (pool.isEmpty()) {
            androidAutoLog.i { "No favorites AND no recently-played tracks — random fallback has no pool." }
            return
        }
        playAndShuffle(pool.shuffled(), shuffle = true)
    }

    private suspend fun playUris(media: List<String>) {
        if (media.isEmpty()) {
            androidAutoLog.w { "playUris called with empty media list — no-op." }
            return
        }
        androidAutoLog.i { "Library.play PLAY items=${media.size} first=${media.first()}" }
        dispatchToLocalPlayer(media, QueueOption.PLAY)
    }

    private suspend fun playAndShuffle(media: List<String>, shuffle: Boolean) {
        playUris(media)
        if (!shuffle) return
        // setShuffle targets the queue playUris just populated. After dispatch's
        // force-detach, the local player owns its own queue, so its id IS the queue id.
        val localId = mainDataSource.localPlayer.value?.player?.id ?: return
        androidAutoLog.i { "Queue.setShuffle enabled=true queueId=$localId" }
        sendLogged("Queue.setShuffle enabled=true") {
            Request.Queue.setShuffle(queueId = localId, enabled = true)
        }
    }

    /** Plays an AI Radio show on the local Sendspin player. A show is a Radio item. */
    private suspend fun playAiRadioOnLocalPlayer(stationId: String) {
        androidAutoLog.i { "AI Radio: playing station=$stationId" }
        dispatchToLocalPlayer(listOf(aiRadioStationUri(stationId)), QueueOption.REPLACE)
    }

    /**
     * Dispatches [uris] to the local Sendspin player with [option], force-detaching
     * from any sync group. AA users want audio out of the head unit they're sitting
     * in, never mirrored to a house player.
     */
    private suspend fun dispatchToLocalPlayer(
        uris: List<String>,
        option: QueueOption,
        endlessMixMode: Boolean = false,
        startItem: String? = null,
        shuffle: Boolean = false,
    ) {
        val player = mainDataSource.localPlayer.value?.player
        val plan = planLocalPlayerDispatch(
            localPlayerId = player?.id,
            localPlayerSyncedTo = player?.syncedTo,
            mediaUris = uris,
            option = option,
            endlessMixMode = endlessMixMode,
            startItem = startItem,
            shuffle = shuffle,
        )
        if (plan == null) {
            androidAutoLog.w {
                "dispatchToLocalPlayer skipped — local player or media missing " +
                        "(player=${player?.id} uris=${uris.size})"
            }
            return
        }
        plan.detachFrom?.let { syncedToId ->
            androidAutoLog.i { "dispatch($option): detaching ${plan.playerId} from $syncedToId" }
        }
        executeLocalPlayerDispatch(apiClient, playDispatcher, plan) { label, error ->
            androidAutoLog.w(error) { "$label RPC failed: ${error.message}" }
        }
    }

    /**
     * Wrapper around [ServiceClient.sendRequest] that logs RPC failures. The RPC layer
     * returns `kotlin.Result<Answer>`; on failure the `Answer` is unavailable and the
     * caller would otherwise see a silent `null` decode downstream — that's the exact
     * gap voice debugging needs filled.
     */
    private suspend fun sendLogged(label: String, request: () -> Request): Answer? =
        apiClient.sendRequest(request()).fold(
            onSuccess = { answer ->
                androidAutoLog.d { "[$label] ok message_id=${answer.messageId}" }
                answer
            },
            onFailure = { t ->
                androidAutoLog.w(t) { "[$label] RPC failure: ${t.message}" }
                null
            },
        )

    fun play(id: String, extras: Bundle?) {
        if (!settingsRepository.sendspinEnabled.value) {
            androidAutoLog.w { "Local player disabled — ignoring play($id)." }
            return
        }
        // AI Radio station rows carry the station id, not a URI, so they must be routed before
        // the ParentRef parse below would drop them on its `uri` lookup.
        MediaIds.aiRadioStationOf(id)?.let { stationId ->
            scope.launch { playAiRadioOnLocalPlayer(stationId) }
            return
        }
        val parts = id.split("__")
        val uri = parts.getOrNull(1) ?: return
        // A bulk button carries its action in extras; a plain item tap resolves the per-kind
        // car default (encoded MediaType -> ItemKind). valueOf throws on unknown names — a stale
        // item or malformed bundle would crash the service — so every decode falls back silently.
        val explicit = extras?.getString(MediaIds.ACTION_KEY)
            ?.let { runCatching { DefaultClickOption.valueOf(it) }.getOrNull() }
        val action = explicit ?: parts.getOrNull(2)
            ?.let { runCatching { MediaType.valueOf(it) }.getOrNull() }
            ?.toItemKind()
            ?.let { settingsRepository.carPlayableClickActions.value.carTapAction(it) }
            ?: DefaultClickOption.PLAY_NOW

        // PLAY_FROM_HERE plays the parent container starting at this track (start_item). It's the
        // one action toCarDispatch can't express; resolve it here. Without a parent (flat lists:
        // search, For You, voice) it falls back to PLAY_NOW on the track itself.
        if (action == DefaultClickOption.PLAY_FROM_HERE) {
            val parentUri = extras?.getString(MediaIds.PARENT_URI_KEY)
            val itemId = parts.getOrNull(0)
            if (parentUri != null && itemId != null) {
                scope.launch {
                    dispatchToLocalPlayer(listOf(parentUri), QueueOption.REPLACE, startItem = itemId)
                }
            } else {
                scope.launch { dispatchToLocalPlayer(listOf(uri), QueueOption.REPLACE) }
            }
            return
        }

        val dispatch = action.toCarDispatch()
        scope.launch {
            dispatchToLocalPlayer(listOf(uri), dispatch.option, dispatch.endlessMixMode, shuffle = dispatch.shuffle)
        }
    }

    private fun rootTabItem(tabName: String, tabId: String): MediaItem =
        MediaItem(
            MediaDescriptionCompat.Builder()
                .setTitle(tabName)
                .setMediaId(tabId)
                .build(),
            MediaItem.FLAG_BROWSABLE,
        )

    private fun subListBrowsable(mediaType: MediaType, key: AutoSubList): MediaItem {
        val title = when (key) {
            AutoSubList.RECENT -> "Recent"
            AutoSubList.FAVORITES -> "Favorites"
            AutoSubList.NEW -> "New"
            AutoSubList.BY_NAME -> "By name"
        }
        val icon = when (key) {
            AutoSubList.FAVORITES -> R.drawable.baseline_favorite_24.toUri(context)
            else -> defaultIconUri
        }
        return MediaItem(
            MediaDescriptionCompat.Builder()
                .setTitle(title)
                .setMediaId(MediaIds.subListIdOf(mediaType, key))
                .setIconUri(icon)
                .build(),
            MediaItem.FLAG_BROWSABLE,
        )
    }

    private companion object {
        // Random-favorites pool size. 200 keeps the shuffle interesting without
        // overloading the play_media RPC payload for users with large libraries.
        const val RANDOM_POOL_SIZE = 200
    }
}

private const val PARENT_REF_PARAMS_COUNT = 4

private const val PARENT_REF_ITEM_ID_PARAM_INDEX = 0
private const val PARENT_REF_URI_PARAM_INDEX = 1
private const val PARENT_REF_PROVIDER_PARAM_INDEX = 3

internal object MediaIds {
    const val ROOT = "auto_lib_root"

    // Inert row shown at the root while the local player is disabled.
    const val LOCAL_PLAYER_OFF = "auto_lib_local_player_off"
    const val TAB_ARTISTS = "auto_lib_artists"
    const val TAB_ALBUMS = "auto_lib_albums"
    const val TAB_PLAYLISTS = "auto_lib_playlists"
    const val TAB_PODCASTS = "auto_lib_podcasts"
    const val TAB_RADIO = "auto_lib_radio"
    const val TAB_AUDIOBOOKS = "auto_lib_audiobooks"
    const val TAB_AI_RADIO = "auto_lib_ai_radio"
    const val TAB_HOME = "auto_lib_home"

    // Bulk-button extras carry the chosen DefaultClickAction.name so play() dispatches the
    // exact action the user configured (queue option or start-radio) rather than guessing.
    const val ACTION_KEY = "auto_click_action"

    // Carries the parent album/playlist URI on each track inside that drilldown, so a
    // PLAY_FROM_HERE tap can play the container starting from the tapped track (start_item).
    const val PARENT_URI_KEY = "auto_parent_uri"

    // `_` is taken by tab IDs and `__` by ParentRef; `|` keeps sub-list IDs
    // unambiguous against both (and against keys like BY_NAME that contain `_`).
    // Avoid `#` — some AA components treat mediaIds as URIs and `#` is the
    // fragment delimiter.
    private const val SUBLIST_SEP = '|'

    private val tabToType = mapOf(
        TAB_ARTISTS to MediaType.ARTIST,
        TAB_ALBUMS to MediaType.ALBUM,
        TAB_PLAYLISTS to MediaType.PLAYLIST,
        TAB_PODCASTS to MediaType.PODCAST,
        TAB_RADIO to MediaType.RADIO,
        TAB_AUDIOBOOKS to MediaType.AUDIOBOOK,
    )
    private val typeToTab = tabToType.entries.associate { (k, v) -> v to k }

    // A station id shares the sub-list separator on purpose: `parseSubListId` demands a known
    // tab id before the separator, so `auto_ai_station|<id>` can never be mistaken for one.
    private const val AI_STATION_PREFIX = "auto_ai_station$SUBLIST_SEP"

    // Same reasoning as AI_STATION_PREFIX. The suffix is the length-prefixed lazyListKey, so two
    // rows can never share an id. Rows are found by comparing ids, never by parsing one.
    private const val HOME_ROW_PREFIX = "auto_home_row$SUBLIST_SEP"

    fun tabMediaTypeOf(id: String): MediaType? = tabToType[id]
    fun tabIdOf(type: MediaType): String = typeToTab.getValue(type)

    /** AI Radio and Home have no [MediaType]: the category is the only key covering every tab. */
    fun tabIdOf(category: LibraryCategory): String = when (category) {
        LibraryCategory.AI_RADIO -> TAB_AI_RADIO
        LibraryCategory.HOME -> TAB_HOME
        else -> tabIdOf(checkNotNull(category.mediaType))
    }

    fun homeRowIdOf(folder: RecommendationFolder): String = HOME_ROW_PREFIX + folder.lazyListKey()

    fun isHomeRowId(id: String): Boolean = id.startsWith(HOME_ROW_PREFIX)

    fun aiRadioStationIdOf(stationId: String): String = AI_STATION_PREFIX + stationId

    fun aiRadioStationOf(id: String): String? =
        id.removePrefix(AI_STATION_PREFIX).takeIf { it != id }

    fun subListIdOf(type: MediaType, key: AutoSubList): String =
        "${tabIdOf(type)}$SUBLIST_SEP${key.name}"

    fun parseSubListId(id: String): Pair<MediaType, AutoSubList>? {
        val idx = id.indexOf(SUBLIST_SEP).takeIf { it >= 0 } ?: return null
        val type = tabMediaTypeOf(id.substring(0, idx)) ?: return null
        val key = runCatching { AutoSubList.valueOf(id.substring(idx + 1)) }.getOrNull()
            ?: return null
        return type to key
    }

    // A letter folder of a lettered sub-list: `<sub-list id>|<char code of the letter>`.
    // The char code keeps `#` (OTHER_BUCKET) and non-ASCII letters out of the media id.
    fun letterFolderIdOf(subListId: String, letter: String): String =
        "$subListId$SUBLIST_SEP${letter.first().code}"

    fun parseLetterFolderId(id: String): LetterFolderRef? {
        val (type, subList) = parseSubListId(id.substringBeforeLast(SUBLIST_SEP)) ?: return null
        if (subList !in LETTERED_SUB_LISTS) return null
        val code = id.substringAfterLast(SUBLIST_SEP).toIntOrNull()
            ?.takeIf { it in Char.MIN_VALUE.code..Char.MAX_VALUE.code } ?: return null
        return LetterFolderRef(type, subList, code.toChar().toString())
    }
}

internal data class LetterFolderRef(val mediaType: MediaType, val subList: AutoSubList, val letter: String)

/** One letter of a lettered sub-list: the rows, and the names that its folder row previews. */
internal data class LetterFolder(val key: String, val preview: String, val items: List<MediaItem>)

internal enum class AutoSubList { RECENT, FAVORITES, NEW, BY_NAME }

internal data class CacheEntry(val items: List<MediaItem>, val timestamp: Long)

internal data class ParentRef(
    val itemId: String,
    val uri: String,
    val type: MediaType,
    val provider: String,
) {
    fun subItemContext(): SubItemContext? = when (type) {
        MediaType.ARTIST -> SubItemContext.ARTIST_ALBUMS
        MediaType.ALBUM -> SubItemContext.ALBUM_TRACKS
        MediaType.PLAYLIST -> SubItemContext.PLAYLIST_ITEMS
        MediaType.PODCAST -> SubItemContext.PODCAST_EPISODES
        else -> null
    }

    companion object {
        fun parse(encoded: String): ParentRef? {
            val parts = encoded.split("__")
            if (parts.size != PARENT_REF_PARAMS_COUNT) return null
            val type = runCatching { MediaType.valueOf(parts[2]) }.getOrNull() ?: return null
            return ParentRef(
                parts[PARENT_REF_ITEM_ID_PARAM_INDEX],
                parts[PARENT_REF_URI_PARAM_INDEX],
                type,
                parts[PARENT_REF_PROVIDER_PARAM_INDEX],
            )
        }
    }
}

private fun SearchResult.toAutoMediaItems(
    factory: MediaItemFactory,
    defaultIconUri: Uri,
    episodeNumbers: EpisodeNumberFormat,
): List<MediaItem> = buildList {
    mapOf(
        tracks to "Tracks",
        artists to "Artists",
        albums to "Albums",
        playlists to "Playlists",
        radio to "Radio stations",
    ).forEach { (items, category) ->
        addAll(items.mapNotNull { it.toAutoMediaItem(factory, true, defaultIconUri, episodeNumbers, category) })
    }
}

private fun ServerMediaItem.toAutoMediaItem(
    factory: MediaItemFactory,
    allowBrowse: Boolean,
    defaultIconUri: Uri,
    episodeNumbers: EpisodeNumberFormat,
    category: String? = null,
): MediaItem? =
    factory.create(
        this,
    )?.takeIf { it.isPlayable }?.toAutoMediaItem(allowBrowse, defaultIconUri, episodeNumbers, category)

private fun AppMediaItem.toAutoMediaItem(
    allowBrowse: Boolean,
    defaultIconUri: Uri,
    episodeNumbers: EpisodeNumberFormat,
    category: String? = null,
    parentUri: String? = null,
): MediaItem {
    return MediaItem(
        toMediaDescription(defaultIconUri, category, parentUri, episodeNumbers = episodeNumbers),
        if (allowBrowse && mediaType.isBrowsableInAuto()) {
            MediaItem.FLAG_BROWSABLE
        } else {
            MediaItem.FLAG_PLAYABLE
        },
    )
}

private fun MediaType.isBrowsableInAuto(): Boolean = this in setOf(
    MediaType.ARTIST, MediaType.ALBUM, MediaType.PODCAST, MediaType.PLAYLIST,
)

fun @receiver:DrawableRes Int.toUri(context: Context): Uri = Uri.parse(
    ContentResolver.SCHEME_ANDROID_RESOURCE +
            "://" + context.resources.getResourcePackageName(this) +
            '/' + context.resources.getResourceTypeName(this) +
            '/' + context.resources.getResourceEntryName(this),
)

// [artworkUri] maps a server artwork URL onto a local content:// URI this process serves. A media
// host fetches icon URIs itself, in its own UID, so a raw server URL is unreachable to it whenever
// the app has routing the host does not. Injectable only so tests can assert the substitution.
fun AppMediaItem.toMediaDescription(
    defaultIconUri: Uri,
    category: String? = null,
    parentUri: String? = null,
    artworkUri: (String) -> Uri? = AndroidAutoArtwork::uriFor,
    episodeNumbers: EpisodeNumberFormat = EpisodeNumberFormat.SOURCE,
): MediaDescriptionCompat {
    return MediaDescriptionCompat.Builder()
        .setMediaId("${itemId}__${uri}__${mediaType}__$provider")
        .setTitle((if (favorite == true) "♥ " else "") + displayName)
        .setSubtitle(subtitleWith(episodeNumbers))
        .setMediaUri(uri?.let { Uri.parse(it) })
        .setIconUri(
            image(ImageType.THUMB)?.url?.let(artworkUri)
            ?: defaultIconUri,
        )
        .setExtras(
            Bundle().apply {
                putString(
                    MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE,
                    category,
                )
                parentUri?.let { putString(MediaIds.PARENT_URI_KEY, it) }
            },
        )
        .build()
}
