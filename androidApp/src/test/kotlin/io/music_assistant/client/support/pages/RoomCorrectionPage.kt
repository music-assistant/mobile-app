package io.music_assistant.client.support.pages

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput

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

    fun tap(button: String): RoomCorrectionPage {
        waitFor(hasText(button) and hasClickAction() and isEnabled())
        composeTestRule.onNodeWithText(button).performClick()
        return this
    }

    /** Taps [button] in the content of a step, which can be scrolled out of sight. */
    fun scrollAndTap(button: String): RoomCorrectionPage {
        waitForNode(hasText(button) and hasClickAction() and isEnabled()).performScrollTo().performClick()
        return this
    }

    /** Taps the button that shows its [action] only as an icon. */
    fun scrollAndTapIcon(action: String): RoomCorrectionPage {
        waitForNode(hasContentDescription(action) and hasClickAction() and isEnabled()).performScrollTo().performClick()
        return this
    }

    fun setVolume(volume: Int): RoomCorrectionPage {
        composeTestRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(volume.toFloat()) }
        return this
    }

    fun assertVolume(volume: Int): RoomCorrectionPage {
        waitForNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(volume.toFloat(), 0f..100f))).assertExists()
        return this
    }

    fun assertVolumeDisabled(): RoomCorrectionPage {
        waitForNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo) and isNotEnabled())
            .assertExists()
        return this
    }

    /** Types into the music search, which needs [submitQuery] to run. */
    fun typeQuery(text: String): RoomCorrectionPage {
        waitForNode(hasSetTextAction()).performTextInput(text)
        composeTestRule.waitForIdle()
        return this
    }

    fun submitQuery(query: String): RoomCorrectionPage {
        waitForNode(hasSetTextAction() and hasText(query)).performImeAction()
        return this
    }

    fun assertListed(track: String): RoomCorrectionPage {
        waitFor(hasContentDescription(track))
        return this
    }

    fun closeSheet(): RoomCorrectionPage {
        // The sheet covers the middle of the scrim, so a tap there would miss it.
        waitForNode(hasContentDescription("Close sheet")).performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.waitForIdle()
        return this
    }

    fun scrollAndAssertShows(text: String): RoomCorrectionPage {
        waitForNode(hasText(text)).performScrollTo().assertIsDisplayed()
        return this
    }

    fun assertNotShown(text: String): RoomCorrectionPage {
        composeTestRule.waitUntil("$text is not shown") {
            composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
        }
        return this
    }

    /** Opens the sound of the only saved correction. */
    fun adjustSound(): RoomCorrectionPage {
        composeTestRule.onNodeWithContentDescription("More").performClick()
        return tap("Adjust").tap("Adjust the sound")
    }

    fun toggle(switch: String): RoomCorrectionPage {
        composeTestRule.onNode(isToggleable() and hasText(switch)).performScrollTo().performClick()
        return this
    }

    fun assertSwitch(switch: String, on: Boolean): RoomCorrectionPage {
        val toggled = if (on) isOn() else isOff()
        composeTestRule.waitUntil("$switch is ${if (on) "on" else "off"}") {
            composeTestRule.onAllNodes(hasText(switch) and toggled).fetchSemanticsNodes().isNotEmpty()
        }
        return this
    }

    fun assertShows(text: String): RoomCorrectionPage {
        waitFor(hasText(text))
        return this
    }

    /** The server has no room correction, so the page offers nothing that can only fail. */
    fun assertServerNeedsUpdate(): RoomCorrectionPage {
        waitFor(hasText("Your server does not have this yet. Update it."))
        composeTestRule.onAllNodesWithText("Try again").assertCountEquals(0)
        return this
    }

    fun assertAsksToMeasure(player: String): RoomCorrectionPage {
        waitFor(hasText(player, substring = true) and hasText("Measure", substring = true))
        return this
    }

    fun clickDone() {
        composeTestRule.onNodeWithText("Done").performClick()
    }

    private fun waitForNode(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        composeTestRule.waitUntil("${matcher.description} exists") {
            composeTestRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
        return composeTestRule.onNode(matcher)
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        composeTestRule.waitUntil("${matcher.description} is displayed") {
            composeTestRule.onNode(matcher).isDisplayed()
        }
    }
}
