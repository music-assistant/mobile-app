package io.music_assistant.client.api

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pins the wire shape of `music/playlists/playlist_tracks`. `force_refresh` is the only
 * cache-bypass argument the server exposes for a listing, and it is what makes a provider
 * playlist ("Random Album") produce a new selection on demand (issue #958).
 *
 * A typo in the argument name fails silently — the server ignores it and serves the cached
 * list, so the refresh button would just re-render the same tracks.
 */
class PlaylistTracksRequestTest {
    @Test
    fun refreshCarriesForceRefreshFlag() {
        val request = Request.Playlist.getTracks(
            itemId = "p1",
            providerInstanceIdOrDomain = "spotify",
            forceRefresh = true,
        )

        assertEquals("music/playlists/playlist_tracks", request.command)
        assertEquals(JsonPrimitive("p1"), request.args?.get("item_id"))
        assertEquals(
            JsonPrimitive("spotify"),
            request.args?.get("provider_instance_id_or_domain"),
        )
        assertEquals(JsonPrimitive(true), request.args?.get("force_refresh"))
    }

    @Test
    fun normalLoadOmitsForceRefresh() {
        // Absent, not `false`: the server default stays authoritative and the cached list is used.
        val request = Request.Playlist.getTracks(
            itemId = "p1",
            providerInstanceIdOrDomain = "spotify",
        )

        assertNull(request.args?.get("force_refresh"))
        assertEquals(
            setOf("item_id", "provider_instance_id_or_domain"),
            request.args?.keys,
        )
    }
}

/**
 * Removal sends `Track.position` exactly as the server emitted it: providers number playlist
 * entries from 1 and delete `items[position - 1]`, so any client-side offset would be a bug.
 */
class PlaylistRemoveTracksRequestTest {
    @Test
    fun removeTracksSendsPositionsVerbatim() {
        val request = Request.Playlist.removeTracks(playlistId = "p1", positions = listOf(7), uris = null)

        assertEquals("music/playlists/remove_playlist_tracks", request.command)
        assertEquals(JsonPrimitive("p1"), request.args?.get("db_playlist_id"))
        assertEquals(JsonArray(listOf(JsonPrimitive(7))), request.args?.get("positions_to_remove"))
        assertNull(request.args?.get("uris"))
    }

    @Test
    fun removeTracksSendsTheUriAtEachPosition() {
        val request = Request.Playlist.removeTracks(
            playlistId = "p1",
            positions = listOf(7, 2),
            uris = listOf("spotify://track/a", "spotify://track/b"),
        )

        assertEquals(
            JsonArray(listOf(JsonPrimitive("spotify://track/a"), JsonPrimitive("spotify://track/b"))),
            request.args?.get("uris"),
        )
    }
}
