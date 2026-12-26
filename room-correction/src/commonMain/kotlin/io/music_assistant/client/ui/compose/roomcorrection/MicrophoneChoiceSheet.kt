package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.music_assistant.client.ui.compose.roomcorrection.RoomCorrectionViewModel.Microphone
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_microphone_calibrated
import musicassistantclient.room_correction.generated.resources.room_correction_microphone_phone_elsewhere
import musicassistantclient.room_correction.generated.resources.room_correction_microphone_where_title
import org.jetbrains.compose.resources.stringResource

/** Asks which microphone measures when it is not the one at the bottom of the phone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MicrophoneChoiceSheet(onChoose: (Microphone) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                stringResource(Res.string.room_correction_microphone_where_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .semantics { heading() },
            )
            listOf(
                Triple(
                    Icons.Outlined.Smartphone,
                    Res.string.room_correction_microphone_phone_elsewhere,
                    Microphone.PHONE_ELSEWHERE,
                ),
                Triple(Icons.Outlined.Mic, Res.string.room_correction_microphone_calibrated, Microphone.CALIBRATED),
            ).forEach { (icon, text, microphone) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onChoose(microphone) }
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, contentDescription = null)
                    Text(stringResource(text), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}
