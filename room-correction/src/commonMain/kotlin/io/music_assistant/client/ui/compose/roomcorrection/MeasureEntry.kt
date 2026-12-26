package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.runtime.Composable
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionProfile
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_measure
import musicassistantclient.room_correction.generated.resources.room_correction_measure_again
import org.jetbrains.compose.resources.stringResource

/** Starts a new measurement, the main action while the player has no correction yet. */
@Composable
internal fun MeasureEntry(
    state: RoomCorrectionViewModel.State,
    profiles: List<RoomCorrectionProfile>?,
    onMeasure: () -> Unit,
) {
    if (profiles == null) return
    val empty = profiles.isEmpty()
    val action = StepAction(
        stringResource(if (empty) Res.string.room_correction_measure else Res.string.room_correction_measure_again),
        enabled = !state.remote,
        onClick = onMeasure,
    )
    if (empty) StepButtons(action) else StepButtons(primary = null, secondary = action)
}
