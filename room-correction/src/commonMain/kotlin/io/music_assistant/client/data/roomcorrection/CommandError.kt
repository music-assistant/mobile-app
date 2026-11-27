package io.music_assistant.client.data.roomcorrection

import io.music_assistant.client.api.Answer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** Why a room correction command failed, with an empty [code] for an error without one. */
internal data class CommandError(val code: String, val message: String? = null) {
    companion object {
        const val CONNECTION = "connection"

        /** The server does not know the command. */
        const val UNSUPPORTED = "unsupported"
    }
}

/** Null when the command succeeded. */
internal fun commandError(answer: Answer?): CommandError? {
    answer ?: return CommandError(CommandError.CONNECTION)
    val status = (answer.json["error_code"] as? JsonPrimitive)?.intOrNull ?: return null
    val code = answer.errorData("code")
    return when {
        code != null -> CommandError(code, answer.details)
        status == INVALID_COMMAND -> CommandError(CommandError.UNSUPPORTED)
        else -> CommandError("", answer.details)
    }
}

internal fun Answer.errorData(key: String): String? =
    ((json["data"] as? JsonObject)?.get(key) as? JsonPrimitive)?.contentOrNull

private val Answer.details: String? get() = (json["details"] as? JsonPrimitive)?.contentOrNull

private const val INVALID_COMMAND = 12
