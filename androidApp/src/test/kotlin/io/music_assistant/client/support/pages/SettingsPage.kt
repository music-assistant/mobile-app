package io.music_assistant.client.support.pages

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.music_assistant.client.support.get
import io.music_assistant.client.ui.compose.ScreenSemantics
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.nav_settings
import musicassistantclient.composeapp.generated.resources.settings_interface
import musicassistantclient.composeapp.generated.resources.settings_tap

class SettingsPage(composeTestRule: ComposeTestRule) : ComposePage(composeTestRule) {
    override fun assert() {
        composeTestRule
            .onNode(hasTestTag(ScreenSemantics.TITLE_TAG).and(hasText(Res.string.nav_settings.get())))
            .assertIsDisplayed()
    }

    fun clickInterface(): InterfaceSettingsPage {
        composeTestRule.onNodeWithText(Res.string.settings_interface.get()).performClick()
        return InterfaceSettingsPage(composeTestRule).assertOnPage()
    }

    fun clickTap(): TapSettingsPage {
        composeTestRule.onNodeWithText(Res.string.settings_tap.get()).performClick()
        return TapSettingsPage(composeTestRule).assertOnPage()
    }
}
