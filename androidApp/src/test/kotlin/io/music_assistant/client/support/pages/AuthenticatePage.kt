package io.music_assistant.client.support.pages

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import io.music_assistant.client.support.get
import io.music_assistant.client.ui.compose.ScreenSemantics
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.app_name
import musicassistantclient.composeapp.generated.resources.auth_login
import musicassistantclient.composeapp.generated.resources.auth_logout
import musicassistantclient.composeapp.generated.resources.auth_title
import musicassistantclient.composeapp.generated.resources.auth_token
import musicassistantclient.composeapp.generated.resources.auth_use_token
import musicassistantclient.composeapp.generated.resources.settings_current_server
import musicassistantclient.composeapp.generated.resources.settings_sendspin_enable

class AuthenticatePage(private val composeTestRule: ComposeTestRule) : Page {
    override fun assert() {
        composeTestRule.onNode(
            hasTestTag(ScreenSemantics.TITLE_TAG).and(hasText(Res.string.app_name.get())),
        ).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(Res.string.settings_current_server.get()).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(Res.string.auth_title.get()).performScrollTo().assertIsDisplayed()
    }

    fun logout(): AuthenticatePage {
        composeTestRule.onNodeWithText(Res.string.auth_logout.get()).performClick()
        return this
    }

    fun login(username: String, password: String): DiscoverPage {
        fillLogin(username, password)
        return settleAfterLogin()
    }

    fun <T : Page> login(username: String, password: String, destination: T): T {
        fillLogin(username, password)
        return destination.assertOnPage()
    }

    fun loginWithError(username: String, password: String, error: String): AuthenticatePage {
        fillLogin(username, password)

        composeTestRule.onNodeWithText(error).performScrollTo().assertIsDisplayed()
        return this.assertOnPage()
    }

    fun loginWithToken(token: String): DiscoverPage {
        fillToken(token)
        return settleAfterLogin()
    }

    fun loginWithTokenError(token: String, error: String): AuthenticatePage {
        fillToken(token)

        composeTestRule.onNodeWithText(error).performScrollTo().assertIsDisplayed()
        return this.assertOnPage()
    }

    /** Existing flows continue to Discover; tests that cover the onboarding use its own method. */
    private fun settleAfterLogin(): DiscoverPage {
        val onboardingShown = composeTestRule
            .onAllNodesWithText(Res.string.settings_sendspin_enable.get())
            .fetchSemanticsNodes()
            .isNotEmpty()
        return if (onboardingShown) {
            SendspinSettingsPage(composeTestRule).backToDiscover()
        } else {
            DiscoverPage(composeTestRule).assertOnPage()
        }
    }

    private fun fillLogin(username: String, password: String) {
        composeTestRule.onNodeWithText("Username")
            .performScrollTo()
            .assertIsDisplayed()
            .performTextReplacement(username)
        composeTestRule.onNodeWithText("Password")
            .performScrollTo()
            .assertIsDisplayed()
            .performTextReplacement(password)
        composeTestRule.onNodeWithText("Login")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
    }

    private fun fillToken(token: String) {
        composeTestRule.onNodeWithText(Res.string.auth_use_token.get())
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.onNodeWithText(Res.string.auth_token.get())
            .performScrollTo()
            .assertIsDisplayed()
            .performTextInput(token)
        composeTestRule.onNodeWithText(Res.string.auth_login.get())
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
    }
}
