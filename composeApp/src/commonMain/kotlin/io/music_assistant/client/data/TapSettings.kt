package io.music_assistant.client.data

import co.touchlab.kermit.Logger
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.server.GrantedScopes
import io.music_assistant.client.data.model.server.Scope
import io.music_assistant.client.utils.resultAs
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** What a tap on a list item does with an item of a type that has a [ClickActionPreference]. */
enum class ClickAction(val value: String) {
    /** Opens the item page. */
    BROWSE("browse"),

    /** Plays the item. */
    PLAY("play"),
    ;

    companion object {
        /** The action stored as [value], or null for an unknown value. */
        fun fromValue(value: String?): ClickAction? = entries.find { it.value == value }
    }
}

/**
 * The media types whose tap each user chooses, in the order the settings show them. [key] is the
 * user preference that holds the choice, shared with the web app. [default] applies until the user
 * chooses.
 */
enum class ClickActionPreference(val mediaType: MediaType, val key: String, val default: ClickAction) {
    ARTIST(MediaType.ARTIST, "click_action_artist", ClickAction.BROWSE),
    ALBUM(MediaType.ALBUM, "click_action_album", ClickAction.BROWSE),
    PLAYLIST(MediaType.PLAYLIST, "click_action_playlist", ClickAction.BROWSE),
    GENRE(MediaType.GENRE, "click_action_genre", ClickAction.BROWSE),
    TRACK(MediaType.TRACK, "click_action_track", ClickAction.PLAY),
    RADIO(MediaType.RADIO, "click_action_radio", ClickAction.PLAY),
    PODCAST_EPISODE(MediaType.PODCAST_EPISODE, "click_action_podcast_episode", ClickAction.PLAY),
}

/** How a track tapped on an album or playlist page plays: server settings, the same for all users. */
data class PlayActions(
    /** A track tapped on an album page plays the album from that track, else the track alone. */
    val albumTrackPlaysFromHere: Boolean = true,
    /** A track tapped on a playlist page plays the playlist from that track, else the track alone. */
    val playlistTrackPlaysFromHere: Boolean = true,
)

/** What a tap on a list item does for the signed-in user, like in the web app. */
data class TapSettings(
    /** The media types that a tap plays. A tap on another type with a click action opens the item. */
    val playOnTap: Set<MediaType>,
    val playActions: PlayActions = PlayActions(),
) {
    /** Whether a tap plays an item of [type] instead of opening it, or null when [type] has no click action. */
    fun playsOnTap(type: MediaType): Boolean? = if (type in CLICK_ACTION_TYPES) type in playOnTap else null

    companion object {
        /** The default click actions and play actions, for a user who may control queues. */
        val DEFAULT = TapSettings(
            playOnTap = ClickActionPreference.entries
                .filter { it.default == ClickAction.PLAY }
                .mapTo(mutableSetOf()) { it.mediaType },
        )

        /**
         * What a tap does for a user with [scopes] who chose [clickActions]. A tap plays only for a
         * user who may control queues; for anyone else it opens every item.
         */
        fun of(
            clickActions: Map<ClickActionPreference, ClickAction>,
            scopes: GrantedScopes,
            playActions: PlayActions,
        ) = TapSettings(
            playOnTap = clickActions
                .filterValues { it == ClickAction.PLAY }.keys
                .mapTo(mutableSetOf()) { it.mediaType }
                .takeIf { scopes.canControlQueues }
                .orEmpty(),
            playActions = playActions,
        )
    }
}

/**
 * Reads the server's [PlayActions]. Gives the defaults for a user without `config.core.read`; a
 * setting that cannot be read keeps its default.
 */
suspend fun ServiceClient.fetchPlayActions(scopes: GrantedScopes): PlayActions {
    if (!scopes.has(Scope.CONFIG_CORE_READ)) return PlayActions()
    return coroutineScope {
        val albumTrack = async { setting(ALBUM_TRACK_PLAY_ACTION_KEY, PLAY_ACTION_FROM_HERE) }
        val playlistTrack = async { setting(PLAYLIST_TRACK_PLAY_ACTION_KEY, PLAY_ACTION_FROM_HERE) }
        PlayActions(
            albumTrackPlaysFromHere = albumTrack.await() != PLAY_ACTION_TRACK,
            playlistTrackPlaysFromHere = playlistTrack.await() != PLAY_ACTION_TRACK,
        )
    }
}

private suspend fun ServiceClient.setting(key: String, default: String): String =
    sendRequest(Request.Queue.settingValue(key, default)).resultAs<String>()
        ?: default.also { log.w { "Using the default $default for $key: the server did not answer it" } }

private val log = Logger.withTag("TapSettings")

private val CLICK_ACTION_TYPES = ClickActionPreference.entries.mapTo(mutableSetOf()) { it.mediaType }

private const val ALBUM_TRACK_PLAY_ACTION_KEY = "default_play_action_album_track"
private const val PLAYLIST_TRACK_PLAY_ACTION_KEY = "default_play_action_playlist_track"
private const val PLAY_ACTION_FROM_HERE = "play_from_here"
private const val PLAY_ACTION_TRACK = "play_track"
