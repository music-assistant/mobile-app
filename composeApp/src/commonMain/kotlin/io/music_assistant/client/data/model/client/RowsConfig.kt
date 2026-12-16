package io.music_assistant.client.data.model.client

/**
 * The user's layout of the rows of one page, a user preference that the web frontend shares
 * (its `helpers/rowsConfig.ts`), such as `discover.rows`. A Discover row id is the folder uri
 * of a server row, or a client row id such as `shortcuts` or the web's `players`. A client keeps
 * every id it does not know.
 *
 * A row is visible unless it is in [hidden]. A row that the page marks default-off is hidden
 * unless it is in [shown]. An id is in at most one of the two; [hidden] wins if both.
 */
data class RowsConfig(
    val hidden: List<String> = emptyList(),
    val shown: List<String> = emptyList(),
    val order: List<String> = emptyList(),
) {
    /** The layout resolved against the rows available now. */
    data class Resolved(val order: List<String>, val hidden: Set<String>)

    /**
     * [available] is the default order of the rows that can show now, and [defaultHidden] the
     * rows the page marks default-off. A saved row that is not available keeps its state but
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
    fun withHidden(id: String, hidden: Boolean): RowsConfig = if (hidden) {
        copy(hidden = (this.hidden + id).distinct(), shown = shown - id)
    } else {
        copy(hidden = this.hidden - id, shown = (shown + id).distinct())
    }

    /**
     * The layout with the rows of [ordered] moved within the slots they hold in the full saved
     * order, so every other row (unavailable, or not passed) keeps its slot. Null when [ordered]
     * holds a duplicate or an id that is not in [available] or the saved order.
     */
    fun withOrder(ordered: List<String>, available: List<String>): RowsConfig? {
        val full = mergeOrder(order, available, keepUnavailable = true)
        val moving = ordered.toSet()
        if (moving.size != ordered.size || !full.containsAll(moving)) return null
        val queue = ordered.iterator()
        return copy(order = full.map { id -> if (id in moving) queue.next() else id })
    }

    companion object {
        const val DISCOVER_KEY = "discover.rows"
        const val ARTIST_KEY = "artist.rows"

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

/** A row as [RowsConfig] knows it. */
interface IdProvider {
    val id: String

    /** False for a row that stays hidden until the user shows it. */
    val enabledByDefault: Boolean get() = true
}

/**
 * [rows], in their default order, arranged by [layout]: each with its visibility, the visible
 * rows first in the user's order, then the hidden rows in the same order. The visible block
 * stays contiguous at the top, so the reorder constraint (index < enabled count) holds.
 */
fun <T : IdProvider> arrangeRows(rows: List<T>, layout: RowsConfig): List<Pair<T, Boolean>> {
    val unique = rows.distinctBy { it.id }
    val resolved = layout.resolve(unique.map { it.id }, unique.defaultHiddenIds())
    val byId = unique.associateBy { it.id }
    val arranged = resolved.order.mapNotNull { id -> byId[id]?.let { it to (id !in resolved.hidden) } }
    return arranged.filter { it.second } + arranged.filterNot { it.second }
}

/**
 * The layout with the result of an edit of a page: [edited] holds the row ids in the edited
 * order with their visibility, and [rows] the rows in their default order. Only the rows whose
 * visibility changed get a hidden or shown entry, and only the visible rows move, so the rows
 * that this client does not show keep their slots. A row that left the page while the user
 * edited is skipped.
 */
fun RowsConfig.withRowsEdit(rows: List<IdProvider>, edited: List<Pair<String, Boolean>>): RowsConfig {
    val available = rows.map { it.id }.distinct()
    val current = resolve(available, rows.defaultHiddenIds())
    val known = edited.filter { (id, _) -> id in available }
    val toggled = known.fold(this) { layout, (id, visible) ->
        if (visible == (id !in current.hidden)) layout else layout.withHidden(id, hidden = !visible)
    }
    val shownOrder = known.filter { it.second }.map { it.first }
    val currentShownOrder = current.order.filter { it in shownOrder }
    return if (shownOrder == currentShownOrder) toggled else toggled.withOrder(shownOrder, available) ?: toggled
}

private fun List<IdProvider>.defaultHiddenIds(): Set<String> =
    filterNot { it.enabledByDefault }.mapTo(mutableSetOf()) { it.id }
