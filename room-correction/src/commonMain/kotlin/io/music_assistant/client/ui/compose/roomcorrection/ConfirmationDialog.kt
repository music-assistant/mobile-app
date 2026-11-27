package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.runtime.Composable
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_cancel
import org.jetbrains.compose.resources.stringResource

/** [io.music_assistant.client.ui.utils.ConfirmationDialog] with a Cancel button. */
@Composable
internal fun ConfirmationDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) = io.music_assistant.client.ui.utils.ConfirmationDialog(
    title = title,
    message = message,
    confirmLabel = confirmLabel,
    onConfirm = onConfirm,
    onDismiss = onDismiss,
    dismissLabel = stringResource(Res.string.room_correction_cancel),
)
