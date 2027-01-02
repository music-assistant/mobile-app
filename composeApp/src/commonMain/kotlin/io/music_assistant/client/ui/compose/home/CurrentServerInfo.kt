package io.music_assistant.client.ui.compose.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.music_assistant.client.ui.utils.OverflowMenuButton
import io.music_assistant.client.ui.utils.OverflowMenuOption
import io.music_assistant.client.utils.ConnectionData
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.auth_logout
import musicassistantclient.composeapp.generated.resources.settings_disconnect
import musicassistantclient.composeapp.generated.resources.settings_server_options
import org.jetbrains.compose.resources.stringResource

@Composable
fun CurrentServerInfo(
    connectionData: ConnectionData,
    onDisconnect: () -> Unit,
    onLogout: () -> Unit,
) {
    val (server, username) = connectionData.let { Pair(it.serverInfo?.baseUrl, it.user?.username) }
    Card {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(username ?: "", style = MaterialTheme.typography.bodyMedium)
                Text(server ?: "", style = MaterialTheme.typography.bodySmall)
            }

            OverflowMenuButton(
                options = listOf(
                    OverflowMenuOption(
                        title = stringResource(Res.string.settings_disconnect),
                        icon = Icons.Default.WifiOff,
                        onClick = onDisconnect,
                    ),
                    OverflowMenuOption(
                        title = stringResource(Res.string.auth_logout),
                        icon = Icons.AutoMirrored.Default.Logout,
                        onClick = onLogout,
                    ),
                ),
            ) { onClick ->
                IconButton(onClick = onClick) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(Res.string.settings_server_options),
                    )
                }
            }
        }
    }
}
