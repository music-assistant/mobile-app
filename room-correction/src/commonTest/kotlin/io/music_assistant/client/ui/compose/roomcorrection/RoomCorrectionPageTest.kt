package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import kotlin.test.Test
import kotlin.test.assertEquals

class RoomCorrectionPageTest {
    private val checked = RoomCorrectionSession.Checks(quiet = RoomCorrectionSession.Check(ok = true))

    private fun page(
        state: RoomCorrectionState,
        checks: RoomCorrectionSession.Checks = RoomCorrectionSession.Checks(),
        settingVolume: Boolean = false,
        canSetVolume: Boolean = true,
    ) = pageOf(
        RoomCorrectionSession("s1", state = state, checks = checks, canSetVolume = canSetVolume),
        setup = false,
        settingVolume = settingVolume,
    )

    @Test
    fun `without a session the profiles show until the setup is opened`() {
        assertEquals(Page.PROFILES, pageOf(null, setup = false, settingVolume = false))
        assertEquals(Page.SETUP, pageOf(null, setup = true, settingVolume = false))
    }

    @Test
    fun `every state has a page and only the steps that measure record`() {
        val pages = RoomCorrectionState.entries.associateWith { page(it) }

        assertEquals(
            mapOf(
                RoomCorrectionState.WAITING_FOR_MIC to Page.LEVEL,
                RoomCorrectionState.LEVEL to Page.LEVEL,
                RoomCorrectionState.PHONE_CHECK to Page.PHONE_CHECK,
                RoomCorrectionState.READY to Page.LEVEL,
                RoomCorrectionState.FAILED to Page.ENDED,
                RoomCorrectionState.CANCELLED to Page.ENDED,
                RoomCorrectionState.UNKNOWN to Page.UPDATE_APP,
            ),
            pages,
        )
        assertEquals(setOf(Page.LEVEL, Page.PHONE_CHECK), Page.entries.filter { it.microphone }.toSet())
    }

    @Test
    fun `the microphone check shows once it ran at this volume`() {
        assertEquals(Page.LEVEL, page(RoomCorrectionState.READY))
        assertEquals(Page.PHONE_CHECK, page(RoomCorrectionState.READY, checked))
        assertEquals(Page.PHONE_CHECK, page(RoomCorrectionState.WAITING_FOR_MIC, checked))
    }

    @Test
    fun `changing the volume brings the volume step back only while the volume can change`() {
        assertEquals(Page.LEVEL, page(RoomCorrectionState.READY, checked, settingVolume = true))
        assertEquals(
            Page.PHONE_CHECK,
            page(RoomCorrectionState.READY, checked, settingVolume = true, canSetVolume = false),
        )
    }
}
