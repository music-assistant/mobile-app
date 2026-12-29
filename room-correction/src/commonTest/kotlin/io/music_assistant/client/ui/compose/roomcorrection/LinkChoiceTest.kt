package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import io.music_assistant.client.data.roomcorrection.RoomCorrectionLink
import kotlin.test.Test
import kotlin.test.assertEquals

class LinkChoiceTest {
    private val measuring = RoomCorrectionSession("s1", state = RoomCorrectionState.MEASURING)

    @Test
    fun `a link to the measurement on the screen changes nothing`() {
        assertEquals(LinkChoice.KEEP, linkChoice(RoomCorrectionLink.Session("s1"), measuring))
    }

    @Test
    fun `another link asks while a measurement runs and opens at once otherwise`() {
        val other = RoomCorrectionLink.Player("kitchen")

        assertEquals(LinkChoice.ASK, linkChoice(other, measuring))
        assertEquals(LinkChoice.OPEN, linkChoice(other, measuring.copy(state = RoomCorrectionState.RESULT)))
        assertEquals(LinkChoice.OPEN, linkChoice(RoomCorrectionLink.Session("s1"), null))
    }

    @Test
    fun `another link asks to discard the unsaved changes to a saved correction`() {
        val adjusting = RoomCorrectionSession("s1", state = RoomCorrectionState.RESULT, profileId = "p1")
        val other = RoomCorrectionLink.Player("kitchen")

        assertEquals(LinkChoice.ASK_DISCARD, linkChoice(other, adjusting, unsavedChanges = true))
    }
}
