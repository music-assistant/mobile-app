package io.music_assistant.client.ui.compose.settings.sections

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.data.model.server.ServerInfo
import io.music_assistant.client.data.model.server.User
import io.music_assistant.client.settings.ui.SettingsSection
import io.music_assistant.client.settings.ui.SettingsSectionTitle
import io.music_assistant.client.ui.compose.auth.AuthenticationPanel
import io.music_assistant.client.ui.compose.common.UnsupportedInstallCard
import io.music_assistant.client.ui.compose.settings.SettingsViewModel
import io.music_assistant.client.utils.SessionState
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.auth_title
import musicassistantclient.composeapp.generated.resources.settings_connected_webrtc
import musicassistantclient.composeapp.generated.resources.settings_disconnect
import musicassistantclient.composeapp.generated.resources.settings_server
import musicassistantclient.composeapp.generated.resources.settings_version_info
import org.jetbrains.compose.resources.stringResource

@Composable
fun ConnectionSettingsSection(viewModel: SettingsViewModel) {
    val sessionState by viewModel.sessionState.collectAsStateWithLifecycle()
    val connectionInfo by viewModel.savedConnectionInfo.collectAsStateWithLifecycle()

    sessionState.let {
        if (it is SessionState.Connected) {
            ServerInfoSection(
                connectionInfo = connectionInfo,
                serverInfo = it.serverInfo,
                isWebRTC = it is SessionState.Connected.WebRTC,
                onDisconnect = viewModel::disconnect,
            )

            LoginSection(it.user)

            KnownServers(viewModel, it)
        }
    }
}

/** The known servers of [SettingsViewModel], with the session marked. */
@Composable
fun KnownServers(viewModel: SettingsViewModel, sessionState: SessionState) {
    val servers by viewModel.knownServers.collectAsStateWithLifecycle()
    val connected = sessionState as? SessionState.Connected
    KnownServersSection(
        servers = servers,
        connectedServerId = connected?.serverInfo?.serverId,
        signedInUserId = connected?.user?.userId,
        onConnect = viewModel::connectTo,
        onForgetUser = viewModel::forgetUser,
        onForgetServer = viewModel::forgetServer,
    )
}

@Composable
private fun ServerInfoSection(
    connectionInfo: ConnectionInfo?,
    serverInfo: ServerInfo?,
    isWebRTC: Boolean = false,
    onDisconnect: () -> Unit,
) {
    SettingsSection {
        SettingsSectionTitle(stringResource(Res.string.settings_server))

        // Older servers send no name, so the address line stays the headline for them.
        serverInfo?.name?.takeIf { it.isNotBlank() }?.let { name ->
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 2.dp),
            )
        }

        val connectionText = if (isWebRTC) {
            stringResource(Res.string.settings_connected_webrtc)
        } else {
            connectionInfo?.let { "${it.host}:${it.port}${it.basePath}" }
        }
        val externalUrl = serverInfo?.externalUrl
            ?.takeIf {
                it.isNotBlank() &&
                        connectionInfo?.host?.let { host -> !it.contains(host) } ?: true
            }
        connectionText?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                modifier = Modifier.padding(bottom = if (externalUrl != null) 2.dp else 8.dp),
            )
        }
        externalUrl?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        serverInfo?.let { server ->
            Text(
                text = stringResource(
                    Res.string.settings_version_info,
                    server.serverVersion ?: "",
                    server.schemaVersion?.toString().orEmpty(),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                modifier = Modifier.padding(bottom = 12.dp),
            )
            if (server.unsupportedInstall) {
                UnsupportedInstallCard(modifier = Modifier.padding(bottom = 12.dp))
            }
        }

        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = onDisconnect,
        ) {
            Text(stringResource(Res.string.settings_disconnect))
        }
    }
}

@Composable
private fun LoginSection(user: User?) {
    SettingsSection {
        SettingsSectionTitle(stringResource(Res.string.auth_title))

        AuthenticationPanel(
            modifier = Modifier.fillMaxWidth(),
            user = user,
        )
    }
}
