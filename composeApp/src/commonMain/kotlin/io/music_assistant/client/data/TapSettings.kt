package io.music_assistant.client.data

import co.touchlab.kermit.Logger
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.server.GrantedScopes
import io.music_assistant.client.data.model.server.SERVER_2_11_SCHEMA
import io.music_assistant.client.data.model.server.Scope
import io.music_assistant.client.utils.resultAs
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * The server's Tap & play settings, which an admin sets for all clients: whether a tap on a list
 * item plays it or opens it, and how a track tapped on an album or playlist page plays.
 */
data class TapSettings(
    /** The media types that a tap plays. A tap on another type with a setting opens the item. */
    val playOnTap: Set<MediaType>,
    /** A track tapped on an album page plays the album from that track, else the track alone. */
    val albumTrackPlaysFromHere: Boolean,
    /** A track tapped on a playlist page plays the playlist from that track, else the track alone. */
    val playlistTrackPlaysFromHere: Boolean,
) {
    /** Whether a tap plays an item of [type] instead of opening it, or null when no setting covers [type]. */
    fun playsOnTap(type: MediaType): Boolean? = if (type in CLICK_ACTION_KEYS) type in playOnTap else null

    companion object {
        /** The defaults of server 2.11. */
        val DEFAULT = TapSettings(
            playOnTap = setOf(MediaType.TRACK, MediaType.RADIO, MediaType.PODCAST_EPISODE),
            albumTrackPlaysFromHere = true,
            playlistTrackPlaysFromHere = true,
        )
    }
}

/**
 * Reads the [TapSettings] of the server. Gives [TapSettings.DEFAULT] for a server before 2.11,
 * whose defaults open a track and a radio station, and for a user without `config.core.read`.
 * A setting that cannot be read keeps its default.
 */
suspend fun ServiceClient.fetchTapSettings(scopes: GrantedScopes, schemaVersion: Int?): TapSettings {
    if (schemaVersion == null || schemaVersion < SERVER_2_11_SCHEMA || !scopes.has(Scope.CONFIG_CORE_READ)) {
        return TapSettings.DEFAULT
    }
    val default = TapSettings.DEFAULT
    return coroutineScope {
        val clickActions = CLICK_ACTION_KEYS.mapValues { (type, key) ->
            async { setting(key, if (type in default.playOnTap) CLICK_ACTION_PLAY else CLICK_ACTION_BROWSE) }
        }
        val albumTrack = async { setting(ALBUM_TRACK_PLAY_ACTION_KEY, PLAY_ACTION_FROM_HERE) }
        val playlistTrack = async { setting(PLAYLIST_TRACK_PLAY_ACTION_KEY, PLAY_ACTION_FROM_HERE) }
        TapSettings(
            playOnTap = clickActions.filterValues { it.await() == CLICK_ACTION_PLAY }.keys,
            albumTrackPlaysFromHere = albumTrack.await() != PLAY_ACTION_TRACK,
            playlistTrackPlaysFromHere = playlistTrack.await() != PLAY_ACTION_TRACK,
        )
    }
}

private suspend fun ServiceClient.setting(key: String, default: String): String =
    sendRequest(Request.Queue.settingValue(key, default)).resultAs<String>()
        ?: default.also { log.w { "Using the default $default for $key: the server did not answer it" } }

private val log = Logger.withTag("TapSettings")

/** The click action setting of each media type that has one. */
private val CLICK_ACTION_KEYS = mapOf(
    MediaType.ARTIST to "default_click_action_artist",
    MediaType.ALBUM to "default_click_action_album",
    MediaType.PLAYLIST to "default_click_action_playlist",
    MediaType.GENRE to "default_click_action_genre",
    MediaType.TRACK to "default_click_action_track",
    MediaType.RADIO to "default_click_action_radio",
    MediaType.PODCAST_EPISODE to "default_click_action_podcast_episode",
)
private const val CLICK_ACTION_PLAY = "play"
private const val CLICK_ACTION_BROWSE = "browse"

private const val ALBUM_TRACK_PLAY_ACTION_KEY = "default_play_action_album_track"
private const val PLAYLIST_TRACK_PLAY_ACTION_KEY = "default_play_action_playlist_track"
private const val PLAY_ACTION_FROM_HERE = "play_from_here"
private const val PLAY_ACTION_TRACK = "play_track"
