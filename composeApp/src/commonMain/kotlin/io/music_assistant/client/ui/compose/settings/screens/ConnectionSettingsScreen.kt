package io.music_assistant.client.ui.compose.settings.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import io.music_assistant.client.settings.ui.SettingsScreen
import io.music_assistant.client.ui.compose.settings.SettingsViewModel
import io.music_assistant.client.ui.compose.settings.sections.ConnectionSettingsSection

@Composable
fun ConnectionSettingsScreen(
    contentPadding: PaddingValues,
    viewModel: SettingsViewModel,
) {
    SettingsScreen(contentPadding = contentPadding) {
        ConnectionSettingsSection(viewModel, currentOnly = true)
    }
}
