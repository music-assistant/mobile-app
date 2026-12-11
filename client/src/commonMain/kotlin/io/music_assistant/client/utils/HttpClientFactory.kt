package io.music_assistant.client.utils

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig

/**
 * Whether the engine pings a WebSocket to find a dead socket. [OFF] is for a link that
 * carries bulk data: the engine drops a socket whose pong comes late, and a pong waits
 * behind the data on a slow link.
 */
enum class WebSocketPing { ON, OFF }

/** The single source of HTTP clients, so every connection gets the same platform TLS setup. */
interface HttpClientFactory {
    fun create(ping: WebSocketPing = WebSocketPing.ON, block: HttpClientConfig<*>.() -> Unit = {}): HttpClient
}
