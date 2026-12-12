package io.music_assistant.client.ui.compose.settings.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import io.music_assistant.client.settings.ui.SettingsScreen
import io.music_assistant.client.ui.compose.settings.sections.LogsSection

@Composable
fun LogsSettingsScreen(contentPadding: PaddingValues) {
    SettingsScreen(contentPadding = contentPadding) {
        LogsSection(showTitle = false)
    }
}
