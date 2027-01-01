package io.music_assistant.client.data.announcement

import io.music_assistant.client.data.model.server.SERVER_2_11_SCHEMA
import io.music_assistant.client.data.model.server.ServerPlayerConfig
import io.music_assistant.client.utils.myJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayerAnnouncementConfigTest {
    private fun config(
        vararg entries: Pair<String, String>,
        schemaVersion: Int? = SERVER_2_11_SCHEMA,
    ) = myJson.decodeFromString<ServerPlayerConfig>(
        entries.joinToString(prefix = """{"values":{""", postfix = "}}") { (key, entry) -> "\"$key\":$entry" },
    ).toAnnouncementConfig(schemaVersion)

    @Test
    fun `server defaults give the 15 to 75 range`() {
        val result = config(
            "announce_volume_strategy" to """{"default_value":"percentual"}""",
            "announce_volume_min" to """{"default_value":15}""",
            "announce_volume_max" to """{"default_value":75}""",
            "tts_pre_announce" to """{"default_value":true}""",
        )

        assertEquals(PlayerAnnouncementConfig(chime = true, volumeRange = 15..75, volumeAdjustable = true), result)
    }

    @Test
    fun `stored values win and a float level is rounded`() {
        val result = config(
            "announce_volume_min" to """{"value":20.4,"default_value":15}""",
            "announce_volume_max" to """{"value":90,"default_value":75}""",
            "tts_pre_announce" to """{"value":false,"default_value":true}""",
        )

        assertEquals(20..90, result.volumeRange)
        assertEquals(false, result.chime)
    }

    @Test
    fun `strategy none makes the custom volume ineffective before server 2_11`() {
        val strategy = "announce_volume_strategy" to """{"value":"none"}"""

        assertFalse(config(strategy, schemaVersion = SERVER_2_11_SCHEMA - 1).volumeAdjustable)
        assertFalse(config(strategy, schemaVersion = null).volumeAdjustable)
    }

    @Test
    fun `server 2_11 applies a custom volume under strategy none`() {
        assertTrue(config("announce_volume_strategy" to """{"value":"none"}""").volumeAdjustable)
    }

    @Test
    fun `hidden volume entries mark a player that cannot set the announcement volume`() {
        val result = config(
            "announce_volume_strategy" to """{"default_value":"percentual","hidden":true}""",
            "announce_volume_min" to """{"default_value":15,"hidden":true}""",
            "announce_volume_max" to """{"default_value":75,"hidden":true}""",
        )

        assertFalse(result.volumeAdjustable)
    }

    @Test
    fun `a minimum above the maximum leaves one level that is not adjustable`() {
        val result = config(
            "announce_volume_min" to """{"value":80}""",
            "announce_volume_max" to """{"value":60}""",
        )

        assertEquals(60..60, result.volumeRange)
        assertFalse(result.volumeAdjustable)
    }

    @Test
    fun `missing entries keep the full range and no chime`() {
        val result = config()

        assertEquals(0..100, result.volumeRange)
        assertTrue(result.volumeAdjustable)
        assertNull(result.chime)
    }
}
