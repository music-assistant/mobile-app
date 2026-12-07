package io.music_assistant.client.data.model.client

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ItemKindTest {
    @Test
    fun `toItemKind maps each playable and browsable media type`() {
        assertEquals(ItemKind.TRACK, MediaType.TRACK.toItemKind())
        assertEquals(ItemKind.RADIO, MediaType.RADIO.toItemKind())
        assertEquals(ItemKind.PODCAST_EPISODE, MediaType.PODCAST_EPISODE.toItemKind())
        assertEquals(ItemKind.ALBUM, MediaType.ALBUM.toItemKind())
        assertEquals(ItemKind.ARTIST, MediaType.ARTIST.toItemKind())
        assertEquals(ItemKind.PLAYLIST, MediaType.PLAYLIST.toItemKind())
        assertEquals(ItemKind.PODCAST, MediaType.PODCAST.toItemKind())
        assertEquals(ItemKind.AUDIOBOOK, MediaType.AUDIOBOOK.toItemKind())
    }

    @Test
    fun `genre has no kind`() {
        assertNull(MediaType.GENRE.toItemKind())
    }
}
