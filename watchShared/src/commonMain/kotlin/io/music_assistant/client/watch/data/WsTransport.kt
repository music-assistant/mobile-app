package io.music_assistant.client.watch.data

import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope

/**
 * One live WebSocket connection as [MaSession] uses it: JSON text frames in and out. The seam
 * that lets a test drive the session without a real socket (see `FakeTransport` in the tests).
 */
internal interface WsConnection {
    /** The next text frame. Suspends until one arrives, and throws once the connection closes. */
    suspend fun receiveText(): String

    suspend fun send(text: String)

    /** Closes the connection, so a pending [receiveText] throws and the session loop ends. */
    suspend fun close()
}

/** Opens WebSocket connections. The real one wraps Ktor; a test one scripts frames. */
internal interface WsTransport {
    /**
     * Opens [url], runs [block] with the live connection, and closes it when [block] returns.
     * [block] runs on the connection's own [CoroutineScope], so a child it launches (the auth
     * job) is torn down with the connection.
     */
    suspend fun connect(url: String, block: suspend CoroutineScope.(WsConnection) -> Unit)
}

/** The production transport: a Ktor WebSocket over the platform HTTP client. */
internal class KtorWsTransport(private val client: HttpClient) : WsTransport {
    override suspend fun connect(url: String, block: suspend CoroutineScope.(WsConnection) -> Unit) {
        client.webSocket(urlString = url) { block(KtorWsConnection(this)) }
    }
}

private class KtorWsConnection(
    private val session: DefaultClientWebSocketSession,
) : WsConnection {
    // The protocol sends only text; a ping, pong or binary frame is skipped here, the way the
    // session's own parse tolerance skips a text frame that is not JSON.
    override suspend fun receiveText(): String {
        while (true) {
            val frame = session.incoming.receive()
            if (frame is Frame.Text) return frame.readText()
        }
    }

    override suspend fun send(text: String) {
        session.send(Frame.Text(text))
    }

    override suspend fun close() {
        session.close()
    }
}
