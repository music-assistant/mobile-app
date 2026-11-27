package io.music_assistant.client.data.model.server.events

import io.music_assistant.client.data.model.server.EventType
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [objectId] is the session id. */
@Serializable
data class RoomCorrectionSessionUpdatedEvent(
    @SerialName("event") override val event: EventType,
    @SerialName("object_id") override val objectId: String? = null,
    @SerialName("data") override val data: RoomCorrectionSession,
) : Event<RoomCorrectionSession>
