package io.music_assistant.client.api

import co.touchlab.kermit.Logger
import io.music_assistant.client.utils.myJson
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonPrimitive

data class Answer(
    val json: JsonObject,
) {
    val messageId: String? = json["message_id"]?.jsonPrimitive?.contentOrNull
    val result: JsonElement? = json["result"]

    /** True when the server refused the command. The transport still delivered the answer. */
    val isError: Boolean get() = json.containsKey("error_code")

    /**
     * Decode the RPC result payload as [T], returning `null` if there's no
     * result (absent or JSON null) or if the payload doesn't match the Kotlin model. Decode
     * failures are logged with a truncated JSON preview (so the reason is
     * recoverable from logs) rather than thrown — an uncaught
     * [SerializationException] on a background coroutine dispatcher aborts
     * the whole Kotlin/Native process, so schema drift must stay local to the
     * affected RPC rather than crash the app.
     */
    inline fun <reified T : Any> resultAs(): T? {
        val payload = result ?: return null
        // JSON null means "no value", same as an absent result: decoding it would
        // throw for every T and spam the log for RPCs that legitimately return null.
        if (payload is JsonNull) return null
        return decodeOrNull<T>(payload, "RPC result")
    }

    /**
     * Decode a list result one element at a time. An element that does not match [T] is
     * logged and skipped, so one malformed entry (#1478) does not drop the whole list.
     * A result that is absent, JSON null or not an array behaves like [resultAs].
     */
    inline fun <reified T : Any> resultAsEach(): List<T>? =
        when (val payload = result) {
            is JsonArray -> payload.mapNotNull { decodeOrNull<T>(it, "RPC list element") }
            else -> resultAs<List<T>>()
        }

    @PublishedApi
    internal inline fun <reified T : Any> decodeOrNull(element: JsonElement, what: String): T? =
        try {
            myJson.decodeFromJsonElement<T>(element)
        } catch (e: SerializationException) {
            logger.w(e) {
                val preview = element.toString().take(500)
                "Failed to decode $what as ${T::class.simpleName}: $preview"
            }
            null
        }

    companion object {
        // `@PublishedApi internal` (not `private`) is required so the inline
        // `resultAs` above can reference this from call-site bytecode.
        @PublishedApi
        internal val logger = Logger.withTag("Answer")
    }
}
