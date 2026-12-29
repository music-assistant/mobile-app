package io.music_assistant.client.data.model.server.roomcorrection

import io.music_assistant.client.api.Event
import io.music_assistant.client.data.model.server.events.RoomCorrectionProfilesUpdatedEvent
import io.music_assistant.client.data.model.server.events.RoomCorrectionSettingUpdatedEvent
import io.music_assistant.client.utils.myJson
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RoomCorrectionProfileTest {
    @Test
    fun `the profiles event decodes the profiles the room correction screen lists`() {
        val raw = """{
            "event": "room_correction_profiles_updated",
            "object_id": "player",
            "data": [{"profile_id": "0123456789abcdef", "name": "Sofa", "created_at": 1762380000.5,
                "session_id": "s1", "variant": "detailed",
                "sound": {"preset": "warm", "bass_db": 0.0, "treble_db": 1.5},
                "options": {"dip_lift": true}, "recordings_kept": true, "copy_as": "convolution"}]
        }"""

        val event = Event(myJson.parseToJsonElement(raw).jsonObject).event()

        assertTrue(event is RoomCorrectionProfilesUpdatedEvent)
        assertEquals(
            RoomCorrectionProfile("0123456789abcdef", "Sofa", 1762380000.5, "s1", recordingsKept = true),
            event.data.single(),
        )
    }

    @Test
    fun `the setting event decodes which profile the player plays`() {
        val raw = """{
            "event": "room_correction_setting_updated",
            "object_id": "player",
            "data": {"player_id": "player", "enabled": true, "profile_id": "p1"}
        }"""

        val event = Event(myJson.parseToJsonElement(raw).jsonObject).event()

        assertTrue(event is RoomCorrectionSettingUpdatedEvent)
        assertEquals(RoomCorrectionSetting("player", enabled = true, profileId = "p1"), event.data)
    }
}
