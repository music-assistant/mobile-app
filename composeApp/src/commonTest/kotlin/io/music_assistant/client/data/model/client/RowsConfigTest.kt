package io.music_assistant.client.data.model.client

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// The expected values follow the web frontend's helpers/rowsConfig.ts step by step.
class RowsConfigTest {
    @Test
    fun `an empty layout shows every row in default order`() {
        assertEquals(
            RowsConfig.Resolved(order = listOf("a", "b", "c"), hidden = emptySet()),
            RowsConfig().resolve(listOf("a", "b", "c")),
        )
    }

    @Test
    fun `a default-off row is hidden until the user shows it`() {
        val available = listOf("a", "b")
        assertEquals(setOf("b"), RowsConfig().resolve(available, setOf("b")).hidden)
        assertEquals(emptySet(), RowsConfig(shown = listOf("b")).resolve(available, setOf("b")).hidden)
    }

    @Test
    fun `hidden wins over shown`() {
        val rows = RowsConfig(hidden = listOf("a"), shown = listOf("a"))
        assertEquals(setOf("a"), rows.resolve(listOf("a")).hidden)
    }

    @Test
    fun `unavailable saved rows are left out of the resolved layout`() {
        val rows = RowsConfig(hidden = listOf("gone"), order = listOf("gone", "b", "a"))
        assertEquals(
            RowsConfig.Resolved(order = listOf("b", "a"), hidden = emptySet()),
            rows.resolve(listOf("a", "b")),
        )
    }

    @Test
    fun `a new row goes right after its nearest earlier default sibling`() {
        assertEquals(
            listOf("c", "a", "new", "b"),
            RowsConfig.mergeOrder(listOf("c", "a", "b"), listOf("a", "new", "b", "c"), keepUnavailable = false),
        )
    }

    @Test
    fun `a new first row goes to the top`() {
        assertEquals(
            listOf("shortcuts", "b", "a"),
            RowsConfig.mergeOrder(listOf("b", "a"), listOf("shortcuts", "a", "b"), keepUnavailable = false),
        )
    }

    @Test
    fun `merge drops duplicates and keeps unavailable ids only on request`() {
        assertEquals(
            listOf("a", "b"),
            RowsConfig.mergeOrder(listOf("a", "x", "a"), listOf("a", "b"), keepUnavailable = false),
        )
        // "b" follows its default sibling "a"; the unavailable "x" moves down one.
        assertEquals(
            listOf("a", "b", "x"),
            RowsConfig.mergeOrder(listOf("a", "x", "a"), listOf("a", "b"), keepUnavailable = true),
        )
    }

    @Test
    fun `hiding and showing move the id between the two lists`() {
        val hidden = RowsConfig(shown = listOf("a")).withHidden("a", hidden = true)
        assertEquals(RowsConfig(hidden = listOf("a")), hidden)
        assertEquals(RowsConfig(shown = listOf("a")), hidden.withHidden("a", hidden = false))
    }

    @Test
    fun `reordering keeps the slots of rows that are not moved`() {
        // "players" is a web row this client does not show, "gone" an offline provider row.
        val rows = RowsConfig(order = listOf("players", "a", "gone", "b", "c"))
        assertEquals(
            listOf("players", "c", "gone", "a", "b"),
            rows.withOrder(listOf("c", "a", "b"), available = listOf("a", "b", "c"))?.order,
        )
    }

    @Test
    fun `reordering a subset keeps the other available rows in place`() {
        val rows = RowsConfig(order = listOf("a", "hidden", "b"))
        assertEquals(
            listOf("b", "hidden", "a"),
            rows.withOrder(listOf("b", "a"), available = listOf("a", "hidden", "b"))?.order,
        )
    }

    @Test
    fun `an invalid reorder gives null`() {
        val rows = RowsConfig(order = listOf("a", "b"))
        assertNull(rows.withOrder(listOf("a", "a"), available = listOf("a", "b")))
        assertNull(rows.withOrder(listOf("a", "unknown"), available = listOf("a", "b")))
    }

    private data class Row(override val id: String, override val enabledByDefault: Boolean = true) : IdProvider

    private fun rows(vararg ids: String) = ids.map { Row(it) }

    private fun arrange(rows: List<Row>, layout: RowsConfig = RowsConfig()) =
        arrangeRows(rows, layout).map { it.first.id to it.second }

    @Test
    fun `an empty layout keeps the default order with all rows visible`() {
        assertEquals(listOf("a" to true, "b" to true, "c" to true), arrange(rows("a", "b", "c")))
    }

    @Test
    fun `hidden rows go after the visible rows in the saved order`() {
        val layout = RowsConfig(hidden = listOf("a", "c"), order = listOf("c", "a", "b"))
        assertEquals(listOf("b" to true, "c" to false, "a" to false), arrange(rows("a", "b", "c"), layout))
    }

    @Test
    fun `a default-off row is hidden`() {
        assertEquals(
            listOf("a" to true, "off" to false),
            arrange(listOf(Row("off", enabledByDefault = false), Row("a"))),
        )
    }

    @Test
    fun `an edit with no change keeps the layout`() {
        val layout = RowsConfig(order = listOf("players", "b", "a"))
        assertEquals(layout, layout.withRowsEdit(rows("a", "b"), listOf("b" to true, "a" to true)))
    }

    @Test
    fun `an edit records only the toggled rows`() {
        val all = listOf(Row("a"), Row("off", enabledByDefault = false), Row("b"))
        val edited = RowsConfig().withRowsEdit(all, listOf("a" to true, "off" to true, "b" to false))
        assertEquals(listOf("b"), edited.hidden)
        assertEquals(listOf("off"), edited.shown)
    }

    @Test
    fun `an edit moves only the visible rows and keeps the other slots`() {
        // "players" is a row this client does not show; "b" is hidden and keeps its slot.
        val layout = RowsConfig(hidden = listOf("b"), order = listOf("players", "a", "b", "c"))
        val edited = layout.withRowsEdit(rows("a", "b", "c"), listOf("c" to true, "a" to true, "b" to false))
        assertEquals(listOf("players", "c", "b", "a"), edited.order)
        assertEquals(listOf("b"), edited.hidden)
    }

    @Test
    fun `an edit skips a row that left the page`() {
        val edited = RowsConfig().withRowsEdit(rows("a"), listOf("gone" to false, "a" to true))
        assertEquals(RowsConfig(), edited)
    }
}
