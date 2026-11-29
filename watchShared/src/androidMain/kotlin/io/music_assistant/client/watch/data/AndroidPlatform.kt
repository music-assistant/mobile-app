package io.music_assistant.client.watch.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.pingInterval
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

/**
 * OkHttp behind Ktor for the Wear OS app. No content converter: the session frames and parses
 * its own JSON, so a malformed frame cannot tear down the socket.
 */
internal actual fun createWebSocketClient(): HttpClient = HttpClient(OkHttp) {
    engine {
        config {
            // The WebSockets plugin's own `pingInterval` does not reach OkHttp, which owns the
            // socket. Without this a half-open link stays "connected" until the OS notices — on
            // a watch that can take minutes.
            pingInterval(PING_SECONDS, TimeUnit.SECONDS)
        }
    }
    install(WebSockets) {
        pingInterval = PING_SECONDS.seconds
    }
}

private const val PING_SECONDS = 10L
