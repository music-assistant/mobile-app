package io.music_assistant.client.ui.compose.home

/**
 * The rows of the queue list: one row for each queue item, loaded or not, the chapter rows of
 * the current audiobook right after its row, the label of the Autoplay section right before
 * its first item, and the end note after the last item. The list is sized by this layout, so
 * an item that is not loaded yet has a row (a placeholder) at its queue index.
 *
 * [currentIndex] is null when no item is current, and then there are no chapter rows.
 * [autoplayStart] is the queue index of the first Autoplay item, or null without the section.
 */
internal class QueueRowLayout(
    val itemCount: Int,
    val currentIndex: Int?,
    chapterCount: Int,
    autoplayStart: Int? = null,
    hasEndNote: Boolean = false,
) {
    sealed interface Row {
        data class Item(val queueIndex: Int) : Row
        data class Chapter(val chapterIndex: Int) : Row
        data object AutoplayLabel : Row
        data object EndNote : Row
    }

    /** The row of the first chapter, or null without chapter rows. */
    private val chaptersStart: Int? =
        currentIndex?.takeIf { it in 0..<itemCount && chapterCount > 0 }?.plus(1)
    private val chapterCount: Int = if (chaptersStart == null) 0 else chapterCount

    /** The queue index of the first Autoplay item, after the current item and its chapters. */
    private val autoplayStart: Int? =
        autoplayStart?.takeIf { it in 0..<itemCount && (currentIndex == null || it > currentIndex) }

    /** The row of the Autoplay label, or null without the section. */
    private val labelRow: Int? = this.autoplayStart?.let(::rowWithoutLabel)

    private val endNoteRow: Int? =
        (itemCount + this.chapterCount + (if (labelRow == null) 0 else 1)).takeIf { hasEndNote }

    val rowCount: Int = itemCount + this.chapterCount + (if (labelRow == null) 0 else 1) + (if (endNoteRow == null) 0 else 1)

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

    /** The row of the chapter at [chapterIndex], or null without chapter rows. */
    fun chapterRow(chapterIndex: Int): Int? = chaptersStart?.plus(chapterIndex)

    /**
     * The queue indices that the rows of [rows] show. A chapter row shows the current item, the
     * Autoplay label the first Autoplay item, and the end note the last item.
     */
    fun queueIndices(rows: IntRange): IntRange = queueIndexOf(rows.first)..queueIndexOf(rows.last)

    private fun queueIndexOf(row: Int): Int = when (val r = rowAt(row)) {
        is Row.Item -> r.queueIndex
        // The current item sits right before its chapter rows, and no chapter row precedes it.
        is Row.Chapter -> row - r.chapterIndex - 1
        Row.AutoplayLabel -> autoplayStart ?: 0
        Row.EndNote -> itemCount - 1
    }

    private fun rowAtWithoutLabel(row: Int): Row {
        val start = chaptersStart ?: return Row.Item(row)
        return when {
            row < start -> Row.Item(row)
            row < start + chapterCount -> Row.Chapter(row - start)
            else -> Row.Item(row - chapterCount)
        }
    }

    private fun rowWithoutLabel(queueIndex: Int): Int {
        val start = chaptersStart ?: return queueIndex
        return if (queueIndex < start) queueIndex else queueIndex + chapterCount
    }
}
