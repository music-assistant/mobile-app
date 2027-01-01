package io.music_assistant.client.ui.theme

import androidx.lifecycle.ViewModel
import io.music_assistant.client.settings.SettingsRepository

class ThemeViewModel(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    val theme = settingsRepository.theme
    fun setTheme(theme: ThemeSetting) = settingsRepository.setTheme(theme)
    val accentColor = settingsRepository.accentColor
    fun setAccentColor(accent: AccentColor) = settingsRepository.setAccentColor(accent)
}
