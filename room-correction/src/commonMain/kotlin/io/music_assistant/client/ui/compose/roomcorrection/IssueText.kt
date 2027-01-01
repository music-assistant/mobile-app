package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_issue_clipping
import musicassistantclient.room_correction.generated.resources.room_correction_issue_gain_control_compensated
import musicassistantclient.room_correction.generated.resources.room_correction_issue_gain_control_unchecked
import musicassistantclient.room_correction.generated.resources.room_correction_issue_gain_control_uncorrectable
import musicassistantclient.room_correction.generated.resources.room_correction_issue_impulse_noise
import musicassistantclient.room_correction.generated.resources.room_correction_issue_level_dependent
import musicassistantclient.room_correction.generated.resources.room_correction_issue_level_dependent_any
import musicassistantclient.room_correction.generated.resources.room_correction_issue_noise_steady
import musicassistantclient.room_correction.generated.resources.room_correction_issue_noise_sudden
import musicassistantclient.room_correction.generated.resources.room_correction_issue_noise_weak_speaker
import musicassistantclient.room_correction.generated.resources.room_correction_issue_phone_moved
import musicassistantclient.room_correction.generated.resources.room_correction_issue_phone_unsteady
import musicassistantclient.room_correction.generated.resources.room_correction_issue_recording_hiccup
import musicassistantclient.room_correction.generated.resources.room_correction_issue_recording_repaired
import musicassistantclient.room_correction.generated.resources.room_correction_issue_same_spot
import musicassistantclient.room_correction.generated.resources.room_correction_issue_same_spot_room
import musicassistantclient.room_correction.generated.resources.room_correction_issue_speaker_changed
import musicassistantclient.room_correction.generated.resources.room_correction_issue_speaker_limiter
import musicassistantclient.room_correction.generated.resources.room_correction_issue_speaker_limiter_repeat
import musicassistantclient.room_correction.generated.resources.room_correction_issue_speaker_limiter_repeat_kept
import musicassistantclient.room_correction.generated.resources.room_correction_issue_speaker_not_heard
import musicassistantclient.room_correction.generated.resources.room_correction_issue_speaker_rate_unsteady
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

    data class Frequency(val hz: Double) : IssueArg

    /** A spot, counted from 1. */
    data class Spot(val number: Int) : IssueArg
}

/** The text of an issue with what fills its placeholders, in order. */
internal data class IssueText(val resource: StringResource, val args: List<IssueArg> = emptyList())

/** [room] tells a measurement of the whole room. [canSetVolume] tells that the test volume can still change. */
internal fun issueText(
    issue: RoomCorrectionSession.Issue,
    room: Boolean = false,
    canSetVolume: Boolean = true,
): IssueText {
    val speaker = IssueArg.Speaker(issue.channel)
    val earlierSpot = issue.spot
    return when (issue.code) {
        "speaker_not_heard" -> IssueText(Res.string.room_correction_issue_speaker_not_heard, listOf(speaker))
        SPEAKER_CHANGED -> IssueText(Res.string.room_correction_issue_speaker_changed, listOf(speaker))
        "speaker_limiter" -> IssueText(
            when {
                issue.severity == SEVERITY_INFO -> Res.string.room_correction_issue_speaker_limiter
                canSetVolume -> Res.string.room_correction_issue_speaker_limiter_repeat
                else -> Res.string.room_correction_issue_speaker_limiter_repeat_kept
            },
            listOf(speaker),
        )

        "level_dependent" -> toneBand(issue.rangesHz)
            ?.let { IssueText(Res.string.room_correction_issue_level_dependent, listOf(speaker, IssueArg.Band(it))) }
            ?: IssueText(Res.string.room_correction_issue_level_dependent_any, listOf(speaker))

        SAME_SPOT -> earlierSpot?.let {
            IssueText(
                if (room) Res.string.room_correction_issue_same_spot_room else Res.string.room_correction_issue_same_spot,
                listOf(IssueArg.Spot(it + 1)),
            )
        } ?: IssueText(Res.string.room_correction_issue_unknown)

        TOO_NOISY -> noiseText(issue, speaker)
        else -> IssueText(ISSUES[issue.code] ?: Res.string.room_correction_issue_unknown)
    }
}

/** The quiet check notes a noise without a cause, which needs no other try. A spot names its cause. */
private fun noiseText(issue: RoomCorrectionSession.Issue, speaker: IssueArg.Speaker): IssueText {
    val band = issue.rangesHz?.firstOrNull()?.takeIf { it.size == 2 }
    return when {
        issue.cause == "sudden_sounds" -> IssueText(Res.string.room_correction_issue_noise_sudden)
        issue.cause == "steady_noise" && band != null -> IssueText(
            Res.string.room_correction_issue_noise_steady,
            listOf(IssueArg.Frequency(band[0]), IssueArg.Frequency(band[1])),
        )

        issue.cause == NOISE_WEAK_SPEAKER && band != null ->
            IssueText(Res.string.room_correction_issue_noise_weak_speaker, listOf(speaker, IssueArg.Frequency(band[1])))

        issue.severity == SEVERITY_INFO -> IssueText(Res.string.room_correction_issue_too_noisy_quiet_check)
        else -> IssueText(Res.string.room_correction_issue_too_noisy)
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
internal const val SAME_SPOT = "same_spot"
internal const val PHONE_UNSTEADY = "phone_unsteady"
internal const val SPEAKER_CHANGED = "speaker_changed"
internal const val NOISE_WEAK_SPEAKER = "weak_speaker"
internal const val SEVERITY_INFO = "info"
private const val BASS_MAX_HZ = 250.0
private const val TREBLE_MIN_HZ = 2000.0

private val ISSUES: Map<String, StringResource> = mapOf(
    "clipping" to Res.string.room_correction_issue_clipping,
    "recording_hiccup" to Res.string.room_correction_issue_recording_hiccup,
    "sudden_sound" to Res.string.room_correction_issue_sudden_sound,
    "impulse_noise" to Res.string.room_correction_issue_impulse_noise,
    "recording_repaired" to Res.string.room_correction_issue_recording_repaired,
    "phone_moved" to Res.string.room_correction_issue_phone_moved,
    PHONE_UNSTEADY to Res.string.room_correction_issue_phone_unsteady,
    "speaker_rate_unsteady" to Res.string.room_correction_issue_speaker_rate_unsteady,
    "gain_control_unchecked" to Res.string.room_correction_issue_gain_control_unchecked,
    "gain_control_uncorrectable" to Res.string.room_correction_issue_gain_control_uncorrectable,
    "gain_control_compensated" to Res.string.room_correction_issue_gain_control_compensated,
)
