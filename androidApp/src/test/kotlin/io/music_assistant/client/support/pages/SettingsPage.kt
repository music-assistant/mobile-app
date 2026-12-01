package io.music_assistant.client.support.pages

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.music_assistant.client.support.get
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.nav_settings
import musicassistantclient.composeapp.generated.resources.settings_connection

class SettingsPage(composeTestRule: ComposeTestRule) : ComposePage(composeTestRule) {
    override fun assert() {
        composeTestRule.onNodeWithText(Res.string.nav_settings.get()).assertIsDisplayed()
        composeTestRule.onNodeWithText(Res.string.settings_connection.get()).assertIsDisplayed()
    }

    fun clickConnection(): ConnectionSettingsPage {
        composeTestRule.onNodeWithText(Res.string.settings_connection.get()).performClick()
        return ConnectionSettingsPage(composeTestRule).assertOnPage()
    }
}
