package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import kotlin.test.Test
import kotlin.test.assertEquals

class RoomCorrectionPageTest {
    private fun page(state: RoomCorrectionState) = pageOf(RoomCorrectionSession("s1", state = state), setup = false)

    @Test
    fun `without a session the profiles show until the setup is opened`() {
        assertEquals(Page.PROFILES, pageOf(null, setup = false))
        assertEquals(Page.SETUP, pageOf(null, setup = true))
    }

    @Test
    fun `every state has a page and only the steps that measure record`() {
        val pages = RoomCorrectionState.entries.associateWith(::page)

        assertEquals(
            mapOf(
                RoomCorrectionState.WAITING_FOR_MIC to Page.LEVEL,
                RoomCorrectionState.LEVEL to Page.LEVEL,
                RoomCorrectionState.READY to Page.LEVEL,
                RoomCorrectionState.FAILED to Page.ENDED,
                RoomCorrectionState.CANCELLED to Page.ENDED,
                RoomCorrectionState.UNKNOWN to Page.UPDATE_APP,
            ),
            pages,
        )
        assertEquals(setOf(Page.LEVEL), Page.entries.filter { it.microphone }.toSet())
    }
}
