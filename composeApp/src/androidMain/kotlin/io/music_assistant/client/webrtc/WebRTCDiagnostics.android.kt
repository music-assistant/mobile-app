package io.music_assistant.client.webrtc

/** OkHttp reports a socket failure as a typed exception, so its class name already says enough. */
internal actual fun platformErrorCode(error: Throwable): String? = null
