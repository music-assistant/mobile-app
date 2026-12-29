package io.music_assistant.client.support.pages

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.music_assistant.client.support.get
import io.music_assistant.client.ui.compose.ScreenSemantics
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.common_back
import musicassistantclient.composeapp.generated.resources.settings_local_player
import musicassistantclient.composeapp.generated.resources.settings_sendspin_enable
import musicassistantclient.composeapp.generated.resources.settings_sendspin_save_changes

class SendspinSettingsPage(composeTestRule: ComposeTestRule) : ComposePage(composeTestRule) {
    override fun assert() {
        composeTestRule.onNode(
            hasTestTag(ScreenSemantics.TITLE_TAG).and(hasText(Res.string.settings_local_player.get())),
        ).assertIsDisplayed()
        composeTestRule.onNodeWithText(Res.string.settings_sendspin_enable.get()).assertIsDisplayed()
    }

    /** Turns the local player on; the onboarding stays open until Save or back. */
    fun enableSendspin(): SendspinSettingsPage {
        composeTestRule.onAllNodes(isToggleable()).onFirst().performClick()
        return this.assertOnPage()
    }

    /** Turns on "Only this device when away", the switch after the one of the local player. */
    fun enableLocalOnlyAway(): SendspinSettingsPage {
        composeTestRule.onAllNodes(isToggleable())[1].performScrollTo().assertIsEnabled().performClick()
        return this
    }

    /** Saves the settings, which completes the onboarding and continues to Discover. */
    fun save(): HomePage {
        composeTestRule.onNodeWithText(Res.string.settings_sendspin_save_changes.get())
            .performScrollTo()
            .performClick()
        return HomePage(composeTestRule).assertOnPage()
    }

    /** Leaves the onboarding through its back arrow, which reveals Discover underneath. */
    fun backToDiscover(): HomePage {
        composeTestRule.onNodeWithContentDescription(Res.string.common_back.get()).performClick()
        return HomePage(composeTestRule).assertOnPage()
    }

    /** Changes the codec and saves it, which also completes the onboarding. */
    fun saveOpusCodec(): HomePage {
        composeTestRule.onNodeWithText("Opus").performClick()
        composeTestRule.onNodeWithText(Res.string.settings_sendspin_save_changes.get())
            .performScrollTo()
            .performClick()
        return HomePage(composeTestRule).assertOnPage()
    }
}
