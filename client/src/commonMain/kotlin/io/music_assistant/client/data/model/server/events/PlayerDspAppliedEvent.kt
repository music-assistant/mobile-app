package io.music_assistant.client.data.model.server.events

import io.music_assistant.client.data.model.server.EventType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [objectId] is the player id, [data] the seconds until the listener hears the player's newest stored DSP config. */
@Serializable
data class PlayerDspAppliedEvent(
    @SerialName("event") override val event: EventType,
    @SerialName("object_id") override val objectId: String? = null,
    @SerialName("data") override val data: Double? = null,
) : Event<Double>
