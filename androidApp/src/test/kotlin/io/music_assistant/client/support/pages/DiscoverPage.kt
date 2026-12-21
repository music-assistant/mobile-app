package io.music_assistant.client.support.pages

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import io.music_assistant.client.data.model.server.ServerMediaItem
import io.music_assistant.client.support.get
import io.music_assistant.client.ui.compose.ScreenSemantics
import io.music_assistant.client.ui.compose.home.HomeScreenSemantics
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.auth_logout
import musicassistantclient.composeapp.generated.resources.discover_edit_rows
import musicassistantclient.composeapp.generated.resources.discover_save_rows
import musicassistantclient.composeapp.generated.resources.library_error
import musicassistantclient.composeapp.generated.resources.nav_discover
import musicassistantclient.composeapp.generated.resources.nav_search
import musicassistantclient.composeapp.generated.resources.settings_disconnect

class DiscoverPage(composeTestRule: ComposeTestRule) : ComposePage(composeTestRule) {
    override fun assert() {
        composeTestRule
            .onNode(hasTestTag(ScreenSemantics.TITLE_TAG).and(hasText(Res.string.nav_discover.get())))
            .assertIsDisplayed()

        assertNavBar(
            items = listOf(
                Res.string.nav_discover.get(),
                Res.string.nav_search.get(),
            ),
            selected = Res.string.nav_discover.get(),
        )
    }

    fun clickOnMedia(item: ServerMediaItem, withinTag: String? = null): ItemPage {
        withinTag?.let(::scrollRowToTop)
        return clickOnMedia(item, Res.string.nav_discover.get(), withinTag)
    }

    // An item in a row at the bottom edge passes assertIsDisplayed, but a tap on its center misses it.
    private fun scrollRowToTop(rowTag: String) {
        val list = composeTestRule.onNodeWithTag(HomeScreenSemantics.LIST_TAG)
        list.performScrollToNode(hasTestTag(rowTag))
        val offset = composeTestRule.onNodeWithTag(rowTag).fetchSemanticsNode().boundsInRoot.top -
            list.fetchSemanticsNode().boundsInRoot.top
        list.performSemanticsAction(SemanticsActions.ScrollBy) { scrollBy -> scrollBy(0f, offset) }
    }

    fun refresh(): DiscoverPage {
        composeTestRule.onNodeWithContentDescription("Refresh").performClick()
        return this
    }

    fun editRows(): DiscoverPage {
        composeTestRule.onNodeWithContentDescription(Res.string.discover_edit_rows.get()).performClick()
        return this
    }

    fun saveRows(): DiscoverPage {
        composeTestRule.onNodeWithContentDescription(Res.string.discover_save_rows.get()).performClick()
        return this
    }

    /** Flips the edit-mode visibility switch of the row with the `discover.rows` id [rowId]. */
    fun toggleRow(rowId: String): DiscoverPage {
        val tag = HomeScreenSemantics.rowSwitchTag(rowId)
        composeTestRule.onNodeWithTag(HomeScreenSemantics.LIST_TAG).performScrollToNode(hasTestTag(tag))
        composeTestRule.onNodeWithTag(tag).performClick()
        return this
    }

    fun clickOnShortcut(item: ServerMediaItem): ItemPage {
        return clickOnMedia(
            item,
            Res.string.nav_discover.get(),
            withinTag = HomeScreenSemantics.SHORTCUTS_ROW_TAG,
        )
    }

    fun playShortcut(item: ServerMediaItem): DiscoverPage {
        playMedia(item, withinTag = HomeScreenSemantics.SHORTCUTS_ROW_TAG)
        return this
    }

    fun assertShortcutDisplayed(item: ServerMediaItem): DiscoverPage {
        assertMediaDisplayed(item, withinTag = HomeScreenSemantics.SHORTCUTS_ROW_TAG)
        return this
    }

    fun assertErrorLoadingData(): DiscoverPage {
        composeTestRule.waitUntil("library error is displayed") {
            composeTestRule.onNodeWithText(Res.string.library_error.get()).isDisplayed()
        }
        return this
    }

    fun disconnect(): ConnectPage {
        composeTestRule.onNodeWithContentDescription("Server options").performClick()
        composeTestRule.onNodeWithText(Res.string.settings_disconnect.get()).performClick()
        return ConnectPage(composeTestRule, savedCredentials = true).assertOnPage()
    }

    fun logout(): AuthenticatePage {
        composeTestRule.onNodeWithContentDescription("Server options").performClick()
        composeTestRule.onNodeWithText(Res.string.auth_logout.get()).performClick()
        return AuthenticatePage(composeTestRule).assertOnPage()
    }
}
