package io.music_assistant.client.ui.compose.home

/**
 * The rows of the queue list: one row for each queue item, loaded or not, the nested rows of
 * the current item (its chapters and bookmarks) right after its row, the label of the Autoplay section right before
 * its first item, and the end note after the last item. The list is sized by this layout, so
 * an item that is not loaded yet has a row (a placeholder) at its queue index.
 *
 * [currentIndex] is null when no item is current, and then there are no nested rows.
 * [autoplayStart] is the queue index of the first Autoplay item, or null without the section.
 */
internal class QueueRowLayout(
    val itemCount: Int,
    val currentIndex: Int?,
    nestedCount: Int,
    autoplayStart: Int? = null,
    hasEndNote: Boolean = false,
) {
    sealed interface Row {
        data class Item(val queueIndex: Int) : Row

        /** The nested row at [index] under the current item. */
        data class Nested(val index: Int) : Row
        data object AutoplayLabel : Row
        data object EndNote : Row
    }

    /** The row of the first nested row, or null without nested rows. */
    private val nestedStart: Int? =
        currentIndex?.takeIf { it in 0..<itemCount && nestedCount > 0 }?.plus(1)
    private val nestedCount: Int = if (nestedStart == null) 0 else nestedCount

    /** The queue index of the first Autoplay item, after the current item and its nested rows. */
    private val autoplayStart: Int? =
        autoplayStart?.takeIf { it in 0..<itemCount && (currentIndex == null || it > currentIndex) }

    /** The row of the Autoplay label, or null without the section. */
    private val labelRow: Int? = this.autoplayStart?.let(::rowWithoutLabel)

    private val endNoteRow: Int? =
        (itemCount + this.nestedCount + (if (labelRow == null) 0 else 1)).takeIf { hasEndNote }

    val rowCount: Int = itemCount + this.nestedCount + (if (labelRow == null) 0 else 1) + (if (endNoteRow == null) 0 else 1)

    fun rowAt(row: Int): Row = when {
        row == endNoteRow -> Row.EndNote
        labelRow == null || row < labelRow -> rowAtWithoutLabel(row)
        row == labelRow -> Row.AutoplayLabel
        else -> rowAtWithoutLabel(row - 1)
    }

    /** The row of the item at [queueIndex]. */
    fun rowOf(queueIndex: Int): Int {
        val row = rowWithoutLabel(queueIndex)
        return if (autoplayStart != null && queueIndex >= autoplayStart) row + 1 else row
    }

    /** The row of the nested row at [index], or null without nested rows. */
    fun nestedRow(index: Int): Int? = nestedStart?.plus(index)

    /**
     * The queue indices that the rows of [rows] show. A nested row shows the current item, the
     * Autoplay label the first Autoplay item, and the end note the last item.
     */
    fun queueIndices(rows: IntRange): IntRange = queueIndexOf(rows.first)..queueIndexOf(rows.last)

    private fun queueIndexOf(row: Int): Int = when (val r = rowAt(row)) {
        is Row.Item -> r.queueIndex
        // The current item sits right before its nested rows, and no nested row precedes it.
        is Row.Nested -> row - r.index - 1
        Row.AutoplayLabel -> autoplayStart ?: 0
        Row.EndNote -> itemCount - 1
    }

    private fun rowAtWithoutLabel(row: Int): Row {
        val start = nestedStart ?: return Row.Item(row)
        return when {
            row < start -> Row.Item(row)
            row < start + nestedCount -> Row.Nested(row - start)
            else -> Row.Item(row - nestedCount)
        }
    }

    private fun rowWithoutLabel(queueIndex: Int): Int {
        val start = nestedStart ?: return queueIndex
        return if (queueIndex < start) queueIndex else queueIndex + nestedCount
    }
}
