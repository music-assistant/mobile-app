package io.music_assistant.client.data.repository

import co.touchlab.kermit.Logger
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.client.Bookmark
import io.music_assistant.client.data.model.client.BookmarkTarget
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.server.GrantedScopes
import io.music_assistant.client.data.model.server.ServerBookmark
import io.music_assistant.client.data.model.server.ServerProviderInstance
import io.music_assistant.client.data.model.server.bookmarkEditFeature
import io.music_assistant.client.data.model.server.events.BookmarksUpdatedEvent
import io.music_assistant.client.data.model.server.supportsBookmarks
import io.music_assistant.client.utils.HasConnectionData
import io.music_assistant.client.utils.mapState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge

/**
 * The bookmarks of the user on audiobooks and podcast episodes (server 2.11, schema 102). A
 * bookmark belongs to one copy of the item, and Music Assistant or the provider of that copy keeps
 * it. The server sends `bookmarks_updated` with the uri of the copy after each change, from any
 * client, so [observe] loads the list again and the writes need no local update.
 */
class BookmarkRepository(
    private val apiClient: ServiceClient,
    providerRepository: ProviderRepository,
    private val grantedScopes: StateFlow<GrantedScopes>,
    eventDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val log = Logger.withTag("BookmarkRepository")

    /** The server has bookmarks. */
    val supported: StateFlow<Boolean> = apiClient.sessionState.mapState {
        supportsBookmarks((it as? HasConnectionData)?.serverInfo?.schemaVersion)
    }

    /** The user can add a bookmark. */
    val canAdd: Flow<Boolean> = combine(supported, grantedScopes) { supported, scopes ->
        supported && scopes.canEditLibrary
    }

    // Collected off the main thread: the client back-pressures the event sender.
    private val changedCopies: Flow<String> = apiClient.events
        .filterIsInstance<BookmarksUpdatedEvent>()
        .map { it.objectId }
        .filterNotNull()
        .flowOn(eventDispatcher)

    private val editContext = combine(grantedScopes, providerRepository.providers) { scopes, providers ->
        EditContext(scopes.canEditLibrary, providers.dataOrNull.orEmpty())
    }

    /**
     * The bookmarks of [target], sorted by copy and start. It loads when the session is ready, so
     * a change while the connection was down shows after the reconnect, and again on each change
     * of a copy of the target. A failed load keeps the last list.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(target: BookmarkTarget): Flow<List<Bookmark>> =
        merge(
            apiClient.isReadyForCommands.filter { it }.map { },
            changedCopies.filter { it in target.copyUris }.map { },
        )
            .mapLatest { load(target) }
            .filterNotNull()
            .combine(editContext) { bookmarks, context ->
                bookmarks.map { it.toBookmark(target.mediaType, context) }
            }

    /** Adds a bookmark at [start] seconds on the copy, or renames the one there. */
    suspend fun set(mediaType: MediaType, providerInstance: String, itemId: String, start: Double, name: String) {
        send(Request.Bookmark.set(mediaType, providerInstance, itemId, start, name))
    }

    suspend fun remove(bookmark: Bookmark) {
        send(Request.Bookmark.remove(bookmark.mediaType, bookmark.providerInstance, bookmark.itemId, bookmark.start))
    }

    /** The server sends its error to the error bus, which shows it. */
    private suspend fun send(request: Request) {
        apiClient.sendRequest(request).onFailure { log.w(it) { "${request.command} failed" } }
    }

    /** Null when the load fails. */
    private suspend fun load(target: BookmarkTarget): List<ServerBookmark>? {
        if (!supported.value) return emptyList()
        return apiClient.sendRequest(Request.Bookmark.list(target.mediaType, target.itemId, target.provider))
            .fold(
                onSuccess = { answer -> answer.resultAs<List<ServerBookmark>>() },
                onFailure = {
                    log.w(it) { "Failed to load the bookmarks of ${target.provider}/${target.itemId}" }
                    null
                },
            )
    }

    private class EditContext(val canEditLibrary: Boolean, val providers: List<ServerProviderInstance>)

    private fun ServerBookmark.toBookmark(mediaType: MediaType, context: EditContext) = Bookmark(
        name = name,
        start = start,
        providerInstance = providerInstance,
        itemId = itemId,
        mediaType = mediaType,
        editable = context.canEditLibrary && (
            storedByMusicAssistant ||
                bookmarkEditFeature(mediaType)?.let { feature ->
                    context.providers.any { it.instanceId == providerInstance && feature in it.supportedFeatures }
                } == true
            ),
    )
}
