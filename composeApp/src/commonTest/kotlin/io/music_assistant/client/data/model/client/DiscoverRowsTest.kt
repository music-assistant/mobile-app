package io.music_assistant.client.data.model.client

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// The expected values follow the web frontend's helpers/rowsConfig.ts step by step.
class DiscoverRowsTest {
    @Test
    fun `an empty layout shows every row in default order`() {
        assertEquals(
            DiscoverRows.Resolved(order = listOf("a", "b", "c"), hidden = emptySet()),
            DiscoverRows().resolve(listOf("a", "b", "c")),
        )
    }

    @Test
    fun `a default-off row is hidden until the user shows it`() {
        val available = listOf("a", "b")
        assertEquals(setOf("b"), DiscoverRows().resolve(available, setOf("b")).hidden)
        assertEquals(emptySet(), DiscoverRows(shown = listOf("b")).resolve(available, setOf("b")).hidden)
    }

    @Test
    fun `hidden wins over shown`() {
        val rows = DiscoverRows(hidden = listOf("a"), shown = listOf("a"))
        assertEquals(setOf("a"), rows.resolve(listOf("a")).hidden)
    }

    @Test
    fun `unavailable saved rows are left out of the resolved layout`() {
        val rows = DiscoverRows(hidden = listOf("gone"), order = listOf("gone", "b", "a"))
        assertEquals(
            DiscoverRows.Resolved(order = listOf("b", "a"), hidden = emptySet()),
            rows.resolve(listOf("a", "b")),
        )
    }

    @Test
    fun `a new row goes right after its nearest earlier default sibling`() {
        assertEquals(
            listOf("c", "a", "new", "b"),
            DiscoverRows.mergeOrder(listOf("c", "a", "b"), listOf("a", "new", "b", "c"), keepUnavailable = false),
        )
    }

    @Test
    fun `a new first row goes to the top`() {
        assertEquals(
            listOf("shortcuts", "b", "a"),
            DiscoverRows.mergeOrder(listOf("b", "a"), listOf("shortcuts", "a", "b"), keepUnavailable = false),
        )
    }

    @Test
    fun `merge drops duplicates and keeps unavailable ids only on request`() {
        assertEquals(
            listOf("a", "b"),
            DiscoverRows.mergeOrder(listOf("a", "x", "a"), listOf("a", "b"), keepUnavailable = false),
        )
        // "b" follows its default sibling "a"; the unavailable "x" moves down one.
        assertEquals(
            listOf("a", "b", "x"),
            DiscoverRows.mergeOrder(listOf("a", "x", "a"), listOf("a", "b"), keepUnavailable = true),
        )
    }

    @Test
    fun `hiding and showing move the id between the two lists`() {
        val hidden = DiscoverRows(shown = listOf("a")).withHidden("a", hidden = true)
        assertEquals(DiscoverRows(hidden = listOf("a")), hidden)
        assertEquals(DiscoverRows(shown = listOf("a")), hidden.withHidden("a", hidden = false))
    }

    @Test
    fun `reordering keeps the slots of rows that are not moved`() {
        // "players" is a web row this client does not show, "gone" an offline provider row.
        val rows = DiscoverRows(order = listOf("players", "a", "gone", "b", "c"))
        assertEquals(
            listOf("players", "c", "gone", "a", "b"),
            rows.withOrder(listOf("c", "a", "b"), available = listOf("a", "b", "c"))?.order,
        )
    }

    @Test
    fun `reordering a subset keeps the other available rows in place`() {
        val rows = DiscoverRows(order = listOf("a", "hidden", "b"))
        assertEquals(
            listOf("b", "hidden", "a"),
            rows.withOrder(listOf("b", "a"), available = listOf("a", "hidden", "b"))?.order,
        )
    }

    @Test
    fun `an invalid reorder gives null`() {
        val rows = DiscoverRows(order = listOf("a", "b"))
        assertNull(rows.withOrder(listOf("a", "a"), available = listOf("a", "b")))
        assertNull(rows.withOrder(listOf("a", "unknown"), available = listOf("a", "b")))
    }
}
