package io.music_assistant.client.api

import io.music_assistant.client.data.model.server.ServerPlayer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Guards the contract of [Answer.resultAs]: a decode failure must stay
 * local to the affected RPC rather than escape into the calling coroutine.
 * An uncaught [SerializationException] on a background dispatcher on
 * Kotlin/Native aborts the whole process, so `resultAs` must:
 *
 *  - return the decoded model on success,
 *  - return `null` when `result` is absent or JSON null,
 *  - return `null` (and log) when the payload shape doesn't match `T`.
 */
class AnswerTest {
    private fun envelope(resultJson: String): Answer {
        val raw = """{"message_id": "m1", "result": $resultJson}"""
        return Answer(Json.parseToJsonElement(raw) as JsonObject)
    }

    private fun envelopeNoResult(): Answer {
        val raw = """{"message_id": "m1"}"""
        return Answer(Json.parseToJsonElement(raw) as JsonObject)
    }

    @Test
    fun decodesValidResult() {
        val answer = envelope("""{"player_id": "p1", "type": "player"}""")

        val player = answer.resultAs<ServerPlayer>()

        assertNotNull(player)
        assertEquals("p1", player.playerId)
    }

    @Test
    fun returnsNullWhenResultIsAbsent() {
        val answer = envelopeNoResult()

        assertNull(answer.resultAs<ServerPlayer>())
    }

    @Test
    fun returnsNullWhenResultIsJsonNull() {
        // Server sends "result": null for RPCs with no value — e.g. the provider
        // icon request for a provider without an icon. Must return null without
        // going through the decode-failure warning path.
        val answer = envelope("null")

        assertNull(answer.resultAs<String>())
        assertNull(answer.resultAs<ServerPlayer>())
    }

    @Test
    fun decodesStringResult() {
        // Positive control for the JSON-null guard above: real string results
        // must still decode.
        val answer = envelope(""""just a string"""")

        assertEquals("just a string", answer.resultAs<String>())
    }

    @Test
    fun returnsNullOnUnrecoverableShapeMismatch() {
        // Use a shape that cannot possibly decode into ServerPlayer — an
        // array where an object is required. The try/catch must contain
        // the failure instead of letting it escape the coroutine.
        val answer = envelope("""[1,2,3]""")

        val player = answer.resultAs<ServerPlayer>()

        assertNull(player, "Shape mismatch must return null, not throw")
    }

    @Test
    fun returnsNullWhenResultIsWrongPrimitive() {
        val answer = envelope(""""just a string"""")

        assertNull(answer.resultAs<ServerPlayer>())
    }

    @Test
    fun listDecodeSkipsOnlyTheMalformedElement() {
        // A player without its required id must not take the other players down with it.
        val answer = envelope("""[{"player_id": "p1"}, {"type": "player"}, {"player_id": "p3"}]""")

        assertEquals(listOf("p1", "p3"), answer.resultAsEach<ServerPlayer>()?.map { it.playerId })
    }

    @Test
    fun listDecodeOfANonListResultIsNull() {
        assertNull(envelopeNoResult().resultAsEach<ServerPlayer>())
        assertNull(envelope("null").resultAsEach<ServerPlayer>())
        assertNull(envelope("""{"player_id": "p1"}""").resultAsEach<ServerPlayer>())
    }

    @Test
    fun messageIdIsReadable() {
        val answer = envelopeNoResult()

        assertEquals("m1", answer.messageId)
    }
}
