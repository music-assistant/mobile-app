package io.music_assistant.client.settings

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertFalse

class TapTableCleanupTest {
    @Test
    fun `the local tap table is removed on start`() {
        val settings = MapSettings("default_click_actions" to "{}")
        SettingsRepository(settings, MapSettings())
        assertFalse(settings.hasKey("default_click_actions"))
    }
}
