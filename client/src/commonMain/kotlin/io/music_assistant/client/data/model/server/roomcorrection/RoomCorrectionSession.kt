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
    @SerialName("can_set_volume") val canSetVolume: Boolean = false,
    @SerialName("can_start_level") val canStartLevel: Boolean = false,
    /** The volume the test tones play at, from 1 to 100. */
    @SerialName("volume") val volume: Int = 0,
    @SerialName("capture") val capture: Capture? = null,
    /** How well the microphone hears the noise of the volume step, kept after the noise stops. */
    @SerialName("live_level") val liveLevel: LiveLevel? = null,
    /** An error code, also set for a step that can run again. */
    @SerialName("error") val error: String? = null,
) {
    @Serializable
    data class Capture(@SerialName("connected") val connected: Boolean = false)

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

    @SerialName("ready")
    READY,

    @SerialName("failed")
    FAILED,

    @SerialName("cancelled")
    CANCELLED,

    @SerialName("unknown")
    UNKNOWN,
}
