package io.music_assistant.client.data.repository

import co.touchlab.kermit.Logger
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.server.ConfigActionResult
import io.music_assistant.client.data.model.server.ServerProviderInstance
import io.music_assistant.client.data.model.server.ServerProviderManifest
import io.music_assistant.client.data.model.server.ServerUserSummary
import io.music_assistant.client.data.model.server.events.CommunityCatalogUpdatedEvent
import io.music_assistant.client.data.model.server.events.ProvidersUpdatedEvent
import io.music_assistant.client.data.model.server.supportsProviderMenuActions
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.utils.HasConnectionData
import io.music_assistant.client.utils.resultAs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn

/**
 * The single owner of the `providers` list: the provider instances that the signed-in user may
 * see. Read [providers] instead of sending the command.
 */
class ProviderRepository(
    private val apiClient: ServiceClient,
    scope: CoroutineScope,
) {
    private val log = Logger.withTag("ProviderRepository")

    /**
     * [DataState.NoData] while no session is ready, then [DataState.Loading] until the first answer
     * of the session. Loads again on every `providers_updated`, and the newest event wins. A failed
     * first fetch gives [DataState.Error]. A failed later fetch keeps the last list.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val providers: StateFlow<DataState<List<ServerProviderInstance>>> = apiClient.isReadyForCommands
        .flatMapLatest { ready -> if (ready) sessionProviders() else flowOf(DataState.NoData()) }
        .stateIn(scope, SharingStarted.Eagerly, DataState.NoData())

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun sessionProviders(): Flow<DataState<List<ServerProviderInstance>>> = apiClient.events
        .filterIsInstance<ProvidersUpdatedEvent>()
        .map { }
        .onStart { emit(Unit) }
        .mapLatest { fetch() }
        .scan<List<ServerProviderInstance>?, DataState<List<ServerProviderInstance>>>(
            DataState.Loading(),
        ) { state, fetched ->
            fetched?.let { DataState.Data(it) }
                ?: state.takeIf { it is DataState.Data }
                ?: DataState.Error()
        }

    /**
     * The provider manifests by domain, including the `menu_actions` a provider adds to item
     * menus. Only fetched from server 2.11; empty on an older server or while no session is ready.
     * Reloads on `providers_updated` and `community_catalog_updated`. A failed reload keeps the
     * last map.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val manifests: StateFlow<Map<String, ServerProviderManifest>> = combine(
        apiClient.isReadyForCommands,
        apiClient.sessionState
            .map { supportsProviderMenuActions((it as? HasConnectionData)?.serverInfo?.schemaVersion) }
            .distinctUntilChanged(),
    ) { ready, supported -> ready && supported }
        .flatMapLatest { active -> if (active) sessionManifests() else flowOf(emptyMap()) }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun sessionManifests(): Flow<Map<String, ServerProviderManifest>> = apiClient.events
        .filter { it is ProvidersUpdatedEvent || it is CommunityCatalogUpdatedEvent }
        .map { }
        .onStart { emit(Unit) }
        .mapLatest { fetchManifests() }
        .scan<Map<String, ServerProviderManifest>?, Map<String, ServerProviderManifest>>(
            emptyMap(),
        ) { state, fetched -> fetched ?: state }

    /**
     * Runs a menu action of a provider instance for a media item. The result is the outcome to
     * show, or null when the action answered no outcome. A transport or server error is a
     * failure; a server refusal is already reported through the client's error bus.
     */
    suspend fun invokeMenuAction(
        instanceId: String,
        actionId: String,
        uri: String,
        playerId: String? = null,
    ): Result<ConfigActionResult?> {
        val answer = apiClient.sendRequest(
            Request.Provider.invokeMenuAction(instanceId, actionId, uri, playerId),
        ).getOrElse { return Result.failure(it) }
        if (answer.isError) return Result.failure(ProviderMenuActionRefusedException())
        return Result.success(answer.resultAs<ConfigActionResult>())
    }

    /**
     * The users a playlist can be shared with, the caller included. Server 2.11, for a user with
     * `library.write` or `config.providers.own`. Null when the server refuses or fails.
     */
    suspend fun shareCandidates(): List<ServerUserSummary>? =
        apiClient.sendRequest(Request.Provider.shareCandidates())
            .resultAs<List<ServerUserSummary>>()

    private suspend fun fetch(): List<ServerProviderInstance>? =
        apiClient.sendRequest(Request.Provider.all())
            .resultAs<List<ServerProviderInstance>>()
            ?: run {
                log.w { "Failed to fetch the provider list" }
                null
            }

    private suspend fun fetchManifests(): Map<String, ServerProviderManifest>? {
        val answer = apiClient.sendRequest(Request.Provider.manifests()).getOrNull()
        val manifests = answer?.resultAsEach<ServerProviderManifest>()
        if (manifests == null) {
            log.w { "Failed to fetch the provider manifests" }
            return null
        }
        return manifests.filter { it.domain.isNotBlank() }.associateBy { it.domain }
    }
}

/** The server refused a provider menu action; the client's error bus already tells the user why. */
class ProviderMenuActionRefusedException : Exception("Menu action refused")
