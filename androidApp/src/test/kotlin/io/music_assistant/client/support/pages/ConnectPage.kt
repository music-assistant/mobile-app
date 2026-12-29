package io.music_assistant.client.support.pages

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.music_assistant.client.support.get
import io.music_assistant.client.ui.compose.ScreenSemantics
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.app_name
import musicassistantclient.composeapp.generated.resources.cd_scan_qr_code
import musicassistantclient.composeapp.generated.resources.settings_connect
import musicassistantclient.composeapp.generated.resources.settings_connect_as
import musicassistantclient.composeapp.generated.resources.settings_connection_method
import musicassistantclient.composeapp.generated.resources.settings_connection_webrtc
import musicassistantclient.composeapp.generated.resources.settings_remote_id

class ConnectPage(private val composeTestRule: ComposeTestRule, private val savedCredentials: Boolean = false) : Page {
    override fun assert() {
        composeTestRule.onNode(
            hasTestTag(ScreenSemantics.TITLE_TAG).and(hasText(Res.string.app_name.get())),
        ).performScrollTo().assertIsDisplayed()
        // The known servers come first, so the form can be below the fold.
        composeTestRule.onNodeWithText(Res.string.settings_connection_method.get())
            .performScrollTo()
            .assertIsDisplayed()
    }

    fun connect(): AuthenticatePage {
        clickConnect()
        return AuthenticatePage(composeTestRule).assertOnPage()
    }

    fun <T : Page> connect(destination: T): T {
        clickConnect()
        return destination.assertOnPage()
    }

    fun connectWithError(message: String): ConnectPage {
        clickConnect()
        composeTestRule.onNodeWithText(message)
            .performScrollTo()
            .assertIsDisplayed()
        return this.assertOnPage()
    }

    fun selectRemoteAccess(): ConnectPage {
        composeTestRule.onNodeWithText(Res.string.settings_connection_webrtc.get())
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithText(Res.string.settings_remote_id.get())
            .performScrollTo()
            .assertIsDisplayed()
        return this
    }

    fun assertQrScanButton(shown: Boolean): ConnectPage {
        val button = composeTestRule.onNodeWithContentDescription(Res.string.cd_scan_qr_code.get())
        if (shown) button.performScrollTo().assertIsDisplayed() else button.assertDoesNotExist()
        return this
    }

    private fun clickConnect() {
        if (savedCredentials) {
            // The button names the saved user: "Connect as <name>".
            composeTestRule.onNode(hasText(Res.string.settings_connect_as.get("").trim(), substring = true))
                .performScrollTo()
                .assertIsDisplayed()
                .performClick()
        } else {
            composeTestRule.onNodeWithText(Res.string.settings_connect.get())
                .performScrollTo()
                .assertIsDisplayed()
                .performClick()
        }
    }
}
