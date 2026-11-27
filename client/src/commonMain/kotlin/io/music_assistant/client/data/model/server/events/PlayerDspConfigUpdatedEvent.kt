package io.music_assistant.client.data.model.server.events

import io.music_assistant.client.data.model.server.DspConfig
import io.music_assistant.client.data.model.server.EventType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** [objectId] is the player id. */
@Serializable
data class PlayerDspConfigUpdatedEvent(
    @SerialName("event") override val event: EventType,
    @SerialName("object_id") override val objectId: String? = null,
    @SerialName("data") override val data: DspConfig,
) : Event<DspConfig>
