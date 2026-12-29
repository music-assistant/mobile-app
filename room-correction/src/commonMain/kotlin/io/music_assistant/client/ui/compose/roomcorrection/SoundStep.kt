package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.Sound
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_adjust_sound
import musicassistantclient.room_correction.generated.resources.room_correction_listen
import musicassistantclient.room_correction.generated.resources.room_correction_save
import org.jetbrains.compose.resources.stringResource

/** The character, bass and treble of the result, heard while the correction is on. */
@Composable
internal fun SoundStep(
    session: RoomCorrectionSession,
    state: RoomCorrectionViewModel.State,
    preview: ResultPreview.State,
    onPreview: (Boolean) -> Unit,
    onSound: (Sound) -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit,
) {
    val result = session.result ?: return
    StepLayout(
        actions = {
            StepButton(
                StepAction(
                    stringResource(Res.string.room_correction_save),
                    enabled = !state.busy && !preview.updating && !preview.comparingElsewhere,
                    onClick = onSave,
                ),
                filled = true,
                Modifier.fillMaxWidth(),
            )
        },
    ) {
        TextButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.room_correction_listen))
        }
        StepTitle(stringResource(Res.string.room_correction_adjust_sound))
        SessionErrorCard(session)
        StepCard { CorrectionSwitch(preview, onSelect = onPreview, compact = true) }
        SoundCard(
            preview.sound,
            shownPresets(reference = result.followsSpeaker, preview.sound.preset),
            onChange = onSound,
            enabled = !preview.comparingElsewhere,
        )
    }
}
