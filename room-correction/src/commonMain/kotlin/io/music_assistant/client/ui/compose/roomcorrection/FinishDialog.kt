package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_finish_confirm_text
import musicassistantclient.room_correction.generated.resources.room_correction_finish_confirm_title
import musicassistantclient.room_correction.generated.resources.room_correction_finish_enough
import musicassistantclient.room_correction.generated.resources.room_correction_keep_measuring
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Asks before finishing with fewer than the [recommended] spots, of which [kept] count. */
@Composable
internal fun FinishDialog(kept: Int, recommended: Int, onFinish: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.turnedOver(LocalTurnedOver.current),
        title = {
            Text(pluralStringResource(Res.plurals.room_correction_finish_confirm_title, recommended, kept, recommended))
        },
        text = {
            Text(pluralStringResource(Res.plurals.room_correction_finish_confirm_text, recommended, recommended))
        },
        confirmButton = {
            TextButton(onClick = onFinish) { Text(stringResource(Res.string.room_correction_finish_enough)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.room_correction_keep_measuring)) }
        },
    )
}
