package io.music_assistant.client.ui.compose.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.common_cancel
import musicassistantclient.composeapp.generated.resources.settings_known_server_connecting
import org.jetbrains.compose.resources.stringResource

/**
 * Covers the screens while a switch to a known server runs. The navigation moves to the Connect
 * screen and then to Main under it. The dialog closes only with Cancel or with the end of the
 * switch, so a tap outside does nothing.
 */
@Composable
fun ServerSwitchDialog(serverName: String?, onCancel: () -> Unit) {
    serverName ?: return
    AlertDialog(
        onDismissRequest = {},
        confirmButton = {
            TextButton(onClick = onCancel) { Text(stringResource(Res.string.common_cancel)) }
        },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
                Spacer(modifier = Modifier.width(16.dp))
                Text(stringResource(Res.string.settings_known_server_connecting, serverName))
            }
        },
    )
}
