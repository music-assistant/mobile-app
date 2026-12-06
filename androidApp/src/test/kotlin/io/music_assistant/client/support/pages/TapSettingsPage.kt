package io.music_assistant.client.support.pages

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.music_assistant.client.data.ClickAction
import io.music_assistant.client.data.ClickActionPreference
import io.music_assistant.client.support.get
import io.music_assistant.client.support.withinTag
import io.music_assistant.client.ui.compose.ScreenSemantics
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.settings_tap
import musicassistantclient.composeapp.generated.resources.settings_tap_open
import musicassistantclient.composeapp.generated.resources.settings_tap_play

class TapSettingsPage(composeTestRule: ComposeTestRule) : ComposePage(composeTestRule) {
    override fun assert() {
        composeTestRule.onNode(
            hasTestTag(ScreenSemantics.TITLE_TAG).and(hasText(Res.string.settings_tap.get())),
        ).assertIsDisplayed()
    }

    fun choose(preference: ClickActionPreference, action: ClickAction): TapSettingsPage {
        composeTestRule.onNode(choice(preference, action)).performScrollTo().performClick()
        return this
    }

    fun assertChosen(preference: ClickActionPreference, action: ClickAction): TapSettingsPage {
        // The choices arrive with the user's preferences, which load off the main thread.
        composeTestRule.waitUntil("'$action' is chosen for ${preference.key}") {
            composeTestRule.onAllNodes(choice(preference, action).and(isSelected()))
                .fetchSemanticsNodes().isNotEmpty()
        }
        return this
    }

    private fun choice(preference: ClickActionPreference, action: ClickAction): SemanticsMatcher {
        val label = when (action) {
            ClickAction.BROWSE -> Res.string.settings_tap_open
            ClickAction.PLAY -> Res.string.settings_tap_play
        }
        return withinTag(preference.key).and(hasText(label.get()))
    }
}
