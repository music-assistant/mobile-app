package io.music_assistant.client.webrtc

import io.ktor.client.engine.darwin.DarwinHttpRequestException

internal actual fun platformErrorCode(error: Throwable): String? =
    generateSequence(error) { it.cause }
        .filterIsInstance<DarwinHttpRequestException>()
        .firstOrNull()
        ?.origin
        ?.let { "${it.domain}:${it.code}" }
