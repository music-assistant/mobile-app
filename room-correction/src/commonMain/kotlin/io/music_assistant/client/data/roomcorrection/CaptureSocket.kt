package io.music_assistant.client.data.roomcorrection

/** Opens the WebSocket that takes the microphone, which the app supplies. */
public fun interface CaptureSocket {
    public suspend fun connect(url: String): CaptureLink
}
