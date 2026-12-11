package io.music_assistant.client.data

import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.factory.toLyricsRequestArg
import io.music_assistant.client.data.factory.toMarkMediaItem
import io.music_assistant.client.data.model.client.NewPlaylist
import io.music_assistant.client.data.model.client.items.MarkableItem
import io.music_assistant.client.data.model.client.items.Track
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Request factories that take Compose-coupled domain models ([Track], [MarkableItem],
 * [NewPlaylist]). They live here, with the models and the `data.factory` mappers, rather
 * than on [Request] itself, so the request core stays free of the `data.model.client`
 * hierarchy and can move into the UI-free `:client` module. Each is an extension on the
 * matching `Request.*` namespace, so call sites keep reading `Request.Playlist.create(...)`.
 */

fun Request.Playlist.create(playlist: NewPlaylist) = Request(
    command = APICommands.MUSIC_PLAYLISTS_CREATE_PLAYLIST,
    args = buildJsonObject {
        put("name", JsonPrimitive(playlist.name.trim()))
        playlist.target?.let { put("provider_instance_or_domain", JsonPrimitive(it.instanceId)) }
        playlist.mediaTypes.takeIf { it.isNotEmpty() }?.let { types ->
            put("media_types", JsonArray(types.map { JsonPrimitive(it.serverValue) }))
        }
    },
)

fun Request.Metadata.getTrackLyrics(track: Track) = Request(
    command = APICommands.METADATA_GET_TRACK_LYRICS,
    args = buildJsonObject {
        put("track", track.toLyricsRequestArg())
    },
)

fun Request.Library.markPlayed(item: MarkableItem) = Request(
    command = APICommands.MUSIC_MARK_PLAYED,
    args = buildJsonObject {
        put("media_item", item.toMarkMediaItem())
    },
)

fun Request.Library.markUnplayed(item: MarkableItem) = Request(
    command = APICommands.MUSIC_MARK_UNPLAYED,
    args = buildJsonObject {
        put("media_item", item.toMarkMediaItem())
    },
)
