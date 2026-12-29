package io.music_assistant.client.data.model.server.events

import io.music_assistant.client.data.model.server.EventType
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionProfile
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [objectId] is the player that owns the profiles. */
@Serializable
data class RoomCorrectionProfilesUpdatedEvent(
    @SerialName("event") override val event: EventType,
    @SerialName("object_id") override val objectId: String? = null,
    @SerialName("data") override val data: List<RoomCorrectionProfile>,
) : Event<List<RoomCorrectionProfile>>
