package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession.Check
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession.Checks
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession.QuietLive
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import kotlin.test.Test
import kotlin.test.assertEquals

class CheckStatusTest {
    // A repeated check keeps the results of the one before until it ends.
    private val before = Checks(quiet = Check(ok = true), level = Check(ok = false))

    private fun session(state: RoomCorrectionState, checks: Checks) =
        RoomCorrectionSession("s1", state = state, checks = checks)

    @Test
    fun `the microphone test waits while the quiet room is recorded`() {
        val session = session(RoomCorrectionState.PHONE_CHECK, before.copy(quietLive = QuietLive()))

        assertEquals(CheckStatus.RUNNING, quietCheckStatus(session))
        assertEquals(CheckStatus.PENDING, microphoneTestStatus(session))
    }

    @Test
    fun `the quiet check no longer runs once the speaker is tested`() {
        val session = session(RoomCorrectionState.PHONE_CHECK, before)

        assertEquals(CheckStatus.DONE, quietCheckStatus(session))
        assertEquals(CheckStatus.RUNNING, microphoneTestStatus(session))
    }

    @Test
    fun `both checks show their own result once the check ends`() {
        val session = session(RoomCorrectionState.READY, before)

        assertEquals(CheckStatus.OK, quietCheckStatus(session))
        assertEquals(CheckStatus.FAILED, microphoneTestStatus(session))
    }
}
