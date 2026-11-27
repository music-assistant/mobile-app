package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.runtime.Composable
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_computing
import musicassistantclient.room_correction.generated.resources.room_correction_stage_analyzing
import musicassistantclient.room_correction.generated.resources.room_correction_stage_combining
import musicassistantclient.room_correction.generated.resources.room_correction_stage_designing
import musicassistantclient.room_correction.generated.resources.room_correction_stop
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Works out the correction from the measured spots. */
@Composable
internal fun ComputingStep(session: RoomCorrectionSession, onStop: () -> Unit) {
    StepLayout(actions = {
        StepButtons(
            primary = null,
            secondary = StepAction(stringResource(Res.string.room_correction_stop), onClick = onStop),
        )
    }) {
        val progress = session.progress
        StepTitle(stringResource(Res.string.room_correction_computing))
        TimedPhase(
            stringResource(stageLabel(progress?.stage)),
            progress?.stepSecondsLeft ?: progress?.secondsLeft,
        ) { FractionBar(progress?.fraction?.toFloat()) }
        SessionErrorCard(session)
    }
}

private fun stageLabel(stage: String?): StringResource = when (stage) {
    "analyzing" -> Res.string.room_correction_stage_analyzing
    "combining" -> Res.string.room_correction_stage_combining
    "designing" -> Res.string.room_correction_stage_designing
    else -> Res.string.room_correction_computing
}
