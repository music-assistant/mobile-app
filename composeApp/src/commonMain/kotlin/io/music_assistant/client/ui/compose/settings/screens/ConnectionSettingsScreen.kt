package io.music_assistant.client.ui.compose.settings.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.settings.currentServer
import io.music_assistant.client.settings.ui.SettingsScreen
import io.music_assistant.client.ui.compose.auth.AuthenticationViewModel
import io.music_assistant.client.ui.compose.settings.SettingsViewModel
import io.music_assistant.client.utils.SessionState
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.auth_logout
import musicassistantclient.composeapp.generated.resources.settings_disconnect
import org.jetbrains.compose.resources.stringResource

@Composable
fun ConnectionSettingsScreen(
    contentPadding: PaddingValues,
    settingsViewModel: SettingsViewModel,
    authViewModel: AuthenticationViewModel,
) {
    val sessionState by settingsViewModel.sessionState.collectAsStateWithLifecycle()
    val servers by settingsViewModel.knownServers.collectAsStateWithLifecycle()
    val session = sessionState as? SessionState.Connected
    val current = session?.let { currentServer(it, servers) }

    if (current != null) {
        SettingsScreen(contentPadding = contentPadding) {
            if (current.signedInUser != null) {
                OutlinedButton(onClick = authViewModel::logout) { Text(stringResource(Res.string.auth_logout)) }
            }

            OutlinedButton(
                onClick = settingsViewModel::disconnect,
            ) { Text(stringResource(Res.string.settings_disconnect)) }
        }
    }
}
