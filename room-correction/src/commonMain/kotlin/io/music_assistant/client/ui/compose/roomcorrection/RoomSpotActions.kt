package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.SpotStatus
import io.music_assistant.client.data.roomcorrection.spotToRepeat
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_bass_only_note
import musicassistantclient.room_correction.generated.resources.room_correction_cancel
import musicassistantclient.room_correction.generated.resources.room_correction_change_volume
import musicassistantclient.room_correction.generated.resources.room_correction_continue_anyway
import musicassistantclient.room_correction.generated.resources.room_correction_finish_enough
import musicassistantclient.room_correction.generated.resources.room_correction_skip
import musicassistantclient.room_correction.generated.resources.room_correction_spot_start
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The buttons of a spot in room mode, where finishing needs no confirmation since every kept spot counts the same. */
@Composable
internal fun RoomSpotActions(
    session: RoomCorrectionSession,
    state: RoomCorrectionViewModel.State,
    viewModel: RoomCorrectionViewModel,
) {
    val ready = !state.busy && state.countdown == null
    val retry = session.idle && session.spotToRepeat != null
    val secondary = when {
        state.countdown != null -> StepAction(
            stringResource(Res.string.room_correction_cancel),
            onClick = viewModel::cancelCountdown,
        )

        session.canContinueAnyway -> StepAction(
            stringResource(Res.string.room_correction_continue_anyway),
            enabled = ready,
            onClick = viewModel::continueAnyway,
        )

        else -> StepAction(
            stringResource(Res.string.room_correction_finish_enough),
            enabled = session.canFinish && ready,
            onClick = viewModel::finish,
        )
    }
    StepButtons(
        primary = StepAction(
            stringResource(Res.string.room_correction_spot_start),
            enabled = session.canMeasure && ready,
            onClick = viewModel::startCountdown,
        ),
        secondary = secondary,
    )
    val bassOnly = session.spots.count { it.status == SpotStatus.OK } < FULL_CORRECTION_SPOTS
    Text(
        pluralStringResource(
            Res.plurals.room_correction_bass_only_note,
            FULL_CORRECTION_SPOTS,
            FULL_CORRECTION_SPOTS,
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (bassOnly) 1f else 0f)
            .then(if (bassOnly) Modifier else Modifier.clearAndSetSemantics {}),
    )
    if (retry && session.canSetVolume) {
        TextButton(onClick = viewModel::changeVolume, enabled = ready, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.room_correction_change_volume))
        }
    } else {
        TextButton(
            onClick = viewModel::skipSpot,
            enabled = retry && session.canSkip && ready,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(Res.string.room_correction_skip))
        }
    }
}

// The server corrects only the bass for fewer spots than this.
private const val FULL_CORRECTION_SPOTS = 3
