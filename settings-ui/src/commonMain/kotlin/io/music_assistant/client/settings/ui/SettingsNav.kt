package io.music_assistant.client.settings.ui

import androidx.navigation3.runtime.NavKey
import io.music_assistant.client.ui.utils.DisplayString

interface SettingsNav : NavKey {
    val title: DisplayString
}
