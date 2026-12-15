package io.music_assistant.client.data.play

import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.QueueOption
import io.music_assistant.client.data.model.client.SortOption

/** One `player_queues/play_media` request. All fields together are its identity. */
data class PlayRequest(
    val queueOrPlayerId: String,
    val media: List<String>,
    /** Null lets the server apply its default queue option for the media type. */
    val option: QueueOption?,
    val endlessMixMode: Boolean = false,
    /** Server-side "start playback from this item id within [media]" (play-from-here). */
    val startItem: String? = null,
    /** `start_position`: position in seconds to start an audiobook or podcast episode at. */
    val startPosition: Double? = null,
    /** `shuffle=true`: the server shuffles the media before it plays. Only `play` and `replace` honor it. */
    val shuffle: Boolean = false,
    /** `start_from_beginning`: the server ignores the saved resume position of a podcast episode. */
    val startFromBeginning: Boolean = false,
    /**
     * `sort_field` and `sort_direction`: the order of the tracks of an album or a playlist, before
     * [startItem] applies. Server 2.11 only (schema 95); see `LibrarySortRepository.trackListingMenu`.
     */
    val sort: SortOption? = null,
) {
    /** True when [media] holds an audiobook or an audiobook series (`<provider>://<media type>/<id>`). */
    val playsAudiobook: Boolean
        get() = media.any { uri ->
            MediaType.fromServer(uri.substringAfter("://").substringBefore('/')) in AUDIOBOOK_TYPES
        }

    private companion object {
        val AUDIOBOOK_TYPES = setOf(MediaType.AUDIOBOOK, MediaType.COLLECTION)
    }
}
