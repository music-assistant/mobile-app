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
import io.music_assistant.client.utils.formatLocalDateTime
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_continue
import musicassistantclient.room_correction.generated.resources.room_correction_discard
import musicassistantclient.room_correction.generated.resources.room_correction_discard_text
import musicassistantclient.room_correction.generated.resources.room_correction_discard_text_adjust
import musicassistantclient.room_correction.generated.resources.room_correction_discard_title
import musicassistantclient.room_correction.generated.resources.room_correction_discard_title_adjust
import musicassistantclient.room_correction.generated.resources.room_correction_join_taking_over
import musicassistantclient.room_correction.generated.resources.room_correction_keep_open
import musicassistantclient.room_correction.generated.resources.room_correction_open_text
import musicassistantclient.room_correction.generated.resources.room_correction_open_title
import musicassistantclient.room_correction.generated.resources.room_correction_stop
import musicassistantclient.room_correction.generated.resources.room_correction_stop_confirm_text
import musicassistantclient.room_correction.generated.resources.room_correction_stop_confirm_title
import musicassistantclient.room_correction.generated.resources.room_correction_unsaved_from_text
import musicassistantclient.room_correction.generated.resources.room_correction_unsaved_text_adjust
import musicassistantclient.room_correction.generated.resources.room_correction_unsaved_title
import musicassistantclient.room_correction.generated.resources.room_correction_unsaved_title_adjust
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The player's measurement, result or change of a saved correction that is still open, to continue or to end. */
@Composable
internal fun OpenMeasurementCard(
    session: RoomCorrectionSession,
    enabled: Boolean,
    canContinue: Boolean,
    onContinue: () -> Unit,
    onStop: () -> Unit,
) {
    var confirmStop by remember { mutableStateOf(false) }
    val texts = when {
        session.state != RoomCorrectionState.RESULT -> MEASURING
        session.profileId != null -> ADJUSTING
        else -> UNSAVED
    }
    StepCard(stringResource(texts.title)) {
        Text(
            if (texts == UNSAVED) {
                stringResource(texts.text, formatLocalDateTime(session.startedAt))
            } else {
                stringResource(texts.text)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Continuing takes the microphone over from the phone that records now.
        if (texts == MEASURING && session.capture?.connected == true) {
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
            secondary = StepAction(stringResource(texts.stop), enabled = enabled) { confirmStop = true },
        )
    }
    if (confirmStop) {
        ConfirmationDialog(
            title = stringResource(texts.stopTitle),
            message = stringResource(texts.stopText),
            confirmLabel = stringResource(texts.stop),
            onConfirm = {
                confirmStop = false
                onStop()
            },
            onDismiss = { confirmStop = false },
            dismissLabel = stringResource(Res.string.room_correction_keep_open),
        )
    }
}

private class OpenTexts(
    val title: StringResource,
    val text: StringResource,
    val stop: StringResource,
    val stopTitle: StringResource,
    val stopText: StringResource,
)

private val MEASURING = OpenTexts(
    Res.string.room_correction_open_title,
    Res.string.room_correction_open_text,
    Res.string.room_correction_stop,
    Res.string.room_correction_stop_confirm_title,
    Res.string.room_correction_stop_confirm_text,
)

private val UNSAVED = OpenTexts(
    Res.string.room_correction_unsaved_title,
    Res.string.room_correction_unsaved_from_text,
    Res.string.room_correction_discard,
    Res.string.room_correction_discard_title,
    Res.string.room_correction_discard_text,
)

private val ADJUSTING = OpenTexts(
    Res.string.room_correction_unsaved_title_adjust,
    Res.string.room_correction_unsaved_text_adjust,
    Res.string.room_correction_discard,
    Res.string.room_correction_discard_title_adjust,
    Res.string.room_correction_discard_text_adjust,
)
