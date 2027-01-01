package io.music_assistant.client.api

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/** Pins the wire shape of the builtin add-by-URL commands. */
class BuiltinRequestTest {
    @Test
    fun addRadioCarriesCommandAndTrimmedArgs() {
        val request = Request.Builtin.addRadio(
            url = "  https://stream.example.com/radio.mp3  ",
            name = "  Example Radio  ",
        )

        assertEquals("builtin/add_radio", request.command)
        assertEquals(JsonPrimitive("https://stream.example.com/radio.mp3"), request.args?.get("url"))
        assertEquals(JsonPrimitive("Example Radio"), request.args?.get("name"))
        assertEquals(setOf("url", "name"), request.args?.keys)
    }

    @Test
    fun addTrackCarriesCommandAndTrimmedArgs() {
        val request = Request.Builtin.addTrack(
            url = "  https://cdn.example.com/song.flac  ",
            name = "  Example Track  ",
        )

        assertEquals("builtin/add_track", request.command)
        assertEquals(JsonPrimitive("https://cdn.example.com/song.flac"), request.args?.get("url"))
        assertEquals(JsonPrimitive("Example Track"), request.args?.get("name"))
        assertEquals(setOf("url", "name"), request.args?.keys)
    }
}
