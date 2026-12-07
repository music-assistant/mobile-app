package io.music_assistant.client.ui.compose.common.items

import io.music_assistant.client.data.model.client.NewPlaylist
import io.music_assistant.client.data.model.client.PlaylistTarget
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Playlist

interface PlaylistActions {
    suspend fun getEditablePlaylists(): List<Playlist>

    /** Adds [itemUris] to [playlist] in one request, in the given order. */
    fun addToPlaylist(
        itemUris: List<String>,
        playlist: Playlist,
    )

    /** The providers that can create a playlist. Empty while the provider list is not loaded. */
    fun getPlaylistTargets(): List<PlaylistTarget>

    /**
     * Creates a playlist and suspends until the server confirms it via the library
     * change stream (bounded by a timeout). Returns the created [Playlist], or null
     * on request failure or if the confirmation didn't arrive in time.
     */
    suspend fun createPlaylist(playlist: NewPlaylist): Playlist?
}

interface LibraryActions {
    fun onLibraryClick(item: AppMediaItem)

    /** Sets the favorite state of [item]: true is a like, false is a dislike, null clears it. */
    fun onFavoriteChange(item: AppMediaItem, favorite: Boolean?)
}

interface ProgressActions {
    fun onMarkPlayed(item: AppMediaItem)
    fun onMarkUnplayed(item: AppMediaItem)
}
