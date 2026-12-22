package io.music_assistant.client.audiooutput

import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.music_assistant.client.api.Request
import io.music_assistant.client.utils.myJson
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

/** Sends one command to the server and gives its result. Throws if the server refuses it. */
internal fun interface MusicAssistantApi {
    suspend fun send(request: Request): JsonElement
}

/**
 * The HTTP form of the server API. The extension lives for one playback and sends a few commands,
 * so it does not need the session of the app.
 */
internal class HttpMusicAssistantApi(
    private val http: HttpClient,
    private val server: AudioOutputServer,
) : MusicAssistantApi {
    override suspend fun send(request: Request): JsonElement =
        withTimeoutOrNull(TIMEOUT_MILLIS) { post(request) } ?: error("${request.command}: no answer")

    private suspend fun post(request: Request): JsonElement {
        val response = http.post("${server.webUrl}/api") {
            bearerAuth(server.token)
            contentType(ContentType.Application.Json)
            setBody(myJson.encodeToString(Request.serializer(), request))
        }
        val body = response.bodyAsText()
        check(response.status.isSuccess()) {
            "${request.command} refused (${response.status.value}): ${body.take(ERROR_LENGTH)}"
        }
        return if (body.isBlank()) JsonNull else myJson.parseToJsonElement(body)
    }

    private companion object {
        const val TIMEOUT_MILLIS = 8_000L
        const val ERROR_LENGTH = 200
    }
}
