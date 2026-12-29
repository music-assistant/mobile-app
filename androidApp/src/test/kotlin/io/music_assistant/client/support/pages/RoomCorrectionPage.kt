package io.music_assistant.client.support.pages

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick

class RoomCorrectionPage(composeTestRule: ComposeTestRule) : ComposePage(composeTestRule) {
    override fun assert() {
        composeTestRule.onNodeWithText("Room correction").assertIsDisplayed()
    }

    fun choose(correction: String): RoomCorrectionPage {
        composeTestRule.onNode(isSelectable() and hasText(correction)).performClick()
        return this
    }

    fun assertPlays(correction: String): RoomCorrectionPage {
        waitFor(isSelected() and hasText(correction))
        return this
    }

    /** The server has no room correction, so the page offers nothing that can only fail. */
    fun assertServerNeedsUpdate(): RoomCorrectionPage {
        waitFor(hasText("Your server does not have this yet. Update it."))
        composeTestRule.onAllNodesWithText("Try again").assertCountEquals(0)
        return this
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        composeTestRule.waitUntil("${matcher.description} is displayed") {
            composeTestRule.onNode(matcher).isDisplayed()
        }
    }
}
