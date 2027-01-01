package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_cancel
import org.jetbrains.compose.resources.stringResource

/** [io.music_assistant.client.ui.utils.ConfirmationDialog] with a Cancel button, or [dismissLabel] in its place. */
@Composable
internal fun ConfirmationDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissLabel: String = stringResource(Res.string.room_correction_cancel),
) = io.music_assistant.client.ui.utils.ConfirmationDialog(
    title = title,
    message = message,
    confirmLabel = confirmLabel,
    onConfirm = onConfirm,
    onDismiss = onDismiss,
    dismissLabel = dismissLabel,
    modifier = modifier,
)
