package io.music_assistant.client.data.repository

import io.music_assistant.client.data.model.client.AppMediaItemFixtures
import io.music_assistant.client.data.model.client.PlayerDataFixtures.toQueueTrack
import io.music_assistant.client.data.model.client.QueueTrack
import io.music_assistant.client.data.model.client.QueueWindow
import io.music_assistant.client.data.repository.QueueItemsStore.Companion.PAGE_SIZE
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QueueItemsStoreTest {
    /** A server queue of [size] items; each page request waits until the test answers it, in order. */
    private class FakeQueue(size: Int) {
        var items: List<QueueTrack> =
            List(size) { AppMediaItemFixtures.track(name = "Track $it").toQueueTrack("item-$it") }
        val requests = mutableListOf<Pair<Int, Int>>()
        private val waiting = mutableMapOf<Int, ArrayDeque<CompletableDeferred<Boolean>>>()

        suspend fun fetch(offset: Int, limit: Int): List<QueueTrack>? {
            requests += offset to limit
            val gate = CompletableDeferred<Boolean>()
            waiting.getOrPut(offset) { ArrayDeque() }.addLast(gate)
            return items.drop(offset).take(limit).takeIf { gate.await() }
        }

        /** Answers the oldest open request of [offset]. */
        fun answer(offset: Int, ok: Boolean = true) {
            waiting.getValue(offset).removeFirst().complete(ok)
        }
    }

    private fun page(n: Int) = n * PAGE_SIZE

    @Test
    fun `loads only the pages that a window intersects`() = runTest {
        val queue = FakeQueue(size = 1000)
        val store = QueueItemsStore(backgroundScope) { _, offset, limit -> queue.fetch(offset, limit) }
        store.invalidate("q", 1000)

        store.setWindow("list", QueueWindow("q", 120..170))
        runCurrent()
        assertEquals(listOf(page(2) to PAGE_SIZE, page(3) to PAGE_SIZE), queue.requests)

        queue.answer(page(2))
        queue.answer(page(3))
        runCurrent()
        val items = store.items.value.getValue("q")
        assertEquals(1000, items.itemCount)
        assertEquals("item-120", items[120]?.id)
        assertEquals("item-199", items[199]?.id)
        assertNull(items[99])
        assertEquals(2 * PAGE_SIZE, items.loadedCount)
    }

    @Test
    fun `a page in flight is not requested twice and the windows of two owners join`() = runTest {
        val queue = FakeQueue(size = 300)
        val store = QueueItemsStore(backgroundScope) { _, offset, limit -> queue.fetch(offset, limit) }
        store.invalidate("q", 300)

        store.setWindow("list", QueueWindow("q", 0..60))
        store.setWindow("session", QueueWindow("q", 40..110))
        runCurrent()

        assertEquals(listOf(page(0), page(1), page(2)), queue.requests.map { it.first })
    }

    @Test
    fun `an answer of an older generation is dropped and the wanted pages load again`() = runTest {
        val queue = FakeQueue(size = 100)
        val store = QueueItemsStore(backgroundScope) { _, offset, limit -> queue.fetch(offset, limit) }
        store.invalidate("q", 100)
        store.setWindow("list", QueueWindow("q", 0..10))
        runCurrent()
        val stale = queue.items

        queue.items = queue.items.reversed()
        store.invalidate("q", 100)
        runCurrent()
        queue.answer(page(0)) // the stale load, first in line
        runCurrent()
        assertNull(store.items.value.getValue("q")[0])

        queue.answer(page(0))
        runCurrent()
        assertEquals(stale.last().id, store.items.value.getValue("q")[0]?.id)
        assertEquals(2, queue.requests.size)
    }

    @Test
    fun `invalidation keeps the loaded rows but drops the rows past the new length`() = runTest {
        val queue = FakeQueue(size = 100)
        val store = QueueItemsStore(backgroundScope) { _, offset, limit -> queue.fetch(offset, limit) }
        store.invalidate("q", 100)
        store.setWindow("list", QueueWindow("q", 0..99))
        runCurrent()
        queue.answer(page(0))
        queue.answer(page(1))
        runCurrent()

        queue.items = queue.items.take(60)
        store.invalidate("q", 60)

        val items = store.items.value.getValue("q")
        assertEquals(60, items.itemCount)
        assertEquals("item-59", items[59]?.id)
        assertNull(items[60])
    }

    @Test
    fun `the rows of an invalidated page are dropped once no window keeps them`() = runTest {
        val queue = FakeQueue(size = 1000)
        val store = QueueItemsStore(backgroundScope) { _, offset, limit -> queue.fetch(offset, limit) }
        store.invalidate("q", 1000)
        store.setWindow("list", QueueWindow("q", 0..10))
        runCurrent()
        queue.answer(page(0))
        runCurrent()

        store.invalidate("q", 1000)
        store.setWindow("list", QueueWindow("q", 500..510))

        assertNull(store.items.value.getValue("q")[0])
    }

    @Test
    fun `a page that throws is asked again on the next window change`() = runTest {
        var calls = 0
        val store = QueueItemsStore(backgroundScope) { _, _, _ ->
            calls++
            error("decode")
        }
        store.invalidate("q", 100)
        store.setWindow("list", QueueWindow("q", 0..10))
        runCurrent()

        store.setWindow("list", QueueWindow("q", 5..15))
        runCurrent()

        assertEquals(2, calls)
    }

    @Test
    fun `a length from a queue event that differs from the known one loads the pages again`() = runTest {
        val queue = FakeQueue(size = 100)
        val store = QueueItemsStore(backgroundScope) { _, offset, limit -> queue.fetch(offset, limit) }
        store.setItemCount("unknown", 100)
        store.invalidate("q", 100)
        store.setWindow("list", QueueWindow("q", 0..10))
        runCurrent()
        queue.answer(page(0))
        runCurrent()

        store.setItemCount("q", 100)
        store.setItemCount("q", 120)
        runCurrent()

        assertEquals(2, queue.requests.size)
        assertEquals(120, store.items.value.getValue("q").itemCount)
        assertNull(store.items.value["unknown"])
    }

    @Test
    fun `pages that no window keeps are dropped and a queue without a window costs nothing`() = runTest {
        val queue = FakeQueue(size = 1000)
        val store = QueueItemsStore(backgroundScope) { _, offset, limit -> queue.fetch(offset, limit) }
        store.invalidate("q", 1000)
        store.setWindow("list", QueueWindow("q", 0..10))
        runCurrent()
        queue.answer(page(0))
        runCurrent()

        store.setWindow("list", QueueWindow("q", 500..510))
        runCurrent()
        queue.answer(page(10))
        runCurrent()
        val moved = store.items.value.getValue("q")
        assertNull(moved[0])
        assertEquals("item-500", moved[500]?.id)

        store.setWindow("list", null)
        assertEquals(0, store.items.value.getValue("q").loadedCount)
    }

    @Test
    fun `a window keeps the page next to it so a small scroll back is free`() = runTest {
        val queue = FakeQueue(size = 1000)
        val store = QueueItemsStore(backgroundScope) { _, offset, limit -> queue.fetch(offset, limit) }
        store.invalidate("q", 1000)
        store.setWindow("list", QueueWindow("q", 100..110))
        runCurrent()
        queue.answer(page(2))
        runCurrent()

        store.setWindow("list", QueueWindow("q", 150..160))
        runCurrent()
        queue.answer(page(3))
        runCurrent()

        assertEquals("item-100", store.items.value.getValue("q")[100]?.id)
        store.setWindow("list", QueueWindow("q", 100..110))
        runCurrent()
        assertEquals(2, queue.requests.size)
    }

    @Test
    fun `a failed page loads again on the next window change`() = runTest {
        val queue = FakeQueue(size = 100)
        val store = QueueItemsStore(backgroundScope) { _, offset, limit -> queue.fetch(offset, limit) }
        store.invalidate("q", 100)
        store.setWindow("list", QueueWindow("q", 0..10))
        runCurrent()
        queue.answer(page(0), ok = false)
        runCurrent()
        assertNull(store.items.value.getValue("q")[0])

        store.setWindow("list", QueueWindow("q", 5..15))
        runCurrent()
        assertEquals(2, queue.requests.size)
    }

    @Test
    fun `an owner shows one queue at a time`() = runTest {
        val queue = FakeQueue(size = 100)
        val store = QueueItemsStore(backgroundScope) { _, offset, limit -> queue.fetch(offset, limit) }
        store.invalidate("a", 100)
        store.invalidate("b", 100)
        store.setWindow("session", QueueWindow("a", 0..10))
        runCurrent()
        queue.answer(page(0))
        runCurrent()

        store.setWindow("session", QueueWindow("b", 0..10))

        assertEquals(0, store.items.value.getValue("a").loadedCount)
    }

    @Test
    fun `clear forgets the items of every queue but keeps the windows and drops an answer from before`() = runTest {
        val queue = FakeQueue(size = 100)
        val store = QueueItemsStore(backgroundScope) { _, offset, limit -> queue.fetch(offset, limit) }
        store.invalidate("q", 100)
        store.setWindow("list", QueueWindow("q", 0..10))
        runCurrent()

        store.clear()
        assertEquals(0, store.items.value.getValue("q").itemCount)

        store.invalidate("q", 100)
        runCurrent()
        assertEquals(2, queue.requests.size)
        queue.answer(page(0)) // the request from before the clear
        runCurrent()
        assertNull(store.items.value.getValue("q")[0])
    }

    @Test
    fun `a track update replaces the loaded rows`() = runTest {
        val queue = FakeQueue(size = 10)
        val store = QueueItemsStore(backgroundScope) { _, offset, limit -> queue.fetch(offset, limit) }
        store.invalidate("q", 10)
        store.setWindow("list", QueueWindow("q", 0..9))
        runCurrent()
        queue.answer(page(0))
        runCurrent()

        store.updateTracks { if (it.id == "item-3") it.copy(isPlayable = false) else it }

        assertEquals(false, store.items.value.getValue("q")[3]?.isPlayable)
        assertEquals(true, store.items.value.getValue("q")[4]?.isPlayable)
    }
}
