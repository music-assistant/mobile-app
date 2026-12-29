package io.music_assistant.client.data.model.server.roomcorrection

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [playerId] is the player that owns the profiles. [profileId] is kept while room correction is off. */
@Serializable
data class RoomCorrectionSetting(
    @SerialName("player_id") val playerId: String,
    @SerialName("enabled") val enabled: Boolean = false,
    @SerialName("profile_id") val profileId: String? = null,
)
