package io.music_assistant.client.data.model.client

/**
 * The user's Discover layout, the `discover.rows` user preference that the web frontend shares
 * (its `helpers/rowsConfig.ts`). A row id is the folder uri of a server row, or a client row id
 * such as `shortcuts` or the web's `players`. A client keeps every id it does not know.
 *
 * A row is visible unless it is in [hidden]. A row that the server marks default-off is hidden
 * unless it is in [shown]. An id is in at most one of the two; [hidden] wins if both.
 */
data class DiscoverRows(
    val hidden: List<String> = emptyList(),
    val shown: List<String> = emptyList(),
    val order: List<String> = emptyList(),
) {
    /** The layout resolved against the rows available now. */
    data class Resolved(val order: List<String>, val hidden: Set<String>)

    /**
     * [available] is the default order of the rows that can show now, and [defaultHidden] the
     * rows the server marks default-off. A saved row that is not available keeps its state but
     * is left out.
     */
    fun resolve(available: List<String>, defaultHidden: Set<String> = emptySet()): Resolved {
        val userHidden = hidden.toSet()
        val userShown = shown.toSet()
        return Resolved(
            order = mergeOrder(order, available, keepUnavailable = false),
            hidden = available.filterTo(mutableSetOf()) { id ->
                id in userHidden || (id in defaultHidden && id !in userShown)
            },
        )
    }

    /** The layout with [id] hidden or shown. */
    fun withHidden(id: String, hidden: Boolean): DiscoverRows = if (hidden) {
        copy(hidden = (this.hidden + id).distinct(), shown = shown - id)
    } else {
        copy(hidden = this.hidden - id, shown = (shown + id).distinct())
    }

    /**
     * The layout with the rows of [ordered] moved within the slots they hold in the full saved
     * order, so every other row (unavailable, or not passed) keeps its slot. Null when [ordered]
     * holds a duplicate or an id that is not in [available] or the saved order.
     */
    fun withOrder(ordered: List<String>, available: List<String>): DiscoverRows? {
        val full = mergeOrder(order, available, keepUnavailable = true)
        val moving = ordered.toSet()
        if (moving.size != ordered.size || !full.containsAll(moving)) return null
        val queue = ordered.iterator()
        return copy(order = full.map { id -> if (id in moving) queue.next() else id })
    }

    companion object {
        const val PREFERENCE_KEY = "discover.rows"

        /**
         * [userOrder] without duplicates, and without unavailable ids unless [keepUnavailable],
         * with each available id it lacks put right after its nearest earlier default sibling.
         */
        fun mergeOrder(userOrder: List<String>, available: List<String>, keepUnavailable: Boolean): List<String> {
            val availableSet = available.toSet()
            val order = userOrder.distinct()
                .filterTo(mutableListOf()) { keepUnavailable || it in availableSet }
            available.forEachIndexed { index, id ->
                if (id in order) return@forEachIndexed
                val insertAt = (index - 1 downTo 0)
                    .firstNotNullOfOrNull { order.indexOf(available[it]).takeIf { pos -> pos >= 0 } }
                    ?.plus(1) ?: 0
                order.add(insertAt, id)
            }
            return order
        }
    }
}
