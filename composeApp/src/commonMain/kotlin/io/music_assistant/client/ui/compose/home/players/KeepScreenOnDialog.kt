package io.music_assistant.client.ui.compose.home.players

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.common_cancel
import musicassistantclient.composeapp.generated.resources.common_continue
import musicassistantclient.composeapp.generated.resources.keep_screen_on_body
import musicassistantclient.composeapp.generated.resources.keep_screen_on_title
import org.jetbrains.compose.resources.stringResource

/**
 * Warns before the screen stays on with the expanded player: an unlocked device stays usable by
 * anyone, and the battery drains. Says that the lock ends with the expanded player, so the user
 * knows what the choice covers. Only Continue calls [onConfirm]; every other way out changes nothing.
 */
@Composable
fun KeepScreenOnDialog(
    onConfirm: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(Res.string.keep_screen_on_title)) },
        text = { Text(stringResource(Res.string.keep_screen_on_body)) },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm()
                    onDismissRequest()
                },
            ) { Text(stringResource(Res.string.common_continue)) }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(Res.string.common_cancel))
            }
        },
    )
}
