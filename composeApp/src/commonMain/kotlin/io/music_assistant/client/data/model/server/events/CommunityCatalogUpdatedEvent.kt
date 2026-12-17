package io.music_assistant.client.data.model.server.events

import io.music_assistant.client.data.model.server.EventType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The community catalog changed: a provider was installed, removed, stopped or updated. The
 * manifest list is what the app needs to reload; the payload carries no data for it.
 */
@Serializable
data class CommunityCatalogUpdatedEvent(
    @SerialName("event") override val event: EventType,
    @SerialName("object_id") override val objectId: String? = null,
) : Event<Unit> {
    override val data: Unit? get() = null
}
