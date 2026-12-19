package io.music_assistant.client.data.model.server

import io.music_assistant.client.data.model.client.MediaType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** First server API schema with `music/bookmarks`, `music/set_bookmark` and `music/remove_bookmark`. */
const val BOOKMARKS_MIN_SCHEMA = 102

fun supportsBookmarks(schemaVersion: Int?): Boolean = schemaVersion != null && schemaVersion >= BOOKMARKS_MIN_SCHEMA

/** A bookmark of the user on one copy of an audiobook or a podcast episode (`MediaItemBookmark`). */
@Serializable
data class ServerBookmark(
    @SerialName("name") val name: String,
    /** Position in seconds. */
    @SerialName("start") val start: Double,
    @SerialName("provider_instance") val providerInstance: String,
    @SerialName("item_id") val itemId: String,
    /** True when the server keeps it, false when the provider of the copy keeps it. */
    @SerialName("stored_by_music_assistant") val storedByMusicAssistant: Boolean = false,
)

/** The provider feature that lets a provider keep the bookmarks of [mediaType]; null for a type without bookmarks. */
fun bookmarkEditFeature(mediaType: MediaType): String? = when (mediaType) {
    MediaType.AUDIOBOOK -> "audiobook_bookmarks_edit"
    MediaType.PODCAST_EPISODE -> "podcast_episode_bookmarks_edit"
    else -> null
}
