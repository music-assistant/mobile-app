package io.music_assistant.client.data.repository

import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.model.client.Bookmark
import io.music_assistant.client.data.model.client.BookmarkTarget
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.server.BOOKMARKS_MIN_SCHEMA
import io.music_assistant.client.data.model.server.EventType
import io.music_assistant.client.data.model.server.GrantedScopes
import io.music_assistant.client.data.model.server.Scope
import io.music_assistant.client.data.model.server.ServerInfo
import io.music_assistant.client.data.model.server.StubServiceClient
import io.music_assistant.client.data.model.server.events.BookmarksUpdatedEvent
import io.music_assistant.client.data.model.server.events.Event
import io.music_assistant.client.utils.ConnectionData
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.myJson
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BookmarkRepositoryTest {
    private val target = BookmarkTarget(
        mediaType = MediaType.AUDIOBOOK,
        itemId = "7",
        provider = "library",
        copyUris = setOf("library://audiobook/7", "abs--1://audiobook/book-a"),
    )

    private fun bookmarkJson(name: String, start: Int, provider: String, storedByMa: Boolean) =
        """{"name":"$name","start":$start,"provider_instance":"$provider","item_id":"book-a",""" +
            """"stored_by_music_assistant":$storedByMa}"""

    private fun results(): MutableMap<String, String?> =
        mutableMapOf(
            APICommands.PROVIDERS to
                """[{"instance_id":"abs--1","name":"ABS","domain":"audiobookshelf",""" +
                """"supported_features":["audiobook_bookmarks_edit"]},""" +
                """{"instance_id":"files--1","name":"Files","domain":"filesystem_local"}]""",
            APICommands.MUSIC_BOOKMARKS to "[" + listOf(
                bookmarkJson("Provider keeps it", 10, "abs--1", storedByMa = false),
                bookmarkJson("Read-only provider", 20, "files--1", storedByMa = false),
                bookmarkJson("Music Assistant keeps it", 30, "files--1", storedByMa = true),
            ).joinToString(",") + "]",
            APICommands.MUSIC_SET_BOOKMARK to null,
            APICommands.PROVIDERS_MANIFESTS to "[]",
        )

    private var client = FakeClient(results())

    private fun TestScope.repository(scopes: GrantedScopes = GrantedScopes(setOf(Scope.LIBRARY_WRITE))) =
        BookmarkRepository(
            client,
            ProviderRepository(client, backgroundScope),
            MutableStateFlow(scopes),
            eventDispatcher = StandardTestDispatcher(testScheduler),
        )

    private fun TestScope.observe(repository: BookmarkRepository): () -> List<Bookmark>? {
        var latest: List<Bookmark>? = null
        backgroundScope.launch { repository.observe(target).collect { latest = it } }
        runCurrent()
        return { latest }
    }

    private fun bookmarkLoads() = client.sent.count { it.command == APICommands.MUSIC_BOOKMARKS }

    @Test
    fun aReadySessionLoadsTheBookmarksOfTheItem() = runTest {
        val latest = observe(repository())

        assertEquals(listOf(10.0, 20.0, 30.0), latest()?.map { it.start })
        val args = client.sent.first { it.command == APICommands.MUSIC_BOOKMARKS }.args
        assertEquals(JsonPrimitive("audiobook"), args?.get("media_type"))
        assertEquals(JsonPrimitive("7"), args?.get("item_id"))
        assertEquals(JsonPrimitive("library"), args?.get("provider_instance_id_or_domain"))
    }

    @Test
    fun aBookmarkIsEditableWhereMusicAssistantOrAProviderThatEditsBookmarksKeepsIt() = runTest {
        val latest = observe(repository())

        assertEquals(listOf(true, false, true), latest()?.map { it.editable })
    }

    @Test
    fun aUserWithoutLibraryWriteEditsNoBookmark() = runTest {
        val latest = observe(repository(GrantedScopes.NONE))

        assertEquals(listOf(false, false, false), latest()?.map { it.editable })
    }

    @Test
    fun aChangeOfACopyOfTheItemLoadsTheBookmarksAgain() = runTest {
        observe(repository())

        client.emit(BookmarksUpdatedEvent(EventType.BOOKMARKS_UPDATED, "abs--1://audiobook/book-a", "user"))
        runCurrent()

        assertEquals(2, bookmarkLoads())
    }

    @Test
    fun aChangeOfAnotherItemLoadsNothing() = runTest {
        observe(repository())

        client.emit(BookmarksUpdatedEvent(EventType.BOOKMARKS_UPDATED, "abs--1://audiobook/other", "user"))
        runCurrent()

        assertEquals(1, bookmarkLoads())
    }

    @Test
    fun aReconnectLoadsTheBookmarksAgain() = runTest {
        observe(repository())

        client.ready.value = false
        runCurrent()
        client.ready.value = true
        runCurrent()

        assertEquals(2, bookmarkLoads())
    }

    @Test
    fun aServerBeforeBookmarksGetsNoRequest() = runTest {
        client = FakeClient(results(), schemaVersion = BOOKMARKS_MIN_SCHEMA - 1)
        val latest = observe(repository())

        assertEquals(emptyList(), latest())
        assertEquals(0, bookmarkLoads())
    }

    @Test
    fun setSendsTheCopyThePositionAndTheName() = runTest {
        repository().set(MediaType.PODCAST_EPISODE, "abs--1", "ep-1", 42.0, "Intro")

        val args = client.sent.single { it.command == APICommands.MUSIC_SET_BOOKMARK }.args
        assertEquals(JsonPrimitive("podcast_episode"), args?.get("media_type"))
        assertEquals(JsonPrimitive("abs--1"), args?.get("provider_instance_id"))
        assertEquals(JsonPrimitive("ep-1"), args?.get("provider_item_id"))
        assertEquals(JsonPrimitive(42.0), args?.get("start"))
        assertEquals(JsonPrimitive("Intro"), args?.get("name"))
    }

    private class FakeClient(
        val results: MutableMap<String, String?>,
        schemaVersion: Int = BOOKMARKS_MIN_SCHEMA,
    ) : StubServiceClient() {
        val sent = mutableListOf<Request>()
        val eventFlow = MutableSharedFlow<Event<out Any>>()
        val ready = MutableStateFlow(true)

        override val events = eventFlow
        override val isReadyForCommands = ready
        override val sessionState: StateFlow<SessionState> = MutableStateFlow(
            SessionState.Connected.Direct(
                connectionInfo = ConnectionInfo(host = "test", port = 8095, isTls = false),
                connectionData = ConnectionData(
                    serverInfo = ServerInfo(serverId = "test", schemaVersion = schemaVersion),
                ),
            ),
        )

        override suspend fun sendRequest(request: Request): Result<Answer> {
            sent += request
            assertTrue(request.command in results, "unexpected command ${request.command}")
            return Result.success(
                Answer(
                    buildJsonObject {
                        put("message_id", "test")
                        results[request.command]?.let { put("result", myJson.parseToJsonElement(it)) }
                    },
                ),
            )
        }

        suspend fun emit(event: Event<out Any>) {
            eventFlow.subscriptionCount.first { it > 0 }
            eventFlow.emit(event)
        }
    }
}
