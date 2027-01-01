package io.music_assistant.client.data.model.client

/**
 * The loaded items of a queue, addressed by absolute queue index. A queue can hold thousands
 * of items, so only the pages that a consumer shows are loaded; every other index is null.
 * [itemCount] is the length of the queue on the server.
 */
data class QueueItems(
    val itemCount: Int,
    private val loaded: Map<Int, QueueTrack> = emptyMap(),
) {
    val isEmpty: Boolean get() = itemCount == 0

    /** The number of loaded items. */
    val loadedCount: Int get() = loaded.size

    operator fun get(index: Int): QueueTrack? = loaded[index]

    /** The indices that are loaded. */
    val indices: Set<Int> get() = loaded.keys

    /** The loaded items of [range], in queue order; an index that is not loaded gives no entry. */
    fun loadedIn(range: IntRange): List<IndexedValue<QueueTrack>> =
        range.mapNotNull { index -> loaded[index]?.let { IndexedValue(index, it) } }

    fun mapTracks(transform: (QueueTrack) -> QueueTrack): QueueItems =
        copy(loaded = loaded.mapValues { transform(it.value) })

    /** Keeps only the entries whose index passes [keep]. */
    fun filterIndices(keep: (Int) -> Boolean): QueueItems = copy(loaded = loaded.filterKeys(keep))

    /**
     * The entries from [offset] overwritten by [items]. An item of the page that was loaded at
     * another index moved there, so its old entry goes: a queue never holds an item twice.
     */
    fun withPage(offset: Int, items: List<QueueTrack>): QueueItems {
        val ids = items.mapTo(HashSet()) { it.id }
        return copy(loaded = loaded.filterValues { it.id !in ids } + items.mapIndexed { i, item -> offset + i to item })
    }

    /**
     * The item at [from] moved to [to], like the server does it: the loaded items between them
     * shift one slot towards [from]. An index that is not loaded stays not loaded after the shift.
     * The moved item becomes the user's: like the server, the move drops its Autoplay mark.
     */
    fun moved(from: Int, to: Int): QueueItems {
        if (from == to) return this
        val step = if (to > from) -1 else 1
        val between = if (to > from) (from + 1)..to else to..<from
        return copy(
            loaded = buildMap {
                loaded.forEach { (index, item) ->
                    when (index) {
                        from -> put(to, item.copy(addedByAutoplay = false))
                        in between -> put(index + step, item)
                        else -> put(index, item)
                    }
                }
            },
        )
    }

    companion object {
        /** A queue of [itemCount] items, none loaded. */
        fun none(itemCount: Int?): QueueItems = QueueItems(itemCount ?: 0)

        /** A fully loaded queue, for a test or a fixture. */
        fun of(items: List<QueueTrack>): QueueItems =
            QueueItems(items.size, items.withIndex().associate { it.index to it.value })
    }
}

/** The rows of a queue that a consumer shows, by absolute queue index. */
data class QueueWindow(val queueId: String, val range: IntRange) {
    companion object {
        private const val SYSTEM_ROWS_BEFORE = 20
        private const val SYSTEM_ROWS_AFTER = 100

        /**
         * The rows that the system media surfaces (the media session, Android Auto, CarPlay)
         * keep loaded: a few played items and the items that come next.
         */
        fun system(queue: QueueInfo): QueueWindow {
            val current = queue.currentIndex ?: 0
            return QueueWindow(queue.id, (current - SYSTEM_ROWS_BEFORE)..(current + SYSTEM_ROWS_AFTER))
        }
    }
}
