package io.music_assistant.client.data.repository

import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.model.server.AI_RADIO_DOMAIN
import io.music_assistant.client.data.model.server.EventType
import io.music_assistant.client.data.model.server.ServerInfo
import io.music_assistant.client.data.model.server.StubServiceClient
import io.music_assistant.client.data.model.server.events.Event
import io.music_assistant.client.data.model.server.events.ProviderEvent
import io.music_assistant.client.utils.ConnectionData
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.myJson
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.fail

/**
 * Answers commands from [results] (raw JSON, null for a missing result) and lets a
 * test push server events and flip the command session.
 */
class FakeAiRadioClient(
    val results: MutableMap<String, String?>,
    schemaVersion: Int? = null,
) : StubServiceClient() {
    val sent = mutableListOf<Request>()

    /** Buffers as many events as the real client does. */
    val eventFlow = MutableSharedFlow<Event<out Any>>(extraBufferCapacity = 10)
    val ready = MutableStateFlow(true)

    override val sessionState: MutableStateFlow<SessionState> = MutableStateFlow(
        SessionState.Connected.Direct(
            connectionInfo = ConnectionInfo(host = "test", port = 8095, isTls = false),
            connectionData = ConnectionData(
                serverInfo = schemaVersion?.let { ServerInfo(serverId = "test", schemaVersion = it) },
            ),
        ),
    )

    /** When set for a command, its answer waits until the deferred completes. */
    val holds = mutableMapOf<String, CompletableDeferred<Unit>>()

    /** The commands that fail, as the server does when it refuses one. */
    val failures = mutableSetOf<String>()

    /** The commands the server answers with an error payload. */
    val errorAnswers = mutableSetOf<String>()

    override val events = eventFlow
    override val isReadyForCommands = ready

    override suspend fun sendRequest(request: Request): Result<Answer> {
        sent += request
        if (request.command in failures) return Result.failure(IllegalStateException("refused ${request.command}"))
        if (request.command in errorAnswers) {
            return Result.success(
                Answer(
                    buildJsonObject {
                        put("message_id", "test")
                        put("error_code", 999)
                        put("details", "refused")
                    },
                ),
            )
        }
        if (request.command !in results) fail("unexpected command ${request.command}")
        // Read the answer before waiting, so a hold returns what was current when the call began.
        val result = results[request.command]
        holds[request.command]?.await()
        return Result.success(
            Answer(
                buildJsonObject {
                    put("message_id", "test")
                    result?.let { put("result", myJson.parseToJsonElement(it)) }
                },
            ),
        )
    }

    /** Waits for a subscriber first: a hint emitted before the shared upstream subscribes is lost. */
    suspend fun emitHint(name: String, objectId: String = AI_RADIO_DOMAIN) {
        eventFlow.subscriptionCount.first { it > 0 }
        eventFlow.emit(ProviderEvent(EventType.PROVIDER_EVENT, objectId, buildJsonObject { put("event", name) }))
    }
}
