package io.music_assistant.client.ui.compose.common.items

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.MediaCollection
import io.music_assistant.client.settings.ViewMode
import io.music_assistant.client.support.get
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.cd_fully_played
import musicassistantclient.composeapp.generated.resources.cd_in_progress
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaCollectionProgressTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private fun series(fullyPlayed: Boolean? = null, inProgress: Boolean? = null) =
        MediaCollection(
            itemId = "audiobook___Saga",
            provider = "library",
            name = "Saga",
            uri = "library://collection/audiobook___Saga",
            images = emptyMap(),
            items = emptyList(),
            fullyPlayed = fullyPlayed,
            inProgress = inProgress,
        )

    @Test
    fun `collection row shows the in-progress badge`() {
        composeTestRule.setContent {
            MediaCollectionWithMenu(
                item = series(inProgress = true),
                viewMode = ViewMode.LIST,
                onNavigateClick = {},
                onPlayOption = { _, _ -> },
                libraryActions = NoLibraryActions,
            )
        }

        composeTestRule.onNodeWithContentDescription(
            Res.string.cd_in_progress.get(),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(
            Res.string.cd_fully_played.get(),
            useUnmergedTree = true,
        ).assertDoesNotExist()
    }

    @Test
    fun `collection tile shows the fully played badge`() {
        composeTestRule.setContent {
            MediaCollectionWithMenu(
                item = series(fullyPlayed = true, inProgress = false),
                viewMode = ViewMode.GRID,
                onNavigateClick = {},
                onPlayOption = { _, _ -> },
                libraryActions = NoLibraryActions,
            )
        }

        composeTestRule.onNodeWithContentDescription(
            Res.string.cd_fully_played.get(),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(
            Res.string.cd_in_progress.get(),
            useUnmergedTree = true,
        ).assertDoesNotExist()
    }

    private object NoLibraryActions : LibraryActions {
        override fun onLibraryClick(item: AppMediaItem) = Unit

        override fun onFavoriteChange(item: AppMediaItem, favorite: Boolean?) = Unit
    }
}
