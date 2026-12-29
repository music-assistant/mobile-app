package io.music_assistant.client.data.model.server.roomcorrection

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The part of a server room correction session that the room correction screens show. */
@Serializable
data class RoomCorrectionSession(
    @SerialName("session_id") val sessionId: String,
    @SerialName("player_id") val playerId: String = "",
    @SerialName("mode") val mode: String? = null,
    @SerialName("state") val state: RoomCorrectionState = RoomCorrectionState.UNKNOWN,
    @SerialName("channels") val channels: List<String> = emptyList(),
    /** The spot to measure next, from 0. A spot whose analysis asked for a repeat comes first. */
    @SerialName("next_spot") val nextSpot: Int = 0,
    @SerialName("spots_recommended") val spotsRecommended: Int = 0,
    /** The server computes the result by itself once this many spots are measured. */
    @SerialName("spots_max") val spotsMax: Int = 0,
    @SerialName("spot_hint") val spotHint: String? = null,
    /** The microphone check passed or the user went past it. */
    @SerialName("phone_checked") val phoneChecked: Boolean = false,
    @SerialName("can_measure") val canMeasure: Boolean = false,
    @SerialName("can_set_volume") val canSetVolume: Boolean = false,
    @SerialName("can_start_level") val canStartLevel: Boolean = false,
    @SerialName("can_skip") val canSkip: Boolean = false,
    /** The microphone check or the current spot was refused and the user may go on without it. */
    @SerialName("can_continue_anyway") val canContinueAnyway: Boolean = false,
    @SerialName("can_finish") val canFinish: Boolean = false,
    /** The volume the test tones play at, from 1 to 100. */
    @SerialName("volume") val volume: Int = 0,
    /** How long measuring the recommended spots still takes, null before the microphone check passed. */
    @SerialName("measurement_seconds_left") val measurementSecondsLeft: Int? = null,
    @SerialName("capture") val capture: Capture? = null,
    /** The calibration of the microphone it measures with, null for a microphone without one. */
    @SerialName("calibration") val calibration: MicrophoneCalibration? = null,
    @SerialName("checks") val checks: Checks = Checks(),
    /** The issues of the latest step. */
    @SerialName("issues") val issues: List<Issue> = emptyList(),
    @SerialName("spots") val spots: List<Spot> = emptyList(),
    @SerialName("sweep") val sweep: Sweep? = null,
    /** How well the microphone hears the noise of the volume step, kept after the noise stops. */
    @SerialName("live_level") val liveLevel: LiveLevel? = null,
    @SerialName("result") val result: CorrectionResult? = null,
    /** The profile an edit session changes, null for a measurement. */
    @SerialName("profile_id") val profileId: String? = null,
    /**
     * The version the player previews, [NO_CORRECTION_VARIANT] for none and [HIDDEN_VARIANT] while another
     * device compares blindly. Null while it plays its own sound.
     */
    @SerialName("preview") val preview: String? = null,
    /** True from a preview switch until the player plays the new sound. */
    @SerialName("preview_switching") val previewSwitching: Boolean = false,
    /** Unix seconds. */
    @SerialName("started_at") val startedAt: Double = 0.0,
    /** What runs now that takes time. */
    @SerialName("progress") val progress: Progress? = null,
    /** An error code, also set for a step that can run again. */
    @SerialName("error") val error: String? = null,
) {
    /** [levelDbfs] is the microphone's level, updated about once a second. */
    @Serializable
    data class Capture(
        @SerialName("connected") val connected: Boolean = false,
        @SerialName("level_dbfs") val levelDbfs: Double? = null,
    )

    /** [quietLive] is set only while the check records the room's silence. */
    @Serializable
    data class Checks(
        @SerialName("quiet") val quiet: Check? = null,
        @SerialName("quiet_live") val quietLive: QuietLive? = null,
        @SerialName("level") val level: Check? = null,
    )

    /** [limitDbfs] is the level the room should stay below, null when no earlier check gives one. */
    @Serializable
    data class QuietLive(@SerialName("limit_dbfs") val limitDbfs: Double? = null)

    /** [hint] of the level check is too_loud or too_quiet when another test volume would measure better. */
    @Serializable
    data class Check(
        @SerialName("ok") val ok: Boolean = false,
        @SerialName("hint") val hint: String? = null,
    )

    /** [spot] is the earlier spot that a spot matches. [rangesHz] is the low and high end of each band it concerns. */
    @Serializable
    data class Issue(
        @SerialName("code") val code: String,
        @SerialName("severity") val severity: String? = null,
        @SerialName("channel") val channel: String? = null,
        @SerialName("spot") val spot: Int? = null,
        @SerialName("cause") val cause: String? = null,
        @SerialName("ranges_hz") val rangesHz: List<List<Double>>? = null,
    )

    @Serializable
    data class Spot(
        @SerialName("index") val index: Int,
        @SerialName("status") val status: SpotStatus = SpotStatus.UNKNOWN,
        @SerialName("issues") val issues: List<Issue> = emptyList(),
    )

    /** [repeat] counts from 0. [levelCheck] marks the quieter sweep each speaker plays at the first spot. */
    @Serializable
    data class Sweep(
        @SerialName("channel") val channel: String,
        @SerialName("repeat") val repeat: Int,
        @SerialName("repeats") val repeats: Int,
        @SerialName("level_check") val levelCheck: Boolean = false,
    )

    /** [fraction] is from 0 to 1. [stepSecondsLeft] counts to the end of the running recording or computing stage. */
    @Serializable
    data class Progress(
        @SerialName("stage") val stage: String? = null,
        @SerialName("fraction") val fraction: Double = 0.0,
        @SerialName("seconds_left") val secondsLeft: Int? = null,
        @SerialName("step_seconds_left") val stepSecondsLeft: Int? = null,
    )

    /**
     * [selected] is the version picked on the result, never the one without correction. [quick] marks a result
     * that corrects only the bass. [quieterDb] tells per version designed so far how many dB quieter it plays than
     * no correction. Neutral, Warm and Bright follow the speaker's own balance while [followsSpeaker], so Reference
     * then differs from Neutral. [availableOptions] names the design options that can change this result now, in
     * the order to show them.
     */
    @Serializable
    data class CorrectionResult(
        @SerialName("variants") val variants: Map<String, Variant> = emptyMap(),
        @SerialName("recommended") val recommended: String = STANDARD_VARIANT,
        @SerialName("selected") val selected: String = STANDARD_VARIANT,
        @SerialName("quick") val quick: Boolean = false,
        @SerialName("quieter_db") val quieterDb: Map<String, Double> = emptyMap(),
        @SerialName("design") val design: Design = Design(),
        @SerialName("follows_speaker") val followsSpeaker: Boolean = true,
        @SerialName("available_options") val availableOptions: List<String> = emptyList(),
        @SerialName("default_options") val defaultOptions: Map<String, Boolean> = emptyMap(),
    ) {
        fun playsQuieter(variant: String): Boolean = (quieterDb[variant] ?: 0.0) > 0.0

        fun playsMuchQuieter(variant: String): Boolean = (quieterDb[variant] ?: 0.0) > MUCH_QUIETER_DB
    }

    /** [notAllowed] says why the server refuses this version: room_mode, quick or phase_unusable. */
    @Serializable
    data class Variant(@SerialName("not_allowed") val notAllowed: String? = null)

    /** [hint] is not_heard, too_quiet, good or too_loud. [timedOut] tells that the noise stopped on its own. */
    @Serializable
    data class LiveLevel(
        @SerialName("hint") val hint: String? = null,
        @SerialName("timed_out") val timedOut: Boolean = false,
    )
}

/** A state this app does not know decodes as [UNKNOWN]. */
@Serializable
enum class RoomCorrectionState {
    @SerialName("waiting_for_mic")
    WAITING_FOR_MIC,

    @SerialName("level")
    LEVEL,

    @SerialName("phone_check")
    PHONE_CHECK,

    @SerialName("ready")
    READY,

    @SerialName("measuring")
    MEASURING,

    @SerialName("spot_done")
    SPOT_DONE,

    @SerialName("computing")
    COMPUTING,

    @SerialName("result")
    RESULT,

    @SerialName("applied")
    APPLIED,

    @SerialName("failed")
    FAILED,

    @SerialName("cancelled")
    CANCELLED,

    @SerialName("unknown")
    UNKNOWN,
}

/** A status this app does not know decodes as [UNKNOWN]. */
@Serializable
enum class SpotStatus {
    /** Recorded, its analysis runs in the background. */
    @SerialName("analyzing")
    ANALYZING,

    @SerialName("ok")
    OK,

    @SerialName("dropped")
    DROPPED,

    @SerialName("repeat")
    REPEAT,

    /** Refused, then left out of the result. */
    @SerialName("failed")
    FAILED,

    @SerialName("unknown")
    UNKNOWN,
}

const val STAGE_MEASURING = "measuring"

/** The default correction. */
const val STANDARD_VARIANT = "parametric"

const val NO_CORRECTION_VARIANT = "off"

/** What [RoomCorrectionSession.preview] holds while another device compares versions blindly. */
const val HIDDEN_VARIANT = "unknown"

/** Above this many dB quieter, a correction is told as noticeably quieter. */
const val MUCH_QUIETER_DB = 6.0
