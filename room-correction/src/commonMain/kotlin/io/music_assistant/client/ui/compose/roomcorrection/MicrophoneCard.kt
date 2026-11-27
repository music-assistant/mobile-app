package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.roomcorrection.BUILT_IN_MIC_FAILURE
import io.music_assistant.client.data.roomcorrection.MIC_INTERRUPTED_FAILURE
import io.music_assistant.client.data.roomcorrection.MIC_ROUTE_CHANGED_FAILURE
import io.music_assistant.client.data.roomcorrection.NOT_ALLOWED_REASON
import io.music_assistant.client.data.roomcorrection.RoomCorrectionCapture
import io.music_assistant.client.data.roomcorrection.TAKEN_OVER_FAILURE
import io.music_assistant.client.data.roomcorrection.TOO_MANY_CLIENTS_REASON
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_microphone_background
import musicassistantclient.room_correction.generated.resources.room_correction_microphone_built_in
import musicassistantclient.room_correction.generated.resources.room_correction_microphone_interrupted
import musicassistantclient.room_correction.generated.resources.room_correction_microphone_level
import musicassistantclient.room_correction.generated.resources.room_correction_microphone_lost
import musicassistantclient.room_correction.generated.resources.room_correction_microphone_reconnect
import musicassistantclient.room_correction.generated.resources.room_correction_microphone_route_changed
import musicassistantclient.room_correction.generated.resources.room_correction_microphone_take_back_text
import musicassistantclient.room_correction.generated.resources.room_correction_microphone_take_back_title
import musicassistantclient.room_correction.generated.resources.room_correction_microphone_taken_over
import musicassistantclient.room_correction.generated.resources.room_correction_microphone_too_many
import musicassistantclient.room_correction.generated.resources.room_correction_needs_direct_connection
import musicassistantclient.room_correction.generated.resources.room_correction_no_permission
import musicassistantclient.room_correction.generated.resources.room_correction_waiting_for_microphone
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Why the microphone sends nothing, or nothing while it works. */
@Composable
internal fun MicrophoneCard(
    session: RoomCorrectionSession,
    state: RoomCorrectionViewModel.State,
    onReconnect: () -> Unit,
) {
    if (state.interrupted) {
        NoticeCard(
            stringResource(Res.string.room_correction_microphone_background),
            Icons.Outlined.MicOff,
            NoticeTone.WARNING,
        )
    }
    val failure = when {
        state.remote -> RoomCorrectionCapture.NO_SERVER_FAILURE
        state.yielded -> TAKEN_OVER_FAILURE
        else -> state.microphone.failure
    }
    val failed = state.remote || state.yielded || state.microphone.failed
    if (!failed && session.capture?.connected == true) return
    var confirmTakeBack by remember { mutableStateOf(false) }
    StepCard(stringResource(Res.string.room_correction_microphone_level)) {
        if (failed) {
            Text(
                stringResource(MICROPHONE_FAILURES[failure] ?: Res.string.room_correction_microphone_lost),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (failure !in LASTING_FAILURES) {
                OutlinedButton(
                    onClick = { if (state.yielded) confirmTakeBack = true else onReconnect() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(Res.string.room_correction_microphone_reconnect))
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(
                    stringResource(Res.string.room_correction_waiting_for_microphone),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (confirmTakeBack) {
        ConfirmationDialog(
            title = stringResource(Res.string.room_correction_microphone_take_back_title),
            message = stringResource(Res.string.room_correction_microphone_take_back_text),
            confirmLabel = stringResource(Res.string.room_correction_microphone_reconnect),
            onConfirm = {
                confirmTakeBack = false
                onReconnect()
            },
            onDismiss = { confirmTakeBack = false },
            modifier = Modifier.turnedOver(LocalTurnedOver.current),
        )
    }
}

private val MICROPHONE_FAILURES: Map<String?, StringResource> = mapOf(
    RoomCorrectionCapture.NO_SERVER_FAILURE to Res.string.room_correction_needs_direct_connection,
    MIC_INTERRUPTED_FAILURE to Res.string.room_correction_microphone_interrupted,
    MIC_ROUTE_CHANGED_FAILURE to Res.string.room_correction_microphone_route_changed,
    TAKEN_OVER_FAILURE to Res.string.room_correction_microphone_taken_over,
    TOO_MANY_CLIENTS_REASON to Res.string.room_correction_microphone_too_many,
    NOT_ALLOWED_REASON to Res.string.room_correction_no_permission,
    BUILT_IN_MIC_FAILURE to Res.string.room_correction_microphone_built_in,
)

/** Failures that trying again does not get past. */
private val LASTING_FAILURES = setOf(RoomCorrectionCapture.NO_SERVER_FAILURE, NOT_ALLOWED_REASON)
