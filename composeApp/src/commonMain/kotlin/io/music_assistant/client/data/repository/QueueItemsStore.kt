package io.music_assistant.client.data.repository

import co.touchlab.kermit.Logger
import io.music_assistant.client.data.model.client.QueueItems
import io.music_assistant.client.data.model.client.QueueTrack
import io.music_assistant.client.data.model.client.QueueWindow
import io.music_assistant.client.utils.mapState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The items of every queue, loaded by page around the rows that a consumer shows, like the web
 * frontend. A consumer names the rows it shows with [setWindow], and the store loads the pages
 * that intersect any window and drops the pages that no window needs any more. So a queue of
 * thousands of items costs a few pages, and a queue that nobody shows costs nothing.
 *
 * [invalidate] marks every page of a queue as stale: the wanted pages load again, and the
 * loaded rows stay visible until the new page overwrites them. An answer of a stale load is
 * dropped. [fetchPage] gives the items from `offset`, or null when the request failed; a failed
 * page loads again on the next window change or invalidation.
 */
class QueueItemsStore(
    private val scope: CoroutineScope,
    private val fetchPage: suspend (queueId: String, offset: Int, limit: Int) -> List<QueueTrack>?,
) {
    private data class Entry(
        val items: QueueItems,
        val windows: Map<Any, IntRange> = emptyMap(),
        val loadedPages: Set<Int> = emptySet(),
        val pendingPages: Set<Int> = emptySet(),
        /** Bumped by [invalidate]; a load of an older generation is dropped. */
        val generation: Int = 0,
    ) {
        private val lastPage: Int get() = (items.itemCount - 1) / PAGE_SIZE

        /** The pages that intersect a window; none for an empty queue. */
        fun wantedPages(): Set<Int> = pages(margin = 0)

        /** The wanted pages and one page on each side of each window, so a small scroll back is free. */
        fun keptPages(): Set<Int> = pages(margin = 1)

        private fun pages(margin: Int): Set<Int> {
            if (items.itemCount <= 0) return emptySet()
            return windows.values.flatMapTo(mutableSetOf()) { range ->
                val first = (range.first / PAGE_SIZE - margin).coerceAtLeast(0)
                val last = (range.last / PAGE_SIZE + margin).coerceAtMost(lastPage)
                if (first <= last) first..last else emptyList()
            }
        }
    }

    private val log = Logger.withTag("QueueItemsStore")
    private val entries = MutableStateFlow<Map<String, Entry>>(emptyMap())

    /** The loaded items of each queue, by queue id. */
    val items: StateFlow<Map<String, QueueItems>> = entries.mapState { map -> map.mapValues { it.value.items } }

    /**
     * [owner] shows the rows of [window]; a null window means that it shows nothing. One owner
     * shows one queue at a time, so a window for another queue ends its earlier window.
     */
    fun setWindow(owner: Any, window: QueueWindow?) {
        val touched = mutableSetOf<String>()
        entries.update { map ->
            touched.clear()
            map.mapValues { (queueId, entry) ->
                if (queueId != window?.queueId && owner in entry.windows) {
                    touched += queueId
                    entry.copy(windows = entry.windows - owner)
                } else {
                    entry
                }
            }.let { withdrawn ->
                window?.let { w ->
                    touched += w.queueId
                    val entry = withdrawn[w.queueId] ?: Entry(QueueItems.none(0))
                    withdrawn + (w.queueId to entry.copy(windows = entry.windows + (owner to w.range)))
                } ?: withdrawn
            }
        }
        touched.forEach(::reconcile)
    }

    /**
     * The list of the queue changed, or its length is known for the first time: every wanted
     * page loads again. The rows from [itemCount] on are dropped at once; the other loaded rows
     * stay until their page comes back.
     */
    fun invalidate(queueId: String, itemCount: Int) {
        entries.update { map ->
            val entry = map[queueId] ?: Entry(QueueItems.none(itemCount))
            map + (
                queueId to entry.copy(
                    items = entry.items.copy(itemCount = itemCount).filterIndices { it < itemCount },
                    loadedPages = emptySet(),
                    pendingPages = emptySet(),
                    generation = entry.generation + 1,
                )
                )
        }
        reconcile(queueId)
    }

    /**
     * The length of the queue from a queue event that did not change the list. A length that
     * differs from the known one means that a list change was missed, so the pages load again.
     */
    fun setItemCount(queueId: String, itemCount: Int) {
        val known = entries.value[queueId]?.items?.itemCount ?: return
        if (known != itemCount) invalidate(queueId, itemCount)
    }

    /** Replaces the loaded items of every queue, for a track that changed on the server. */
    fun updateTracks(transform: (QueueTrack) -> QueueTrack) {
        entries.update { map -> map.mapValues { it.value.copy(items = it.value.items.mapTracks(transform)) } }
    }

    /**
     * Forgets the items of every queue, but not who shows them: another server gets its own items.
     * The generation goes on, so an answer from before the clear is dropped.
     */
    fun clear() {
        entries.update { map ->
            map.filterValues { it.windows.isNotEmpty() }
                .mapValues { (_, entry) ->
                    Entry(QueueItems.none(0), windows = entry.windows, generation = entry.generation + 1)
                }
        }
    }

    /** Drops the pages that no window keeps, and starts the loads of the wanted pages that are missing. */
    private fun reconcile(queueId: String) {
        var loads = emptyList<Int>()
        var generation = 0
        entries.update { map ->
            val entry = map[queueId] ?: return@update map
            val kept = entry.keptPages()
            val missing = entry.wantedPages() - entry.loadedPages - entry.pendingPages
            loads = missing.toList()
            generation = entry.generation
            // By content, not by [Entry.loadedPages]: the rows of an invalidated page are no loaded page.
            val evict = entry.items.indices.any { it / PAGE_SIZE !in kept }
            map + (
                queueId to entry.copy(
                    items = if (evict) entry.items.filterIndices { it / PAGE_SIZE in kept } else entry.items,
                    loadedPages = entry.loadedPages intersect kept,
                    pendingPages = entry.pendingPages + missing,
                )
                )
        }
        loads.forEach { page -> scope.launch { load(queueId, page, generation) } }
    }

    private suspend fun load(queueId: String, page: Int, generation: Int) {
        val offset = page * PAGE_SIZE
        // A throw settles the page like a failed answer, or it would stay pending for good.
        val result = runCatching { fetchPage(queueId, offset, PAGE_SIZE) }
            .onFailure { if (it is CancellationException) throw it else log.w(it) { "$queueId: page $page failed" } }
            .getOrNull()
        entries.update { map ->
            val entry = map[queueId]?.takeIf { it.generation == generation } ?: return@update map
            val settled = entry.copy(pendingPages = entry.pendingPages - page)
            map + (
                queueId to when {
                    result == null || page !in entry.keptPages() -> settled
                    else -> settled.copy(items = settled.items.withPage(offset, result), loadedPages = settled.loadedPages + page)
                }
                )
        }
    }

    companion object {
        /** The page size of the web frontend. A page is one `player_queues/items` request. */
        const val PAGE_SIZE = 50
    }
}
