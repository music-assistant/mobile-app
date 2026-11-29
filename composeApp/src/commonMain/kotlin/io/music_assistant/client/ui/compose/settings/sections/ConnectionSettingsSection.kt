package io.music_assistant.client.ui.compose.settings.sections

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.ui.compose.settings.LoginSection
import io.music_assistant.client.ui.compose.settings.ServerInfoSection
import io.music_assistant.client.ui.compose.settings.SettingsViewModel
import io.music_assistant.client.utils.SessionState

@Composable
fun ConnectionSettingsSection(viewModel: SettingsViewModel) {
    val sessionState by viewModel.sessionState.collectAsStateWithLifecycle()
    val connectionInfo by viewModel.savedConnectionInfo.collectAsStateWithLifecycle()

    sessionState.let {
        if (it is SessionState.Connected) {
            ServerInfoSection(
                connectionInfo = connectionInfo,
                serverInfo = it.serverInfo,
                isWebRTC = sessionState is SessionState.Connected.WebRTC,
                onDisconnect = viewModel::disconnect,
            )

            LoginSection(it.user)
        }
    }
}
