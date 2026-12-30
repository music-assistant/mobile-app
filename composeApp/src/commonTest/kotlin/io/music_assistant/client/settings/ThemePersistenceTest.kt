package io.music_assistant.client.settings

import com.russhwolf.settings.MapSettings
import io.music_assistant.client.ui.theme.ThemeSetting
import kotlin.test.Test
import kotlin.test.assertEquals

class ThemePersistenceTest {
    @Test
    fun `nothing stored follows the system`() {
        val repo = SettingsRepository(MapSettings(), MapSettings())
        assertEquals(ThemeSetting.FollowSystem, repo.theme.value)
    }

    @Test
    fun `set then read back the theme`() {
        val settings = MapSettings()
        SettingsRepository(settings, MapSettings()).setTheme(ThemeSetting.Light)
        assertEquals(ThemeSetting.Light, SettingsRepository(settings, MapSettings()).theme.value)
    }

    @Test
    fun `a choice of an older app version comes back`() {
        val settings = MapSettings("theme" to "Dark")
        assertEquals(ThemeSetting.Dark, SettingsRepository(settings, MapSettings()).theme.value)
    }

    @Test
    fun `an unknown stored value follows the system`() {
        val settings = MapSettings("theme" to "Sepia")
        assertEquals(ThemeSetting.FollowSystem, SettingsRepository(settings, MapSettings()).theme.value)
    }
}
