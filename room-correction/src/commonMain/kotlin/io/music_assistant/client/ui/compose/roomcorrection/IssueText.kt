package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_issue_clipping
import musicassistantclient.room_correction.generated.resources.room_correction_issue_level_dependent
import musicassistantclient.room_correction.generated.resources.room_correction_issue_level_dependent_any
import musicassistantclient.room_correction.generated.resources.room_correction_issue_recording_hiccup
import musicassistantclient.room_correction.generated.resources.room_correction_issue_speaker_not_heard
import musicassistantclient.room_correction.generated.resources.room_correction_issue_sudden_sound
import musicassistantclient.room_correction.generated.resources.room_correction_issue_too_noisy
import musicassistantclient.room_correction.generated.resources.room_correction_issue_too_noisy_quiet_check
import musicassistantclient.room_correction.generated.resources.room_correction_issue_unknown
import musicassistantclient.room_correction.generated.resources.room_correction_tone_bass
import musicassistantclient.room_correction.generated.resources.room_correction_tone_midrange
import musicassistantclient.room_correction.generated.resources.room_correction_tone_treble
import org.jetbrains.compose.resources.StringResource

/** What fills a placeholder of an issue's text. */
internal sealed interface IssueArg {
    data class Speaker(val channel: String?) : IssueArg

    data class Band(val name: StringResource) : IssueArg
}

/** The text of an issue with what fills its placeholders, in order. */
internal data class IssueText(val resource: StringResource, val args: List<IssueArg> = emptyList())

internal fun issueText(issue: RoomCorrectionSession.Issue): IssueText {
    val speaker = IssueArg.Speaker(issue.channel)
    return when (issue.code) {
        "speaker_not_heard" -> IssueText(Res.string.room_correction_issue_speaker_not_heard, listOf(speaker))
        "level_dependent" -> toneBand(issue.rangesHz)
            ?.let { IssueText(Res.string.room_correction_issue_level_dependent, listOf(speaker, IssueArg.Band(it))) }
            ?: IssueText(Res.string.room_correction_issue_level_dependent_any, listOf(speaker))

        TOO_NOISY -> IssueText(
            // The quiet check notes a noise, which needs no other try.
            if (issue.severity == SEVERITY_INFO) {
                Res.string.room_correction_issue_too_noisy_quiet_check
            } else {
                Res.string.room_correction_issue_too_noisy
            },
        )

        else -> IssueText(ISSUES[issue.code] ?: Res.string.room_correction_issue_unknown)
    }
}

/** The one part of the sound a tone change lies in, or null when it spans several. */
private fun toneBand(rangesHz: List<List<Double>>?): StringResource? =
    rangesHz.orEmpty().flatten().map { hz ->
        when {
            hz < BASS_MAX_HZ -> Res.string.room_correction_tone_bass
            hz < TREBLE_MIN_HZ -> Res.string.room_correction_tone_midrange
            else -> Res.string.room_correction_tone_treble
        }
    }.distinct().singleOrNull()

internal const val TOO_NOISY = "too_noisy"
internal const val SEVERITY_INFO = "info"
private const val BASS_MAX_HZ = 250.0
private const val TREBLE_MIN_HZ = 2000.0

private val ISSUES: Map<String, StringResource> = mapOf(
    "clipping" to Res.string.room_correction_issue_clipping,
    "recording_hiccup" to Res.string.room_correction_issue_recording_hiccup,
    "sudden_sound" to Res.string.room_correction_issue_sudden_sound,
)
