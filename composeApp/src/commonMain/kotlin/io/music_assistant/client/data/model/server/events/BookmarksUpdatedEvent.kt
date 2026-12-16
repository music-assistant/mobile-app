package io.music_assistant.client.data.model.server.events

import io.music_assistant.client.data.model.server.EventType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The bookmarks of the connected user changed on one copy of an audiobook or a podcast episode
 * (server 2.11 and newer). [objectId] is the uri of the copy, and [data] is the id of the user.
 * The server sends it to that user only.
 */
@Serializable
data class BookmarksUpdatedEvent(
    @SerialName("event") override val event: EventType,
    @SerialName("object_id") override val objectId: String? = null,
    @SerialName("data") override val data: String? = null,
) : Event<String>
