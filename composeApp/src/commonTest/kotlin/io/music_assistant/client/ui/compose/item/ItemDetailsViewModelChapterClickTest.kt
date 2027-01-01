package io.music_assistant.client.ui.compose.item

import com.russhwolf.settings.MapSettings
import io.music_assistant.client.api.APICommands
import io.music_assistant.client.data.FakeItemDetailsAuthCoordinator
import io.music_assistant.client.data.FakeItemDetailsMainDataSource
import io.music_assistant.client.data.FakeItemDetailsServiceClient
import io.music_assistant.client.data.RecordingItemDetailsMediaItemRepository
import io.music_assistant.client.data.model.client.Chapter
import io.music_assistant.client.data.model.client.Metadata
import io.music_assistant.client.data.model.client.PlayerDataFixtures
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Audiobook
import io.music_assistant.client.data.model.client.testAudiobook
import io.music_assistant.client.data.model.client.testPodcastEpisode
import io.music_assistant.client.data.model.server.GrantedScopes
import io.music_assistant.client.data.model.server.PlayMediaSupport
import io.music_assistant.client.data.play.PlayDispatcher
import io.music_assistant.client.data.repository.BookmarkRepository
import io.music_assistant.client.data.repository.ItemRefresher
import io.music_assistant.client.data.repository.LibrarySortRepository
import io.music_assistant.client.data.repository.LyricsRepository
import io.music_assistant.client.data.repository.PlaylistTransfer
import io.music_assistant.client.data.repository.ProviderRepository
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.ui.compose.TestViewModels
import io.music_assistant.client.utils.RecordingFileSharer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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

@OptIn(ExperimentalCoroutinesApi::class)
class ItemDetailsViewModelChapterClickTest {
    private val viewModels = TestViewModels()

    private val chapters = listOf(
        Chapter(position = 1, name = "Intro", start = 0.0, end = 60.0),
        Chapter(position = 2, name = "Middle", start = 60.0, end = 120.0),
        Chapter(position = 3, name = "End", start = 120.0, end = 180.0),
    )

    @AfterTest
    fun tearDown() {
        viewModels.clear()
        Dispatchers.resetMain()
    }

    private fun TestScope.createViewModel(
        item: AppMediaItem,
        playMediaSupport: PlayMediaSupport = PlayMediaSupport.ALL,
    ): Pair<ItemDetailsViewModel, FakeItemDetailsServiceClient> {
        val client = FakeItemDetailsServiceClient()
        val repository = RecordingItemDetailsMediaItemRepository(item)
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val viewModel = ItemDetailsViewModel(
            playDispatcher = PlayDispatcher(client, backgroundScope),
            mainDataSource = FakeItemDetailsMainDataSource(
                selectedPlayer = with(PlayerDataFixtures) { playerData() },
                playMediaSupport = MutableStateFlow(playMediaSupport),
            ),
            settingsRepository = SettingsRepository(MapSettings(), MapSettings()),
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
            itemId = item.itemId,
            mediaType = item.mediaType,
            providerId = item.provider,
        )
        viewModels.add(viewModel)
        advanceUntilIdle()
        runCurrent()
        return viewModel to client
    }

    @Test
    fun podcastEpisodeChapterClickStartsAtTheChapterPosition() = runTest {
        val episode = testPodcastEpisode(fullyPlayed = false, resumePositionMs = 75_000).copy(
            uri = "test://podcast_episode/id",
            metadata = Metadata(
                explicit = false,
                images = emptyList(),
                releaseDate = null,
                chapters = chapters,
                lyrics = null,
                lrcLyrics = null,
            ),
            duration = 180.0,
        )
        val (viewModel, client) = createViewModel(episode)

        viewModel.onChapterClick(chapters[1])
        advanceUntilIdle()
        runCurrent()

        val args = client.sent.last { it.command == APICommands.PLAYER_QUEUES_PLAY_MEDIA }.args!!
        assertEquals("60.0", args["start_position"]?.jsonPrimitive?.content)
        assertNull(args["start_item"])
    }

    @Test
    fun podcastChapterTabIsHiddenAndNoStartPositionIsSentWithoutServerSupport() = runTest {
        val episode = testPodcastEpisode().copy(
            uri = "test://podcast_episode/id",
            metadata = Metadata(
                explicit = false,
                images = emptyList(),
                releaseDate = null,
                chapters = chapters,
                lyrics = null,
                lrcLyrics = null,
            ),
            duration = 180.0,
        )
        val (viewModel, client) = createViewModel(episode, PlayMediaSupport.NONE)

        assertFalse(ItemDetailsTab.CHAPTERS in viewModel.state.value.tabs)
        viewModel.onChapterClick(chapters[1])
        advanceUntilIdle()
        runCurrent()

        assertTrue(client.sent.none { it.command == APICommands.PLAYER_QUEUES_PLAY_MEDIA })
    }

    @Test
    fun audiobookChapterClickSendsTheChapterAsStartItem() = runTest {
        val book: Audiobook = testAudiobook().copy(
            uri = "library://audiobook/id",
            chapters = chapters,
            duration = 180.0,
        )
        val (viewModel, client) = createViewModel(book)

        viewModel.onChapterClick(chapters[1])
        advanceUntilIdle()
        runCurrent()

        val args = client.sent.last { it.command == APICommands.PLAYER_QUEUES_PLAY_MEDIA }.args!!
        assertEquals("2", args["start_item"]?.jsonPrimitive?.content)
        assertNull(args["start_position"])
    }
}
