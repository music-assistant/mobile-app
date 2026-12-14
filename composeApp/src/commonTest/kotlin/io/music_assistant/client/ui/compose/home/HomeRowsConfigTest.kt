package io.music_assistant.client.ui.compose.home

import io.music_assistant.client.data.model.client.DiscoverRows
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.RecommendationFolder
import io.music_assistant.client.data.model.client.testTrack
import io.music_assistant.client.settings.SettingsRepository.LocalHomeRow
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeRowsConfigTest {
    private data class Row(override val id: String, override val enabledByDefault: Boolean = true) : IdProvider

    private fun rows(vararg ids: String) = ids.map { Row(it) }

    private fun arrange(rows: List<Row>, layout: DiscoverRows = DiscoverRows()) =
        arrangeHomeRows(rows, layout).map { it.first.id to it.second }

    @Test
    fun `an empty layout keeps the default order with all rows visible`() {
        assertEquals(listOf("a" to true, "b" to true, "c" to true), arrange(rows("a", "b", "c")))
    }

    @Test
    fun `hidden rows go after the visible rows in the saved order`() {
        val layout = DiscoverRows(hidden = listOf("a", "c"), order = listOf("c", "a", "b"))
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
        val layout = DiscoverRows(order = listOf("players", "b", "a"))
        assertEquals(layout, layout.withHomeRowsEdit(rows("a", "b"), listOf("b" to true, "a" to true)))
    }

    @Test
    fun `an edit records only the toggled rows`() {
        val all = listOf(Row("a"), Row("off", enabledByDefault = false), Row("b"))
        val edited = DiscoverRows().withHomeRowsEdit(all, listOf("a" to true, "off" to true, "b" to false))
        assertEquals(listOf("b"), edited.hidden)
        assertEquals(listOf("off"), edited.shown)
    }

    @Test
    fun `an edit moves only the visible rows and keeps the other slots`() {
        // "players" is a web row; "b" is hidden and keeps its slot.
        val layout = DiscoverRows(hidden = listOf("b"), order = listOf("players", "a", "b", "c"))
        val edited = layout.withHomeRowsEdit(rows("a", "b", "c"), listOf("c" to true, "a" to true, "b" to false))
        assertEquals(listOf("players", "c", "b", "a"), edited.order)
        assertEquals(listOf("b"), edited.hidden)
    }

    @Test
    fun `an edit skips a row that left the server`() {
        val edited = DiscoverRows().withHomeRowsEdit(rows("a"), listOf("gone" to false, "a" to true))
        assertEquals(DiscoverRows(), edited)
    }

    private fun folder(
        itemId: String,
        items: List<AppMediaItem>? = listOf(testTrack()),
        provider: String = "library",
        enabledByDefault: Boolean = true,
    ) = RecommendationFolder(
        itemId = itemId,
        provider = provider,
        name = itemId,
        uri = null,
        images = emptyMap(),
        items = items,
        enabledByDefault = enabledByDefault,
    )

    @Test
    fun `a local layout moves to uri ids`() {
        val folders = listOf(
            folder("a"),
            folder("a", provider = "spotify"),
            folder("off", provider = "deezer", enabledByDefault = false),
            folder("b"),
        )
        val local = listOf(
            LocalHomeRow("shortcuts", true),
            LocalHomeRow("off", true),
            LocalHomeRow("a", true),
            LocalHomeRow("b", false),
            LocalHomeRow("gone", false),
        )
        assertEquals(
            DiscoverRows(
                hidden = listOf("library://folder/b", "gone"),
                shown = listOf("deezer://folder/off"),
                order = listOf(
                    "shortcuts",
                    "deezer://folder/off",
                    "library://folder/a",
                    "spotify://folder/a",
                    "library://folder/b",
                    "gone",
                ),
            ),
            migratedDiscoverRows(local, folders),
        )
    }

    private fun visible(folders: List<RecommendationFolder>, layout: DiscoverRows = DiscoverRows()) =
        visibleHomeFolders(folders, layout).map { it.itemId }

    @Test
    fun `visible home folders drop rows without a renderable item`() {
        val folders = listOf(
            folder("empty", items = emptyList()),
            folder("unresolved", items = null),
            folder("nested_only", items = listOf(folder("inner"))),
            folder("tracks"),
        )

        assertEquals(listOf("tracks"), visible(folders))
    }

    @Test
    fun `visible home folders collapse duplicates`() {
        assertEquals(listOf("a"), visible(listOf(folder("a"), folder("a"))))
    }

    @Test
    fun `visible home folders hide hidden and default-off rows and apply the saved order`() {
        val layout = DiscoverRows(
            hidden = listOf("library://folder/b"),
            order = listOf("library://folder/c", "library://folder/b", "library://folder/a"),
        )

        assertEquals(
            listOf("c", "a", "new"),
            visible(
                listOf(folder("a"), folder("new"), folder("off", enabledByDefault = false), folder("b"), folder("c")),
                layout,
            ),
        )
    }
}
