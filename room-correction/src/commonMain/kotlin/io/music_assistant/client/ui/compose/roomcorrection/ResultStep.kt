package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_quick
import musicassistantclient.room_correction.generated.resources.room_correction_result_title
import musicassistantclient.room_correction.generated.resources.room_correction_save
import org.jetbrains.compose.resources.stringResource

/** The correction worked out from the spots, ready to be saved. */
@Composable
internal fun ResultStep(session: RoomCorrectionSession, state: RoomCorrectionViewModel.State, onSave: () -> Unit) {
    val result = session.result
    StepLayout(
        actions = {
            StepButton(
                StepAction(
                    stringResource(Res.string.room_correction_save),
                    enabled = !state.busy && result != null,
                    onClick = onSave,
                ),
                filled = true,
                Modifier.fillMaxWidth(),
            )
        },
    ) {
        StepTitle(stringResource(Res.string.room_correction_result_title))
        if (result?.quick == true) {
            NoticeCard(
                stringResource(Res.string.room_correction_quick),
                Icons.Outlined.Info,
                NoticeTone.INFO,
            )
        }
        SessionErrorCard(session)
    }
}
