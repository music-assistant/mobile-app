package io.music_assistant.client.ui.compose.item

import com.russhwolf.settings.MapSettings
import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.FakeItemDetailsAuthCoordinator
import io.music_assistant.client.data.FakeItemDetailsMainDataSource
import io.music_assistant.client.data.FakeItemDetailsServiceClient
import io.music_assistant.client.data.RecordingItemDetailsMediaItemRepository
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Audiobook
import io.music_assistant.client.data.model.client.items.MediaCollection
import io.music_assistant.client.data.model.client.testAudiobook
import io.music_assistant.client.data.model.server.GrantedScopes
import io.music_assistant.client.data.model.server.ServerCollectionMembership
import io.music_assistant.client.data.model.server.ServerMetadata
import io.music_assistant.client.data.play.PlayDispatcher
import io.music_assistant.client.data.repository.BookmarkRepository
import io.music_assistant.client.data.repository.ItemRefresher
import io.music_assistant.client.data.repository.LibrarySortRepository
import io.music_assistant.client.data.repository.LyricsRepository
import io.music_assistant.client.data.repository.MediaItemChange
import io.music_assistant.client.data.repository.MediaItemRepository
import io.music_assistant.client.data.repository.PlaylistTransfer
import io.music_assistant.client.data.repository.ProviderRepository
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.ui.compose.TestViewModels
import io.music_assistant.client.utils.RecordingFileSharer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ItemDetailsViewModelSeriesTest {
    private val viewModels = TestViewModels()

    @AfterTest
    fun tearDown() {
        viewModels.clear()
        Dispatchers.resetMain()
    }

    private fun TestScope.createViewModel(
        book: Audiobook,
        repository: MediaItemRepository,
    ): ItemDetailsViewModel {
        val apiClient = FakeItemDetailsServiceClient()

        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))

        return ItemDetailsViewModel(
            playDispatcher = PlayDispatcher(apiClient, backgroundScope),
            mainDataSource = FakeItemDetailsMainDataSource(),
            settingsRepository = SettingsRepository(MapSettings(), MapSettings()),
            mediaItemRepository = repository,
            providerRepository = ProviderRepository(apiClient, backgroundScope),
            itemRefresher = ItemRefresher(repository, backgroundScope),
            authCoordinator = FakeItemDetailsAuthCoordinator(),
            lyricsRepository = LyricsRepository(repository, apiClient, backgroundScope),
            playlistTransfer = PlaylistTransfer(apiClient, RecordingFileSharer()),
            librarySortRepository = LibrarySortRepository(apiClient),
            bookmarkRepository = BookmarkRepository(
                apiClient,
                ProviderRepository(apiClient, backgroundScope),
                MutableStateFlow(GrantedScopes.NONE),
            ),
            itemId = book.itemId,
            mediaType = MediaType.AUDIOBOOK,
            providerId = book.provider,
        ).also { viewModels.add(it) }
    }

    @Test
    fun loadsDistinctLibrarySeriesAndSkipsFailedLookups() = runTest {
        val sibling = testAudiobook().copy(itemId = "sibling", fullyPlayed = false)
        val series = MediaCollection("audiobook___Saga", "library", "Saga", null, emptyMap(), listOf(sibling))
        val titles = listOf(" ", "Unavailable", "Saga", "Saga")
        val metadata = ServerMetadata(collections = titles.map { ServerCollectionMembership(it) })
        val original = testAudiobook()
        for (provider in listOf("library", "external-provider")) {
            val source = original.source.copy(provider = provider, metadata = metadata)
            val book = original.copy(provider = provider, source = source)
            val ids = mutableListOf<String>()
            var result = series
            val repository = object : MediaItemRepository by RecordingItemDetailsMediaItemRepository(book) {
                override val itemChanges = MutableSharedFlow<MediaItemChange>()

                override suspend fun fetchMediaItem(request: Request): Result<AppMediaItem?> {
                    if (request.command != APICommands.MUSIC_AUDIOBOOKS_GET_COLLECTION) return Result.success(book)
                    val id = requireNotNull(request.args?.get("item_id")).jsonPrimitive.content
                    ids += id
                    return if (id == series.itemId) Result.success(result) else Result.failure(IllegalStateException())
                }
            }

            val model = createViewModel(book, repository)
            runCurrent()

            val library = provider == "library"
            assertEquals(if (library) listOf("audiobook___Unavailable", series.itemId) else emptyList(), ids)
            assertEquals(if (library) listOf(series) else emptyList(), model.state.value.series)
            if (!library) continue

            result = series.copy(items = listOf(sibling.withPlayed(true)))
            ids.clear()
            repository.itemChanges.emit(MediaItemChange.Updated(sibling.copy(itemId = "unrelated")))
            advanceTimeBy(301)
            assertEquals(emptyList(), ids)

            repeat(3) {
                repository.itemChanges.emit(MediaItemChange.Updated(sibling.withPlayed(true)))
                advanceTimeBy(150)
                assertEquals(emptyList(), ids)
            }
            advanceTimeBy(150)
            runCurrent()
            assertEquals(listOf(series.itemId), ids)
            assertEquals(listOf(result), model.state.value.series)

            ids.clear()
            val added = book.copy(itemId = "new-volume")
            result = result.copy(items = result.items + added)
            repository.itemChanges.emit(MediaItemChange.Added(added))
            advanceTimeBy(300)
            runCurrent()
            assertEquals(listOf(series.itemId), ids)
            assertEquals(listOf(result), model.state.value.series)
        }
    }
}
