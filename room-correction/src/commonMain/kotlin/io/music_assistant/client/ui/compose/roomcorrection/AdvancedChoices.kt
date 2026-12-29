package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.server.roomcorrection.OPTION_DIP_LIFT
import io.music_assistant.client.data.model.server.roomcorrection.OPTION_FULL_RANGE
import io.music_assistant.client.data.model.server.roomcorrection.OPTION_IGNORE_MIC_LIMITS
import io.music_assistant.client.data.model.server.roomcorrection.OPTION_PAIR_CANCEL
import io.music_assistant.client.data.model.server.roomcorrection.OPTION_RESPECT_SPEAKER_BASS
import io.music_assistant.client.data.model.server.roomcorrection.OPTION_RINGING_CORRECTION
import io.music_assistant.client.data.model.server.roomcorrection.OPTION_STRONG_CORRECTION
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.STANDARD_VARIANT
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_dip_lift
import musicassistantclient.room_correction.generated.resources.room_correction_dip_lift_hint
import musicassistantclient.room_correction.generated.resources.room_correction_experimental
import musicassistantclient.room_correction.generated.resources.room_correction_full_range
import musicassistantclient.room_correction.generated.resources.room_correction_full_range_hint
import musicassistantclient.room_correction.generated.resources.room_correction_high_cpu
import musicassistantclient.room_correction.generated.resources.room_correction_ignore_mic_limits
import musicassistantclient.room_correction.generated.resources.room_correction_ignore_mic_limits_hint
import musicassistantclient.room_correction.generated.resources.room_correction_pair_cancel
import musicassistantclient.room_correction.generated.resources.room_correction_pair_cancel_hint
import musicassistantclient.room_correction.generated.resources.room_correction_precision
import musicassistantclient.room_correction.generated.resources.room_correction_precision_note
import musicassistantclient.room_correction.generated.resources.room_correction_respect_speaker_bass
import musicassistantclient.room_correction.generated.resources.room_correction_respect_speaker_bass_hint
import musicassistantclient.room_correction.generated.resources.room_correction_ringing_correction
import musicassistantclient.room_correction.generated.resources.room_correction_ringing_correction_hint
import musicassistantclient.room_correction.generated.resources.room_correction_strong_correction
import musicassistantclient.room_correction.generated.resources.room_correction_strong_correction_hint
import musicassistantclient.room_correction.generated.resources.room_correction_variant_bass_timing
import musicassistantclient.room_correction.generated.resources.room_correction_variant_bass_timing_description
import musicassistantclient.room_correction.generated.resources.room_correction_variant_detailed
import musicassistantclient.room_correction.generated.resources.room_correction_variant_detailed_description
import musicassistantclient.room_correction.generated.resources.room_correction_variant_full_timing
import musicassistantclient.room_correction.generated.resources.room_correction_variant_full_timing_description
import musicassistantclient.room_correction.generated.resources.room_correction_what_gets_corrected
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** What the correction corrects, out of the [shownOptions], and how precise it is out of the offered [steps]. */
@Composable
internal fun AdvancedChoices(
    options: Map<String, Boolean>,
    shownOptions: List<String>,
    variant: String,
    steps: List<String>,
    onOptions: (Map<String, Boolean>) -> Unit,
    onVariant: (String) -> Unit,
    enabled: Boolean = true,
) {
    val highCpu = stringResource(Res.string.room_correction_high_cpu)
    val experimental = stringResource(Res.string.room_correction_experimental)
    if (shownOptions.isNotEmpty()) {
        AdvancedSection(stringResource(Res.string.room_correction_what_gets_corrected)) {
            shownOptions.forEach { name ->
                val text = OPTION_TEXTS.getValue(name)
                SwitchSetting(
                    title = stringResource(text.title),
                    hint = stringResource(text.hint),
                    checked = options[name] == true,
                    onCheckedChange = { onOptions(options + (name to it)) },
                    enabled = enabled,
                    tags = if (name == OPTION_PAIR_CANCEL) listOf(highCpu, experimental) else emptyList(),
                )
            }
        }
    }
    if (steps.isNotEmpty()) {
        AdvancedSection(stringResource(Res.string.room_correction_precision)) {
            Text(
                stringResource(Res.string.room_correction_precision_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val reached = steps.indexOf(variant)
            steps.forEachIndexed { index, step ->
                val text = PRECISION_TEXTS.getValue(step)
                SwitchSetting(
                    title = stringResource(text.title),
                    hint = stringResource(text.hint),
                    checked = index <= reached,
                    onCheckedChange = { onVariant(precisionVariant(steps, index, it)) },
                    enabled = enabled,
                    tags = listOf(highCpu),
                )
            }
        }
    }
}

@Composable
private fun AdvancedSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FieldLabel(title)
        content()
    }
}

/**
 * How many of the Advanced settings [AdvancedChoices] shows differ from the recommended ones: each shown option, and
 * the version as one.
 */
internal fun changedAdvanced(
    result: RoomCorrectionSession.CorrectionResult,
    options: Map<String, Boolean>,
    variant: String,
): Int {
    val changedOptions =
        shownOptions(result).count { (options[it] == true) != (result.defaultOptions[it] == true) }
    return changedOptions + if (variant != result.recommended) 1 else 0
}

/** The design options [AdvancedChoices] shows: those the [result] offers that have a text here, in its order. */
internal fun shownOptions(result: RoomCorrectionSession.CorrectionResult): List<String> =
    result.availableOptions.filter { it in OPTION_TEXTS }

/** The precision steps the result offers, each a version that builds on the one before it. */
internal fun offeredSteps(result: RoomCorrectionSession.CorrectionResult): List<String> =
    PRECISION_STEPS.filter { step -> result.variants[step]?.let { it.notAllowed == null } == true }

/** The version selected when step [index] of [steps] is turned [on]: that step, or else the one before it. */
internal fun precisionVariant(steps: List<String>, index: Int, on: Boolean): String =
    if (on) steps[index] else steps.getOrElse(index - 1) { STANDARD_VARIANT }

private class SettingText(val title: StringResource, val hint: StringResource)

private val OPTION_TEXTS: Map<String, SettingText> = mapOf(
    OPTION_FULL_RANGE to SettingText(Res.string.room_correction_full_range, Res.string.room_correction_full_range_hint),
    OPTION_STRONG_CORRECTION to SettingText(
        Res.string.room_correction_strong_correction,
        Res.string.room_correction_strong_correction_hint,
    ),
    OPTION_RINGING_CORRECTION to SettingText(
        Res.string.room_correction_ringing_correction,
        Res.string.room_correction_ringing_correction_hint,
    ),
    OPTION_RESPECT_SPEAKER_BASS to SettingText(
        Res.string.room_correction_respect_speaker_bass,
        Res.string.room_correction_respect_speaker_bass_hint,
    ),
    OPTION_DIP_LIFT to SettingText(Res.string.room_correction_dip_lift, Res.string.room_correction_dip_lift_hint),
    OPTION_PAIR_CANCEL to SettingText(Res.string.room_correction_pair_cancel, Res.string.room_correction_pair_cancel_hint),
    OPTION_IGNORE_MIC_LIMITS to SettingText(
        Res.string.room_correction_ignore_mic_limits,
        Res.string.room_correction_ignore_mic_limits_hint,
    ),
)

private const val DETAILED = "detailed"
private const val BASS_TIMING = "bass_timing"
private const val FULL_TIMING = "full_timing"
private val PRECISION_STEPS = listOf(DETAILED, BASS_TIMING, FULL_TIMING)

private val PRECISION_TEXTS = mapOf(
    DETAILED to SettingText(Res.string.room_correction_variant_detailed, Res.string.room_correction_variant_detailed_description),
    BASS_TIMING to SettingText(
        Res.string.room_correction_variant_bass_timing,
        Res.string.room_correction_variant_bass_timing_description,
    ),
    FULL_TIMING to SettingText(
        Res.string.room_correction_variant_full_timing,
        Res.string.room_correction_variant_full_timing_description,
    ),
)
