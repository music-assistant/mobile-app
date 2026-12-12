package io.music_assistant.client.ui.compose.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import io.music_assistant.client.settings.ConnectionHistoryEntry
import io.music_assistant.client.settings.CurrentServer
import io.music_assistant.client.settings.KnownServer
import io.music_assistant.client.settings.KnownUser
import io.music_assistant.client.settings.ui.SettingsSection
import io.music_assistant.client.settings.ui.SettingsSectionTitle
import io.music_assistant.client.utils.currentTimeMillis
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.auth_logout
import musicassistantclient.composeapp.generated.resources.settings_current_server
import musicassistantclient.composeapp.generated.resources.settings_disconnect
import org.jetbrains.compose.resources.stringResource

/** The card of the server that the session runs on, with Log out and Disconnect. */
@Composable
fun CurrentServerSection(
    current: CurrentServer,
    onConnect: (route: ConnectionHistoryEntry, user: KnownUser?) -> Unit,
    onSwitchRoute: (ConnectionHistoryEntry) -> Unit,
    onForgetUser: (KnownUser) -> Unit,
    onLogout: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val now = remember(current) { currentTimeMillis() }
    SettingsSection {
        SettingsSectionTitle(stringResource(Res.string.settings_current_server))
        ServerCard(
            server = current.server,
            now = now,
            current = current,
            onConnect = onConnect,
            onSwitchRoute = onSwitchRoute,
            onForgetUser = onForgetUser,
            onForgetServer = null,
            actions = {
                if (current.signedInUser != null) {
                    OutlinedButton(onClick = onLogout) { Text(stringResource(Res.string.auth_logout)) }
                }
                OutlinedButton(onClick = onDisconnect) { Text(stringResource(Res.string.settings_disconnect)) }
            },
        )
    }
}

/**
 * The servers that the app signed in to, one card each. A tap on a user connects as that user
 * over the connection that the card shows. Nothing shows while the list is empty.
 */
@Composable
fun KnownServersSection(
    title: String,
    servers: List<KnownServer>,
    onConnect: (route: ConnectionHistoryEntry, user: KnownUser?) -> Unit,
    onForgetUser: (KnownServer, KnownUser) -> Unit,
    onForgetServer: (KnownServer) -> Unit,
) {
    if (servers.isEmpty()) return
    val now = remember(servers) { currentTimeMillis() }
    SettingsSection {
        SettingsSectionTitle(title)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            servers.forEach { server ->
                key(server.serverId) {
                    ServerCard(
                        server = server,
                        now = now,
                        current = null,
                        onConnect = onConnect,
                        onSwitchRoute = {},
                        onForgetUser = { onForgetUser(server, it) },
                        onForgetServer = { onForgetServer(server) },
                        actions = null,
                    )
                }
            }
        }
    }
}
