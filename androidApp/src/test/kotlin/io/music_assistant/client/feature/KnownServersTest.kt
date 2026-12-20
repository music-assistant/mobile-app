package io.music_assistant.client.feature

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.ConnectPage
import io.music_assistant.client.support.pages.DiscoverPage
import io.music_assistant.client.support.pages.assertOnPage
import io.music_assistant.client.support.pages.clickSettings
import io.music_assistant.client.support.rules.createTestRuleChain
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

        DiscoverPage(composeTestRule).assertOnPage()
    }

    @Test
    fun `the settings switch to another known server as its last user`() {
        serviceClient.serverId = "1"
        serviceClient.serverName = "Home"
        serviceClient.username = "Home user"
        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSettings()
            .clickConnection()
            .disconnect()

        // The same address now answers as the second server, which has no saved sign-in yet.
        serviceClient.serverId = "2"
        serviceClient.serverName = "Cabin"
        serviceClient.username = "Cabin user"
        ConnectPage(composeTestRule, savedCredentials = true)
            .connect()
            .login(serviceClient.username, serviceClient.password)
            .clickSettings()
            .clickConnection()
            .disconnect()

        serviceClient.serverId = "1"
        serviceClient.serverName = "Home"
        serviceClient.username = "Home user"
        // The signed-in row of the current server is not a target, so the one target is on Home.
        composeTestRule.onNode(hasText(serviceClient.username).and(hasClickAction())).performScrollTo().performClick()

        DiscoverPage(composeTestRule).assertOnPage()
    }

    private companion object {
        const val REMOTE = "wss://home.example.net:8095"
    }
}
