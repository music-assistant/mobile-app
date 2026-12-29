package io.music_assistant.client.data.roomcorrection

import io.music_assistant.client.utils.myJson
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CaptureProtocolTest {
    @Test
    fun `a frame is the capture time as float64 and then the samples as 24 bit integers in little endian`() {
        val frame = MeasurementCapture.Samples(floatArrayOf(-0.5f, 1.0f), timestamp = 2.0).toFrame()

        val time = byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0x40)
        // Full scale is 2^23, so 1.0 clips to the largest positive value.
        val samples = byteArrayOf(0, 0, 0xC0.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x7F)
        assertContentEquals(time + samples, frame)
    }

    @Test
    fun `hello carries the fields the server reads in the types it takes`() {
        val hello = myJson.parseToJsonElement(captureHelloMessage("abc", "android", "Google Pixel 8")).jsonObject

        assertEquals(
            buildJsonObject {
                put("type", "hello")
                put("session_id", "abc")
                put("sample_rate", 48000)
                put("channels", 1)
                put("format", "s24le")
                put("platform", "android")
                put("device", buildJsonObject { put("model", "Google Pixel 8") })
                put("timestamps", true)
            },
            hello,
        )
    }

    @Test
    fun `only the messages that start or end a capture are acted on`() {
        assertEquals(CaptureServerMessage.Ready, parseCaptureMessage("""{"type":"ready"}"""))
        assertEquals(CaptureServerMessage.Done, parseCaptureMessage("""{"type":"done"}"""))
        assertEquals(
            CaptureServerMessage.Error("capture_lost"),
            parseCaptureMessage("""{"type":"error","code":"capture_lost"}"""),
        )
        assertNull(parseCaptureMessage("""{"type":"level","rms_dbfs":-40.0,"peak_dbfs":-20.0}"""))
        assertNull(parseCaptureMessage("not json"))
    }
}
