package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_continue
import musicassistantclient.room_correction.generated.resources.room_correction_discard
import musicassistantclient.room_correction.generated.resources.room_correction_discard_text
import musicassistantclient.room_correction.generated.resources.room_correction_discard_title
import musicassistantclient.room_correction.generated.resources.room_correction_join_taking_over
import musicassistantclient.room_correction.generated.resources.room_correction_keep_open
import musicassistantclient.room_correction.generated.resources.room_correction_open_text
import musicassistantclient.room_correction.generated.resources.room_correction_open_title
import musicassistantclient.room_correction.generated.resources.room_correction_stop
import musicassistantclient.room_correction.generated.resources.room_correction_stop_confirm_text
import musicassistantclient.room_correction.generated.resources.room_correction_stop_confirm_title
import musicassistantclient.room_correction.generated.resources.room_correction_unsaved_text
import musicassistantclient.room_correction.generated.resources.room_correction_unsaved_title
import org.jetbrains.compose.resources.stringResource

/** The player's measurement or result that is still open, to continue or to stop. */
@Composable
internal fun OpenMeasurementCard(
    session: RoomCorrectionSession,
    enabled: Boolean,
    canContinue: Boolean,
    onContinue: () -> Unit,
    onStop: () -> Unit,
) {
    var confirmStop by remember { mutableStateOf(false) }
    val result = session.state == RoomCorrectionState.RESULT
    StepCard(
        stringResource(if (result) Res.string.room_correction_unsaved_title else Res.string.room_correction_open_title),
    ) {
        Text(
            stringResource(
                if (result) Res.string.room_correction_unsaved_text else Res.string.room_correction_open_text,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Continuing takes the microphone over from the phone that records now.
        if (!result && session.capture?.connected == true) {
            NoticeCard(
                stringResource(Res.string.room_correction_join_taking_over),
                Icons.Outlined.Mic,
                NoticeTone.WARNING,
            )
        }
        StepButtons(
            primary = StepAction(
                stringResource(Res.string.room_correction_continue),
                enabled = enabled && canContinue,
                onClick = onContinue,
            ),
            secondary = StepAction(
                stringResource(if (result) Res.string.room_correction_discard else Res.string.room_correction_stop),
                enabled = enabled,
            ) { confirmStop = true },
        )
    }
    if (confirmStop) {
        ConfirmationDialog(
            title = stringResource(
                if (result) Res.string.room_correction_discard_title else Res.string.room_correction_stop_confirm_title,
            ),
            message = stringResource(
                if (result) Res.string.room_correction_discard_text else Res.string.room_correction_stop_confirm_text,
            ),
            confirmLabel = stringResource(
                if (result) Res.string.room_correction_discard else Res.string.room_correction_stop,
            ),
            onConfirm = {
                confirmStop = false
                onStop()
            },
            onDismiss = { confirmStop = false },
            dismissLabel = stringResource(Res.string.room_correction_keep_open),
        )
    }
}
