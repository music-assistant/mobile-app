package io.music_assistant.client.watch.data

import io.music_assistant.client.data.model.server.ServerInfo
import io.music_assistant.client.utils.myJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.test.assertEquals

/**
 * A scripted [WsConnection]: the test pushes frames in with [serverSend], reads what the session
 * sent with [nextRequest], and ends the stream with [serverClose] (or the session's own [close]).
 */
internal class FakeConnection : WsConnection {
    private val incoming = Channel<String>(Channel.UNLIMITED)
    private val outgoing = Channel<String>(Channel.UNLIMITED)
    private var closed = false

    override suspend fun receiveText(): String = incoming.receive()

    override suspend fun send(text: String) {
        outgoing.send(text)
    }

    override suspend fun close() {
        endStream()
    }

    /** The server pushes one raw frame to the client. */
    suspend fun serverSend(text: String) {
        incoming.send(text)
    }

    /** The server, or a dropped link, ends the stream so the session loop stops. */
    fun serverClose() {
        endStream()
    }

    /** The next frame the client sent, parsed. */
    suspend fun nextRequest(): JsonObject = myJson.parseToJsonElement(outgoing.receive()).jsonObject

    /** Reads the next request, asserts its command, and hands back a handle to answer it. */
    suspend fun expect(command: String): PendingRequest {
        val req = nextRequest()
        assertEquals(command, req["command"]?.jsonPrimitive?.content, "unexpected command")
        return PendingRequest(this, req)
    }

    private fun endStream() {
        if (!closed) {
            closed = true
            incoming.close()
        }
    }
}

internal fun JsonObject.messageId(): String =
    this["message_id"]?.jsonPrimitive?.content ?: error("no message_id")

/** One request the client sent, waiting for the test to answer it. */
internal class PendingRequest(private val conn: FakeConnection, private val req: JsonObject) {
    private val id: String = req.messageId()

    fun arg(name: String): JsonElement? = req["args"]?.jsonObject?.get(name)

    suspend fun replySuccess(result: String = "null") {
        conn.serverSend("""{"message_id":"$id","result":$result}""")
    }

    suspend fun replyError(code: Int) {
        conn.serverSend("""{"message_id":"$id","error_code":$code,"details":"refused"}""")
    }
}

/** Opens [FakeConnection]s. [awaitConnection] hands out the one the session just opened. */
internal class FakeTransport : WsTransport {
    private val connections = Channel<FakeConnection>(Channel.UNLIMITED)

    var connectCount: Int = 0
        private set

    override suspend fun connect(url: String, block: suspend CoroutineScope.(WsConnection) -> Unit) {
        connectCount++
        val conn = FakeConnection()
        connections.send(conn)
        coroutineScope { block(conn) }
    }

    suspend fun awaitConnection(): FakeConnection = connections.receive()
}

internal class FakePreferences(override var selectedPlayerId: String? = null) : WatchPreferences

internal val CONFIG = WatchServerConfig(host = "host", port = 8095, isTls = false, token = "tok")

internal val SERVER_INFO_DTO = ServerInfo(
    serverId = "srv-1",
    name = "Test",
    serverVersion = "2.11.0",
    schemaVersion = 40,
)

internal fun serverInfo(schema: Int = 40): String =
    """{"server_id":"srv-1","name":"Test","server_version":"2.11.0","schema_version":$schema}"""

/** A `player_added`/`players/all` entry. Defaults make a selectable, non-playing player. */
@Suppress("LongParameterList")
internal fun player(
    id: String,
    name: String = id,
    playing: Boolean = false,
    available: Boolean = true,
    volumeFeature: Boolean = true,
    volume: Int? = 50,
    queueId: String? = id,
    title: String? = null,
): String = buildJsonObject {
    put("player_id", id)
    put("display_name", name)
    put("available", available)
    put("enabled", true)
    put("state", if (playing) "playing" else "paused")
    putJsonArray("supported_features") { if (volumeFeature) add("volume_set") }
    volume?.let { put("volume_level", it) }
    queueId?.let { put("active_source", it) }
    // The server always sends media_type with current_media, and :client's ServerPlayerMedia
    // requires it, so a fixture that sets a title must send one too.
    title?.let {
        putJsonObject("current_media") {
            put("media_type", "track")
            put("title", it)
        }
    }
}.toString()

/** A `player_queues/all` entry, optionally with a current item. */
internal fun queue(
    id: String,
    itemCount: Int = 1,
    currentIndex: Int = 0,
    ended: Boolean = false,
    currentItemId: String? = null,
    currentTitle: String? = null,
): String = buildJsonObject {
    put("queue_id", id)
    put("available", true)
    put("items", itemCount)
    put("current_index", currentIndex)
    put("ended", ended)
    if (currentItemId != null || currentTitle != null) {
        putJsonObject("current_item") {
            put("queue_item_id", currentItemId ?: "$id-item")
            currentTitle?.let { put("name", it) }
        }
    }
}.toString()

/** A server event frame: `player_removed` carries [objectId], the rest carry [data]. */
internal fun event(type: String, data: String? = null, objectId: String? = null): String =
    buildString {
        append("""{"event":"$type"""")
        objectId?.let { append(""","object_id":"$it"""") }
        data?.let { append(""","data":$it""") }
        append("}")
    }
