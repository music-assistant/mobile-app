package io.music_assistant.client.ui.compose.common.items

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.data.model.client.NewPlaylist
import io.music_assistant.client.data.model.client.PlaylistTarget
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Playlist
import io.music_assistant.client.data.model.client.items.RadioStation
import io.music_assistant.client.ui.utils.toDisplayString
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class CategoryRowTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `is not visible if ItemCategory items is empty`() {
        val itemCategory = ItemCategory<Nothing>(
            id = "blah",
            title = "title".toDisplayString(),
            items = emptyList(),
        )

        composeTestRule.setContent {
            CategoryRow(
                itemCategory = itemCategory,
                onNavigateClick = {},
                onPlayClick = { _, _ -> },
                playlistActions = StubPlaylistActions(),
                libraryActions = StubLibraryActions(),
                providerIconFetcher = { _, _, _ -> },
            )
        }

        composeTestRule.onNodeWithText("title").assertIsNotDisplayed()
    }

    @Test
    fun `is visible if ItemCategory items is empty and filter is not null`() {
        val itemCategory = ItemCategory(
            id = "blah",
            title = "title".toDisplayString(),
            items = emptyList(),
            filter = ItemCategory.Filter(
                label = "filter".toDisplayString(),
                options = listOf("option"),
                labelTransform = { it.toDisplayString() },
            ),
        )

        composeTestRule.setContent {
            CategoryRow(
                itemCategory = itemCategory,
                onNavigateClick = {},
                onPlayClick = { _, _ -> },
                playlistActions = StubPlaylistActions(),
                libraryActions = StubLibraryActions(),
                providerIconFetcher = { _, _, _ -> },
            )
        }

        composeTestRule.onNodeWithText("title").assertIsDisplayed()
    }

    @Test
    fun `shows the subtitle under the title`() {
        val itemCategory = ItemCategory<Nothing>(
            id = "radios",
            title = "title".toDisplayString(),
            subtitle = "subtitle".toDisplayString(),
            items = listOf(radioStation("Radio 1")),
        )

        composeTestRule.setContent {
            CategoryRow(
                itemCategory = itemCategory,
                onNavigateClick = {},
                onPlayClick = { _, _ -> },
                playlistActions = StubPlaylistActions(),
                libraryActions = StubLibraryActions(),
                providerIconFetcher = { _, _, _ -> },
            )
        }

        val title = composeTestRule.onNodeWithText("title").assertIsDisplayed().getUnclippedBoundsInRoot()
        val subtitle = composeTestRule.onNodeWithText("subtitle").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(title.bottom <= subtitle.top, "subtitle top ${subtitle.top} is above title bottom ${title.bottom}")
    }

    // At this scale the title and the subtitle are taller than the 56 dp minimum of the header.
    @Test
    @Config(fontScale = 2f)
    fun `the header does not squeeze the subtitle at a large font scale`() {
        val itemCategory = ItemCategory<Nothing>(
            id = "radios",
            title = "title".toDisplayString(),
            subtitle = "subtitle".toDisplayString(),
            items = listOf(radioStation("Radio 1")),
        )

        composeTestRule.setContent {
            CategoryRow(
                itemCategory = itemCategory,
                onNavigateClick = {},
                onPlayClick = { _, _ -> },
                playlistActions = StubPlaylistActions(),
                libraryActions = StubLibraryActions(),
                providerIconFetcher = { _, _, _ -> },
            )
        }

        val subtitleNode = composeTestRule.onNodeWithText("subtitle").assertIsDisplayed()
        // A squeezed Text is shorter than the paragraph it lays out.
        val layout = mutableListOf<TextLayoutResult>()
        subtitleNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layout)
        val paragraphHeight = layout.single().multiParagraph.height
        val nodeHeight = subtitleNode.fetchSemanticsNode().size.height
        assertTrue(
            nodeHeight >= paragraphHeight,
            "the header squeezes the subtitle to $nodeHeight px of $paragraphHeight px",
        )
        val subtitle = subtitleNode.getUnclippedBoundsInRoot()
        val item = composeTestRule.onNodeWithContentDescription("Radio 1").getUnclippedBoundsInRoot()
        assertTrue(subtitle.bottom <= item.top, "subtitle bottom ${subtitle.bottom} is below the row top ${item.top}")
    }

    // 70% of this width is more than the 360 dp column cap.
    @Test
    @Config(qualifiers = "w950dp-h650dp-land")
    fun `stacked columns keep the column cap and do not overlap on a wide screen`() {
        val itemCategory = ItemCategory<Nothing>(
            id = "radios",
            title = "title".toDisplayString(),
            items = (1..4).map { radioStation("Radio $it") },
        )

        composeTestRule.setContent {
            CategoryRow(
                itemCategory = itemCategory,
                onNavigateClick = {},
                onPlayClick = { _, _ -> },
                playlistActions = StubPlaylistActions(),
                libraryActions = StubLibraryActions(),
                providerIconFetcher = { _, _, _ -> },
            )
        }

        // Radio 1 and Radio 2 share the first column, Radio 3 starts the second column.
        val first = composeTestRule.onNodeWithContentDescription("Radio 1").getUnclippedBoundsInRoot()
        val second = composeTestRule.onNodeWithContentDescription("Radio 3").getUnclippedBoundsInRoot()
        assertTrue(first.left >= 16.dp, "first column starts at ${first.left}, before the row padding")
        assertTrue(first.right <= second.left, "first column ends at ${first.right}, after ${second.left}")
    }
}

private fun radioStation(name: String): RadioStation =
    RadioStation(
        itemId = name,
        provider = "test",
        name = name,
        providerMappings = null,
        metadata = null,
        favorite = null,
        uri = "radio://$name",
        images = emptyMap(),
        version = null,
        isPlayable = true,
        isDynamic = false,
    )

private class StubPlaylistActions : PlaylistActions {
    override suspend fun getEditablePlaylists(): List<Playlist> {
        TODO("Not yet implemented")
    }

    override fun addToPlaylist(itemUris: List<String>, playlist: Playlist) {
        TODO("Not yet implemented")
    }

    override fun getPlaylistTargets(): List<PlaylistTarget> = emptyList()

    override suspend fun createPlaylist(playlist: NewPlaylist): Playlist? {
        TODO("Not yet implemented")
    }
}

private class StubLibraryActions : LibraryActions {
    override fun onLibraryClick(item: AppMediaItem) {
        TODO("Not yet implemented")
    }

    override fun onFavoriteChange(item: AppMediaItem, favorite: Boolean?) {
        TODO("Not yet implemented")
    }
}
