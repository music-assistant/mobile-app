package io.music_assistant.client.data.roomcorrection

import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.data.model.server.ServerInfo
import io.music_assistant.client.data.model.server.User
import io.music_assistant.client.utils.ConnectionData
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.myJson
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal class FakeCaptureLink : CaptureLink {
    val server = Channel<CaptureInbound>(Channel.UNLIMITED)
    val sent = mutableListOf<Any>() // String for text, ByteArray for binary
    var closed = false

    /** Thrown by every binary send once set, as a send on a closed link does. */
    var sendFailure: Exception? = null

    /** Makes [close] wait forever, as on a connection that is gone. */
    var closeHangs = false

    override val inbound: Flow<CaptureInbound> = server.consumeAsFlow()

    override suspend fun sendText(text: String) {
        sent += text
    }

    override suspend fun sendBinary(bytes: ByteArray) {
        sendFailure?.let { throw it }
        sent += bytes
    }

    override suspend fun close() {
        closed = true
        if (closeHangs) awaitCancellation()
    }

    fun reply(json: String) = server.trySend(CaptureInbound.Text(json))

    fun types() = sent.map { (it as? String)?.messageType() ?: "audio" }

    fun errorCode() = (sent.last() as String).let { myJson.parseToJsonElement(it).jsonObject }
        .takeIf { it["type"]?.jsonPrimitive?.content == "error" }?.get("code")?.jsonPrimitive?.content
}

private fun String.messageType() = myJson.parseToJsonElement(this).jsonObject["type"]?.jsonPrimitive?.content

/** A microphone that records nothing until it is closed, and tells in [log] when it opened and closed. */
internal class FakeMicrophone : MeasurementMicrophone {
    val log = mutableListOf<String>()
    var open = 0
    var closingMs = 0L
    var failure: Exception? = null

    override val platform = "android"
    override val model = "Test phone"

    override fun record(): Flow<MeasurementCapture> = flow {
        failure?.let { throw it }
        open++
        log += "open"
        try {
            emit(MeasurementCapture.Started)
            awaitCancellation()
        } finally {
            withContext(NonCancellable) { delay(closingMs) }
            open--
            log += "close"
        }
    }
}

/** A direct connection of a signed in user, [schemaVersion] being what its server speaks. */
internal fun directSession(schemaVersion: Int): SessionState = SessionState.Connected.Direct(
    ConnectionInfo("ma.local", 8095, false),
    ConnectionData(
        ServerInfo(serverId = "server", schemaVersion = schemaVersion),
        User(username = "test"),
        token = "token-1",
    ),
)
