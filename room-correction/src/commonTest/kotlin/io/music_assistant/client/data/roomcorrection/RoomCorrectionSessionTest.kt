package io.music_assistant.client.data.roomcorrection

import io.music_assistant.client.api.Event
import io.music_assistant.client.data.model.server.events.RoomCorrectionSessionUpdatedEvent
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import io.music_assistant.client.utils.myJson
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RoomCorrectionSessionTest {
    @Test
    fun `the session event decodes what the volume step and the microphone check show`() {
        val raw = """{
            "event": "room_correction_session_updated",
            "object_id": "abc",
            "data": {
                "session_id": "abc", "player_id": "player", "mode": "seat", "channels": ["FL", "FR"],
                "state": "ready", "phone_checked": false, "can_measure": true, "can_set_volume": true,
                "can_start_level": true, "can_continue_anyway": true, "volume": 35,
                "capture": {"connected": true, "platform": "android", "model": "Pixel 8", "level_dbfs": -68.4},
                "checks": {"quiet": {"ok": true}, "quiet_live": {"limit_dbfs": -60.0},
                    "level": {"ok": false, "hint": "too_loud"}, "self_test": {"ok": true, "compensated": false}},
                "issues": [{"code": "level_dependent", "severity": "info", "channel": "FL",
                    "ranges_hz": [[63.4, 248.1]]}],
                "live_level": {"snr_db": 24.5, "hint": "good", "seconds_left": 42, "timed_out": true},
                "progress": {"stage": "measuring", "fraction": 0.5, "seconds_left": 7, "step_seconds_left": 7},
                "error": "capture_lost"
            }
        }"""

        val event = Event(myJson.parseToJsonElement(raw).jsonObject).event()

        assertTrue(event is RoomCorrectionSessionUpdatedEvent)
        assertEquals("abc", event.objectId)
        val session = event.data
        assertEquals(RoomCorrectionState.READY, session.state)
        assertEquals(listOf("FL", "FR"), session.channels)
        assertTrue(session.canMeasure && session.canSetVolume && session.canStartLevel && session.canContinueAnyway)
        assertFalse(session.phoneChecked)
        assertEquals(35, session.volume)
        assertEquals(RoomCorrectionSession.Capture(connected = true, levelDbfs = -68.4), session.capture)
        assertEquals(-60.0, session.checks.quietLive?.limitDbfs)
        assertEquals(RoomCorrectionSession.Check(ok = false, hint = "too_loud"), session.checks.level)
        assertEquals(
            RoomCorrectionSession.Issue("level_dependent", "info", "FL", rangesHz = listOf(listOf(63.4, 248.1))),
            session.issues.single(),
        )
        assertEquals(RoomCorrectionSession.LiveLevel(hint = "good", timedOut = true), session.liveLevel)
        assertEquals(
            RoomCorrectionSession.Progress("measuring", fraction = 0.5, secondsLeft = 7, stepSecondsLeft = 7),
            session.progress,
        )
        assertEquals("capture_lost", session.error)
    }

    @Test
    fun `a state this app does not know decodes as unknown and counts as no measurement`() {
        val session = myJson.decodeFromString<RoomCorrectionSession>(
            """{"session_id": "abc", "state": "calibrating"}""",
        )

        assertEquals(RoomCorrectionState.UNKNOWN, session.state)
        assertFalse(session.measuring)
    }
}
