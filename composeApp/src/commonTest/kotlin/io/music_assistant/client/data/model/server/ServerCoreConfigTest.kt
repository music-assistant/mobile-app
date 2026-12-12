package io.music_assistant.client.data.model.server

import io.music_assistant.client.utils.myJson
import kotlin.test.Test
import kotlin.test.assertEquals

/** The `config/core/get` answer for the players domain, cut to `volume_step`. */
class ServerCoreConfigTest {
    @Test
    fun readsTheConfiguredVolumeStep() {
        val config = myJson.decodeFromString<ServerCoreConfig>(
            """
            {"values": {"volume_step": {"key": "volume_step", "type": "integer",
              "value": 1, "default_value": 0, "range": [0, 10]}}}
            """.trimIndent(),
        )

        assertEquals(1, config.volumeStep)
    }

    @Test
    fun anUnsetVolumeStepIsTheAdaptiveDefault() {
        val config = myJson.decodeFromString<ServerCoreConfig>(
            """
            {"values": {"volume_step": {"key": "volume_step", "type": "integer",
              "default_value": 0}}}
            """.trimIndent(),
        )

        assertEquals(0, config.volumeStep)
    }

    @Test
    fun aDomainWithoutTheSettingIsTheAdaptiveDefault() {
        assertEquals(0, myJson.decodeFromString<ServerCoreConfig>("""{"values": {}}""").volumeStep)
    }
}
