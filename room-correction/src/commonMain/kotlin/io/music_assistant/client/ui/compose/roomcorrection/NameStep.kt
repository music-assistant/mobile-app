package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_back
import musicassistantclient.room_correction.generated.resources.room_correction_name_hint
import musicassistantclient.room_correction.generated.resources.room_correction_name_note
import musicassistantclient.room_correction.generated.resources.room_correction_name_optional
import musicassistantclient.room_correction.generated.resources.room_correction_name_title
import musicassistantclient.room_correction.generated.resources.room_correction_save_and_use
import org.jetbrains.compose.resources.stringResource

/** Names the correction and saves it as the profile the player plays. Without a name the server names it. */
@Composable
internal fun NameStep(playerName: String, enabled: Boolean, onSave: (String?) -> Unit, onBack: () -> Unit) {
    var name by remember { mutableStateOf("") }
    StepLayout(actions = {
        StepButtons(
            primary = StepAction(stringResource(Res.string.room_correction_save_and_use), enabled = enabled) {
                onSave(name.trim().ifEmpty { null })
            },
            secondary = StepAction(stringResource(Res.string.room_correction_back), onClick = onBack),
        )
    }) {
        StepTitle(
            stringResource(Res.string.room_correction_name_title),
            stringResource(Res.string.room_correction_name_note, playerName),
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(Res.string.room_correction_name_optional)) },
            supportingText = { Text(stringResource(Res.string.room_correction_name_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
