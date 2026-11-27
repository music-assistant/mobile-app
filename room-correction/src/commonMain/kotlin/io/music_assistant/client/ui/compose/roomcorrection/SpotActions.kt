package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.roomcorrection.spotToRepeat
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_cancel
import musicassistantclient.room_correction.generated.resources.room_correction_change_volume
import musicassistantclient.room_correction.generated.resources.room_correction_continue_anyway
import musicassistantclient.room_correction.generated.resources.room_correction_finish
import musicassistantclient.room_correction.generated.resources.room_correction_skip
import musicassistantclient.room_correction.generated.resources.room_correction_spot_start
import org.jetbrains.compose.resources.stringResource

/** The buttons of a spot in seat mode keep their places through a spot, and only turn on and off. */
@Composable
internal fun SpotActions(
    session: RoomCorrectionSession,
    state: RoomCorrectionViewModel.State,
    viewModel: RoomCorrectionViewModel,
    onFinishEarly: () -> Unit,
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
            stringResource(Res.string.room_correction_skip),
            enabled = session.canSkip && ready,
            onClick = viewModel::skipSpot,
        )
    }
    val primary = StepAction(
        stringResource(Res.string.room_correction_spot_start),
        enabled = session.canMeasure && ready,
        onClick = viewModel::startCountdown,
    )
    StepButtons(primary = primary, secondary = secondary)
    if (retry && session.canSetVolume) {
        TextButton(onClick = viewModel::changeVolume, enabled = ready, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.room_correction_change_volume))
        }
    } else {
        TextButton(
            onClick = onFinishEarly,
            enabled = session.canFinish && ready,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(Res.string.room_correction_finish))
        }
    }
}
