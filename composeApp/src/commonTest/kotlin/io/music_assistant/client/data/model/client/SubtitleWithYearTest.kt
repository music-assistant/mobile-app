package io.music_assistant.client.data.model.client

import io.music_assistant.client.data.model.client.PlayerDataFixtures.toQueue
import io.music_assistant.client.data.model.client.PlayerDataFixtures.toQueueTrack
import kotlin.test.Test
import kotlin.test.assertEquals

class SubtitleWithYearTest {
    private val artist = AppMediaItemFixtures.artist(name = "Artist")

    private fun playing(year: Int?): PlayerData {
        val album = AppMediaItemFixtures.album(name = "Album", artist = artist, year = year)
        val track = AppMediaItemFixtures.track(artists = listOf(artist), album = album)
        return PlayerDataFixtures.playerData(listOf(track.toQueueTrack()).toQueue())
    }

    private fun PlayerData.withMedia(change: (PlayerMedia) -> PlayerMedia) =
        copy(player = player.copy(currentMedia = player.currentMedia?.let(change)))

    @Test
    fun `the album year follows the album`() {
        assertEquals("Artist • Album • 2019", playing(2019).subtitleWithYear)
    }

    @Test
    fun `an unknown year leaves the subtitle as it is`() {
        assertEquals("Artist • Album", playing(null).subtitleWithYear)
    }

    @Test
    fun `the year of another queue item does not show`() {
        val data = playing(2019).withMedia { it.copy(queueItemId = "next") }
        assertEquals("Artist • Album", data.subtitleWithYear)
    }

    @Test
    fun `no year shows without an album name`() {
        val data = playing(2019).withMedia { it.copy(album = null) }
        assertEquals("Artist", data.subtitleWithYear)
    }

    @Test
    fun `media without artist and album has no subtitle`() {
        val data = playing(2019).withMedia { it.copy(artist = null, album = null) }
        assertEquals(null, data.subtitleWithYear)
    }
}
