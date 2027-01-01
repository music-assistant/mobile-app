package io.music_assistant.client.data

import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.model.server.ServerInfo
import io.music_assistant.client.data.model.server.ServerProviderInstance
import io.music_assistant.client.data.model.server.StubServiceClient
import io.music_assistant.client.utils.ConnectionData
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.myJson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

/**
 * Disconnected without a [schemaVersion]. With one, it is connected to that server, records every
 * request in [sent], answers `music/sort_options` with [sortOptions] and every other request with null.
 * With [providers], it is ready for commands and answers `providers` with them.
 */
class FakeItemDetailsServiceClient(
    schemaVersion: Int? = null,
    private val sortOptions: String? = null,
    private val providers: List<ServerProviderInstance>? = null,
) : StubServiceClient() {
    val sent = mutableListOf<Request>()

    override val sessionState: StateFlow<SessionState> = MutableStateFlow(
        schemaVersion?.let {
            SessionState.Connected.Direct(
                connectionInfo = ConnectionInfo(host = "test", port = 8095, isTls = false),
                connectionData = ConnectionData(serverInfo = ServerInfo(serverId = "test", schemaVersion = it)),
            )
        } ?: SessionState.Disconnected.Initial,
    )

    override val isReadyForCommands: StateFlow<Boolean> =
        MutableStateFlow(providers != null)

    override val externalConsumerActive: StateFlow<Boolean> =
        MutableStateFlow(false)

    override val events = emptyFlow<io.music_assistant.client.data.model.server.events.Event<out Any>>()

    override val foregroundEvents = emptyFlow<Unit>()

    override suspend fun sendRequest(request: Request): Result<Answer> {
        sent += request
        val result = when (request.command) {
            APICommands.MUSIC_SORT_OPTIONS -> sortOptions?.let { myJson.parseToJsonElement(it) }
            APICommands.PROVIDERS -> providers?.let { myJson.encodeToJsonElement(it) }
            else -> null
        } ?: JsonNull
        return Result.success(
            Answer(
                buildJsonObject {
                    put("message_id", request.messageId)
                    put("result", result)
                },
            ),
        )
    }
}
