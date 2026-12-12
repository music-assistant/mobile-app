package io.music_assistant.client.ui.compose.item.artist

import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.FakeItemDetailsServiceClient
import io.music_assistant.client.data.RecordingItemDetailsMediaItemRepository
import io.music_assistant.client.data.model.client.AppMediaItemFixtures
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Artist
import io.music_assistant.client.data.model.server.ServerMediaItem
import io.music_assistant.client.data.repository.MediaItemRepository
import io.music_assistant.client.data.repository.ProviderRepository
import io.music_assistant.client.ui.compose.common.DataState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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
        val commands = mutableListOf<String>()

        override suspend fun fetchMediaItems(request: Request): Result<List<AppMediaItem>> {
            commands += request.command
            return Result.success(rows[request.command].orEmpty())
        }
    }

    private fun libraryArtist() =
        AppMediaItemFixtures.artist(itemId = "1").copy(provider = ServerMediaItem.LIBRARY_PROVIDER)

    private fun track(name: String, year: Int?) =
        AppMediaItemFixtures.track(name = name, album = AppMediaItemFixtures.album(year = year))

    private fun TestScope.viewModel(artist: Artist, repository: MediaItemRepository) =
        ArtistDetailsViewModel(
            artist = artist,
            mediaItemRepository = repository,
            providerRepository = ProviderRepository(FakeItemDetailsServiceClient(), backgroundScope),
            schemaVersion = { 15 },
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
}
