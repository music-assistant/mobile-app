package io.music_assistant.client.data.roomcorrection

import io.music_assistant.client.api.Answer
import io.music_assistant.client.utils.myJson
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CommandErrorTest {
    private fun answer(json: String) = Answer(myJson.parseToJsonElement(json).jsonObject)

    @Test
    fun `an answer with a result is no error and no answer is a lost connection`() {
        assertNull(commandError(answer("""{"message_id": "1", "result": null}""")))
        assertEquals(CommandError(CommandError.CONNECTION), commandError(null))
    }

    @Test
    fun `a room correction error keeps its code`() {
        val refused =
            answer("""{"message_id": "1", "error_code": 12, "details": "Gone", "data": {"code": "unknown_session"}}""")

        assertEquals(CommandError("unknown_session", "Gone"), commandError(refused))
    }

    @Test
    fun `a command the server does not have is told apart from other errors`() {
        val unknown = answer("""{"message_id": "1", "error_code": 12, "details": "Invalid command: x"}""")

        assertEquals(CommandError(CommandError.UNSUPPORTED), commandError(unknown))
    }

    @Test
    fun `an error without a room correction code carries what the server said`() {
        val refused = answer("""{"message_id": "1", "error_code": 999, "details": "Too little memory"}""")

        assertEquals(CommandError(code = "", message = "Too little memory"), commandError(refused))
    }
}
