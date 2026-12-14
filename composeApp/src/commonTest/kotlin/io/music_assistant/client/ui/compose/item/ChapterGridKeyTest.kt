package io.music_assistant.client.ui.compose.item

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChapterGridKeyTest {
    @Test
    fun `duplicate chapter positions still produce distinct grid keys`() {
        // Server data can contain overlapping chapter positions, e.g. chapters
        // from two provider mappings. The grid key must stay unique regardless.
        val positions = listOf(0, 1, 2, 3, 1, 2, 3, 4)
        val keys = positions.indices.map { chapterGridKey(it) }
        assertEquals(positions.size, keys.toSet().size)
    }

    @Test
    fun `chapter grid key is based on the list index`() {
        assertEquals("detail:chapter:0", chapterGridKey(0))
        assertEquals("detail:chapter:4", chapterGridKey(4))
        assertTrue(chapterGridKey(1) != chapterGridKey(2))
    }
}
