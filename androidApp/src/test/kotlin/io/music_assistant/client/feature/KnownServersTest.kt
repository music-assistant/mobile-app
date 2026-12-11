package io.music_assistant.client.feature

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.get
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.ConnectPage
import io.music_assistant.client.support.pages.HomePage
import io.music_assistant.client.support.pages.assertOnPage
import io.music_assistant.client.support.pages.clickSettings
import io.music_assistant.client.support.rules.createTestRuleChain
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.settings_forget_server
import musicassistantclient.composeapp.generated.resources.settings_known_servers
import musicassistantclient.composeapp.generated.resources.settings_known_user_signed_in
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class KnownServersTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)

    @Test
    fun `a logged-out user signs in again from the known servers list without a password`() {
        serviceClient.serverName = "Home"
        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSettings()
            .clickConnection()
            .logout()

        composeTestRule.onNodeWithText(Res.string.settings_known_servers.get()).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText(serviceClient.username).performScrollTo().performClick()

        HomePage(composeTestRule).assertOnPage()
    }

    @Test
    fun `the connected server has no forget button until the session ends`() {
        serviceClient.serverName = "Home"
        val connectionPage = launchLoggedInApp(composeTestRule, serviceClient)
            .clickSettings()
            .clickConnection()
        composeTestRule.onNodeWithText(Res.string.settings_known_servers.get()).performScrollTo().assertIsDisplayed()
        val forgetServer = Res.string.settings_forget_server.get()
        composeTestRule.onAllNodesWithContentDescription(forgetServer).assertCountEquals(0)

        connectionPage.disconnect()

        composeTestRule.onAllNodesWithContentDescription(forgetServer).assertCountEquals(1)
    }

    @Test
    fun `the settings switch to another known server as its last user`() {
        serviceClient.serverId = "1"
        serviceClient.serverName = "Home"
        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSettings()
            .clickConnection()
            .disconnect()
        // The same address now answers as the second server, which has no saved sign-in yet.
        serviceClient.serverId = "2"
        serviceClient.serverName = "Cabin"
        ConnectPage(composeTestRule, savedCredentials = true)
            .connect()
            .login(serviceClient.username, serviceClient.password)
            .clickSettings()
            .clickConnection()
        composeTestRule.onNodeWithText(Res.string.settings_known_user_signed_in.get()).performScrollTo()
            .assertIsDisplayed()

        serviceClient.serverId = "1"
        serviceClient.serverName = "Home"
        composeTestRule.onNodeWithText("Home").performScrollTo().performClick()

        HomePage(composeTestRule).assertOnPage()
            .clickSettings()
            .clickConnection()
        // The server section and the known servers card both name the connected server.
        composeTestRule.onAllNodesWithText("Home").assertCountEquals(2)
    }
}
