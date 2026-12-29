package io.music_assistant.client.data.roomcorrection

import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.server.events.Event
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.myJson
import io.music_assistant.client.webrtc.DataChannelWrapper
import io.music_assistant.client.webrtc.WebRTCHttpProxy
import io.music_assistant.client.webrtc.model.RemoteId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Answers commands from [results] (raw JSON, null for a missing result) and lets a test push server events, flip
 * the command session and set the connection.
 */
internal class FakeRoomCorrectionClient(val results: MutableMap<String, String?>) : ServiceClient {
    val sent = mutableListOf<Request>()

    /** Buffers as many events as the real client does. */
    val eventFlow = MutableSharedFlow<Event<out Any>>(extraBufferCapacity = 10)
    val ready = MutableStateFlow(true)
    override val sessionState = MutableStateFlow<SessionState>(SessionState.Connecting)

    /** When set for a command, its answer waits until the deferred completes. */
    val holds = mutableMapOf<String, CompletableDeferred<Unit>>()

    /** The commands that get no answer, as when the connection drops. */
    val failures = mutableSetOf<String>()

    /** When set for a command, the server refuses it with this error code in `data`. */
    val errors = mutableMapOf<String, String>()

    /** The commands this server does not have. */
    val unknown = mutableSetOf<String>()

    override val events = eventFlow
    override val isReadyForCommands = ready

    override suspend fun sendRequest(request: Request): Result<Answer> {
        sent += request
        if (request.command.startsWith("room_correction/")) {
            assertTrue(request.showsOwnError, "${request.command} shows its error twice")
        }
        if (request.command in failures) return Result.failure(IllegalStateException("refused ${request.command}"))
        if (request.command in unknown) {
            return answer {
                put("error_code", 12)
                put("details", "Invalid command: ${request.command}")
            }
        }
        if (request.command !in results) fail("unexpected command ${request.command}")
        // Read the answer before waiting, so a hold returns what was current when the call began.
        val result = results[request.command]
        val error = errors[request.command]
        holds[request.command]?.await()
        return answer {
            if (error != null) {
                put("error_code", 999)
                put("data", buildJsonObject { put("code", error) })
            } else {
                result?.let { put("result", myJson.parseToJsonElement(it)) }
            }
        }
    }

    private fun answer(content: JsonObjectBuilder.() -> Unit) = Result.success(
        Answer(
            buildJsonObject {
                put("message_id", "test")
                content()
            },
        ),
    )

    override val externalConsumerActive = MutableStateFlow(false)
    override val webRTCHttpProxy: WebRTCHttpProxy? = null
    override val webrtcSendspinChannel: DataChannelWrapper? = null
    override val foregroundEvents: Flow<Unit> = emptyFlow()

    override suspend fun login(username: String, password: String) = Unit
    override suspend fun authorize(token: String, isAutoLogin: Boolean) = Unit
    override fun logout() = Unit
    override fun resolveImageUrl(path: String, provider: String, isRemotelyAccessible: Boolean, proxyId: String?) = null
    override fun rebaseServerImageUrl(rawUrl: String) = null
    override fun forceWebRTCReconnect() = Unit
    override fun onAppForeground() = Unit
    override fun onAppBackground() = Unit
    override fun disconnectByUser() = Unit
    override fun connect(connection: ConnectionInfo) = Unit
    override fun connectWebRTC(remoteId: RemoteId) = Unit
    override fun onExternalConsumerActive() = Unit
    override fun requestCommandRecovery() = Unit
    override fun onPlaybackActive() = Unit
    override fun onExternalConsumerInactive() = Unit
    override fun onPlaybackInactive() = Unit
    override fun forceDisconnect(reason: Exception) = Unit
    override fun noServer() = Unit
}
