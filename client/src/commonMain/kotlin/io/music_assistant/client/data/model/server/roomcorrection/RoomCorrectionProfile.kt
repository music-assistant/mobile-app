package io.music_assistant.client.data.model.server.roomcorrection

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A saved room correction of a player. [createdAt] is in epoch seconds, [sessionId] the measurement it is from. */
@Serializable
data class RoomCorrectionProfile(
    @SerialName("profile_id") val profileId: String,
    @SerialName("name") val name: String,
    @SerialName("created_at") val createdAt: Double = 0.0,
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("recordings_kept") val recordingsKept: Boolean = false,
)
