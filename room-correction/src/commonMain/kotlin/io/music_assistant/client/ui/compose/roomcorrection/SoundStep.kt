package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.server.roomcorrection.OPTION_VIRTUAL_BASS
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.Sound
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_adjust_sound
import musicassistantclient.room_correction.generated.resources.room_correction_advanced_reset
import musicassistantclient.room_correction.generated.resources.room_correction_advanced_settings_note
import musicassistantclient.room_correction.generated.resources.room_correction_listen
import musicassistantclient.room_correction.generated.resources.room_correction_save
import musicassistantclient.room_correction.generated.resources.room_correction_save_changes
import org.jetbrains.compose.resources.stringResource

/** The character, bass and treble of the result and its advanced settings, heard while the correction is on. */
@Composable
internal fun SoundStep(
    session: RoomCorrectionSession,
    state: RoomCorrectionViewModel.State,
    preview: ResultPreview.State,
    onPreview: (Boolean) -> Unit,
    onSound: (Sound) -> Unit,
    onOptions: (Map<String, Boolean>) -> Unit,
    onVariant: (String) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit,
) {
    val result = session.result ?: return
    StepLayout(
        actions = {
            StepButton(
                StepAction(
                    stringResource(
                        if (session.profileId != null) Res.string.room_correction_save_changes else Res.string.room_correction_save,
                    ),
                    enabled = !state.busy && !preview.updating && !preview.switching && !preview.comparingElsewhere,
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
            shownVirtualBass(result, preview.options),
            onChange = onSound,
            onVirtualBass = { onOptions(preview.options + (OPTION_VIRTUAL_BASS to it)) },
            enabled = !preview.comparingElsewhere,
        )
        val changed = changedAdvanced(result, preview.options, preview.variant)
        AdvancedCard(changed) {
            Text(
                stringResource(Res.string.room_correction_advanced_settings_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AdvancedChoices(
                options = preview.options,
                shownOptions = shownOptions(result),
                variant = preview.variant,
                steps = offeredSteps(result),
                onOptions = onOptions,
                onVariant = onVariant,
                enabled = !preview.comparingElsewhere,
            )
            OutlinedButton(
                onClick = onReset,
                enabled = changed > 0 && !preview.comparingElsewhere,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(Res.string.room_correction_advanced_reset), textAlign = TextAlign.Center)
            }
        }
    }
}
