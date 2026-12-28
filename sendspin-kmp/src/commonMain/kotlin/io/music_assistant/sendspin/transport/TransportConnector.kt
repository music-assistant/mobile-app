package io.music_assistant.sendspin.transport

import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.WebSockets
import io.music_assistant.sendspin.api.ChannelRequest
import io.music_assistant.sendspin.api.Endpoint
import io.music_assistant.sendspin.api.MonotonicClock
import io.music_assistant.sendspin.api.SendspinTransport

/**
 * Opens one transport per call, past the proxy `auth` when the endpoint has a token. The caller owns the result.
 * [openWebSocket] is injectable so the connector is testable without Ktor.
 * The connector itself is owned by one enabled lifetime: [close] releases
 * whatever it holds (the derived Ktor client), never the app's own client.
 */
internal class TransportConnector(
    private val openWebSocket: suspend (url: String) -> SendspinTransport,
    private val release: () -> Unit = {},
) {
    /** [request] reaches a WebRTC endpoint only; a WebSocket opens the same way after any attempt. */
    suspend fun connect(
        endpoint: Endpoint,
        clientId: String,
        request: ChannelRequest = ChannelRequest(),
    ): SendspinTransport = when (endpoint) {
        is Endpoint.Unsupported -> error(endpoint.reason)
        is Endpoint.WebRtc -> endpoint.openChannel(request)
        is Endpoint.WebSocket -> openWebSocket(endpoint.url).also { ws ->
            endpoint.authToken?.let { token ->
                try {
                    ProxyAuth.authenticate(ws, token, clientId)
                } catch (e: Throwable) {
                    ws.close()
                    throw e
                }
            }
        }
    }

    fun close() = release()

    companion object {
        /**
         * Production connector: WebSockets over a client derived from the app's; closed with the connector.
         * [clock] stamps each inbound binary frame. The plugin sends no ping: it would close the socket
         * on a pong that waits behind the send-ahead burst of a stream start, and the clock probes
         * are the liveness watchdog of the link.
         */
        fun ktor(httpClient: HttpClient, clock: MonotonicClock): TransportConnector {
            val wsClient = httpClient.config { install(WebSockets) }
            return TransportConnector(
                openWebSocket = { url -> WebSocketTransport.connect(wsClient, url, clock) },
                release = wsClient::close,
            )
        }
    }
}
