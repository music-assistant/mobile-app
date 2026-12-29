package io.music_assistant.client.data.roomcorrection

import io.music_assistant.client.utils.myJson
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.math.round

/** A server message on the room correction capture socket that this client acts on. */
internal sealed interface CaptureServerMessage {
    data object Ready : CaptureServerMessage

    data object Done : CaptureServerMessage

    data class Error(val code: String?) : CaptureServerMessage
}

internal fun parseCaptureMessage(text: String): CaptureServerMessage? {
    val json = runCatching { myJson.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
    return when ((json["type"] as? JsonPrimitive)?.contentOrNull) {
        "ready" -> CaptureServerMessage.Ready
        "done" -> CaptureServerMessage.Done
        "error" -> CaptureServerMessage.Error((json["code"] as? JsonPrimitive)?.contentOrNull)
        else -> null
    }
}

internal fun captureAuthMessage(token: String) = buildJsonObject {
    put("type", "auth")
    put("token", token)
}.toString()

internal fun captureErrorMessage(code: String) = buildJsonObject {
    put("type", "error")
    put("code", code)
}.toString()

internal fun captureHelloMessage(sessionId: String, platform: String, model: String) = buildJsonObject {
    put("type", "hello")
    put("session_id", sessionId)
    put("sample_rate", MEASUREMENT_SAMPLE_RATE)
    put("channels", 1)
    put("format", "s24le")
    put("platform", platform)
    put("device", buildJsonObject { put("model", model) })
    put("timestamps", true)
}.toString()

/** One binary frame: the capture time as a little endian float64, then the samples as `s24le`. */
internal fun MeasurementCapture.Samples.toFrame(): ByteArray {
    val bytes = ByteArray(Double.SIZE_BYTES + samples.size * S24_BYTES)
    val time = timestamp.toRawBits()
    for (byte in 0 until Double.SIZE_BYTES) bytes[byte] = (time shr (byte * Byte.SIZE_BITS)).toByte()
    samples.forEachIndexed { index, sample ->
        val value = round(sample * S24_FULL_SCALE).toInt().coerceIn(-S24_FULL_SCALE, S24_FULL_SCALE - 1)
        for (byte in 0 until S24_BYTES) {
            bytes[Double.SIZE_BYTES + index * S24_BYTES + byte] = (value shr (byte * Byte.SIZE_BITS)).toByte()
        }
    }
    return bytes
}

private const val S24_BYTES = 3
private const val S24_FULL_SCALE = 1 shl 23
