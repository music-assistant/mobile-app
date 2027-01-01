package io.music_assistant.client.data.model.client

import io.music_assistant.client.api.Request
import io.music_assistant.client.data.create
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.data.model.server.ProviderMapping
import io.music_assistant.client.data.model.server.ServerProviderInstance
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pins the provider choice of a new playlist to the web frontend and the server create rule. */
class PlaylistTargetTest {
    private val builtin = provider(
        "builtin",
        "builtin",
        "playlist_create",
        "playlist_create_audiobooks",
        "playlist_create_podcast_episodes",
        "playlist_create_radios",
        "playlist_create_mixed",
        "playlist_tracks_edit",
    )
    private val subsonic = provider("opensubsonic--1", "opensubsonic", "playlist_create", "playlist_tracks_edit")
    private val spotify = provider("spotify--1", "spotify", "playlist_create_tracks", "playlist_tracks_edit")
        .copy(isStreamingProvider = true)
    private val split =
        provider("split--1", "split", "playlist_create_tracks", "playlist_create_radios", "playlist_tracks_edit")

    @Test
    fun `only available providers with a create feature are targets with builtin first`() {
        val targets = PlaylistTarget.from(
            listOf(subsonic, provider("tidal--1", "tidal"), split, builtin, spotify.copy(available = false)),
        )
        assertEquals(listOf("builtin", "opensubsonic--1", "split--1"), targets.map { it.instanceId })
    }

    @Test
    fun `deprecated and current track features give one track type`() {
        val target = target(provider("x", "x", "playlist_create", "playlist_create_tracks"))
        assertEquals(listOf(MediaType.TRACK), target.mediaTypes)
    }

    @Test
    fun `a provider holds only items that it maps`() {
        val target = target(subsonic)
        assertFalse(target.accepts(listOf(testTrack())))
        assertTrue(target.accepts(listOf(testTrack().mappedOn("opensubsonic--1"))))
        assertTrue(target(builtin).accepts(listOf(testTrack())))
        assertTrue(target(spotify).accepts(listOf(testTrack())))
    }

    @Test
    fun `a provider holds only its types and mixes them only with the mixed feature`() {
        assertTrue(target(spotify).accepts(listOf(testAlbum())))
        assertFalse(target(spotify).accepts(listOf(testRadio())))
        assertFalse(target(split.copy(isStreamingProvider = true)).accepts(listOf(testTrack(), testRadio())))
        assertTrue(target(builtin).accepts(listOf(testTrack(), testPodcastEpisode())))
    }

    @Test
    fun `a provider without tracks edit takes no items`() {
        val readOnly = provider("ro", "builtin", "playlist_create_mixed", "playlist_create")
        assertFalse(target(readOnly).accepts(listOf(testTrack())))
    }

    @Test
    fun `media types follow the items or the choice`() {
        assertEquals(target(builtin).mediaTypes, target(builtin).mediaTypesFor(listOf(testTrack()), null))
        assertEquals(listOf(MediaType.TRACK), target(split).mediaTypesFor(listOf(testAlbum()), MediaType.RADIO))
        assertEquals(listOf(MediaType.RADIO), target(split).mediaTypesFor(emptyList(), MediaType.RADIO))
        assertEquals(listOf(MediaType.TRACK), target(split).mediaTypesFor(emptyList(), null))
        assertEquals(listOf(MediaType.TRACK, MediaType.RADIO), target(split).typeChoices)
        assertEquals(emptyList(), target(builtin).typeChoices)
        assertEquals(emptyList(), target(subsonic).typeChoices)
    }

    @Test
    fun `create request names the provider and the types`() {
        val playlist = NewPlaylist(" Mix ", target(split), listOf(MediaType.RADIO))
        val args = Request.Playlist.create(playlist).args
        assertEquals(JsonPrimitive("Mix"), args?.get("name"))
        assertEquals(JsonPrimitive("split--1"), args?.get("provider_instance_or_domain"))
        assertEquals(JsonArray(listOf(JsonPrimitive("radio"))), args?.get("media_types"))
    }

    @Test
    fun `create request without a target leaves the provider to the server`() {
        val args = Request.Playlist.create(NewPlaylist("Mix")).args
        assertNull(args?.get("provider_instance_or_domain"))
        assertNull(args?.get("media_types"))
    }

    private fun target(provider: ServerProviderInstance) = PlaylistTarget.from(listOf(provider)).single()

    private fun provider(instanceId: String, domain: String, vararg features: String) = ServerProviderInstance(
        instanceId = instanceId,
        name = instanceId,
        domain = domain,
        type = "music",
        supportedFeatures = features.toList(),
    )

    private fun Track.mappedOn(instanceId: String) =
        copy(providerMappings = listOf(ProviderMapping("1", "x", instanceId)))
}
