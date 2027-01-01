package io.music_assistant.client.support.pages

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.music_assistant.client.support.get
import io.music_assistant.client.ui.compose.ScreenSemantics
import io.music_assistant.client.ui.theme.ThemeSetting
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.settings_interface
import musicassistantclient.composeapp.generated.resources.settings_theme_dark
import musicassistantclient.composeapp.generated.resources.settings_theme_light
import musicassistantclient.composeapp.generated.resources.settings_theme_system

class InterfaceSettingsPage(composeTestRule: ComposeTestRule) : ComposePage(composeTestRule) {
    override fun assert() {
        composeTestRule.onNode(
            hasTestTag(ScreenSemantics.TITLE_TAG).and(hasText(Res.string.settings_interface.get())),
        ).assertIsDisplayed()
    }

    fun chooseTheme(theme: ThemeSetting): InterfaceSettingsPage {
        val label = when (theme) {
            ThemeSetting.FollowSystem -> Res.string.settings_theme_system
            ThemeSetting.Light -> Res.string.settings_theme_light
            ThemeSetting.Dark -> Res.string.settings_theme_dark
        }
        composeTestRule.onNodeWithText(label.get()).performClick().assertIsSelected()
        return this
    }
}
