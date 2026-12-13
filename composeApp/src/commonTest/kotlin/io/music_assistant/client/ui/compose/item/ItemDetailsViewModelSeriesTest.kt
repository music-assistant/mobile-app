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
import io.music_assistant.client.data.model.server.ServerCollectionMembership
import io.music_assistant.client.data.model.server.ServerMetadata
import io.music_assistant.client.data.play.PlayDispatcher
import io.music_assistant.client.data.repository.ItemRefresher
import io.music_assistant.client.data.repository.LibrarySortRepository
import io.music_assistant.client.data.repository.LyricsRepository
import io.music_assistant.client.data.repository.MediaItemRepository
import io.music_assistant.client.data.repository.PlaylistTransfer
import io.music_assistant.client.data.repository.ProviderRepository
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.utils.RecordingFileSharer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
    @AfterTest
    fun tearDown() {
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
            itemId = book.itemId,
            mediaType = MediaType.AUDIOBOOK,
            providerId = book.provider,
        )
    }

    @Test
    fun loadsDistinctLibrarySeriesAndSkipsFailedLookups() = runTest {
        val series = MediaCollection("collection-42", "library", "Saga", null, emptyMap(), emptyList())
        val titles = listOf(" ", "Unavailable", "Saga", "Saga")
        val metadata = ServerMetadata(collections = titles.map { ServerCollectionMembership(it) })
        val original = testAudiobook()
        for (provider in listOf("library", "external-provider")) {
            val source = original.source.copy(provider = provider, metadata = metadata)
            val book = original.copy(provider = provider, source = source)
            val searches = mutableListOf<String>()
            val ids = mutableListOf<String>()
            val repository = object : MediaItemRepository by RecordingItemDetailsMediaItemRepository(book) {
                override suspend fun fetchMediaItems(request: Request): Result<List<AppMediaItem>> {
                    assertEquals(APICommands.MUSIC_AUDIOBOOKS_LIBRARY_ITEMS, request.command)
                    val args = requireNotNull(request.args)
                    assertEquals("true", args.getValue("collapse_collections").jsonPrimitive.content)
                    val title = args.getValue("search").jsonPrimitive.content
                    searches += title
                    if (title == "Unavailable") return Result.failure(IllegalStateException())
                    val partial = series.copy(itemId = "collection-7", name = "Saga II")
                    return Result.success(listOf(partial, series))
                }

                override suspend fun fetchMediaItem(request: Request): Result<AppMediaItem?> {
                    if (request.command != APICommands.MUSIC_AUDIOBOOKS_GET_COLLECTION) return Result.success(book)
                    val id = requireNotNull(request.args?.get("item_id")).jsonPrimitive.content
                    ids += id
                    return if (id == series.itemId) Result.success(series) else Result.failure(IllegalStateException())
                }
            }

            val model = createViewModel(book, repository)
            runCurrent()

            val library = provider == "library"
            assertEquals(if (library) listOf("Unavailable", "Saga") else emptyList(), searches)
            assertEquals(if (library) listOf(series.itemId) else emptyList(), ids)
            assertEquals(if (library) listOf(series) else emptyList(), model.state.value.series)
        }
    }
}
