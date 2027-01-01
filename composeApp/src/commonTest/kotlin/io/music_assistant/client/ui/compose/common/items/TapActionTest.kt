package io.music_assistant.client.ui.compose.common.items

import io.music_assistant.client.data.ClickAction
import io.music_assistant.client.data.ClickActionPreference
import io.music_assistant.client.data.PlayActions
import io.music_assistant.client.data.TapSettings
import io.music_assistant.client.data.model.client.ClickContext
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.testAlbum
import io.music_assistant.client.data.model.client.testArtist
import io.music_assistant.client.data.model.client.testAudiobook
import io.music_assistant.client.data.model.client.testGenre
import io.music_assistant.client.data.model.client.testPlaylist
import io.music_assistant.client.data.model.client.testPodcast
import io.music_assistant.client.data.model.client.testPodcastEpisode
import io.music_assistant.client.data.model.client.testRadio
import io.music_assistant.client.data.model.client.testTrack
import io.music_assistant.client.data.model.server.GrantedScopes
import io.music_assistant.client.data.model.server.Scope
import io.music_assistant.client.data.play.PlayMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TapActionTest {
    private val play = TapAction.Play(PlayMode(option = null))
    private val playFromHere = TapAction.Play(PlayMode(option = null, fromHereInParent = true))

    private val playables = listOf<AppMediaItem>(testTrack(), testRadio(), testPodcastEpisode())
    private val browsables = listOf<AppMediaItem>(testAlbum(), testArtist(), testPlaylist(), testGenre())

    @Test
    fun `by default a tap plays a playable item and opens a browsable one`() {
        playables.forEach { assertEquals(play, TapSettings.DEFAULT.tapActionFor(it, null), "${it.mediaType}") }
        browsables.forEach {
            assertEquals(TapAction.Open, TapSettings.DEFAULT.tapActionFor(it, null), "${it.mediaType}")
        }
    }

    @Test
    fun `the settings can swap play and open for every type with a setting`() {
        val swapped = TapSettings.DEFAULT.copy(
            playOnTap = setOf(MediaType.ALBUM, MediaType.ARTIST, MediaType.PLAYLIST, MediaType.GENRE),
        )
        playables.forEach { assertEquals(TapAction.Open, swapped.tapActionFor(it, null), "${it.mediaType}") }
        browsables.forEach { assertEquals(play, swapped.tapActionFor(it, null), "${it.mediaType}") }
    }

    @Test
    fun `a user who may not control queues opens what a tap would play`() {
        val guest = TapSettings.of(
            ClickActionPreference.entries.associateWith { ClickAction.PLAY },
            GrantedScopes(setOf(Scope.LIBRARY_READ)),
            PlayActions(),
        )
        (playables + browsables).forEach {
            assertEquals(TapAction.Open, guest.tapActionFor(it, null), "${it.mediaType}")
        }
    }

    @Test
    fun `a type without a setting keeps the tap of its list`() {
        assertNull(TapSettings.DEFAULT.tapActionFor(testPodcast(), null))
        assertNull(TapSettings.DEFAULT.tapActionFor(testAudiobook(), null))
    }

    @Test
    fun `an item that cannot play opens`() {
        assertEquals(TapAction.Open, TapSettings.DEFAULT.tapActionFor(testTrack(isPlayable = false), null))
    }

    @Test
    fun `a track on an album or a playlist page plays from here by default`() {
        assertEquals(playFromHere, TapSettings.DEFAULT.tapActionFor(testTrack(), ClickContext.ALBUM))
        assertEquals(playFromHere, TapSettings.DEFAULT.tapActionFor(testTrack(), ClickContext.PLAYLIST))
    }

    @Test
    fun `play track plays the track alone on its own page only`() {
        val albumTrackAlone = TapSettings.DEFAULT.copy(playActions = PlayActions(albumTrackPlaysFromHere = false))
        assertEquals(play, albumTrackAlone.tapActionFor(testTrack(), ClickContext.ALBUM))
        assertEquals(playFromHere, albumTrackAlone.tapActionFor(testTrack(), ClickContext.PLAYLIST))

        val playlistTrackAlone = TapSettings.DEFAULT.copy(playActions = PlayActions(playlistTrackPlaysFromHere = false))
        assertEquals(playFromHere, playlistTrackAlone.tapActionFor(testTrack(), ClickContext.ALBUM))
        assertEquals(play, playlistTrackAlone.tapActionFor(testTrack(), ClickContext.PLAYLIST))
    }

    @Test
    fun `an episode and a track elsewhere play alone`() {
        assertEquals(play, TapSettings.DEFAULT.tapActionFor(testPodcastEpisode(), ClickContext.PODCAST))
        assertEquals(play, TapSettings.DEFAULT.tapActionFor(testTrack(), ClickContext.PODCAST))
        assertEquals(play, TapSettings.DEFAULT.tapActionFor(testTrack(), null))
    }
}
