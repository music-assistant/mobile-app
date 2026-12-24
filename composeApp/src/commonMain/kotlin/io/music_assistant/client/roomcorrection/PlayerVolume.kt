package io.music_assistant.client.roomcorrection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.client.Player
import io.music_assistant.client.ui.compose.home.players.VolumeSliderBox
import io.music_assistant.client.ui.compose.home.players.VolumeValue
import io.music_assistant.client.ui.compose.roomcorrection.FieldLabel
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.room_correction_player_volume
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** The player's own volume, which the test tones do not change. */
@Composable
internal fun PlayerVolume(player: Player?, onVolume: (Int) -> Unit, onStep: (up: Boolean) -> Unit) {
    // Shows the chosen volume until the player reports another one.
    var shown by remember(player?.volumeLevel) { mutableStateOf(player?.volumeLevel ?: 0f) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FieldLabel(stringResource(Res.string.room_correction_player_volume))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val enabled = player?.volumeLevel != null && player.isVolumeSliderAccessible
            VolumeSliderBox(
                modifier = Modifier.weight(1f),
                enabled = enabled,
                volume = { shown },
                onStepDown = { onStep(false) },
                onStepUp = { onStep(true) },
            ) {
                Slider(
                    value = shown,
                    onValueChange = { shown = it },
                    onValueChangeFinished = { onVolume(shown.roundToInt()) },
                    valueRange = 0f..MAX_PLAYER_VOLUME,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (player?.volumeLevel != null) VolumeValue(shown.roundToInt(), MaterialTheme.typography.labelLarge)
        }
    }
}

private const val MAX_PLAYER_VOLUME = 100f
