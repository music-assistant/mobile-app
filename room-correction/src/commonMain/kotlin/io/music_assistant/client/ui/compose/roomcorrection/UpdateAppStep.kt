package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_done
import musicassistantclient.room_correction.generated.resources.room_correction_update_app
import org.jetbrains.compose.resources.stringResource

/** Shown for a measurement in a state this app does not know. */
@Composable
internal fun UpdateAppStep(onDone: () -> Unit) {
    StepLayout(actions = {
        StepButtons(primary = StepAction(stringResource(Res.string.room_correction_done), onClick = onDone))
    }) {
        NoticeCard(stringResource(Res.string.room_correction_update_app), Icons.Outlined.Info, NoticeTone.INFO)
    }
}
