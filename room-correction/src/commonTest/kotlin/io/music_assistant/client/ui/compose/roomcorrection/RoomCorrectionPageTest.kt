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
        phoneChecked: Boolean = false,
        naming: Boolean = false,
        preparing: Boolean = false,
        changingSound: Boolean = false,
        calibrated: Boolean = false,
    ) = pageOf(
        RoomCorrectionSession(
            "s1",
            state = state,
            checks = checks,
            canSetVolume = canSetVolume,
            phoneChecked = phoneChecked,
        ),
        setup = false,
        settingVolume = settingVolume,
        naming = naming,
        preparing = preparing,
        changingSound = changingSound,
        calibrated = calibrated,
    )

    @Test
    fun `without a session the profiles show until the setup is opened and the intro follows the setup`() {
        assertEquals(Page.PROFILES, pageOf(null, setup = false, settingVolume = false, naming = false, intro = true))
        assertEquals(Page.SETUP, pageOf(null, setup = true, settingVolume = false, naming = false))
        assertEquals(Page.INTRO, pageOf(null, setup = true, settingVolume = false, naming = false, intro = true))
    }

    @Test
    fun `turning the phone over or setting up a calibrated microphone shows before the volume step only`() {
        assertEquals(Page.PREPARE, page(RoomCorrectionState.WAITING_FOR_MIC, preparing = true))
        assertEquals(Page.CALIBRATION, page(RoomCorrectionState.WAITING_FOR_MIC, preparing = true, calibrated = true))
        assertEquals(Page.PREPARE, page(RoomCorrectionState.READY, preparing = true))
        assertEquals(Page.PHONE_CHECK, page(RoomCorrectionState.READY, checked, preparing = true))
        assertEquals(Page.LEVEL, page(RoomCorrectionState.LEVEL, preparing = true))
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
                RoomCorrectionState.MEASURING to Page.MEASURING,
                RoomCorrectionState.SPOT_DONE to Page.LEVEL,
                RoomCorrectionState.COMPUTING to Page.COMPUTING,
                RoomCorrectionState.RESULT to Page.RESULT,
                RoomCorrectionState.APPLIED to Page.RESULT,
                RoomCorrectionState.FAILED to Page.ENDED,
                RoomCorrectionState.CANCELLED to Page.ENDED,
                RoomCorrectionState.UNKNOWN to Page.UPDATE_APP,
            ),
            pages,
        )
        assertEquals(
            setOf(Page.CALIBRATION, Page.LEVEL, Page.PHONE_CHECK, Page.MEASURING),
            Page.entries.filter { it.microphone }.toSet(),
        )
    }

    @Test
    fun `the microphone check shows once it ran at this volume`() {
        assertEquals(Page.LEVEL, page(RoomCorrectionState.READY))
        assertEquals(Page.PHONE_CHECK, page(RoomCorrectionState.READY, checked))
        assertEquals(Page.PHONE_CHECK, page(RoomCorrectionState.WAITING_FOR_MIC, checked))
    }

    @Test
    fun `the spots follow a passed microphone check also while the microphone reconnects`() {
        assertEquals(Page.MEASURING, page(RoomCorrectionState.READY, checked, phoneChecked = true))
        assertEquals(Page.MEASURING, page(RoomCorrectionState.WAITING_FOR_MIC, checked, phoneChecked = true))
    }

    @Test
    fun `changing the volume brings the volume step back only while the volume can change`() {
        assertEquals(Page.LEVEL, page(RoomCorrectionState.READY, checked, settingVolume = true, phoneChecked = true))
        assertEquals(
            Page.MEASURING,
            page(RoomCorrectionState.READY, checked, settingVolume = true, canSetVolume = false, phoneChecked = true),
        )
    }

    @Test
    fun `changing the volume after a refused spot brings the volume step back`() {
        assertEquals(
            Page.LEVEL,
            page(RoomCorrectionState.SPOT_DONE, checked, settingVolume = true, phoneChecked = true),
        )
    }

    @Test
    fun `a new volume between two spots brings the check back before the next spot`() {
        assertEquals(Page.LEVEL, page(RoomCorrectionState.SPOT_DONE))
        assertEquals(Page.PHONE_CHECK, page(RoomCorrectionState.SPOT_DONE, checked))
        assertEquals(Page.MEASURING, page(RoomCorrectionState.SPOT_DONE, checked, phoneChecked = true))
    }

    @Test
    fun `a result asks for its name only while naming and shows its sound while it changes`() {
        assertEquals(Page.NAME, page(RoomCorrectionState.RESULT, naming = true, changingSound = true))
        assertEquals(Page.SOUND, page(RoomCorrectionState.RESULT, changingSound = true))
        assertEquals(Page.MEASURING, page(RoomCorrectionState.SPOT_DONE, naming = true, phoneChecked = true))
    }
}
