package io.music_assistant.client.data.roomcorrection

import kotlinx.coroutines.flow.Flow

/** An open capture WebSocket. */
public interface CaptureLink {
    /** Single collector. Ends after [CaptureInbound.Closed] or when the socket goes away. */
    public val inbound: Flow<CaptureInbound>

    public suspend fun sendText(text: String)

    public suspend fun sendBinary(bytes: ByteArray)

    public suspend fun close()
}

public sealed interface CaptureInbound {
    public data class Text(val text: String) : CaptureInbound

    /** A close that the server explained. */
    public data class Closed(val code: Short?, val reason: String?) : CaptureInbound
}
