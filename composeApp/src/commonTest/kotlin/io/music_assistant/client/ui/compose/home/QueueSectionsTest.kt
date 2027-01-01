package io.music_assistant.client.ui.compose.home

import io.music_assistant.client.data.model.client.AppMediaItemFixtures
import io.music_assistant.client.data.model.client.AutoplayState
import io.music_assistant.client.data.model.client.PlayerDataFixtures.toQueueTrack
import io.music_assistant.client.data.model.client.QueueItems
import io.music_assistant.client.data.model.client.items.AppMediaItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QueueSectionsTest {
    /** A queue of [itemCount] items where [loaded] maps an index to (added by Autoplay, origin). */
    private fun queue(itemCount: Int, loaded: Map<Int, Pair<Boolean, AppMediaItem?>>): QueueItems =
        loaded.entries.fold(QueueItems(itemCount)) { acc, (index, value) ->
            val track = AppMediaItemFixtures.track(name = "t$index").toQueueTrack("id-$index")
            acc.withPage(index, listOf(track.copy(addedByAutoplay = value.first, origin = value.second)))
        }

    private fun marks(itemCount: Int, vararg autoplay: Int, loaded: IntRange = 0..<itemCount) =
        queue(itemCount, loaded.associateWith { (it in autoplay) to null })

    @Test
    fun `the section starts at the first Autoplay item behind the items of the user`() {
        assertEquals(3, marks(6, 3, 4, 5).autoplaySectionStart(sectionIndex = 1))
    }

    @Test
    fun `the section starts right after the current item when Autoplay follows it`() {
        assertEquals(2, marks(5, 2, 3, 4).autoplaySectionStart(sectionIndex = 1))
    }

    @Test
    fun `played Autoplay items do not open the section`() {
        assertEquals(4, marks(6, 0, 1, 4, 5).autoplaySectionStart(sectionIndex = 2))
    }

    @Test
    fun `a section whose start is not loaded does not open in the middle of the run`() {
        assertEquals(10, marks(10, 6, 7, 8, 9, loaded = 7..9).autoplaySectionStart(sectionIndex = 0))
    }

    @Test
    fun `a queue without Autoplay items has no section`() {
        assertEquals(4, marks(4).autoplaySectionStart(sectionIndex = 0))
    }

    @Test
    fun `an ended queue has no section`() {
        assertEquals(3, marks(3, 1, 2).autoplaySectionStart(sectionIndex = 3))
    }

    @Test
    fun `the containers are distinct and in queue order and skip the Autoplay section`() {
        val album = AppMediaItemFixtures.album(itemId = "a", name = "Album")
        val playlist = AppMediaItemFixtures.playlist(itemId = "p", name = "Playlist")
        val other = AppMediaItemFixtures.playlist(itemId = "o", name = "Other")
        val items = queue(
            5,
            mapOf(
                0 to (false to album),
                1 to (false to album),
                2 to (false to playlist),
                3 to (true to other),
                4 to (true to other),
            ),
        )

        val containers = items.playingFrom(current = album, sectionIndex = 0, autoplayStart = 3)

        assertEquals(listOf("Album", "Playlist"), containers.map { it.name })
    }

    @Test
    fun `an endless mix always says that it keeps adding`() {
        assertEquals(
            QueueEndNote.ENDLESS_MIX,
            queueEndNote(AutoplayState.ENDLESS_MIX, playsLiveStream = true, hasAutoplayItems = false),
        )
    }

    @Test
    fun `a live stream and a server without Autoplay get no end note`() {
        assertNull(queueEndNote(AutoplayState.OFF, playsLiveStream = true, hasAutoplayItems = false))
        assertNull(queueEndNote(null, playsLiveStream = false, hasAutoplayItems = false))
    }

    @Test
    fun `Autoplay on says it only while no Autoplay item is queued`() {
        assertEquals(
            QueueEndNote.AUTOPLAY_ON,
            queueEndNote(AutoplayState.ON, playsLiveStream = false, hasAutoplayItems = false),
        )
        assertNull(queueEndNote(AutoplayState.ON, playsLiveStream = false, hasAutoplayItems = true))
    }

    @Test
    fun `Autoplay off and the repeat lock always say why the queue stops`() {
        assertEquals(
            QueueEndNote.AUTOPLAY_OFF,
            queueEndNote(AutoplayState.OFF, playsLiveStream = false, hasAutoplayItems = true),
        )
        assertEquals(
            QueueEndNote.AUTOPLAY_REPEAT_LOCKED,
            queueEndNote(AutoplayState.REPEAT_LOCKED, playsLiveStream = false, hasAutoplayItems = false),
        )
    }
}
