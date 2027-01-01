package io.music_assistant.client.ui.compose.item

import com.russhwolf.settings.MapSettings
import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.FakeItemDetailsAuthCoordinator
import io.music_assistant.client.data.FakeItemDetailsMainDataSource
import io.music_assistant.client.data.FakeItemDetailsServiceClient
import io.music_assistant.client.data.RecordingItemDetailsMediaItemRepository
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.Player
import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.data.model.client.PlayerType
import io.music_assistant.client.data.model.client.QueueOption
import io.music_assistant.client.data.model.client.SortField
import io.music_assistant.client.data.model.client.SortOffer
import io.music_assistant.client.data.model.client.SortOption
import io.music_assistant.client.data.model.client.SubItemContext
import io.music_assistant.client.data.model.client.items.Playlist
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.data.model.client.testPlaylist
import io.music_assistant.client.data.model.client.testTrack
import io.music_assistant.client.data.model.server.GrantedScopes
import io.music_assistant.client.data.model.server.ProviderMapping
import io.music_assistant.client.data.model.server.SERVER_2_11_SCHEMA
import io.music_assistant.client.data.play.PlayDispatcher
import io.music_assistant.client.data.play.PlayMode
import io.music_assistant.client.data.repository.BookmarkRepository
import io.music_assistant.client.data.repository.ItemRefresher
import io.music_assistant.client.data.repository.LibrarySortRepository
import io.music_assistant.client.data.repository.LyricsRepository
import io.music_assistant.client.data.repository.MediaItemChange
import io.music_assistant.client.data.repository.PlaylistTransfer
import io.music_assistant.client.data.repository.ProviderRepository
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.ui.compose.TestViewModels
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.utils.RecordingFileSharer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * From server 2.11 the server sorts the track listing of an album or a playlist, and a play request
 * of the page sends the same sort, so the queue plays the order that the page shows. The listing
 * loads again when the server announces a change of the playlist.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ItemDetailsViewModelTrackSortTest {
    private val viewModels = TestViewModels()

    private companion object {
        const val SERVER_2_10_SCHEMA = 65

        // The 2.11 playlist listing; the default (position) first.
        const val PLAYLIST_OPTIONS = """[
            {"field":"position","supports_direction":true,"default_direction":"asc","label_key":"position"},
            {"field":"timestamp_added","supports_direction":true,"default_direction":"desc","label_key":"timestamp_added"},
            {"field":"album_name","supports_direction":true,"default_direction":"asc","label_key":"album_name"},
            {"field":"duration","supports_direction":true,"default_direction":"asc","label_key":"duration"}
        ]"""

        val playlist = testPlaylist().copy(
            itemId = "1",
            uri = "library://playlist/1",
            providerMappings = listOf(ProviderMapping("1", "builtin", "builtin")),
        )

        // Not in position or name order, so a client-side sort would change it.
        val tracks = listOf(
            track("b", position = 2),
            track("c", position = 0),
            track("a", position = 1),
        )

        fun track(id: String, position: Int): Track =
            testTrack().copy(itemId = id, name = id, uri = "library://track/$id", position = position)
    }

    @AfterTest
    fun tearDown() {
        viewModels.clear()
        Dispatchers.resetMain()
    }

    private class Setup(
        val viewModel: ItemDetailsViewModel,
        val client: FakeItemDetailsServiceClient,
        val repository: RecordingItemDetailsMediaItemRepository,
        val settings: SettingsRepository,
    ) {
        fun trackRequests() = repository.requests.filter { it.command == APICommands.MUSIC_PLAYLISTS_PLAYLIST_TRACKS }

        fun playRequests() = client.sent.filter { it.command == APICommands.PLAYER_QUEUES_PLAY_MEDIA }
    }

    private fun TestScope.setup(
        schemaVersion: Int,
        settings: SettingsRepository = settings(),
        playlist: Playlist = Companion.playlist,
    ): Setup {
        val client = FakeItemDetailsServiceClient(schemaVersion, PLAYLIST_OPTIONS)
        val repository = RecordingItemDetailsMediaItemRepository(playlist, tracks)
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val viewModel = ItemDetailsViewModel(
            playDispatcher = PlayDispatcher(client, backgroundScope),
            mainDataSource = FakeItemDetailsMainDataSource(selectedPlayer = playerData()),
            settingsRepository = settings,
            mediaItemRepository = repository,
            providerRepository = ProviderRepository(client, backgroundScope),
            itemRefresher = ItemRefresher(repository, backgroundScope),
            authCoordinator = FakeItemDetailsAuthCoordinator(),
            lyricsRepository = LyricsRepository(repository, client, backgroundScope),
            playlistTransfer = PlaylistTransfer(client, RecordingFileSharer()),
            librarySortRepository = LibrarySortRepository(client),
            bookmarkRepository = BookmarkRepository(
                client,
                ProviderRepository(client, backgroundScope),
                MutableStateFlow(GrantedScopes.NONE),
            ),
            itemId = playlist.itemId,
            mediaType = MediaType.PLAYLIST,
            providerId = playlist.provider,
        )
        viewModels.add(viewModel)
        settle()
        return Setup(viewModel, client, repository, settings)
    }

    private fun settings() = SettingsRepository(MapSettings(), MapSettings())

    /** advanceUntilIdle leaves the work of backgroundScope, where the dispatcher sends; runCurrent runs it. */
    private fun TestScope.settle() {
        advanceUntilIdle()
        runCurrent()
    }

    private fun Request.arg(key: String) = args?.get(key)?.jsonPrimitive?.content

    /** The visible list derives on Dispatchers.Default, so it is awaited. */
    private suspend fun ItemDetailsViewModel.visibleIds() =
        state.first { it.playableItemsState is DataState.Data }.playableItemsState.dataOrNull.orEmpty().map { it.itemId }

    @Test
    fun server210KeepsTheFixedOrderAndSendsNoSort() = runTest {
        val setup = setup(SERVER_2_10_SCHEMA)

        assertTrue(setup.client.sent.none { it.command == APICommands.MUSIC_SORT_OPTIONS })
        assertNull(setup.trackRequests().single().arg("sort_field"))
        assertNull(setup.viewModel.state.value.playableItemsSortOffers)
        assertEquals(listOf("c", "a", "b"), setup.viewModel.visibleIds())

        setup.viewModel.onPlayClick(PlayMode(QueueOption.REPLACE))
        settle()

        assertNull(setup.playRequests().single().arg("sort_field"))
    }

    @Test
    fun server211LoadsTheStoredSortAndKeepsTheServerOrder() = runTest {
        val settings = settings().apply {
            setListingSort(SubItemContext.PLAYLIST_ITEMS, SortOption(SortField.ALBUM_NAME, descending = true))
        }
        val setup = setup(SERVER_2_11_SCHEMA, settings)

        val request = setup.trackRequests().single()
        assertEquals("album_name", request.arg("sort_field"))
        assertEquals("desc", request.arg("sort_direction"))
        val expected = SortOption(SortField.ALBUM_NAME, descending = true)
        assertEquals(expected, setup.viewModel.state.value.playableItemsSortOption)
        assertEquals(
            listOf(
                SortOffer(SortField.POSITION),
                SortOffer(SortField.DATE_ADDED, defaultDescending = true),
                SortOffer(SortField.ALBUM_NAME),
                SortOffer(SortField.DURATION),
            ),
            setup.viewModel.state.value.playableItemsSortOffers,
        )
        assertEquals(listOf("b", "c", "a"), setup.viewModel.visibleIds())
    }

    @Test
    fun server211StartsInTheServerDefaultWithoutAStoredSort() = runTest {
        val setup = setup(SERVER_2_11_SCHEMA)

        assertEquals("position", setup.trackRequests().single().arg("sort_field"))
        assertEquals(SortOption(SortField.POSITION), setup.viewModel.state.value.playableItemsSortOption)
    }

    @Test
    fun aSortChangeLoadsTheListingAgainAndIsStored() = runTest {
        val setup = setup(SERVER_2_11_SCHEMA)
        val duration = SortOption(SortField.DURATION, descending = true)

        setup.viewModel.onPlayableItemsSortChanged(SubItemContext.PLAYLIST_ITEMS, duration)
        settle()

        assertEquals(listOf("position", "duration"), setup.trackRequests().map { it.arg("sort_field") })
        assertEquals(duration, setup.settings.getListingSort(SubItemContext.PLAYLIST_ITEMS))
        assertEquals(duration, setup.viewModel.state.value.playableItemsSortOption)
    }

    @Test
    fun playingThePageSendsTheShownSort() = runTest {
        val setup = setup(SERVER_2_11_SCHEMA)
        setup.viewModel.onPlayableItemsSortChanged(SubItemContext.PLAYLIST_ITEMS, SortOption(SortField.DURATION))
        settle()

        setup.viewModel.onPlayClick(PlayMode(QueueOption.REPLACE))
        settle()

        val request = setup.playRequests().single()
        assertEquals("duration", request.arg("sort_field"))
        assertEquals("asc", request.arg("sort_direction"))
    }

    @Test
    fun playingFromATrackSendsTheSortOfThePlaylist() = runTest {
        val setup = setup(SERVER_2_11_SCHEMA)

        setup.viewModel.onPlayClick(tracks.first(), PlayMode(QueueOption.REPLACE, fromHereInParent = true))
        settle()

        val request = setup.playRequests().single()
        assertEquals("b", request.arg("start_item"))
        assertEquals("position", request.arg("sort_field"))
    }

    @Test
    fun playingOneTrackSendsNoSort() = runTest {
        val setup = setup(SERVER_2_11_SCHEMA)

        setup.viewModel.onPlayClick(tracks.first(), PlayMode(QueueOption.NEXT))
        settle()

        assertNull(setup.playRequests().single().arg("sort_field"))
    }

    @Test
    fun aPlaylistUpdateLoadsTheTracksAgainAndKeepsTheListOnScreen() = runTest {
        val setup = setup(SERVER_2_11_SCHEMA)
        setup.viewModel.visibleIds()
        var blanked = false
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            setup.viewModel.state.collect { if (it.playableItemsState !is DataState.Data) blanked = true }
        }

        setup.repository.subItems = listOf(track("c", position = 0))
        repeat(3) { setup.repository.publishLocalChange(updated(playlist)) }
        settle()

        setup.viewModel.state.first { state -> state.playableItemsState.dataOrNull?.map { it.itemId } == listOf("c") }
        assertFalse(blanked)
        setup.viewModel.onPlayableItemsQueryChanged("no such track")
        val filtered = setup.viewModel.state.first { it.playableItemsState.dataOrNull?.isEmpty() == true }
        assertEquals(listOf("c"), filtered.listedPlayableItems?.map { it.itemId })
        assertEquals(2, setup.trackRequests().size)
    }

    @Test
    fun aFailedReloadKeepsTheTracks() = runTest {
        val setup = setup(SERVER_2_11_SCHEMA)
        setup.viewModel.visibleIds()

        setup.repository.subItems = null
        setup.repository.publishLocalChange(updated(playlist))
        settle()

        assertEquals(2, setup.trackRequests().size)
        assertEquals(listOf("b", "c", "a"), setup.viewModel.visibleIds())
    }

    @Test
    fun anUpdateOfAnotherOrADynamicPlaylistLoadsNothing() = runTest {
        val other = playlist.copy(itemId = "2", providerMappings = listOf(ProviderMapping("2", "builtin", "builtin")))
        val setup = setup(SERVER_2_11_SCHEMA)
        setup.repository.publishLocalChange(updated(other))
        settle()
        assertEquals(1, setup.trackRequests().size)

        val dynamic = playlist.copy(isDynamic = true)
        val dynamicSetup = setup(SERVER_2_11_SCHEMA, playlist = dynamic)
        dynamicSetup.repository.publishLocalChange(updated(dynamic))
        settle()
        assertEquals(1, dynamicSetup.trackRequests().size)
    }

    private fun updated(item: Playlist) = MediaItemChange.Updated(item, carriesFavorite = false)

    private fun playerData() = PlayerData(
        player = Player(
            id = "player-1",
            name = "Player",
            provider = "test",
            type = PlayerType.PLAYER,
            isListed = true,
            isAvailable = true,
            needsSetup = false,
            canSetVolume = false,
            canPower = false,
            isPowered = true,
            volumeLevel = null,
            volumeControl = null,
            volumeMuted = false,
            canMute = false,
            queueId = "queue-1",
            isPlaying = false,
            isAnnouncing = false,
            canGroupWith = null,
            groupMembers = null,
            staticGroupMembers = null,
            activeGroup = null,
            syncedTo = null,
            groupVolume = null,
            groupVolumeMuted = false,
            currentMedia = null,
        ),
        queue = DataState.NoData(),
        parentBind = null,
        childrenBinds = emptyList(),
    )
}
