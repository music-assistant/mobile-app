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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_phone_accent
import musicassistantclient.room_correction.generated.resources.room_correction_phone_base
import musicassistantclient.room_correction.generated.resources.room_correction_prepare_intro
import musicassistantclient.room_correction.generated.resources.room_correction_prepare_microphone
import musicassistantclient.room_correction.generated.resources.room_correction_prepare_skip
import musicassistantclient.room_correction.generated.resources.room_correction_prepare_title
import musicassistantclient.room_correction.generated.resources.room_correction_prepare_turned
import musicassistantclient.room_correction.generated.resources.room_correction_prepare_waiting
import org.jetbrains.compose.resources.stringResource

/** Asks to take the case off and turn the phone over, which it waits for. A link skips this for another microphone. */
@Composable
internal fun PrepareStep(turnedOver: Boolean, onElsewhere: () -> Unit) {
    StepLayout(
        actions = {
            TextButton(onClick = onElsewhere, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.room_correction_prepare_skip))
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
}
