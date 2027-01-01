package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.music_assistant.client.ui.compose.roomcorrection.RoomCorrectionViewModel.Microphone
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_phone_accent
import musicassistantclient.room_correction.generated.resources.room_correction_phone_base
import musicassistantclient.room_correction.generated.resources.room_correction_prepare_elsewhere
import musicassistantclient.room_correction.generated.resources.room_correction_prepare_intro
import musicassistantclient.room_correction.generated.resources.room_correction_prepare_microphone
import musicassistantclient.room_correction.generated.resources.room_correction_prepare_title
import musicassistantclient.room_correction.generated.resources.room_correction_prepare_turned
import musicassistantclient.room_correction.generated.resources.room_correction_prepare_waiting
import org.jetbrains.compose.resources.stringResource

/**
 * Asks to take the case off and turn the phone over, and tells [onTurned]. A link offers [onMicrophone] the other
 * microphones to measure with.
 */
@Composable
internal fun PrepareStep(turnedOver: Boolean, onTurned: (Boolean) -> Unit, onMicrophone: (Microphone) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    // Plugging in a microphone can turn the phone, so a turn does not count while the choices are open.
    LaunchedEffect(turnedOver, choosing) { onTurned(turnedOver && !choosing) }
    StepLayout(
        actions = {
            TextButton(
                onClick = { choosing = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(Res.string.room_correction_prepare_elsewhere))
            }
        },
    ) {
        StepTitle(
            stringResource(Res.string.room_correction_prepare_title),
            stringResource(Res.string.room_correction_prepare_intro),
        )
        val turn by animateFloatAsState(if (turnedOver) HALF_TURN_DEGREES else 0f, label = "phone")
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.rotate(turn), horizontalAlignment = Alignment.CenterHorizontally) {
                TwoToneIcon(Res.drawable.room_correction_phone_base, Res.drawable.room_correction_phone_accent)
                Text(
                    stringResource(Res.string.room_correction_prepare_microphone),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (turnedOver) {
                    Text(
                        stringResource(Res.string.room_correction_prepare_turned),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(
                        stringResource(Res.string.room_correction_prepare_waiting),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    if (choosing) {
        MicrophoneChoiceSheet(
            onChoose = {
                choosing = false
                onMicrophone(it)
            },
            onDismiss = { choosing = false },
        )
    }
}
