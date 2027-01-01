package io.music_assistant.client.ui.compose.home

import io.music_assistant.client.data.model.client.RowsConfig
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.RecommendationFolder
import io.music_assistant.client.data.model.client.testTrack
import io.music_assistant.client.settings.SettingsRepository.LocalHomeRow
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeRowsConfigTest {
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
            RowsConfig(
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

    private fun visible(folders: List<RecommendationFolder>, layout: RowsConfig = RowsConfig()) =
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
        val layout = RowsConfig(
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
