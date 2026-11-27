package io.music_assistant.client.roomcorrection

import io.ktor.client.HttpClient
import io.music_assistant.client.data.announcement.AnnouncementLink
import io.music_assistant.client.data.announcement.LinkInbound
import io.music_assistant.client.data.announcement.WebSocketLink
import io.music_assistant.client.data.roomcorrection.CaptureInbound
import io.music_assistant.client.data.roomcorrection.CaptureLink
import io.music_assistant.client.data.roomcorrection.CaptureSocket
import kotlinx.coroutines.flow.map

/** Opens the capture socket like the one of a spoken announcement. */
internal class AppCaptureSocket(private val httpClient: HttpClient) : CaptureSocket {
    override suspend fun connect(url: String): CaptureLink {
        val link: AnnouncementLink = WebSocketLink.connect(httpClient, url)
        return object : CaptureLink {
            override val inbound = link.inbound.map { message ->
                when (message) {
                    is LinkInbound.Text -> CaptureInbound.Text(message.text)
                    is LinkInbound.Closed -> CaptureInbound.Closed(message.code, message.reason)
                }
            }

            override suspend fun sendText(text: String) = link.sendText(text)

            override suspend fun sendBinary(bytes: ByteArray) = link.sendBinary(bytes)

            override suspend fun close() = link.close()
        }
    }
}
