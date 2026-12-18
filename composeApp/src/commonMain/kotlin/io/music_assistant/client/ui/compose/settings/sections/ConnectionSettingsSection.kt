package io.music_assistant.client.ui.compose.settings.sections

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.settings.currentServer
import io.music_assistant.client.settings.ui.SettingsSection
import io.music_assistant.client.settings.ui.SettingsSectionTitle
import io.music_assistant.client.ui.compose.auth.AuthenticationPanel
import io.music_assistant.client.ui.compose.auth.AuthenticationViewModel
import io.music_assistant.client.ui.compose.settings.SettingsViewModel
import io.music_assistant.client.utils.SessionState
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.auth_title
import musicassistantclient.composeapp.generated.resources.settings_known_servers
import musicassistantclient.composeapp.generated.resources.settings_other_servers
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ConnectionSettingsSection(viewModel: SettingsViewModel, currentOnly: Boolean = false) {
    val sessionState by viewModel.sessionState.collectAsStateWithLifecycle()
    (sessionState as? SessionState.Connected)?.let {
        KnownServers(
            viewModel,
            it,
            currentOnly = currentOnly,
        )
    }
}

/**
 * The known servers of [SettingsViewModel]. While [sessionState] is connected, its server comes
 * first under its own title, and the sign-in form follows it until somebody signs in.
 */
@Composable
fun KnownServers(
    viewModel: SettingsViewModel,
    sessionState: SessionState,
    currentOnly: Boolean = false,
) {
    val servers by viewModel.knownServers.collectAsStateWithLifecycle()
    val session = sessionState as? SessionState.Connected
    val current = session?.let { currentServer(it, servers) }
    current?.let {
        // The logout of the authentication manager blocks the next automatic sign-in.
        val authViewModel = koinViewModel<AuthenticationViewModel>()
        CurrentServerSection(
            current = it,
            onConnect = viewModel::connectTo,
            onSwitchRoute = { route -> viewModel.switchRoute(it, route) },
            onForgetUser = { user -> viewModel.forgetUser(it.server, user) },
            onLogout = authViewModel::logout,
            onDisconnect = viewModel::disconnect,
        )
    }

    if (!currentOnly) {
        if (session != null && session.user == null) {
            SettingsSection {
                SettingsSectionTitle(stringResource(Res.string.auth_title))
                AuthenticationPanel(modifier = Modifier.fillMaxWidth())
            }
        }

        KnownServersSection(
            title = stringResource(
                if (current == null) Res.string.settings_known_servers else Res.string.settings_other_servers,
            ),
            servers = servers.filterNot { it.serverId == current?.server?.serverId },
            onConnect = viewModel::connectTo,
            onForgetUser = viewModel::forgetUser,
            onForgetServer = viewModel::forgetServer,
        )
    }
}
