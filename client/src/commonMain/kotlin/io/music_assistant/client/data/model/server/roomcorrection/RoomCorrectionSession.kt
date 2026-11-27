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
    /** The microphone check passed or the user went past it. */
    @SerialName("phone_checked") val phoneChecked: Boolean = false,
    @SerialName("can_measure") val canMeasure: Boolean = false,
    @SerialName("can_set_volume") val canSetVolume: Boolean = false,
    @SerialName("can_start_level") val canStartLevel: Boolean = false,
    /** The microphone check was refused and the user may go on without it. */
    @SerialName("can_continue_anyway") val canContinueAnyway: Boolean = false,
    /** The volume the test tones play at, from 1 to 100. */
    @SerialName("volume") val volume: Int = 0,
    @SerialName("capture") val capture: Capture? = null,
    @SerialName("checks") val checks: Checks = Checks(),
    /** The issues of the latest step. */
    @SerialName("issues") val issues: List<Issue> = emptyList(),
    /** How well the microphone hears the noise of the volume step, kept after the noise stops. */
    @SerialName("live_level") val liveLevel: LiveLevel? = null,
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

    /** [rangesHz] is the low and high end of each band the issue concerns. */
    @Serializable
    data class Issue(
        @SerialName("code") val code: String,
        @SerialName("severity") val severity: String? = null,
        @SerialName("channel") val channel: String? = null,
        @SerialName("cause") val cause: String? = null,
        @SerialName("ranges_hz") val rangesHz: List<List<Double>>? = null,
    )

    /** [fraction] is from 0 to 1. [secondsLeft] is null without an estimate. */
    @Serializable
    data class Progress(
        @SerialName("fraction") val fraction: Double = 0.0,
        @SerialName("seconds_left") val secondsLeft: Int? = null,
    )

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

    @SerialName("failed")
    FAILED,

    @SerialName("cancelled")
    CANCELLED,

    @SerialName("unknown")
    UNKNOWN,
}
