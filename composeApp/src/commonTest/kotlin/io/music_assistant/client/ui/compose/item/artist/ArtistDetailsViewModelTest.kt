package io.music_assistant.client.ui.compose.item.artist

import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.FakeItemDetailsServiceClient
import io.music_assistant.client.data.FakePreferencesClient
import io.music_assistant.client.data.RecordingItemDetailsMediaItemRepository
import io.music_assistant.client.data.UserPreferences
import io.music_assistant.client.data.model.client.AlbumType
import io.music_assistant.client.data.model.client.AppMediaItemFixtures
import io.music_assistant.client.data.model.client.RowsConfig
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Artist
import io.music_assistant.client.data.model.server.ProviderMapping
import io.music_assistant.client.data.model.server.SERVER_2_11_SCHEMA
import io.music_assistant.client.data.model.server.ServerMediaItem
import io.music_assistant.client.data.model.server.ServerProviderInstance
import io.music_assistant.client.data.repository.MediaItemChange
import io.music_assistant.client.data.repository.MediaItemRepository
import io.music_assistant.client.data.repository.ProviderRepository
import io.music_assistant.client.ui.compose.common.DataState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Top tracks row of an artist without a top-tracks listing, see #1481. */
@OptIn(ExperimentalCoroutinesApi::class)
class ArtistDetailsViewModelTest {
    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * Answers each list request by command, so a test can tell the top-tracks listing and the
     * artist's own tracks apart; every other member comes from [base].
     */
    private class RowsRepository(
        private val rows: Map<String, List<AppMediaItem>>,
        base: MediaItemRepository,
    ) : MediaItemRepository by base {
        val requests = mutableListOf<Request>()
        val commands get() = requests.map { it.command }

        override suspend fun fetchMediaItems(request: Request): Result<List<AppMediaItem>> {
            requests += request
            return Result.success(rows[request.command].orEmpty())
        }
    }

    /** Answers the release listings by provider, so a test can tell the library and a provider apart. */
    private class ReleasesRepository(
        private val releases: Map<String, List<AppMediaItem>>,
        base: MediaItemRepository,
    ) : MediaItemRepository by base {
        val requests = mutableListOf<Request>()

        override suspend fun fetchMediaItems(request: Request): Result<List<AppMediaItem>> {
            requests += request
            return Result.success(
                request.takeIf { it.command == APICommands.MUSIC_ARTISTS_ARTIST_ALBUMS }
                    ?.let { releases[it.args?.get("provider_instance_id_or_domain")?.jsonPrimitive?.content] }
                    .orEmpty(),
            )
        }
    }

    /** Answers each discography request after the first only when [release] completes. */
    private class SlowDiscographyRepository(
        private val releases: List<AppMediaItem>,
        base: MediaItemRepository,
    ) : MediaItemRepository by base {
        val release = CompletableDeferred<Unit>()
        private var answered = 0

        override suspend fun fetchMediaItems(request: Request): Result<List<AppMediaItem>> {
            if (request.command != APICommands.MUSIC_ARTISTS_DISCOGRAPHY) return Result.success(emptyList())
            if (answered++ > 0) release.await()
            return Result.success(releases)
        }
    }

    private fun strings(vararg values: String) = JsonArray(values.map(::JsonPrimitive))

    private fun albumTypes(request: Request): List<String> =
        request.args?.get("album_types")?.jsonArray.orEmpty().map { it.jsonPrimitive.content }

    private fun libraryArtist() =
        AppMediaItemFixtures.artist(itemId = "1").copy(provider = ServerMediaItem.LIBRARY_PROVIDER)

    private fun track(name: String, year: Int?) =
        AppMediaItemFixtures.track(name = name, album = AppMediaItemFixtures.album(year = year))

    private suspend fun TestScope.viewModel(
        artist: Artist,
        repository: MediaItemRepository,
        preferences: FakePreferencesClient = FakePreferencesClient(),
        schemaVersion: Int = 15,
        providers: List<ServerProviderInstance>? = null,
    ) = ArtistDetailsViewModel(
        artist = artist,
        mediaItemRepository = repository,
        // The app-wide repository holds its list before a page opens.
        providerRepository = ProviderRepository(FakeItemDetailsServiceClient(providers = providers), backgroundScope)
            .also { runCurrent() },
        userPreferences = UserPreferences(preferences).apply { refresh() },
        schemaVersion = { schemaVersion },
    )

    @Test
    fun `a library artist without top tracks shows its own tracks newest first`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val artist = libraryArtist()
        val repository = RowsRepository(
            mapOf(
                APICommands.MUSIC_ARTISTS_ARTIST_TRACKS to listOf(track("old", 2001), track("new", 2024)),
            ),
            RecordingItemDetailsMediaItemRepository(artist),
        )

        val viewModel = viewModel(artist, repository)
        runCurrent()

        val section = (viewModel.topTracks.section.value as DataState.Data).data
        assertEquals(listOf("new", "old"), section.items.map { it.name })
        assertContains(repository.commands, APICommands.MUSIC_ARTISTS_ARTIST_TRACKS)
    }

    @Test
    fun `a provider artist gets no fallback and an empty row`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val artist = AppMediaItemFixtures.artist(itemId = "prov")
        val repository = RowsRepository(
            mapOf(APICommands.MUSIC_ARTISTS_ARTIST_TRACKS to listOf(track("x", 2020))),
            RecordingItemDetailsMediaItemRepository(artist),
        )

        val viewModel = viewModel(artist, repository)
        runCurrent()

        assertFalse(APICommands.MUSIC_ARTISTS_ARTIST_TRACKS in repository.commands)
        val state = viewModel.topTracks.section.value
        assertTrue(state !is DataState.Data || state.data.items.isEmpty())
    }

    @Test
    fun `a row that the user hides does not load`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val artist = libraryArtist()
        val repository = RowsRepository(emptyMap(), RecordingItemDetailsMediaItemRepository(artist))
        val preferences = buildJsonObject {
            put(RowsConfig.ARTIST_KEY, buildJsonObject { put("hidden", strings("top_tracks")) })
        }

        val viewModel = viewModel(artist, repository, FakePreferencesClient(preferences))
        runCurrent()

        assertFalse(ArtistRow.TOP_TRACKS in viewModel.visibleRows.value)
        assertFalse(APICommands.MUSIC_ARTISTS_TOP_TRACKS in repository.commands)
        assertFalse(APICommands.MUSIC_ARTISTS_ARTIST_TRACKS in repository.commands)
        assertContains(repository.commands, APICommands.MUSIC_ARTISTS_ARTIST_ALBUMS)
    }

    @Test
    fun `each discography row asks for and shows its own release types`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val artist = libraryArtist()
        val album = AppMediaItemFixtures.album(name = "studio").copy(albumType = AlbumType.ALBUM)
        val live = AppMediaItemFixtures.album(name = "live").copy(albumType = AlbumType.LIVE)
        val ep = AppMediaItemFixtures.album(name = "ep").copy(albumType = AlbumType.EP)
        // Like a server without `album_types`, the answer holds every type.
        val repository = RowsRepository(
            mapOf(APICommands.MUSIC_ARTISTS_DISCOGRAPHY to listOf(album, live, ep)),
            RecordingItemDetailsMediaItemRepository(artist),
        )
        val preferences = buildJsonObject {
            put(
                UserPreferences.ARTIST_DISCOGRAPHY_TYPES,
                buildJsonObject { put("discography", strings("ep", "album")) },
            )
        }

        val viewModel = viewModel(artist, repository, FakePreferencesClient(preferences), SERVER_2_11_SCHEMA)
        runCurrent()

        val first = (viewModel.discography.section.value as DataState.Data).data
        val second = (viewModel.discographySecond.section.value as DataState.Data).data
        assertEquals(listOf("studio", "ep"), first.items.map { it.name })
        assertEquals(listOf("live"), second.items.map { it.name })
        assertEquals(
            listOf(listOf("album", "ep"), listOf("live")),
            repository.requests.filter { it.command == APICommands.MUSIC_ARTISTS_DISCOGRAPHY }.map(::albumTypes),
        )
    }

    @Test
    fun `a saved release source shows on load and the picker saves or clears it`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val artist = libraryArtist()
        val inLibrary = AppMediaItemFixtures.album(name = "in library").copy(albumType = AlbumType.ALBUM)
        val onProvider = AppMediaItemFixtures.album(name = "on provider").copy(albumType = AlbumType.ALBUM)
        val providerInstance = artist.providerMappings.orEmpty().first().providerInstance
        val repository = ReleasesRepository(
            mapOf(ServerMediaItem.LIBRARY_PROVIDER to listOf(inLibrary), providerInstance to listOf(onProvider)),
            RecordingItemDetailsMediaItemRepository(artist),
        )
        val client = FakePreferencesClient(
            buildJsonObject {
                put(UserPreferences.ARTIST_ROW_SOURCES, buildJsonObject { put("albums", providerInstance) })
            },
        )

        val viewModel = viewModel(artist, repository, client, providers = listOf(musicProvider(providerInstance)))
        runCurrent()

        val loaded = (viewModel.albums.section.value as DataState.Data).data
        assertEquals(listOf("on provider"), loaded.items.map { it.name })
        // The saved source shows the answer of the fetch that found the sources: one request each.
        assertEquals(2, repository.requests.count { it.command == APICommands.MUSIC_ARTISTS_ARTIST_ALBUMS })
        val options = checkNotNull(loaded.providerFilter).options
        assertEquals(RowSourceChoice.Automatic, options.first())

        viewModel.albums.select(RowSourceChoice.Automatic)
        runCurrent()
        assertEquals(listOf("in library"), albumNames(viewModel))
        assertEquals(JsonObject(emptyMap()), savedSources(client))

        viewModel.albums.select(options.last())
        runCurrent()
        assertEquals(listOf("on provider"), albumNames(viewModel))
        assertEquals(providerInstance, savedSources(client)?.get("albums")?.jsonPrimitive?.content)
    }

    @Test
    fun `release rows ask only the visible providers that list artist albums`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val mappings = listOf(
            ProviderMapping("t1", "tidal", "tidal-1"),
            ProviderMapping("t2", "tidal", "tidal-1"),
            ProviderMapping("f1", "filesystem_local", "fs-1"),
            ProviderMapping("s1", "spotify", "spotify-1"),
        )
        val artist = AppMediaItemFixtures.artist(itemId = "1", providerMappings = mappings)
            .copy(provider = ServerMediaItem.LIBRARY_PROVIDER)
        val repository = ReleasesRepository(emptyMap(), RecordingItemDetailsMediaItemRepository(artist))
        // tidal-1 is hidden from the user; fs-1 is visible but has no artist releases listing.
        val providers = listOf(musicProvider("spotify-1"), musicProvider("fs-1", releases = false))

        viewModel(artist, repository, providers = providers)
        runCurrent()

        assertEquals(
            listOf(ServerMediaItem.LIBRARY_PROVIDER, "spotify-1"),
            repository.requests.filter { it.command == APICommands.MUSIC_ARTISTS_ARTIST_ALBUMS }
                .map { it.args?.get("provider_instance_id_or_domain")?.jsonPrimitive?.content },
        )
    }

    @Test
    fun `edit mode saves the edit in one write and keeps a change from the web`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val artist = libraryArtist()
        val client = FakePreferencesClient()
        val viewModel = viewModel(artist, emptyRows(artist), client)
        runCurrent()

        viewModel.startEditing()
        viewModel.setRowVisible(ArtistRow.TOP_TRACKS, false)
        viewModel.moveRow(ArtistRow.SINGLES_EPS, ArtistRow.ALBUMS)
        assertEquals(
            listOf(ArtistRow.SINGLES_EPS to true, ArtistRow.ALBUMS to true, ArtistRow.TOP_TRACKS to false),
            viewModel.editedRows.value,
        )
        // The web hides a row that this client does not render while the user edits.
        client.serverPreferences = buildJsonObject {
            put(RowsConfig.ARTIST_KEY, buildJsonObject { put("hidden", strings("bio")) })
        }
        viewModel.saveEditing()
        runCurrent()

        assertEquals(null, viewModel.editedRows.value)
        assertEquals(1, client.updates.size)
        assertEquals(listOf("bio", "top_tracks"), hiddenRows(client))
        assertEquals(listOf(ArtistRow.SINGLES_EPS, ArtistRow.ALBUMS), viewModel.visibleRows.value)
    }

    @Test
    fun `cancel drops the edit and writes nothing`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val artist = libraryArtist()
        val client = FakePreferencesClient()
        val viewModel = viewModel(artist, emptyRows(artist), client)
        runCurrent()

        viewModel.startEditing()
        viewModel.setRowVisible(ArtistRow.TOP_TRACKS, false)
        viewModel.cancelEditing()
        runCurrent()

        assertEquals(null, viewModel.editedRows.value)
        assertTrue(client.updates.isEmpty())
        assertContains(viewModel.visibleRows.value, ArtistRow.TOP_TRACKS)
    }

    @Test
    fun `the second discography row hides with the first and gets no entry of its own`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val artist = libraryArtist()
        val client = FakePreferencesClient()
        val repository = emptyRows(artist)
        val viewModel = viewModel(artist, repository, client, SERVER_2_11_SCHEMA)
        runCurrent()

        viewModel.startEditing()
        viewModel.setRowVisible(ArtistRow.DISCOGRAPHY, false)
        assertEquals(false, viewModel.editedRows.value?.toMap()?.get(ArtistRow.DISCOGRAPHY_SECOND))
        viewModel.saveEditing()
        runCurrent()

        assertEquals(listOf("discography"), hiddenRows(client))
        assertFalse(ArtistRow.DISCOGRAPHY_SECOND in viewModel.visibleRows.value)
    }

    @Test
    fun `reset clears the layout the sources and the types in one write`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val artist = libraryArtist()
        val client = FakePreferencesClient(
            buildJsonObject {
                put(RowsConfig.ARTIST_KEY, buildJsonObject { put("hidden", strings("top_tracks")) })
                put(UserPreferences.ARTIST_ROW_SOURCES, buildJsonObject { put("albums", "library") })
                put(UserPreferences.ARTIST_DISCOGRAPHY_TYPES, buildJsonObject { put("discography", strings("ep")) })
                put("theme", "dark")
            },
        )
        val viewModel = viewModel(artist, emptyRows(artist), client)
        runCurrent()

        viewModel.startEditing()
        viewModel.resetRows()
        runCurrent()

        assertEquals(null, viewModel.editedRows.value)
        assertEquals(1, client.updates.size)
        val saved = client.updates.last()
        assertEquals(strings(), savedRows(client)?.get("hidden"))
        assertEquals(JsonObject(emptyMap()), saved[UserPreferences.ARTIST_ROW_SOURCES])
        assertEquals(JsonNull, saved[UserPreferences.ARTIST_DISCOGRAPHY_TYPES])
        assertEquals(JsonPrimitive("dark"), saved["theme"])
        assertContains(viewModel.visibleRows.value, ArtistRow.TOP_TRACKS)
    }

    @Test
    fun `a ticked release type is saved and the discography row loads it`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val artist = libraryArtist()
        val client = FakePreferencesClient()
        val repository = emptyRows(artist)
        val viewModel = viewModel(artist, repository, client, SERVER_2_11_SCHEMA)
        runCurrent()

        viewModel.toggleDiscographyType(ArtistRow.DISCOGRAPHY, AlbumType.EP)
        runCurrent()

        val saved = client.updates.last()[UserPreferences.ARTIST_DISCOGRAPHY_TYPES]?.jsonObject
        assertEquals(strings("album", "ep"), saved?.get("discography"))
        assertEquals(
            listOf("album", "ep"),
            repository.requests.last { it.command == APICommands.MUSIC_ARTISTS_DISCOGRAPHY }.let(::albumTypes),
        )
    }

    @Test
    fun `a discography row keeps its releases while other types load`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val artist = libraryArtist()
        val album = AppMediaItemFixtures.album(name = "album").copy(albumType = AlbumType.ALBUM)
        val repository = SlowDiscographyRepository(listOf(album), RecordingItemDetailsMediaItemRepository(artist))
        val viewModel = viewModel(artist, repository, FakePreferencesClient(), SERVER_2_11_SCHEMA)
        runCurrent()

        viewModel.toggleDiscographyType(ArtistRow.DISCOGRAPHY, AlbumType.EP)
        runCurrent()

        // A Loading row drops its header, and with it the open type menu.
        assertEquals(listOf("album"), discographyNames(viewModel))
        // The picker ticks the saved types before their releases load.
        assertEquals(listOf(AlbumType.ALBUM, AlbumType.EP), viewModel.discography.types.value)
        repository.release.complete(Unit)
        runCurrent()
        assertEquals(listOf("album"), discographyNames(viewModel))
    }

    @Test
    fun `an update that makes the artist a library artist shows and loads the library rows`() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val providerArtist = AppMediaItemFixtures.artist(itemId = "1")
        val changes = MutableSharedFlow<MediaItemChange>(extraBufferCapacity = 1)
        val rows = emptyRows(providerArtist)
        val viewModel = viewModel(
            providerArtist,
            object : MediaItemRepository by rows {
                override val itemChanges = changes
            },
            schemaVersion = SERVER_2_11_SCHEMA,
        )
        runCurrent()
        assertFalse(ArtistRow.APPEARS_ON in viewModel.visibleRows.value)

        changes.emit(MediaItemChange.Updated(libraryArtist()))
        runCurrent()

        assertContains(viewModel.visibleRows.value, ArtistRow.APPEARS_ON)
        assertContains(rows.commands, APICommands.MUSIC_ARTISTS_ARTIST_APPEARS_ON)
    }

    private fun musicProvider(instanceId: String, releases: Boolean = true) = ServerProviderInstance(
        instanceId = instanceId,
        name = instanceId,
        domain = instanceId,
        type = "music",
        supportedFeatures = if (releases) listOf(ARTIST_ALBUMS_FEATURE) else emptyList(),
    )

    private fun discographyNames(viewModel: ArtistDetailsViewModel) =
        (viewModel.discography.section.value as DataState.Data).data.items.map { it.name }

    private fun emptyRows(artist: Artist) = RowsRepository(emptyMap(), RecordingItemDetailsMediaItemRepository(artist))

    private fun hiddenRows(client: FakePreferencesClient) =
        savedRows(client)?.get("hidden")?.jsonArray?.map { it.jsonPrimitive.content }

    private fun savedRows(client: FakePreferencesClient) = client.updates.last()[RowsConfig.ARTIST_KEY]?.jsonObject

    private fun savedSources(client: FakePreferencesClient) =
        client.updates.last()[UserPreferences.ARTIST_ROW_SOURCES]?.jsonObject

    private fun albumNames(viewModel: ArtistDetailsViewModel) =
        (viewModel.albums.section.value as DataState.Data).data.items.map { it.name }
}
