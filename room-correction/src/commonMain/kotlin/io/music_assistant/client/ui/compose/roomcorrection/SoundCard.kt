package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.music_assistant.client.data.model.server.roomcorrection.OPTION_VIRTUAL_BASS
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.SOUND_BRIGHT
import io.music_assistant.client.data.model.server.roomcorrection.SOUND_MAX_DB
import io.music_assistant.client.data.model.server.roomcorrection.SOUND_NEUTRAL
import io.music_assistant.client.data.model.server.roomcorrection.SOUND_REFERENCE
import io.music_assistant.client.data.model.server.roomcorrection.SOUND_STEP_DB
import io.music_assistant.client.data.model.server.roomcorrection.SOUND_WARM
import io.music_assistant.client.data.model.server.roomcorrection.Sound
import io.music_assistant.client.ui.utils.formatDecimal
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_bass
import musicassistantclient.room_correction.generated.resources.room_correction_character
import musicassistantclient.room_correction.generated.resources.room_correction_shelf_db
import musicassistantclient.room_correction.generated.resources.room_correction_sound_bright
import musicassistantclient.room_correction.generated.resources.room_correction_sound_bright_hint
import musicassistantclient.room_correction.generated.resources.room_correction_sound_neutral
import musicassistantclient.room_correction.generated.resources.room_correction_sound_neutral_hint
import musicassistantclient.room_correction.generated.resources.room_correction_sound_reference
import musicassistantclient.room_correction.generated.resources.room_correction_sound_reference_hint
import musicassistantclient.room_correction.generated.resources.room_correction_sound_warm
import musicassistantclient.room_correction.generated.resources.room_correction_sound_warm_hint
import musicassistantclient.room_correction.generated.resources.room_correction_tone
import musicassistantclient.room_correction.generated.resources.room_correction_treble
import musicassistantclient.room_correction.generated.resources.room_correction_virtual_bass
import musicassistantclient.room_correction.generated.resources.room_correction_virtual_bass_hint
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * The character of the sound, one of [presets], and the bass and treble on top of it. The [virtualBass] switch is left
 * out while null.
 */
@Composable
internal fun SoundCard(
    sound: Sound,
    presets: List<String>,
    virtualBass: Boolean?,
    onChange: (Sound) -> Unit,
    onVirtualBass: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    StepCard {
        FieldLabel(stringResource(Res.string.room_correction_character))
        Segments(
            items = presets,
            selected = sound.preset,
            onSelect = { onChange(sound.copy(preset = it)) },
            title = { stringResource(SOUND_PRESETS.getValue(it)) },
            hint = { stringResource(SOUND_PRESET_HINTS.getValue(it)) },
            enabled = enabled,
        )
        FieldLabel(stringResource(Res.string.room_correction_tone))
        ShelfSlider(stringResource(Res.string.room_correction_bass), sound.bassDb, enabled) {
            onChange(sound.copy(bassDb = it))
        }
        ShelfSlider(stringResource(Res.string.room_correction_treble), sound.trebleDb, enabled) {
            onChange(sound.copy(trebleDb = it))
        }
        virtualBass?.let {
            SwitchSetting(
                title = stringResource(Res.string.room_correction_virtual_bass),
                hint = stringResource(Res.string.room_correction_virtual_bass_hint),
                checked = it,
                onCheckedChange = onVirtualBass,
                enabled = enabled,
            )
        }
    }
}

/** The characters to offer. [reference] offers Reference, which also shows while it is [selected]. */
internal fun shownPresets(reference: Boolean, selected: String): List<String> =
    SOUND_PRESETS.keys.filter { it != SOUND_REFERENCE || reference || it == selected }

/** Whether the [options] play virtual bass, null when the [result] does not offer it. */
internal fun shownVirtualBass(result: RoomCorrectionSession.CorrectionResult, options: Map<String, Boolean>): Boolean? =
    (options[OPTION_VIRTUAL_BASS] == true).takeIf { OPTION_VIRTUAL_BASS in result.availableOptions }

/** A shelf from -[SOUND_MAX_DB] to [SOUND_MAX_DB] dB that sends its value once the slider is let go. */
@Composable
private fun ShelfSlider(label: String, db: Double, enabled: Boolean, onChange: (Double) -> Unit) {
    var position by remember(db) { mutableFloatStateOf(db.toFloat()) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(
            stringResource(Res.string.room_correction_shelf_db, formatShelf(snapToStep(position))),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Slider(
        value = position,
        onValueChange = { position = it },
        onValueChangeFinished = { snapToStep(position).takeIf { it != db }?.let(onChange) },
        enabled = enabled,
        valueRange = -SOUND_MAX_DB.toFloat()..SOUND_MAX_DB.toFloat(),
        steps = (2 * SOUND_MAX_DB / SOUND_STEP_DB).roundToInt() - 1,
    )
}

internal fun snapToStep(position: Float): Double = (position / SOUND_STEP_DB).roundToInt() * SOUND_STEP_DB

internal fun formatShelf(db: Double): String {
    val text = if (db % 1.0 == 0.0) db.roundToInt().toString() else formatDecimal(db, 1)
    return if (db > 0) "+$text" else text
}

private val SOUND_PRESETS: Map<String, StringResource> = mapOf(
    SOUND_NEUTRAL to Res.string.room_correction_sound_neutral,
    SOUND_WARM to Res.string.room_correction_sound_warm,
    SOUND_BRIGHT to Res.string.room_correction_sound_bright,
    SOUND_REFERENCE to Res.string.room_correction_sound_reference,
)

private val SOUND_PRESET_HINTS: Map<String, StringResource> = mapOf(
    SOUND_NEUTRAL to Res.string.room_correction_sound_neutral_hint,
    SOUND_WARM to Res.string.room_correction_sound_warm_hint,
    SOUND_BRIGHT to Res.string.room_correction_sound_bright_hint,
    SOUND_REFERENCE to Res.string.room_correction_sound_reference_hint,
)
