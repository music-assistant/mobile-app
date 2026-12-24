package io.music_assistant.client.support.pages

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import io.music_assistant.client.support.get
import io.music_assistant.client.ui.compose.ScreenSemantics
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.settings_connection

class ConnectionSettingsPage(composeTestRule: ComposeTestRule) : ComposePage(composeTestRule) {
    override fun assert() {
        composeTestRule.onNode(
            hasTestTag(ScreenSemantics.TITLE_TAG).and(hasText(Res.string.settings_connection.get())),
        ).assertIsDisplayed()
    }
}
