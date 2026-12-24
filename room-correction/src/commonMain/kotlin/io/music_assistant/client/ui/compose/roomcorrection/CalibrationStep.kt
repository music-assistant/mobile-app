package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.data.model.server.roomcorrection.MicrophoneCalibration
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.roomcorrection.BUILT_IN_MIC_FAILURE
import io.music_assistant.client.data.roomcorrection.CommandError
import io.music_assistant.client.ui.utils.TextFileKind
import io.music_assistant.client.ui.utils.rememberTextFilePicker
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_calibration_add
import musicassistantclient.room_correction.generated.resources.room_correction_calibration_built_in
import musicassistantclient.room_correction.generated.resources.room_correction_calibration_delete_text
import musicassistantclient.room_correction.generated.resources.room_correction_calibration_intro
import musicassistantclient.room_correction.generated.resources.room_correction_calibration_none
import musicassistantclient.room_correction.generated.resources.room_correction_calibration_recording_with
import musicassistantclient.room_correction.generated.resources.room_correction_calibration_remove
import musicassistantclient.room_correction.generated.resources.room_correction_calibration_title
import musicassistantclient.room_correction.generated.resources.room_correction_continue
import musicassistantclient.room_correction.generated.resources.room_correction_delete
import musicassistantclient.room_correction.generated.resources.room_correction_delete_title
import musicassistantclient.room_correction.generated.resources.room_correction_try_again
import musicassistantclient.room_correction.generated.resources.room_correction_waiting_for_microphone
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Picks the calibration file of the measurement microphone, one stored on the server or a new one, and shows the
 * input that records. [onContinue] goes on once the session has a file and a connected microphone records.
 */
@Composable
internal fun CalibrationStep(
    session: RoomCorrectionSession,
    state: RoomCorrectionViewModel.State,
    onContinue: () -> Unit,
    onReconnect: () -> Unit,
) {
    val viewModel = koinViewModel<RoomCorrectionCalibrationViewModel>(key = "calibration-${session.sessionId}") {
        parametersOf(session.sessionId)
    }
    val calibration by viewModel.state.collectAsStateWithLifecycle()
    val input = state.microphone.input
    val busy = calibration.busy || state.busy
    val pickFile = rememberTextFilePicker(TextFileKind.CALIBRATION, MAX_CALIBRATION_FILE_BYTES, viewModel::add)
    var removing by remember { mutableStateOf<MicrophoneCalibration?>(null) }
    StepLayout(
        actions = {
            StepButtons(
                primary = StepAction(
                    stringResource(Res.string.room_correction_continue),
                    enabled = session.calibration != null && state.microphone.connectedRecords && !busy,
                    onClick = onContinue,
                ),
            )
        },
    ) {
        StepTitle(
            stringResource(Res.string.room_correction_calibration_title),
            stringResource(Res.string.room_correction_calibration_intro),
        )
        ReservedHeight(
            shown = when {
                state.microphone.connectedRecords -> 1
                input?.builtIn == true -> 2
                else -> 0
            },
            variants = listOf(
                { InfoRow(Icons.Outlined.Mic, stringResource(Res.string.room_correction_waiting_for_microphone)) },
                {
                    InfoRow(
                        Icons.Outlined.Mic,
                        stringResource(Res.string.room_correction_calibration_recording_with, input?.name.orEmpty()),
                    )
                },
                {
                    NoticeCard(
                        stringResource(Res.string.room_correction_calibration_built_in),
                        Icons.Outlined.MicOff,
                        NoticeTone.WARNING,
                    )
                },
            ),
        )
        OutlinedButton(onClick = pickFile, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.room_correction_calibration_add))
        }
        val calibrations = calibration.calibrations
        val loadError = calibration.loadError
        when {
            calibrations == null && loadError != null -> {
                NoticeCard(errorText(loadError), Icons.Outlined.CloudOff, NoticeTone.ERROR)
                if (loadError.code != CommandError.UNSUPPORTED) {
                    TextButton(onClick = viewModel::load) { Text(stringResource(Res.string.room_correction_try_again)) }
                }
            }

            calibrations == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            calibrations.isEmpty() -> Text(
                stringResource(Res.string.room_correction_calibration_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            else -> StepCard {
                Column(Modifier.selectableGroup()) {
                    calibrations.forEach { stored ->
                        val inUse = stored.id == session.calibration?.id
                        CalibrationRow(
                            stored,
                            selected = inUse,
                            enabled = !busy,
                            onPick = { viewModel.pick(stored.id) },
                            onRemove = { removing = stored },
                        )
                    }
                }
            }
        }
        calibration.error?.let { NoticeCard(errorText(it), Icons.Outlined.ErrorOutline, NoticeTone.ERROR) }
        // The notice above tells that the phone's own microphone records.
        val told = state.microphone.failure == BUILT_IN_MIC_FAILURE && input?.builtIn == true
        val failed = state.microphone.failed && !told
        if (state.remote || state.yielded || state.interrupted || failed) {
            MicrophoneCard(session, state, onReconnect)
        }
    }
    removing?.let { stored ->
        ConfirmationDialog(
            title = stringResource(Res.string.room_correction_delete_title, stored.name),
            message = stringResource(Res.string.room_correction_calibration_delete_text),
            confirmLabel = stringResource(Res.string.room_correction_delete),
            onConfirm = { viewModel.remove(stored.id, stored.id == session.calibration?.id) },
            onDismiss = { removing = null },
        )
    }
}

@Composable
private fun CalibrationRow(
    calibration: MicrophoneCalibration,
    selected: Boolean,
    enabled: Boolean,
    onPick: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected, enabled = enabled, role = Role.RadioButton) { if (!selected) onPick() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Text(
            calibration.name,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        )
        IconButton(onClick = onRemove, enabled = enabled) {
            Icon(
                Icons.Outlined.Delete,
                contentDescription = stringResource(Res.string.room_correction_calibration_remove, calibration.name),
            )
        }
    }
}

// The server refuses a calibration file of more than a million characters.
private const val MAX_CALIBRATION_FILE_BYTES = 1_000_000
