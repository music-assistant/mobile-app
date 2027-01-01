package io.music_assistant.client.feature

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.settings.ConnectionHistoryEntry
import io.music_assistant.client.settings.ConnectionType
import io.music_assistant.client.settings.SettingsRepository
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
import musicassistantclient.composeapp.generated.resources.settings_current_server
import musicassistantclient.composeapp.generated.resources.settings_forget_server
import musicassistantclient.composeapp.generated.resources.settings_known_servers
import musicassistantclient.composeapp.generated.resources.settings_known_user_signed_in
import musicassistantclient.composeapp.generated.resources.settings_other_connections
import musicassistantclient.composeapp.generated.resources.settings_other_servers
import musicassistantclient.composeapp.generated.resources.settings_server_options
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class KnownServersTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)
    val settings: SettingsRepository by inject(SettingsRepository::class.java)

    @Test
    fun `a logged-out user signs in again from the known servers list without a password`() {
        serviceClient.serverName = "Home"
        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSettings()
            .clickConnection()
            .logout()

        // The card of the current server keeps its users after the logout, and a row signs in.
        composeTestRule.onNode(hasText(serviceClient.username).and(hasClickAction())).performScrollTo().performClick()

        HomePage(composeTestRule).assertOnPage()
    }

    @Test
    fun `the connected server has no forget menu until the session ends`() {
        serviceClient.serverName = "Home"
        val connectionPage = launchLoggedInApp(composeTestRule, serviceClient)
            .clickSettings()
            .clickConnection()
        composeTestRule.onNodeWithText(Res.string.settings_current_server.get()).assertIsDisplayed()
        val serverOptions = Res.string.settings_server_options.get()
        composeTestRule.onAllNodesWithContentDescription(serverOptions).assertCountEquals(0)

        connectionPage.disconnect()

        composeTestRule.onNodeWithText(Res.string.settings_known_servers.get()).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(serverOptions).performScrollTo().performClick()
        composeTestRule.onNodeWithText(Res.string.settings_forget_server.get()).assertIsDisplayed()
    }

    @Test
    fun `the current server switches to its other connection as the signed-in user`() {
        serviceClient.serverName = "Home"
        launchLoggedInApp(composeTestRule, serviceClient)
        settings.addOrUpdateHistoryEntry(
            ConnectionHistoryEntry(
                type = ConnectionType.DIRECT,
                host = "home.example.net",
                port = 8095,
                isTls = true,
                serverId = serviceClient.serverId,
                serverName = "Home",
            ),
        )
        HomePage(composeTestRule).clickSettings().clickConnection()
        composeTestRule.onNodeWithText(Res.string.settings_other_connections.get()).performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNodeWithText(REMOTE).performScrollTo().performClick()

        HomePage(composeTestRule).assertOnPage()
        assertEquals("home.example.net", settings.connectionInfo.value?.host)
        HomePage(composeTestRule).clickSettings().clickConnection()
        // The other connection is the one in use now, so the card offers the first one instead.
        composeTestRule.onNodeWithText(Res.string.settings_known_user_signed_in.get()).performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onAllNodesWithText(REMOTE).assertCountEquals(1)
        composeTestRule.onNode(hasText(REMOTE).and(hasClickAction())).assertDoesNotExist()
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
        // The signed-in row of the current server is not a target, so the one target is on Home.
        composeTestRule.onNode(hasText(serviceClient.username).and(hasClickAction())).performScrollTo().performClick()

        HomePage(composeTestRule).assertOnPage()
            .clickSettings()
            .clickConnection()
        composeTestRule.onNodeWithText(Res.string.settings_other_servers.get()).performScrollTo().assertIsDisplayed()
        // Home is the current server now, and Cabin is the other one.
        composeTestRule.onAllNodesWithText("Home").assertCountEquals(1)
        composeTestRule.onAllNodesWithText("Cabin").assertCountEquals(1)
    }

    private companion object {
        const val REMOTE = "wss://home.example.net:8095"
    }
}
