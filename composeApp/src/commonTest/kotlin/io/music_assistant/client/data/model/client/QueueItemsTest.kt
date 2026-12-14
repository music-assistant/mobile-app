package io.music_assistant.client.data.model.client

import io.music_assistant.client.data.model.client.PlayerDataFixtures.toQueueTrack
import kotlin.test.Test
import kotlin.test.assertEquals

class QueueItemsTest {
    private fun queue(vararg indices: Int, itemCount: Int = 10): QueueItems =
        indices.fold(QueueItems(itemCount)) { acc, i ->
            acc.withPage(i, listOf(AppMediaItemFixtures.track(name = "t$i").toQueueTrack("id-$i")))
        }

    private fun ids(items: QueueItems) = (0..<items.itemCount).map { items[it]?.id }

    @Test
    fun `moving an item down shifts the loaded items between up`() {
        val moved = queue(0, 1, 2, 3, 5).moved(from = 1, to = 4)

        assertEquals(listOf("id-0", "id-2", "id-3", null, "id-1", "id-5", null, null, null, null), ids(moved))
    }

    @Test
    fun `moving an item up shifts the loaded items between down`() {
        val moved = queue(0, 1, 2, 3, 5).moved(from = 5, to = 2)

        assertEquals(listOf("id-0", "id-1", "id-5", "id-2", "id-3", null, null, null, null, null), ids(moved))
    }

    @Test
    fun `a page drops the old entry of an item that moved into it`() {
        val before = queue(0, 1, 2)
        val moved = checkNotNull(before[0])

        val after = before.withPage(2, listOf(moved))

        assertEquals(listOf(null, "id-1", "id-0", null, null, null, null, null, null, null), ids(after))
    }

    @Test
    fun `a move onto the same index changes nothing`() {
        val items = queue(0, 1)

        assertEquals(items, items.moved(1, 1))
    }

    @Test
    fun `loadedIn skips the indices that are not loaded`() {
        val items = queue(1, 3)

        assertEquals(listOf(1, 3), items.loadedIn(0..5).map { it.index })
    }

    @Test
    fun `a moved item loses its Autoplay mark like on the server`() {
        val marked = QueueItems.of(
            (0..2).map {
                AppMediaItemFixtures.track(
                name = "t$it",
            ).toQueueTrack("id-$it").copy(addedByAutoplay = it == 2)
            },
        )

        val moved = marked.moved(from = 2, to = 1)

        assertEquals(listOf(false, false, false), (0..2).map { moved[it]?.addedByAutoplay })
    }
}
