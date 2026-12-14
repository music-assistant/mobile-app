package io.music_assistant.client.ui.compose.home

import io.music_assistant.client.ui.compose.home.QueueRowLayout.Row
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QueueRowLayoutTest {
    @Test
    fun `the chapter rows follow the current item and the items after them keep their index`() {
        val layout = QueueRowLayout(itemCount = 5, currentIndex = 1, chapterCount = 2)

        assertEquals(7, layout.rowCount)
        assertEquals(
            listOf(Row.Item(0), Row.Item(1), Row.Chapter(0), Row.Chapter(1), Row.Item(2), Row.Item(3), Row.Item(4)),
            (0..<7).map(layout::rowAt),
        )
        assertEquals(1, layout.rowOf(1))
        assertEquals(4, layout.rowOf(2))
        assertEquals(3, layout.chapterRow(1))
    }

    @Test
    fun `without a current item there are no chapter rows`() {
        val layout = QueueRowLayout(itemCount = 3, currentIndex = null, chapterCount = 2)

        assertEquals(3, layout.rowCount)
        assertEquals(Row.Item(2), layout.rowAt(2))
        assertNull(layout.chapterRow(0))
    }

    @Test
    fun `the queue indices of a row range cover the current item for its chapter rows`() {
        val layout = QueueRowLayout(itemCount = 5, currentIndex = 1, chapterCount = 2)

        assertEquals(1..2, layout.queueIndices(2..4))
        assertEquals(0..1, layout.queueIndices(0..3))
    }

    @Test
    fun `the Autoplay label comes after the chapter rows and before its first item`() {
        val layout = QueueRowLayout(
            itemCount = 5,
            currentIndex = 1,
            chapterCount = 1,
            autoplayStart = 3,
            hasEndNote = true,
        )

        assertEquals(8, layout.rowCount)
        assertEquals(
            listOf(
                Row.Item(0),
                Row.Item(1),
                Row.Chapter(0),
                Row.Item(2),
                Row.AutoplayLabel,
                Row.Item(3),
                Row.Item(4),
                Row.EndNote,
            ),
            (0..<8).map(layout::rowAt),
        )
        assertEquals(3, layout.rowOf(2))
        assertEquals(5, layout.rowOf(3))
        assertEquals(3..4, layout.queueIndices(4..7))
    }

    @Test
    fun `an Autoplay start at or before the current item or past the end gives no label`() {
        assertEquals(3, QueueRowLayout(itemCount = 3, currentIndex = 1, chapterCount = 0, autoplayStart = 1).rowCount)
        assertEquals(3, QueueRowLayout(itemCount = 3, currentIndex = 1, chapterCount = 0, autoplayStart = 3).rowCount)
    }
}
